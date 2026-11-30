@file:Suppress("RestrictedApi")

package com.notesis

import android.os.Build
import android.os.Debug
import android.os.Process
import android.os.Trace
import android.os.SystemClock
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.AttributeSet
import android.util.LruCache
import android.view.Choreographer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.ink.authoring.ExperimentalLatencyDataApi
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.authoring.latency.LatencyData
import androidx.ink.authoring.latency.LatencyDataCallback
import androidx.ink.brush.Brush
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.BrushPaint
import androidx.ink.brush.ExperimentalInkCustomBrushApi
import androidx.ink.brush.SelfOverlap
import androidx.ink.brush.StockBrushes
import androidx.ink.brush.TextureBitmapStore
import androidx.ink.geometry.ImmutableAffineTransform
import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableSegment
import androidx.ink.geometry.ImmutableVec
import androidx.ink.geometry.MutableVec
import androidx.ink.geometry.Intersection
import androidx.ink.geometry.PartitionedMesh
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.rendering.android.view.ViewStrokeRenderer
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.StrokeInput
import androidx.ink.strokes.Stroke
import androidx.input.motionprediction.MotionEventPredictor
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.atan2


/**
 * The note surface: pages stacked down a document, committed ink drawn beneath a
 * front-buffered wet-ink layer, one transform mapping document space to screen.
 *
 * Input rules, which are the whole point of the class:
 *  - S Pen draws. Always, and only.
 *  - Fingers scroll and zoom. Never draw, which is also what rejects a palm.
 *  - The S Pen barrel button erases while held, whatever tool is selected.
 *
 * Strokes live in page-local coordinates, so reordering or deleting a page never
 * has to touch the ink on it.
 */
@OptIn(ExperimentalLatencyDataApi::class)
class InkCanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr), InProgressStrokesFinishedListener, MemoryTrim.Trimmable {

    var tool: Tool = Tool.PEN
    var colorArgb: Int = 0xFF000000.toInt()
    var strokeWidth: Float = 5f
    var stabilizer: Int = 0
    var autoShapeRecognitionEnabled: Boolean = false

    /** A pen stroke held still at its end for [CIRCLE_HOLD_MS] becomes the shape it looks like. */
    var holdToDraw: Boolean = true
    internal var holdTracking = false
    /** Set at pen-up when the hold was long enough; the commit that follows reads and clears it. */
    internal var recognizeOnFinish = false
    var axisSnapEnabled: Boolean = true

    /** How round a polygon shape's corners are drawn, in page units; 0 is sharp. */
    var shapeCornerRadius: Float = 0f
    var dottedPattern: Int = 0

    /**
     * The angle the fountain and calligraphy nibs are held at, in degrees, or
     * null for each nib's own default. Only those pens read it.
     */
    var nibAngle: Int? = null

    /** The graphite pencil's density, [GRAPHITE_DENSITY_MIN]-[GRAPHITE_DENSITY_MAX]; null for the default. */
    var pencilDensity: Int? = null
    internal var playbackPage = -1
    internal var playbackStrokeCount: Int? = null

    fun beginPagePlayback(pageIndex: Int): Int {
        val page = document.pages.getOrNull(pageIndex) ?: return 0
        playbackPage = pageIndex
        playbackStrokeCount = 0
        dry.invalidate()
        return page.strokes.size
    }

    fun showPagePlayback(count: Int) {
        playbackStrokeCount = count.coerceAtLeast(0)
        dry.invalidate()
    }

    fun endPagePlayback() {
        playbackStrokeCount = null
        playbackPage = -1
        dry.invalidate()
    }
    var highlighterAboveInk: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            dry.invalidate()
        }

    /**
     * Draw opaque pen and pressure-pen ink with Ink's mesh shader instead of a
     * filled Path. Screen only: saved strokes keep their family either way.
     */
    var meshInk: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            dry.clearInkTiles()
            dry.invalidate()
        }

    /**
     * [stroke] sharing its mesh but with its on-screen brush, or null if that is
     * the same brush. Built from the stroke's own shape: Stroke.copy re-tessellates
     * whenever the family differs, which made every pen stroke on a page be
     * built twice. Only the self-overlap differs between the two families, and
     * the twin is used for opaque ink alone, where overlap does not show.
     */
    internal fun meshTwinOf(stroke: Stroke): Stroke? {
        val brush = screenBrush(stroke.brush)
        if (brush === stroke.brush) return null
        return runCatching { Stroke(brush, stroke.inputs, stroke.shape) }.getOrElse { stroke.copy(brush) }
    }

    /**
     * Twin brushes by the brush they stand for. A page of one pen shares one
     * Brush, so this turns a native copy per stroke into one per pen.
     */
    internal val screenBrushes = IdentityHashMap<Brush, Brush>()

    /** The brush Ink should draw [brush] with on screen; see [meshInk]. */
    internal fun screenBrush(brush: Brush): Brush {
        if (!meshInk || Color.alpha(brush.colorIntArgb) != 255) return brush
        synchronized(screenBrushes) { screenBrushes[brush]?.let { return it } }
        val family = Tool.meshFamilyOf(brush.family)
        val twin = if (family == null) brush else brush.copy(family = family)
        synchronized(screenBrushes) {
            if (screenBrushes.size > MAX_SCREEN_BRUSHES) screenBrushes.clear()
            screenBrushes[brush] = twin
        }
        return twin
    }

    /** Cut strokes where the eraser crosses them instead of removing them whole. */
    var partialEraser: Boolean = false

    /**
     * Diameter of the eraser tip in dp on screen. Unlike [strokeWidth] it does
     * not follow the zoom: the same eraser covers the same part of the screen
     * zoomed in or out; see [eraserPageWidth].
     */
    var eraserWidth: Float = 24f

    /** What the eraser may take: pen ink (everything but highlighter), highlighter, tape. */
    var eraseInk: Boolean = true
    var eraseHighlighter: Boolean = true
    var eraseTape: Boolean = true

    /** A pen stroke that scribbles back and forth over ink erases that ink instead. */
    var scribbleErase: Boolean = false

    /** A pen loop held still at its end turns into a lasso selection. */
    var circleToLasso: Boolean = false

    /** The lasso takes only strokes lying wholly inside the loop, not those whose middle is. */
    var lassoWholeOnly: Boolean = false

    /** What a loop picks up: pen ink, highlighter, pictures, text boxes. */
    var lassoInk: Boolean = true
    var lassoHighlighter: Boolean = true
    var lassoPictures: Boolean = true
    var lassoText: Boolean = true

    /** Locked objects are skipped by the lasso and the eraser unless these say otherwise. */
    var selectLocked: Boolean = false
    var eraseLocked: Boolean = false

    /** Pictures and text boxes go whole when the eraser touches them. Off, like ink-only erasing. */
    var eraseImages: Boolean = false
    var eraseText: Boolean = false

    /** A dragged selection catches on guides; [snapTargets] says which ([SnapTo]). */
    var snapToAlign: Boolean = true
    var snapTargets: Int = SnapTo.ALL

    /** Dragging a picture's corner keeps its proportions; off, width and height go their own ways. */
    var keepAspect: Boolean = true

    /** What one finger does: [FINGER_SCROLL], [FINGER_IGNORED] or [FINGER_DRAW]. */
    var oneFinger: Int = FINGER_SCROLL
    /** What two fingers do: [TWO_ZOOM_PAN], [TWO_SCROLL] or [TWO_IGNORED]. */
    var twoFingers: Int = TWO_ZOOM_PAN
    /** Pinching moves the page but never changes its zoom. */
    var zoomLocked: Boolean = false
    /** A one-finger double tap zooms in, or back out to the page width. */
    /** A one-finger double tap: an EDGE_* action handed to [onEdgeAction], or [DOUBLE_TAP_ZOOM]. */
    var oneFingerDoubleTap: Int = EDGE_HIDE_CHROME
    /** What a two- and a three-finger double tap do: [TAP_NONE], [TAP_UNDO], [TAP_REDO]. */
    var twoFingerTap: Int = TAP_UNDO
    var threeFingerTap: Int = TAP_REDO
    /** What one, two and three quick finger taps on the page's right edge do; see [EDGE_HIDE_CHROME] and the rest. */
    var edgeTapActions: IntArray = IntArray(3) { DEFAULT_EDGE_TAPS[it] }
    /** Called with the action a run of edge taps asked for; the host does it. */
    var onEdgeAction: ((Int) -> Unit)? = null
    internal var edgeTaps = 0
    internal var edgeTapTime = 0L
    internal val edgeTapsDone = Runnable { fireEdgeTaps() }
    /** Off, three fingers on the page do nothing: no tap action, no reference panel, no turning. */
    var threeFingerGestures: Boolean = true
    /** A finger held still on the page; null leaves long presses alone. */
    var onLongPressCanvas: ((Float, Float) -> Unit)? = null
    internal var fingerDrawing = false
    internal val fingerLongPress = Runnable {
        if (gestureMaxPointers == 1 && gestureMoved < TAP_SLOP_PX) {
            onLongPressCanvas?.invoke(lastFocusX, lastFocusY)
            longPressFired = true
        }
    }
    internal var longPressFired = false

    /** The note this view shows, for links it makes to its own pages; blank when not known. */
    var noteId: String = ""

    /** What holding the pen's barrel button while writing does: one of PEN_BUTTON_*. */
    var penButton: Int = PEN_BUTTON_ERASE

    /** The eraser grows with pressure: a light touch takes a fraction of [eraserWidth], a firm one all of it. */
    var pressureEraser: Boolean = false

    /** See [pressureCurve]. */
    var pressureResponse: Int = PRESSURE_RESPONSE_DEFAULT

    /** See [AdaptiveStrokeStabilizer.slidingWindow]. */
    var windowedStabilizer: Boolean = false

    /** The lasso is a rectangle from where the pen landed to where it is. */
    var lassoRect: Boolean = false
    internal val lassoCorner = FloatArray(2)

    /**
     * How the page is coloured on screen: [PAGE_TONE_NORMAL], [PAGE_TONE_SEPIA]
     * or [PAGE_TONE_NIGHT]. Only the display: the note, its export and its
     * PDF keep their colours. Applied to the whole recorded page, ink
     * included, so black writing stays readable on a darkened page.
     */
    var pageTone: Int = PAGE_TONE_NORMAL
        set(value) {
            if (field == value) return
            field = value
            pageTonePaint.colorFilter = pageToneFilter(value)
            wetToneMatrix = pageToneMatrix(value)
            dry.invalidate()
        }
    internal val pageTonePaint = Paint()
    /**
     * The same tone as a matrix, for ink that is not drawn inside the page:
     * wet ink lives on a front-buffered surface the page's colour filter never
     * reaches, so its brush colour is put through this instead; see [wetInkArgb].
     */
    internal var wetToneMatrix: FloatArray? = null
    /** An eraser gesture with the eraser tool has ended. */
    var onEraseFinished: (() -> Unit)? = null

    /** The page is scrolled as far as it goes toward its end. */
    internal var atDocumentEnd = false
    /** How far a finger has pulled on past the end, in screen pixels. */
    internal var pullPastEnd = 0f
    internal var pullArmed = false
    /** A pull past the last page is far enough to add one (true), or let go (false). */
    var onPullForPage: ((Boolean) -> Unit)? = null

    /** Linked objects wear a pale blue wash so they can be found. */
    var showLinkOverlay: Boolean = true
    /** A link to another note was followed: its id and the page index to open at. */
    var onOpenNoteLink: ((String, Int) -> Unit)? = null
    /** Pages left by following a link, newest last, for going back. */
    internal val linkBackStack = ArrayList<Int>()
    internal val MAX_BACK_STEPS = 5
    /** Whether there is somewhere to go back to; called after every jump and return. */
    var onLinkBackChanged: ((Boolean) -> Unit)? = null

    /** Where the dragged selection caught, in page units, or NaN; drawn as guides. */
    internal var guideX = Float.NaN
    internal var guideY = Float.NaN
    /** Evenly spaced, the neighbours' near edges either side (NaN where none): drawn as the gaps it matched. */
    internal val spacingX = floatArrayOf(Float.NaN, Float.NaN)
    internal val spacingY = floatArrayOf(Float.NaN, Float.NaN)
    /** What this drag can catch on, gathered once when it starts rather than on every move. */
    internal var snapCache: SnapGuides? = null

    /**
     * Reading rather than writing: the pen selects PDF text by dragging, the
     * way a mouse does, instead of waiting out a hold first. The hold exists so
     * that writing stays the default; when reading is the declared intent there
     * is nothing to disambiguate and nothing to wait for.
     * The S Pen button instead captures a dragged rectangle, or selects the
     * text between two separate taps when the pen stays within touch slop.
     */
    var readMode: Boolean = false
        set(value) {
            if (field != value) readButtonGesture.reset()
            field = value
        }

    /** Non-null while the pen draws shapes rather than following the hand. */
    var shapeKind: ShapeKind? = null
        set(value) {
            // Leaving the polygon tool keeps what was tapped out so far.
            if (field == ShapeKind.POLYGON && value != ShapeKind.POLYGON) finishPolygon(close = false)
            field = value
        }

    /** Corners of the polygon being tapped out, in page units of [polyPage]. */
    internal val polyPoints = ArrayList<FloatArray>()
    internal var polyPage = -1

    /** A shape's corner being dragged: which inputs sit there, and the stroke before the drag. */
    internal var vertexInputs: IntArray? = null
    internal var vertexOriginal: Stroke? = null
    internal var vertexCurrent: Stroke? = null

    /** Pictures can be picked up, moved and resized while this is on. */
    var imageMode: Boolean = false

    /** The pen drags out a rectangle and what is inside it comes back rendered. */
    var textMode: Boolean = false
    var onTextRequested: ((Int, Float, Float) -> Unit)? = null
    internal var pendingTextPlacement: Triple<Int, Float, Float>? = null
    var captureMode: Boolean = false

    /**
     * Masking tape. The pen writes exactly as it always does; the stroke it
     * leaves is opaque and goes over the ink instead of into it. Lifting a strip
     * to look under it is a tap in reading mode, which leaves writing over tape
     * possible and makes the study gesture the one already used for reading.
     */
    var maskMode: Boolean = false

    /** Reads one page's tape. Same contract as [pageLoader]. */
    var maskLoader: ((Page, Float) -> List<PageMask>)? = null

    /**
     * The lasso: draw a loop and what is inside it comes up as a selection that
     * can be dragged somewhere else or thrown away. A second loop drawn outside
     * the selection replaces it, which is how a lasso is expected to behave.
     */
    var lassoMode: Boolean = false

    /** Fired with how many strokes the loop caught, zero when it is let go. */
    var onLassoSelected: ((Int) -> Unit)? = null

    /** Original-resolution pictures for selection and capture, never the screen's draw. */
    var imageLoader: ((String) -> Bitmap?)? = null

    /** Cache-only screen lookup: a miss schedules decoding and returns at once. */
    var imagePreviewLoader: ((String) -> Bitmap?)? = null
    var templatePreviewLoader: ((String) -> Bitmap?)? = null

    fun imagePreviewReady() { if (!disposed) dry.postInvalidateOnAnimation() }

    /** Stores a bitmap in this note and returns its picture id; for pictures pasted from another note. */
    var imageAdder: ((Bitmap) -> String?)? = null
    var templateLoader: ((String) -> Bitmap?)? = null

    /** Handed a rendering of the captured region, on a background thread. */
    var onCaptured: ((Bitmap) -> Unit)? = null

    /**
     * Fired on the UI thread, once per stroke, as real ink starts: a pen,
     * pencil, highlighter, tape or shape stroke, or an erase. Not for taps,
     * selections, captures, scrolling or zooming. What closes panels that
     * would otherwise sit over the writing.
     */
    var onWritingStarted: (() -> Unit)? = null

    // ---- finger gestures, alongside the pen -----------------------------
    //
    // Undo, redo and the reference panel all live here rather than in an
    // ancestor Compose modifier: this is the one place every finger touch is
    // actually dispatched to. An AndroidView owns its own MotionEvent stream
    // once it starts handling one, so a Compose pointerInput sitting above it
    // is watching a stream that may already be spoken for - which is exactly
    // why undo and redo went quiet the first time this was tried from there.

    /** Two fingers, tapped twice quickly. */
    var onUndo: (() -> Unit)? = null

    /** Three fingers, the same way. */
    var onRedo: (() -> Unit)? = null

    /** Whether the reference panel is on screen right now - set from outside. */
    var referenceOpen: Boolean = false

    /** Three fingers dragged up from nothing, panel closed: where to open it. */
    var onOpenReference: ((Float, Float) -> Unit)? = null

    /** The same drag the other way up, on the page, while the panel is open. */
    var onCloseReference: (() -> Unit)? = null


    /** Optional workspace overlay drawn in page-local units (collaborators, comments, domain objects). */
    var onDrawPageWorkspaceOverlay: ((Canvas, Page, Int, Float) -> Unit)? = null

    /** Smoothly frames the requested page-local rectangle on screen (used by minimap, bookmarks, follow & presentation). */
    fun jumpToViewport(pageIndex: Int, left: Float, top: Float, right: Float, bottom: Float) {
        val page = document.pages.getOrNull(pageIndex) ?: return
        if (width <= 0 || height <= 0) {
            scrollToPage(pageIndex)
            return
        }
        val boxW = (right - left).coerceAtLeast(40f)
        val boxH = (bottom - top).coerceAtLeast(40f)
        val targetScale = min(width / boxW, height / boxH).coerceIn(MIN_SCALE, maxScale())
        val cx = document.leftOf(pageIndex) + (left + right) * 0.5f
        val cy = document.topOf(pageIndex) + (top + bottom) * 0.5f
        documentToScreen.reset()
        documentToScreen.postScale(targetScale, targetScale)
        documentToScreen.postTranslate(width * 0.5f - cx * targetScale, height * 0.5f - cy * targetScale)
        currentPage = pageIndex
        onTransformChanged()
    }

    /** Fired when a picture is picked up or let go, so the host can offer actions. */
    var onImageSelected: ((Boolean) -> Unit)? = null

    /** Fired whenever committed ink changes, so the host can autosave. */
    var onStrokesChanged: (() -> Unit)? = null

    /**
     * Raised when the pen goes down and again when it comes up.
     *
     * The chrome above this view frosts what is under it, and doing that means
     * recording the page into a layer every frame it moves. That recording is
     * on the same render pass as the ink, and it is the one thing between here
     * and the screen that this app can decide not to do. Nobody is looking at
     * the toolbar while they write, so the answer is to stop while the pen is
     * down and pick the frost back up when it lifts.
     */
    var onDrawingChanged: ((Boolean) -> Unit)? = null

    /**
     * Raised for the lifetime of a finger pan or pinch.
     *
     * Glass records the whole page again to provide a live backdrop. Keeping
     * that second render running while the page itself is moving can turn one
     * busy PDF frame into two. The host freezes the last recording for the
     * gesture and refreshes it when the hand lifts.
     */
    var onViewportInteractionChanged: ((Boolean) -> Unit)? = null

    /** Whether chrome needs the previous page node to stay unchanged. Read only on the UI thread. */
    internal var holdGlassBackdrop: () -> Boolean = { false }
    /** True while a glass skin is active and sampling the page; false skips the intermediate page RenderNode. */
    internal var glassBackdropActive: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!value) dry.clearGlassHold()
        }

    /**
     * Whether the tip is drawn ahead of the pen.
     *
     * Prediction buys back most of the motion-to-photon gap, and it pays for it
     * with a tip that reaches past where the pen actually is. On a fast change
     * of direction the reach lands on the wrong side of the corner and is taken
     * back a frame later, which is seen as the stroke going briefly angular. It
     * is the right trade for most hands and the wrong one for some, so it is a
     * switch rather than a decision - and it is the first thing to turn off
     * when the ink looks faceted.
     */
    var predictionEnabled: Boolean = true

    /** Zero is automatic; fixed 4/6/9ms values make A/B comparison repeatable. */
    var predictionLeadMs: Int = 0

    /**
     * The soft head drawn past fast front-buffer ink. It is an ordinary View,
     * so each frame that moves it is a window frame - kept to the head's own
     * box (see placeOver), but still a RenderThread pass that a docked web
     * page, a reference popup or a split-screen neighbour then shares with
     * the front buffer. The host turns it off whenever such content shares
     * the screen.
     */
    var softPredictionHead: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            if (!value) { predictionHead.clear(); subframe.clear() }
        }

    /** Enables diagnostic sampling only while its HUD is actually visible. */
    var latencyMonitoringEnabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            latency.setEnabled(value)
            // The compatible surface times its own stages only while the numbers are shown.
            compatWet.stageListener = if (value) compatStages else null
            if (value && !frameClockRunning && isAttachedToWindow) {
                frameClockRunning = true
                lastFrameNanos = 0L
                Choreographer.getInstance().postFrameCallback(frameCallback)
            }
        }

    /**
     * Whether detail work waits for the pinch to finish.
     *
     * Everything that makes a page look right at its new size - rebuilding the
     * stroke meshes at the fidelity the zoom now needs, rendering the PDF at
     * the width it is now drawn at, cutting sharp tiles for the region on
     * screen - is work that only matters once somebody has stopped moving. Done
     * while the fingers are still on the glass it competes for the same frame
     * the pinch is being drawn in, and the pinch is what stutters.
     *
     * On, the page is drawn from whatever is already in hand for the length of
     * the gesture - a little soft at the new zoom - and everything is brought up
     * to the new size the moment the fingers lift. Off, it is done as it goes,
     * which is sharper throughout and slower on a page with a lot on it.
     */
    var deferDetail: Boolean = true

    /** True between the second finger going down and the pinch ending. */
    internal var zooming = false
    /** True while fingers own the viewport, including a one-finger pan. */
    internal var viewportInteracting = false
    /** A three-finger gesture must never leak into the two-finger scaler. */
    internal var suppressScaleUntilGestureEnd = false

    /** Whether detail work should be held off right now. */
    internal fun holdingDetail(): Boolean = shouldDeferDetail(
        deferDetail,
        viewportInteracting,
        zooming,
        flinging,
    )

    /** 팝업 노트는 아무리 축소해도 페이지 폭이 패널 폭보다 작아지지 않습니다. */
    var minimumScaleIsFitWidth: Boolean = false

    /** 손가락 페이지 이동량과 fling 속도 배율입니다. */
    var viewportPanMultiplier: Float = 1f

    /**
     * The page's sides stay at or past the view's sides: no sliding the page
     * off to one side. For the popup, where the slack meant to bring a page
     * edge to the middle of the screen only lost the page in a small window.
     */
    var keepPageAcross: Boolean = false

    /**
     * The ceiling on zoom, in page units: ten times fit-to-width, which is what
     * the toolbar reads out as 1000%. Measured from the fit rather than fixed,
     * because a fixed number of pixels per page unit is a different amount of
     * magnification on a phone, a portrait tablet and a landscape one - it was
     * eight, and that is barely 350% across a landscape screen.
     */
    internal fun maxScale(): Float =
        if (fitScale > 0f) fitScale * MAX_ZOOM else MAX_CANVAS_SCALE

    /** Fired when the page under the middle of the screen changes. */
    var onCurrentPageChanged: ((Int) -> Unit)? = null

    /**
     * Fired when the zoom changes, as a multiple of fit-to-width rather than of
     * document units: 1.0 is the page filling the view, which is the only zoom
     * anybody has a feel for. Only on an actual change, so a pinch that has
     * hit the limit stops reporting instead of waking the host once a frame.
     */
    var onZoomChanged: ((Float) -> Unit)? = null

    /** The scale fit-to-width last chose; the denominator of that multiple. */
    internal var fitScale = 0f
    internal var reportedZoom = 0f
    /** Keeps the Compose host from recomposing faster than its zoom label can be read. */
    internal var lastZoomReportNanos = 0L

    /** Fired when PDF text gets selected or cleared, so the host can offer actions. */
    var onSelectionChanged: ((PdfSelection?) -> Unit)? = null

    /**
     * Reads one page's strokes off disk at the given mesh fidelity. Called on a
     * background thread, only for pages that have come on screen.
     */
    var pageLoader: ((Page, Float) -> List<Stroke>)? = null

    /**
     * Reads the picture kept of a page's ink the last time the note was left,
     * or null (see PagePictures.kt). Called on a worker.
     */
    internal var pagePictureLoader: ((Page) -> Bitmap?)? = null

    /** A page's file on disk, for the GPU ink renderer's cache beside it (NativeInk); null where there is none. */
    internal var pageFileOf: ((Page) -> java.io.File?)? = null

    /** A page's mesh cache as it stands: the file, the page file's stamp, and the ink it was made from. */
    internal class NativeSource(val meshFile: java.io.File, val stamp: Long, val revision: Long, val meshRevision: Long)

    /** Pages whose cache holds exactly their strokes as they are now; main thread only. */
    internal val nativeReady = IdentityHashMap<Page, NativeSource>()
    internal val nativePending: MutableSet<Page> = Collections.newSetFromMap(IdentityHashMap())

    /** The cache a tile of [page] may be drawn from, while the page is still what it was made from. */
    internal fun nativeSourceOf(page: Page): NativeSource? {
        val source = nativeReady[page] ?: return null
        if (source.revision != page.revision || source.meshRevision != page.meshRevision || page.dirty) {
            nativeReady.remove(page)
            return null
        }
        return source
    }

    /**
     * Writes (or rewrites) the GPU renderer's cache for [page] on a worker,
     * once its strokes are read and match its file: a page with unsaved
     * changes waits for its next reading.
     */
    internal fun scheduleNativeCache(page: Page) {
        if (!NativeInk.usable() || page === document.board || !page.loaded || page.dirty) return
        val file = pageFileOf?.invoke(page) ?: return
        if (!nativePending.add(page)) return
        val strokes = page.strokes.toList()
        val revision = page.revision
        val meshRevision = page.meshRevision
        val forDocument = document
        STAND_IN_WORKER.execute {
            val ok = runCatching { CoreBudget.run { NativeInk.writeCache(strokes, file) } }.getOrDefault(false)
            val stamp = NativeInk.stampOf(file)
            post {
                nativePending.remove(page)
                if (disposed || document !== forDocument) return@post
                if (ok && page.revision == revision && page.meshRevision == meshRevision && !page.dirty) {
                    nativeReady[page] = NativeSource(NativeInk.meshFileFor(file), stamp, revision, meshRevision)
                } else nativeReady.remove(page)
            }
        }
    }

    /** Pictures standing in for pages whose ink is still being built; UI thread only. */
    internal val pagePictures = HashMap<String, PageStandIn>()
    internal class PageStandIn(val bitmap: Bitmap) {
        /** When the page's real ink was first seen to be in, and its revision then; 0 until it is. */
        var loadedAt = 0L
        var revision = 0L
    }
    internal var opening: NoteOpenClock.Opening? = null

    /** Asks for the kept pictures of the pages a note opens on, off the UI thread. */
    internal fun requestPagePictures(document: Document, around: Int) {
        pagePictures.clear()
        standInsAsked.clear()
        val loader = pagePictureLoader ?: return
        // The page the note opens on, and no other: its neighbours are read in
        // behind it, and a picture is the size of a screen in memory.
        val wanted = listOfNotNull(document.pages.getOrNull(around)).filter { !it.loaded }
        if (wanted.isEmpty()) return
        // Whatever becomes of the page, a stand-in is not kept past the opening.
        postDelayed({ if (this.document === document) pagePictures.clear() }, PAGE_PICTURE_LIFETIME_MS)
        Thread({
            for (page in wanted) {
                val bitmap = runCatching { loader(page) }.getOrNull() ?: continue
                post {
                    // The real ink got there first, or this is no longer the note on screen.
                    if (disposed || this.document !== document || page.loaded) return@post
                    pagePictures[page.id] = PageStandIn(bitmap)
                    dry.invalidate()
                }
            }
        }, "notesis-page-picture").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }.start()
    }

    /** Pages whose kept picture was asked for this opening, so each is read from disk once. */
    internal val standInsAsked = HashSet<String>()

    /** Reads the kept pictures of [pages] off the UI thread, to stand in until their ink is drawn. */
    internal fun requestStandIns(pages: List<Page>) {
        val loader = pagePictureLoader ?: return
        val wanted = pages.filter { !it.loaded && it.id !in pagePictures && standInsAsked.add(it.id) }
        if (wanted.isEmpty()) return
        val forDocument = document
        // Drawn from the GPU renderer's cache where there is one: sharp at the zoom in use, straight from the
        // triangles Ink made last time, before Ink has read a stroke of the page again.
        val files = if (NativeInk.usable()) wanted.associateWith { pageFileOf?.invoke(it) } else emptyMap()
        val sharpness = (currentScale() * 1.25f).coerceIn(0.25f, 4f)
        STAND_IN_WORKER.execute {
            for (page in wanted) {
                val bitmap = files[page]?.let { file -> runCatching { cachedPicture(page, file, sharpness) }.getOrNull() }
                    ?: runCatching { loader(page) }.getOrNull() ?: continue
                post {
                    if (disposed || this.document !== forDocument || page.loaded && pagePictures.size > MAX_STAND_INS) {
                        bitmap.recycle(); return@post
                    }
                    pagePictures[page.id] = PageStandIn(bitmap)
                    // A screenful each: only the newest few stay.
                    while (pagePictures.size > MAX_STAND_INS) pagePictures.remove(pagePictures.keys.first())
                    dry.invalidate()
                }
            }
        }
    }

    /** [page] drawn from its mesh cache, its longer side at most [NATIVE_STAND_IN_PX]; null when there is no fresh cache. */
    internal fun cachedPicture(page: Page, file: java.io.File, sharpness: Float): Bitmap? {
        val mesh = NativeInk.meshFileFor(file)
        if (!mesh.isFile || page.width <= 0f || page.height <= 0f) return null
        val scale = minOf(sharpness, NATIVE_STAND_IN_PX / maxOf(page.width, page.height))
        val width = (page.width * scale).toInt().coerceAtLeast(1)
        val height = (page.height * scale).toInt().coerceAtLeast(1)
        return NativeInk.render(mesh, NativeInk.stampOf(file), 0f, 0f, scale, width, height)
    }

    /** Hears of dense pages worth a picture as they are let go, so arriving at one again is quick. */
    internal var onPagePictures: ((List<PagePictureRequest>) -> Unit)? = null

    /**
     * The page worth a picture for the next opening - the one in view, which
     * the note opens on again - with its ink as drawn now. Called on the UI
     * thread as the note is left; the drawing itself is the store's, on a worker.
     */
    internal fun pagePictureRequests(): List<PagePictureRequest> {
        if (width <= 0) return emptyList()
        val translucent = document.layers.translucentLook() != null
        return (currentPage..currentPage).mapNotNull { index ->
            val page = document.pages.getOrNull(index) ?: return@mapNotNull null
            if (!page.loaded || page.width <= 0f || page.height <= 0f) return@mapNotNull null
            // The vanishing pen's ink is never saved, so it is not in the picture either.
            val strokes = page.strokes.filterNot { Tool.isVanishing(it.brush.family) }
            if (!pagePictureWanted(strokes.size, page.masks.size, strokes.any(::needsGpuPicture), translucent)) {
                return@mapNotNull null
            }
            PagePictureRequest(page.id, page.width, page.height, strokes, pagePictureWidth(width, page.width, page.height))
        }
    }

    /** Kept from the P0 spike: the project's own latency instrument. */
    val latency = LatencyStats()

    var document: Document = Document(mutableListOf(Page()))
        private set

    internal var pdf: PdfSource? = null

    internal val wet = InProgressStrokesView(context)
    internal val compatWet = CompatWetInkView(context)
    internal val compatStages = WetStageListener { geometry, lock, draw, area ->
        latency.addWetStages(geometry, lock, draw, area)
    }
    internal var compatWetStrokeId: InProgressStrokeId? = null

    /**
     * Also draw the stroke being written on a surface of its own, for tablets
     * whose front-buffer layer only appears at pen-up; see [CompatWetInkView].
     */
    var compatWetInk: Boolean = frontBufferInkUnreliable()
        set(value) {
            if (field == value) return
            field = value
            compatWetStrokeId = null
            compatWet.inkEnabled = value
        }

    /**
     * False only if the host turns this view itself: the compatible wet ink
     * then draws inside the window, because a surface cannot follow a
     * rotation. [viewRotation] needs no such fallback - the wet layers are
     * kept in the screen's frame while the note turns under them.
     */
    var wetSurfaceAllowed: Boolean
        get() = compatWet.surfaceAllowed
        set(value) { compatWet.surfaceAllowed = value }

    /** Read-only, for the diagnostics readout: which path the stroke being written takes to the screen. */
    val wetInkPathLabel: String
        get() = when {
            viewRotation != 0f && compatWetInk -> "rotation fallback (compat ink in window)"
            viewRotation != 0f -> "rotation fallback (front buffer, turned)"
            compatWetInk && compatWet.surfaceAllowed -> "front buffer + compat surface" + compatWet.presentLabel
            compatWetInk -> "front buffer + compat in window"
            else -> "front buffer"
        }

    /**
     * Degrees the note is turned on screen, about the middle of this view.
     *
     * The view itself is never turned. Turning it from outside clipped the
     * page to the turned rectangle, so the corners went missing, and the wet
     * ink - drawn on a surface, which cannot follow a rotation - landed away
     * from the pen. Instead everything in here keeps working in the unturned
     * ("layout") frame: touches are turned into it on the way in, children
     * are drawn turned on the way out, and only the wet layer stays in the
     * screen's frame, fed screen-frame events and a matching transform.
     */
    var viewRotation: Float = 0f
        set(value) {
            val turned = ((value % 360f) + 360f) % 360f
            if (field == turned) return
            field = turned
            updateRotation()
            dry.invalidate()
            invalidate()
            // A turned screen shows parts of the page an upright one did not.
            scheduleRefine()
        }
    internal val layoutToScreen = Matrix()
    internal val screenToLayout = Matrix()
    internal val wetTransform = Matrix()
    internal val rotationCorners = FloatArray(8)

    internal fun updateRotation() {
        layoutToScreen.setRotate(viewRotation, width / 2f, height / 2f)
        layoutToScreen.invert(screenToLayout)
        // Turned, the children draw past their own edges into the corners.
        clipChildren = viewRotation == 0f
    }

    /** The part of the layout frame that is on screen, as the box round it: [left, top, right, bottom]. */
    internal fun layoutViewport(out: FloatArray) {
        if (viewRotation == 0f) {
            out[0] = 0f; out[1] = 0f; out[2] = width.toFloat(); out[3] = height.toFloat()
            return
        }
        val w = width.toFloat()
        val h = height.toFloat()
        rotationCorners[0] = 0f; rotationCorners[1] = 0f
        rotationCorners[2] = w; rotationCorners[3] = 0f
        rotationCorners[4] = w; rotationCorners[5] = h
        rotationCorners[6] = 0f; rotationCorners[7] = h
        screenToLayout.mapPoints(rotationCorners)
        out[0] = minOf(rotationCorners[0], rotationCorners[2], rotationCorners[4], rotationCorners[6])
        out[1] = minOf(rotationCorners[1], rotationCorners[3], rotationCorners[5], rotationCorners[7])
        out[2] = maxOf(rotationCorners[0], rotationCorners[2], rotationCorners[4], rotationCorners[6])
        out[3] = maxOf(rotationCorners[1], rotationCorners[3], rotationCorners[5], rotationCorners[7])
    }

    /** [event], in the layout frame, back in the screen's frame for the wet layer. Recycle it when not the same. */
    internal fun wetEvent(event: MotionEvent): MotionEvent {
        if (viewRotation == 0f) return event
        return mappedEvent(event, layoutToScreen)
    }

    internal var mappedProperties = emptyArray<MotionEvent.PointerProperties>()
    internal var mappedCoordinates = emptyArray<MotionEvent.PointerCoords>()

    /**
     * A new event with every sample of [event] passed through [matrix], baked
     * into its coordinates rather than kept as the event's own transform.
     *
     * MotionEvent.transform only records a transform beside the untouched raw
     * samples, and the platform's motion predictor works on those raw samples
     * and applies the newest event's transform to its guess. Fed a mix of
     * transformed copies (raw = screen) and events rebuilt from coordinates
     * (raw = turned), it extrapolated across the jump between the two frames:
     * the long straight line that shot off the pen on a turned note.
     */
    internal fun mappedEvent(event: MotionEvent, matrix: Matrix): MotionEvent {
        val turned = MotionEvent.obtain(event)
        turned.transform(matrix)
        try {
            val count = turned.pointerCount
            if (mappedProperties.size < count) {
                mappedProperties = Array(count) { MotionEvent.PointerProperties() }
                mappedCoordinates = Array(count) { MotionEvent.PointerCoords() }
            }
            for (i in 0 until count) turned.getPointerProperties(i, mappedProperties[i])
            val samples = turned.historySize
            fun fill(history: Int) {
                for (i in 0 until count) {
                    if (history < 0) turned.getPointerCoords(i, mappedCoordinates[i])
                    else turned.getHistoricalPointerCoords(i, history, mappedCoordinates[i])
                }
            }
            fill(if (samples > 0) 0 else -1)
            val result = MotionEvent.obtain(
                turned.downTime,
                if (samples > 0) turned.getHistoricalEventTime(0) else turned.eventTime,
                turned.action,
                count,
                mappedProperties,
                mappedCoordinates,
                turned.metaState,
                turned.buttonState,
                turned.xPrecision,
                turned.yPrecision,
                turned.deviceId,
                turned.edgeFlags,
                turned.source,
                turned.flags,
            )
            if (samples > 0) {
                for (history in 1 until samples) {
                    fill(history)
                    result.addBatch(turned.getHistoricalEventTime(history), mappedCoordinates, turned.metaState)
                }
                fill(-1)
                result.addBatch(turned.eventTime, mappedCoordinates, turned.metaState)
            }
            return result
        } finally {
            turned.recycle()
        }
    }

    internal inline fun <T> withWetEvent(event: MotionEvent, block: (MotionEvent) -> T): T {
        val screen = wetEvent(event)
        try {
            return block(screen)
        } finally {
            if (screen !== event) screen.recycle()
        }
    }

    /** [toPage], from the layout frame, made to start from the screen's frame instead. */
    internal fun wetTransformOf(toPage: Matrix): Matrix {
        if (viewRotation == 0f) return toPage
        wetTransform.set(toPage)
        wetTransform.preConcat(screenToLayout)
        return wetTransform
    }

    /** The touch as the screen saw it, while a turned copy of it is being handled. */
    internal var screenEvent: MotionEvent? = null

    /** Runs [handle] on [event] turned into the layout frame. */
    internal inline fun inLayoutFrame(event: MotionEvent, handle: (MotionEvent) -> Boolean): Boolean {
        // Upright, every event goes through untouched: rebuilding each one cost
        // an allocation per 240Hz sample for nothing.
        if (viewRotation == 0f) return handle(event)
        val turned = mappedEvent(event, screenToLayout)
        val outer = screenEvent
        screenEvent = event
        try {
            return handle(turned)
        } finally {
            screenEvent = outer
            turned.recycle()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (viewRotation == 0f) {
            super.dispatchDraw(canvas)
            return
        }
        canvas.save()
        canvas.concat(layoutToScreen)
        try {
            super.dispatchDraw(canvas)
        } finally {
            canvas.restore()
        }
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        // The wet layers' surfaces cannot turn; their window-side drawing must not either.
        // Both are fed the screen's frame (see wetEvent), the compatible one included,
        // so its surface stays usable on a turned note instead of falling back to
        // drawing in the window - which redrew the whole window every pen frame.
        if (viewRotation == 0f || (child !== wet && child !== compatWet)) {
            return super.drawChild(canvas, child, drawingTime)
        }
        canvas.save()
        canvas.concat(screenToLayout)
        try {
            return super.drawChild(canvas, child, drawingTime)
        } finally {
            canvas.restore()
        }
    }

    internal fun cancelCompatWet(strokeId: InProgressStrokeId?) {
        if (strokeId == null) return
        if (strokeId == compatWetStrokeId) compatWetStrokeId = null
        compatWet.cancel(strokeId)
    }

    /**
     * The eraser keeps one size on screen whatever the zoom: [eraserWidth] is
     * its diameter in dp, and this is how much page that covers right now.
     */
    internal fun eraserPageWidth(): Float =
        (eraserWidth * resources.displayMetrics.density / currentScale()).coerceAtLeast(0.01f)

    internal fun eraserScreenRadius(): Float =
        (eraserWidth * resources.displayMetrics.density / 2f).coerceAtLeast(0.5f)

    internal val cursorPoint = FloatArray(2)

    /** The eraser cursor at layout-frame (x, y), on the compatible wet layer, which is in the screen's frame. */
    internal fun showEraserCursor(x: Float, y: Float, radius: Float) {
        if (viewRotation == 0f) {
            compatWet.showCursor(x, y, radius)
            return
        }
        cursorPoint[0] = x
        cursorPoint[1] = y
        layoutToScreen.mapPoints(cursorPoint)
        compatWet.showCursor(cursorPoint[0], cursorPoint[1], radius)
    }

    internal val predictionHead = PredictionHeadView(context)
    internal val subframe = SubframeBlurView(context)
    /** Keeps the screen at full rate while a stroke goes into the front buffer; see [PenPulseSurface]. */
    internal val penPulse = PenPulseSurface(context)
    internal val subframeTrack = SubframeTrack()

    /** [SUBFRAME_OFF], [SUBFRAME_BLUR] or [SUBFRAME_GHOST]: the pen's in-between travel shown ahead of the tip. */
    var subframeMode: Int
        get() = subframe.mode
        set(value) { subframe.mode = value }
    internal val gestureTrailView = GestureTrailView(context).apply { tint(GESTURE_TRAIL_COLOR) }
    internal var gestureTrail = false
    internal var gestureButton = false
    internal var gestureTrailMoved = false
    internal var gestureDownX = 0f
    internal var gestureDownY = 0f

    /**
     * In reading mode the pen is only followed far enough to tell a tap from a
     * drag; nothing is drawn where it goes.
     */
    internal fun startGestureTrail(event: MotionEvent, button: Boolean) {
        val i = event.actionIndex
        gestureTrail = true
        gestureButton = button
        gestureTrailMoved = false
        gestureDownX = event.getX(i)
        gestureDownY = event.getY(i)
    }

    internal fun addGestureTrail(event: MotionEvent, index: Int) {
        if (hypot(event.getX(index) - gestureDownX, event.getY(index) - gestureDownY) > touchSlop) gestureTrailMoved = true
    }

    /** A tap with the button held leaves a ring where it landed; a drag leaves nothing. */
    internal fun finishGestureTrail(event: MotionEvent) {
        if (!gestureTrail) return
        gestureTrail = false
        if (gestureButton && !gestureTrailMoved) gestureTrailView.tapAt(gestureDownX, gestureDownY, event.eventTime)
        gestureTrailView.lift()
    }
    internal val eyedropper = EyedropperView(context)

    /** The next touch picks a colour off the screen instead of drawing; [onPicked] gets it. */
    fun pickColor(onPicked: (Int) -> Unit) {
        eyedropper.onPicked = onPicked
    }

    internal val dry = DryLayer(context)
    /** Android chooses its own horizon, so an overlong result is clipped locally. */
    internal val predictor: MotionEventPredictor
    /** The common one-pen prediction path reuses these instead of feeding the GC every sample. */
    internal var predictedPointerProperties = arrayOf(MotionEvent.PointerProperties())
    internal var predictedPointerCoordinates = arrayOf(MotionEvent.PointerCoords())
    /** Lets the latency readout's measurement steer automatic prediction; see [measuredInkLatencyMs]. */
    var latencyTunesPrediction: Boolean = false
    internal var measuredLatencyAt = Long.MIN_VALUE
    internal var measuredLatency: Double? = null

    /**
     * The wet ink's measured latency, for automatic prediction: known only
     * while the latency readout is on, and re-read twice a second at most,
     * since reading it sorts every sample kept.
     */
    internal fun measuredInkLatencyMs(now: Long): Double? {
        // Off unless asked for: with the readout feeding the horizon, turning
        // the readout on changed how the pen behaved, and a with/without
        // comparison measured two different prediction policies.
        if (!latencyMonitoringEnabled || !latencyTunesPrediction) return null
        if (now - measuredLatencyAt >= MEASURED_LATENCY_REFRESH_MS) {
            measuredLatencyAt = now
            measuredLatency = latency.snapshot(PerformanceMetric.WET_INK)?.p50
        }
        return measuredLatency
    }

    internal val predictionPolicy = InkPredictionPolicy().apply {
        pxPerMm = resources.displayMetrics.xdpi / 25.4f
    }
    internal val streamingStabilizer = AdaptiveStrokeStabilizer()
    internal val pressureStabilizer = AdaptivePressureStabilizer()
    internal var stabilizingStroke = false
    internal var stabilizedPointerProperties = arrayOf(MotionEvent.PointerProperties())
    internal var stabilizedPointerCoordinates = arrayOf(MotionEvent.PointerCoords())

    internal val undoStack = mutableListOf<Edit>()
    internal val redoStack = mutableListOf<Edit>()
    internal var nextEditGroup = 1L

    /** Document coordinates -> screen. Its inverse maps touches back. */
    internal val documentToScreen = Matrix()
    internal val screenToDocument = Matrix()
    internal val strokeTransform = Matrix()
    /** [strokeTransform] for a board stroke, moved to that stroke's origin. */
    internal val boardWetTransform = Matrix()
    internal val matrixValues = FloatArray(9)
    internal val pageProbe = FloatArray(2)

    /** Brush construction crosses into native Ink code, so reuse it between strokes. */
    internal var cachedBrushTool: Tool? = null
    internal var cachedBrushColor = 0
    internal var cachedBrushSize = Float.NaN
    internal var cachedBrushEpsilon = Float.NaN
    internal var cachedBrushPattern = -1
    internal var cachedBrushNib = Tool.NO_NIB
    internal var cachedBrush: Brush? = null
    /** Brushes recently made by [currentBrush], behind the one-entry check above. */
    internal val recentBrushes = RecentCache<BrushKey, Brush>(RECENT_BRUSHES)

    internal var activeStylusPointer: Int? = null
    @Volatile internal var activeStrokeId: InProgressStrokeId? = null
    internal var activePage: Page? = null
    internal var lastStylusX = Float.NaN
    internal var lastStylusY = Float.NaN
    internal var lastStylusDx = 0f
    internal var lastStylusDy = 0f
    internal var erasing = false
    /** Every removal between pen-down and pen-up is one undoable erase. */
    internal var activeEraseGroup = 0L
    internal var eraseChanged = false
    internal val erasePagePoint = FloatArray(2)
    internal var lastEraseX = 0f
    internal var lastEraseY = 0f
    internal var hasLastErasePoint = false
    internal val eraseStrokeHits = ArrayList<Stroke>()
    internal val eraseStrokeHitSet: MutableSet<Stroke> =
        Collections.newSetFromMap(IdentityHashMap())
    internal val eraseMaskHits = ArrayList<PageMask>()
    internal var lastFocusX = 0f
    internal var lastFocusY = 0f
    internal var lastFingerEventTime = 0L
    internal var viewportSpeedPxPerSecond = 0f
    internal var viewportWasFast = false
    internal var currentPage = 0
    internal var lastPageDirection = 1
    internal var pdfPriorityInitialized = false
    internal var fitted = false
    /** Page to restore once the first real view width has established the scale. */
    internal var pageToRestore: Int? = null

    // Finger-gesture bookkeeping: one continuous touch, from the first finger
    // down to the last one up, is one "gesture" - these track it.
    internal var gestureMaxPointers = 0
    internal var gestureStartTime = 0L
    internal var gestureMoved = 0f
    /** The zoom when this hand came down, so its lift can tell a pinch from a pan; see [flingsOnLift]. */
    internal var gestureStartScale = 0f
    // Three fingers are their own zone; these three track only the sustained
    // drag once a third finger has actually landed, not the whole gesture.
    internal var have3Fingers = false

    /**
     * Three fingers turning on the page turn the note, by the degrees passed;
     * [onRotateNoteEnd] when the hand lets go. Without a listener three
     * fingers keep only their panel and redo uses.
     */
    var onRotateNote: ((Float) -> Unit)? = null
    var onRotateNoteEnd: (() -> Unit)? = null
    internal var rotating3f = false
    /** Whether this hand turned the note at all, so its lift is not also a three-finger tap. */
    internal var turnedThisGesture = false
    internal var turn3fSoFar = 0f
    internal var fingerAngleCount = 0
    internal val fingerAngleIds = IntArray(MAX_TURN_POINTERS)
    internal val fingerAngles = FloatArray(MAX_TURN_POINTERS)
    internal var opened3fThisGesture = false
    internal var closed3fThisGesture = false
    internal var gestureStart3fY = 0f
    // The other half of a double tap: what the last one looked like.
    internal var lastTapFingers = 0
    internal var lastTapTime = 0L
    internal var lastTapX = 0f
    internal var lastTapY = 0f

    internal var velocityTracker: VelocityTracker? = null
    internal var flingVx = 0f
    internal var flingVy = 0f
    internal var flingLastNanos = 0L
    internal var flinging = false

    /** The once-a-frame part of a moving viewport; see onTransformChanged. Declared before init, which calls it. */
    internal var viewportFramePosted = false
    internal val viewportFrame = Runnable {
        viewportFramePosted = false
        if (!disposed) {
            afterTransform()
            updatePageBlur()
        }
    }

    // The page's trace of blur while it is moved (see [updatePageBlur]).
    internal val pageBlur = ViewMotionBlur()
    internal val pageBlurValues = FloatArray(9)
    internal var pageBlurX = Float.NaN
    internal var pageBlurY = 0f
    internal var pageBlurScale = 0f
    internal var pageBlurNanos = 0L
    internal var pageBlurVx = 0f
    internal var pageBlurVy = 0f
    internal var pageBlurShown = false
    internal val clearPageBlur = Runnable {
        if (pageBlurShown && android.os.Build.VERSION.SDK_INT >= 31) dry.setRenderEffect(null)
        pageBlurShown = false
        pageBlurX = Float.NaN
        pageBlurVx = 0f
        pageBlurVy = 0f
    }

    /**
     * Once a frame while fingers or a fling move the page: how fast it moved
     * since the last frame, and a trace of blur along that on the page's own
     * layer - not on the ink being written, the bars or the glass. Only while
     * it pans; a pinch changes the scale and is left sharp. It clears itself
     * a few frames after the page stops, so it never stays on a still page.
     */
    internal fun updatePageBlur() {
        if (android.os.Build.VERSION.SDK_INT < 31) return
        documentToScreen.getValues(pageBlurValues)
        val now = System.nanoTime()
        val x = pageBlurValues[android.graphics.Matrix.MTRANS_X]
        val y = pageBlurValues[android.graphics.Matrix.MTRANS_Y]
        val scale = pageBlurValues[android.graphics.Matrix.MSCALE_X]
        val dt = (now - pageBlurNanos) / 1e9f
        if (!pageBlurX.isNaN() && dt in 0.002f..0.1f && scale == pageBlurScale && viewRotation == 0f) {
            pageBlurVx = speedSample(pageBlurVx, (x - pageBlurX) / dt)
            pageBlurVy = speedSample(pageBlurVy, (y - pageBlurY) / dt)
        } else {
            pageBlurVx = 0f
            pageBlurVy = 0f
        }
        pageBlurX = x; pageBlurY = y; pageBlurScale = scale; pageBlurNanos = now
        val effect = pageBlur.effectFor(BlurPart.PAGE, pageBlurVx, pageBlurVy, PAGE_BLUR_MAX_DP * resources.displayMetrics.density)
        if (effect != null) {
            dry.setRenderEffect(effect)
            pageBlurShown = true
        } else if (pageBlurShown) {
            dry.setRenderEffect(null)
            pageBlurShown = false
        }
        removeCallbacks(clearPageBlur)
        postDelayed(clearPageBlur, PAGE_BLUR_CLEAR_MS)
    }

    /** The zoom factor the scale detector found for the MOVE being handled; applied with its pan. */
    internal var pendingPinch = 1f
    /** Scale, translate x, translate y of [documentToScreen], for [pinchStep]. */
    internal val viewportState = FloatArray(3)

    /**
     * Whether this canvas has told [InteractionGovernor] the page is moving:
     * from the first finger movement that moves it until the hand lifts, or,
     * if it flings, until the fling ends or a touch stops it.
     */
    internal var movingHeld = false

    internal fun holdMoving() {
        if (movingHeld) return
        movingHeld = true
        InteractionGovernor.beginMoving(this)
    }

    internal fun releaseMoving() {
        if (!movingHeld) return
        movingHeld = false
        InteractionGovernor.endMoving(this)
    }

    internal val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    internal val readButtonGesture = ReadButtonGesture(touchSlop)
    internal var readingWithButton = false
    internal var selection: PdfSelection? = null
    internal var selectingPage = -1
    internal var selectionAnchor: RectF? = null
    internal var selectingText = false
    internal var readPressTime = 0L

    /** Ink as it lands, for timing it against a recording. */
    var onStrokesCommitted: ((Int, List<Stroke>) -> Unit)? = null

    /**
     * While set, a reading tap on handwriting is offered here first - how a
     * recording seeks to when that ink was written. Return true to consume it.
     */
    var onStrokeTapped: ((Int, Stroke) -> Boolean)? = null

    internal val strokeKeys = java.util.WeakHashMap<Stroke, String>()
    internal var playbackHighlights: Set<Stroke> = emptySet()
    internal var playbackHighlightKeys: Map<Int, Set<String>> = emptyMap()

    /** The stable key a recording timeline stores for a stroke. */
    fun keyOf(pageIndex: Int, stroke: Stroke): String = strokeKeys.getOrPut(stroke) {
        MaskStudy.keyOf(document.pages.getOrNull(pageIndex)?.id.orEmpty(), stroke)
    }

    /** Marks the strokes written around the current playback time; empty clears it. */
    fun setPlaybackHighlight(keys: Map<Int, Set<String>>) {
        if (keys == playbackHighlightKeys) return
        playbackHighlightKeys = keys
        val found: MutableSet<Stroke> = Collections.newSetFromMap(IdentityHashMap())
        for ((pageIndex, pageKeys) in keys) {
            val page = document.pages.getOrNull(pageIndex) ?: continue
            for (stroke in page.strokes) if (keyOf(pageIndex, stroke) in pageKeys) found += stroke
        }
        playbackHighlights = found
        dry.invalidate()
    }

    /** A web link tapped in a PDF; page links are followed here directly. */
    var onLinkUrl: ((String) -> Unit)? = null

    // Shape, capture and picture gestures. Each is a start and an end in the
    // coordinates of one page, held only while the pen is down.
    internal var shapePage = -1
    internal val shapeStart = floatArrayOf(0f, 0f)
    internal val shapeEnd = floatArrayOf(0f, 0f)
    internal var drawingShape = false

    internal var capturePage = -1
    internal val captureRect = RectF()
    internal var capturing = false

    /** Whether the stroke now being drawn is tape rather than ink. */
    internal var strokeIsMask = false

    internal var lassoPage = -1
    internal val lassoPath = FloatPointBuffer()
    internal var drawingLasso = false
    /** Identity, not equality: two strokes can be equal and still be two strokes. */
    internal val lassoStrokes: MutableSet<Stroke> =
        Collections.newSetFromMap(IdentityHashMap())
    internal val lassoBounds = RectF()
    /** Pictures and text boxes the loop caught, alongside [lassoStrokes]. */
    internal val lassoImages = ArrayList<PageImage>()
    /**
     * What the loop would take if the pen lifted now, refreshed while it is
     * drawn so the catch shows before it is made. Never the selection itself.
     */
    internal val lassoPreviewStrokes: MutableSet<Stroke> = Collections.newSetFromMap(IdentityHashMap())
    internal val lassoPreviewImages = ArrayList<PageImage>()
    internal var lassoPreviewAt = 0L
    internal var movingLasso = false
    internal var liftedLassoStrokes: Set<Stroke>? = null
    internal val lassoGrab = floatArrayOf(0f, 0f)
    internal var lassoDx = 0f
    internal var lassoDy = 0f

    // Circle to lasso: the pen's path is kept in [lassoPath] while it writes,
    // and where it last came to rest. Moving only updates these fields; the
    // timer is what looks at them, once the pen has stood still long enough.
    internal var circleTracking = false
    internal var holdX = 0f
    internal var holdY = 0f
    internal var holdSince = 0L
    /** The rest already judged not to be a loop, so a pen left standing is not asked again. */
    internal var checkedHold = -1L
    /** The hold that was last felt, so a pen left standing ticks once, not every half second. */
    internal var feltHold = -1L

    /**
     * A tick under the pen, and a ring around its tip, once it has rested long
     * enough for the stroke to become a shape on lift. Without it nothing said
     * the hold had registered, and lifting early looked exactly like the
     * feature not working. The ring is for tablets with no vibration motor.
     */
    internal val holdReady: Runnable = object : Runnable {
        override fun run() {
            if (!holdTracking || activeStrokeId == null) return
            val waited = SystemClock.uptimeMillis() - holdSince
            if (waited >= CIRCLE_HOLD_MS && feltHold != holdSince) {
                feltHold = holdSince
                // Circle to lasso, when it is on, gets the first say: a loop
                // round ink is a selection before it is a circle.
                if (circleTracking) {
                    convertCircleToLasso()
                    if (activeStrokeId == null) return
                }
                if (beginHeldShape()) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    gestureTrailView.tapAt(holdX, holdY, SystemClock.uptimeMillis())
                    return
                }
            }
            postDelayed(this, if (waited < CIRCLE_HOLD_MS) CIRCLE_HOLD_MS - waited else CIRCLE_HOLD_MS)
        }
    }

    /** The held stroke's own samples, on its page, while hold-to-shape watches it. */
    internal var holdXs = FloatArray(HOLD_POINTS_INITIAL)
    internal var holdYs = FloatArray(HOLD_POINTS_INITIAL)
    internal var holdCount = 0
    internal var holdPage = -1
    internal val holdLocal = FloatArray(2)

    internal fun recordHoldPoint(x: Float, y: Float) {
        pageLocalInto(x, y, holdPage, holdLocal)
        if (holdCount == holdXs.size) {
            holdXs = holdXs.copyOf(holdCount * 2)
            holdYs = holdYs.copyOf(holdCount * 2)
        }
        holdXs[holdCount] = holdLocal[0]
        holdYs[holdCount] = holdLocal[1]
        holdCount++
    }

    /**
     * A held stroke already turned into its shape while the pen is still
     * down. Moving on reshapes it - see [HeldReshape] - and the lift keeps it.
     */
    internal class HeldShapeEdit(
        val page: Page,
        val pageIndex: Int,
        val shape: RecognizedShape,
        val reshape: HeldReshape,
        val base: List<FloatArray>,
        val pivot: FloatArray,
        val grabX: Float,
        val grabY: Float,
        /** Tape, not ink: kept on the page's tape when the pen lifts. */
        val mask: Boolean = false,
    ) {
        var outline: List<FloatArray> = base
    }
    internal var heldShape: HeldShapeEdit? = null

    /**
     * The pen has rested long enough: if the stroke so far is a shape, it
     * becomes that shape now, under the pen, instead of on the lift. Before,
     * moving the pen again after the hold restarted the wait, and the stroke
     * stayed ink.
     */
    internal fun beginHeldShape(): Boolean {
        val strokeId = activeStrokeId ?: return false
        val page = document.pages.getOrNull(holdPage) ?: return false
        if (holdCount < 2) return false
        val points = ArrayList<FloatArray>(holdCount)
        for (i in 0 until holdCount) points += floatArrayOf(holdXs[i], holdYs[i])
        val shape = if (tool == Tool.HIGHLIGHTER || strokeIsMask) {
            // A held highlighter only ever straightens: it marks lines of text.
            // Tape too: a strip is laid straight over what it hides.
            val cleaned = forRecognition(points)
            val a = cleaned.first()
            val b = cleaned.last()
            if (hypot(b[0] - a[0], b[1] - a[1]) < 1f) return false
            RecognizedShape(ShapeKind.LINE, a[0], a[1], b[0], b[1])
        } else {
            recognizeShape(points, held = true, axisSnap = axisSnapEnabled) ?: return false
        }.let { startingAt(it, holdXs[0], holdYs[0]) }
        val base = shape.outline
            ?: shapePoints(shape.kind, floatArrayOf(shape.fromX, shape.fromY), floatArrayOf(shape.toX, shape.toY))
        if (base.size < 2) return false
        pageLocalInto(holdX, holdY, holdPage, holdLocal)
        heldShape = HeldShapeEdit(page, holdPage, shape, heldReshapeOf(shape), base,
            reshapePivot(base), holdLocal[0], holdLocal[1], mask = strokeIsMask)
        wet.cancelStroke(strokeId)
        cancelCompatWet(strokeId)
        wetStarts.remove(strokeId)
        wetTrueColors.remove(strokeId)
        activeStrokeId = null
        holdTracking = false
        predictionHead.clear(); subframe.clear(); subframeTrack.reset()
        dry.invalidate()
        return true
    }

    /** The pen moved on after the hold: the shape follows it. */
    internal fun reshapeHeld(x: Float, y: Float) {
        val held = heldShape ?: return
        pageLocalInto(x, y, held.pageIndex, holdLocal)
        val dx = holdLocal[0] - held.grabX
        val dy = holdLocal[1] - held.grabY
        val shape = held.shape
        held.outline = when (held.reshape) {
            HeldReshape.END -> shapePoints(ShapeKind.LINE, floatArrayOf(shape.fromX, shape.fromY),
                floatArrayOf(shape.toX + dx, shape.toY + dy))
            HeldReshape.BOX -> {
                val box = boxDraggedFrom(shape.fromX, shape.fromY, shape.toX, shape.toY, held.grabX, held.grabY, dx, dy)
                shapePoints(shape.kind, floatArrayOf(box[0], box[1]), floatArrayOf(box[2], box[3]))
            }
            HeldReshape.LAST_VERTEX -> withLastVertexMoved(held.base, dx, dy)
            HeldReshape.SIMILAR -> similarTo(held.base, held.pivot[0], held.pivot[1],
                held.grabX, held.grabY, holdLocal[0], holdLocal[1])
        }
        dry.postInvalidateOnAnimation()
    }

    /** The lift keeps the held shape as it stands, as one undoable edit. */
    internal fun finishHeldShape() {
        val held = heldShape ?: return
        heldShape = null
        val brush = currentBrush()
        val parts = when (held.reshape) {
            HeldReshape.END, HeldReshape.BOX -> strokesThrough(held.outline, brush)
            HeldReshape.LAST_VERTEX, HeldReshape.SIMILAR -> recognizedStrokes(held.shape, held.outline, brush)
        }
        if (parts.isEmpty()) {
            dry.invalidate()
            return
        }
        val group = nextEditGroup++
        for (part in parts) {
            if (held.mask) {
                // Tape goes on the tape list, so it can still be lifted to read under it.
                val mask = PageMask(part)
                held.page.masks += mask
                undoStack += Edit.MaskAdded(held.page, mask, group)
            } else {
                held.page.strokes += part
                undoStack += Edit.Drawn(held.page, part, group)
            }
        }
        redoStack.clear()
        afterEdit(held.page)
        if (!held.mask) onStrokesCommitted?.invoke(held.pageIndex, parts)
    }

    internal val circleHold: Runnable = object : Runnable {
        override fun run() {
            if (!circleTracking) return
            val waited = SystemClock.uptimeMillis() - holdSince
            if (waited >= CIRCLE_HOLD_MS && checkedHold != holdSince) {
                checkedHold = holdSince
                convertCircleToLasso()
                if (!circleTracking) return
            }
            postDelayed(this, if (waited < CIRCLE_HOLD_MS) CIRCLE_HOLD_MS - waited else CIRCLE_HOLD_MS)
        }
    }

    internal var selectedImage: PageImage? = null
    internal var selectedImagePage: Page? = null
    internal var movingImage = false
    internal var resizingImage = false
    internal val imageGrab = floatArrayOf(0f, 0f)
    internal val imagePoint = FloatArray(2)
    internal val maskProbe = floatArrayOf(0f, 0f)
    internal var pressX = 0f
    internal var pressY = 0f
    internal var holdingStationaryStart = false
    internal var stationaryStartX = 0f
    internal var stationaryStartY = 0f
    internal var stationaryStartTime = 0L

    /**
     * Ticks once per display frame while diagnostics are visible, so the HUD
     * reports the refresh rate the panel is actually running at rather than the
     * one it is capable of. The two differ, and that difference is the whole
     * reason prediction misjudges its distance on a 60Hz frame.
     */
    internal var lastFrameNanos = 0L
    internal var frameClockRunning = false
    internal val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!latencyMonitoringEnabled || !isAttachedToWindow) {
                // Stop the diagnostic loop as soon as the HUD is hidden.
                frameClockRunning = false
                lastFrameNanos = 0L
                return
            }
            if (lastFrameNanos != 0L) latency.addFrame(frameTimeNanos - lastFrameNanos)
            lastFrameNanos = frameTimeNanos
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    /** Mesh generation is native work; keeping it off the UI thread keeps frames. */
    internal val refiner = Executors.newSingleThreadExecutor()
    internal var lastInkEditMillis = 0L
    @Volatile internal var inkCacheWorkGeneration = 0
    internal val inkCacheRunnable = Runnable { if (!disposed) dry.postInvalidateOnAnimation() }
    internal class CachedInk(
        val bitmap: Bitmap,
        val prefix: InkRenderPrefix<Stroke>,
        val meshRevision: Long,
    )
    internal var refineRunnablePosted = false
    internal val refineRunnable = Runnable {
        refineRunnablePosted = false
        refineVisiblePages()
    }
    /**
     * The pages round the screen, once it has stopped. How far is the
     * governor's call (see [prefetchSpan]): nothing while a pen writes or the
     * page moves - the request waits, and [prefetchWhenQuiet] brings it back
     * when the hands come off - narrower in battery saver, none when hot.
     * Never re-posts itself: an idle canvas schedules nothing.
     */
    internal val prefetchRunnable = Runnable {
        if (disposed) return@Runnable
        val span = prefetchSpan(InteractionGovernor.state, InteractionGovernor.powerSave, InteractionGovernor.thermalStatus)
        if (span == null) {
            prefetchWanted = true
            return@Runnable
        }
        prefetchWanted = false
        if (span.isEmpty) return@Runnable
        prioritizePdf(span)
        prefetchNearbyPages(span)
    }

    /** A stopped-viewport prefetch was asked for while the hands were busy. */
    internal var prefetchWanted = false
    internal val prefetchWhenQuiet: (Interaction) -> Unit = { state ->
        if (prefetchWanted && state == Interaction.IDLE && !disposed && isAttachedToWindow) {
            removeCallbacks(prefetchRunnable)
            post(prefetchRunnable)
        }
    }
    @Volatile internal var refineRequestSerial = 0
    @Volatile internal var viewportRenderGeneration = 0
    internal var refineFuture: Future<*>? = null
    internal var refiningPages: List<Page> = emptyList()
    @Volatile internal var disposed = false

    internal sealed interface Edit {
        val page: Page

        // Rebuilding a page's geometry replaces every Stroke instance on it, so
        // history has to be able to follow the swap rather than keep pointing at
        // objects that are no longer in the page.
        class Drawn(override val page: Page, var stroke: Stroke, val group: Long = 0L, val position: Int? = null) : Edit
        class Erased(
            override val page: Page,
            var strokes: List<Stroke>,
            val group: Long = 0L,
            val positions: IntArray? = null,
        ) : Edit

        // Pictures are mutable and moving one is not undoable; adding and
        // removing are, because those are the ones that lose work.
        class ImageReplaced(
            override val page: Page,
            val before: PageImage,
            val after: PageImage,
            val at: Int,
            val group: Long = 0L,
        ) : Edit
        class ImageAdded(override val page: Page, val image: PageImage) : Edit
        class ImageRemoved(override val page: Page, val image: PageImage, val at: Int, val group: Long = 0L) : Edit
        class ImageAddedInGroup(override val page: Page, val image: PageImage, val group: Long) : Edit

        /** A lasso drag: the strokes as they were, and where they ended up. */
        class Moved(
            override val page: Page,
            var before: List<Stroke>,
            var after: List<Stroke>,
            val group: Long = 0L,
        ) : Edit

        class MaskAdded(override val page: Page, val mask: PageMask, val group: Long = 0L) : Edit
        class MaskRemoved(
            override val page: Page,
            val mask: PageMask,
            val at: Int,
            val group: Long = 0L,
        ) : Edit

        /** A page put in at [at], whether new or a copy. */
        class PageInserted(override val page: Page, val at: Int) : Edit
        /** A page taken out of [at]; it keeps its ink in memory so undo can put it back. */
        class PageRemoved(override val page: Page, val at: Int) : Edit
        class PageMoved(override val page: Page, val from: Int, val to: Int) : Edit
        /** Paper changed: background, template, and the height an infinite page takes. */
        class PagePaper(
            override val page: Page,
            val before: PaperState,
            val after: PaperState,
            val group: Long = 0L,
        ) : Edit
        /** A quarter turn of everything on a page; undone by the opposite turn. */
        class PageRotated(override val page: Page, val clockwise: Boolean) : Edit

        /**
         * A layer's ink on one page, taken away with the layer ([gone]) or
         * brought by a copy of it. Shown or hidden alike, unlike [Erased].
         */
        class LayerInk(
            override val page: Page,
            var strokes: List<Stroke>,
            val gone: Boolean,
            val group: Long,
        ) : Edit

        /**
         * A layer taken out of the note's list ([gone]) or put in as a copy.
         * Note-wide; [page] is only where history files it. Its ink rides in
         * [LayerInk] steps of the same group.
         */
        class LayerEntry(
            override val page: Page,
            val removed: NoteLayers.Removed,
            val gone: Boolean,
            val group: Long,
        ) : Edit
    }

    internal data class PaperState(
        val background: PageBackground,
        val templateId: String?,
        val height: Float,
        val width: Float = 0f,
    )

    internal fun Page.paper() = PaperState(background, templateId, height, width)

    internal fun Page.setPaper(state: PaperState) {
        background = state.background
        templateId = state.templateId
        height = state.height
        if (state.width > 0f) width = state.width
    }

    internal val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val current = currentScale()
                // Clamping the *result* rather than the factor, so a pinch that
                // would overshoot the limit still zooms up to it.
                val minimum = if (minimumScaleIsFitWidth && fitScale > 0f) fitScale else MIN_SCALE
                val factor = pinchedScale(current, detector.scaleFactor)
                    .coerceIn(minimum, maxScale()) / current
                // Held for the MOVE that brought it, which scales about the
                // old centroid and carries that point to the new one in a
                // single step (see pinchStep); the page under the fingers
                // stays under them.
                pendingPinch *= factor
                return true
            }
        },
    ).apply {
        isQuickScaleEnabled = false
        isStylusScaleEnabled = false
    }

    init {
        // A ViewGroup only gets onTouchEvent once no child has taken the event;
        // being clickable is what keeps the DOWN from being dropped outright.
        isClickable = true
        isFocusable = true
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false
        addView(dry, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(wet, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(compatWet, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(predictionHead, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(subframe, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(penPulse, LayoutParams(1, 1))
        // Read on the pulse's own thread: a stale answer costs at most one more pixel.
        penPulse.writing = { activeStrokeId != null }
        addView(gestureTrailView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(eyedropper, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        wet.textureBitmapStore = PencilTextureStore
        compatWet.inkEnabled = compatWetInk
        compatWet.onFramePosted = { nanos -> if (latencyMonitoringEnabled) latency.add(nanos) }
        compatWet.onFirstShown = { downMillis ->
            if (latencyMonitoringEnabled) {
                latency.record(PerformanceMetric.FIRST_INK, System.nanoTime() - downMillis * 1_000_000L)
            }
        }
        // InProgressStrokesView chooses its front-buffer implementation for
        // supported hardware. Do not force the deprecated high-latency helper;
        // eager initialization below removes its first-contact setup cost.
        wet.eagerInit()
        wet.addFinishedStrokesListener(this)
        wet.setLatencyDataCallback(object : LatencyDataCallback {
            // Off the UI thread, and the instance is pooled and reset once this
            // returns - read the fields, never keep the object.
            override fun onLatencyData(latencyData: LatencyData) {
                if (!latencyMonitoringEnabled) return
                // The front buffer is not what this panel shows; the compatible
                // surface reports its own frames instead.
                if (compatWetInk) return
                val completion = inkDrawCompletion(latencyData.osDetectsEvent, latencyData.strokesViewFinishesDrawCalls,
                    latencyData.canvasFrontBufferStrokesRenderHelperData.finishesDrawCalls,
                    latencyData.hwuiInProgressStrokesRenderHelperData.finishesDrawCalls)
                latency.inkCallback(completion != null)
                val span = completion?.let { inkRenderLatencyNanos(latencyData.osDetectsEvent, it) }
                    ?: return
                if (latencyData.strokeAction == LatencyData.StrokeAction.START) {
                    latency.record(PerformanceMetric.FIRST_INK, span)
                } else if (latencyData.eventAction == LatencyData.EventAction.MOVE) {
                    latency.add(span)
                }
            }
        })
        // On an adaptive panel the system picks a refresh rate per window from
        // what the content looks like, and a note that is mostly still reads as
        // content that does not need 120Hz. Say otherwise: this view is only
        // still until a pen touches it. Costs nothing while nothing is drawn -
        // the hint applies to frames actually produced.
        predictor = MotionEventPredictor.newInstance(this)
        onTransformChanged()
    }

    internal var registeredDocument: Document? = null
    internal val sharedInkChanged: () -> Unit = {
        if (!disposed) {
            inkCacheWorkGeneration++
            dry.postInvalidateOnAnimation()
        }
    }
    internal var pendingClose: (() -> Unit)? = null
    internal val pendingStrokeCommits = HashSet<InProgressStrokeId>()

    /** Finger contact may close immediately; a pen stroke finishes before saving/removal. */
    fun requestSafeClose(onReady: () -> Unit) {
        if (activeStylusPointer != null || pendingStrokeCommits.isNotEmpty() || wet.hasUnfinishedStrokes()) pendingClose = onReady
        else onReady()
    }

    internal fun completePendingClose() {
        if (activeStylusPointer != null || pendingStrokeCommits.isNotEmpty() || wet.hasUnfinishedStrokes()) return
        val ready = pendingClose ?: return
        pendingClose = null
        ready()
    }

    /**
     * This view as the other canvases on its document see it. Before, a note
     * shown twice - in the pop-up panel or both parts of a split - was never
     * re-tessellated at all, since neither view could reach the other's undo
     * history: zoomed in, its ink stayed at the fidelity it was read in at,
     * soft and faceted. Now the pages are built for the finer of the two zooms
     * and the other view's history takes the new strokes.
     */
    internal val canvasPeer = object : CanvasPeer {
        override fun refineBucket(): Float = lodBucket(currentScale())
        override fun canAdoptRefine(): Boolean = !disposed && activeStylusPointer == null && !erasing &&
            pendingStrokeCommits.isEmpty() && !hasLassoSelection() && !movingLasso
        override fun adoptRefine(replacements: IdentityHashMap<Stroke, Stroke>, twins: List<Pair<Stroke, Stroke?>>) {
            if (disposed) return
            remapHistory(replacements)
            // The mesh-rendered twins come made, rather than built in this view's next frame.
            if (meshInk) dry.adoptTwins(twins)
            inkCacheWorkGeneration++
            dry.postInvalidateOnAnimation()
        }
    }

    /** The bucket the pages on screen are built for: this view's, or a finer one another view of the note needs. */
    internal fun sharedRefineBucket(): Float {
        var bucket = lodBucket(currentScale())
        if (document.liveCanvasCount > 1) for (peer in document.peersBesides(canvasPeer)) bucket = maxOf(bucket, peer.refineBucket())
        return bucket
    }

    /** Whether every other view of the note could take a re-tessellation now. */
    internal fun peersCanAdopt(): Boolean =
        document.liveCanvasCount <= 1 || document.peersBesides(canvasPeer).all { it.canAdoptRefine() }

    /** A second canvas must not replace geometry referenced by this canvas's undo history. */
    fun suspendSharedDetail() {
        if (disposed) return
        removeCallbacks(refineRunnable)
        refineRunnablePosted = false
        refineRequestSerial++
        refineFuture?.cancel(true)
        refineFuture = null
        for (page in refiningPages) {
            if (page.renderState == RenderState.Rendering) page.renderState = RenderState.Dirty
        }
        refiningPages = emptyList()
    }

    fun refreshSharedInk() {
        if (disposed) return
        dry.postInvalidateOnAnimation()
        onStrokesChanged?.invoke()
        scheduleRefine()
    }

    /**
     * What becomes of this view's PDF when it is done with it. Closed, unless
     * the screen hands it to [PdfHold] so that coming straight back is quick.
     */
    var releasePdf: (PdfSource) -> Unit = { it.close() }

    fun open(document: Document, pdf: PdfSource?, initialPage: Int = 0) {
        endBenchmarkInk()
        if (erasing) { finishEraseGesture(); endStylus() }
        registeredDocument?.detachCanvas(sharedInkChanged)
        registeredDocument?.removePeer(canvasPeer)
        registeredDocument = document
        document.attachCanvas(sharedInkChanged)
        document.addPeer(canvasPeer)
        this.pdf?.diagnostics = null
        this.pdf?.takeIf { it !== pdf }?.let(releasePdf)
        if (this.document.latency === latency) this.document.latency = null
        this.document = document
        document.latency = latency
        prefetchedPending.clear()
        dry.clearStrokeIndexes()
        prebuildBoardIndex(document)
        pdfPriorityInitialized = false
        document.invalidateLayout()
        for (page in document.pages) {
            page.tessellatedFor = 0f
            page.renderState = RenderState.Dirty
        }
        scheduleRefine()
        this.pdf = pdf
        pdf?.diagnostics = latency
        // Has to be the layer that draws the pages: invalidating this ViewGroup
        // leaves the child's cached display list alone, so nothing repaints.
        // Only a page on screen is worth a redraw. Prefetched pages landing
        // each redrew the whole canvas, and with it every pane of glass over it.
        pdf?.onReady = { index ->
            post { if (!disposed && visiblePages().any { it.pdfPageIndex == index }) dry.postInvalidateOnAnimation() }
        }
        undoStack.clear()
        redoStack.clear()
        lockedNoticeLayer = -1
        layersRevision.intValue++
        fitted = false
        pageToRestore = initialPage.coerceIn(document.pages.indices)
        opening = NoteOpenClock.begin()
        requestPagePictures(document, initialPage.coerceIn(document.pages.indices))
        requestLayout()
        dry.invalidate()
    }

    /**
     * A change made under the screen applied where it can be without opening the
     * note again: [fresh] is the note as it is on disk now, [inkPages] the pages
     * whose ink was rewritten (by id, "board" for the whiteboard; null when it is
     * not known which). Pages keep their objects, their drawing and their place;
     * a page's settings, outline and pictures are taken from [fresh] where they
     * differ, and only the pages whose ink changed are read again, as a page
     * scrolled back to is. False when the pages themselves changed (added,
     * removed, moved): the caller opens the note again instead.
     *
     * Opening the whole note again for every change an agent made re-read and
     * re-drew everything on screen each time, which over an agent's many small
     * changes was work, heat and stutter for nothing.
     */
    fun refreshInPlace(fresh: Document, inkPages: Set<String>?): Boolean {
        val pages = document.pages
        if (pages.size != fresh.pages.size || pages.indices.any { pages[it].id != fresh.pages[it].id }) return false
        if (erasing || drawingLasso || movingLasso || capturing || drawingShape) return false
        var changed = false
        for (i in pages.indices) {
            val page = pages[i]
            val now = fresh.pages[i]
            var metaChanged = false
            fun <T> take(old: T, new: T, set: (T) -> Unit) { if (old != new) { set(new); metaChanged = true } }
            take(page.width, now.width) { page.width = it }
            take(page.height, now.height) { page.height = it }
            take(page.background, now.background) { page.background = it }
            take(page.templateId, now.templateId) { page.templateId = it }
            take(page.pdfPageIndex, now.pdfPageIndex) { page.pdfPageIndex = it }
            take(page.tocTitle, now.tocTitle) { page.tocTitle = it }
            take(page.tocLevel, now.tocLevel) { page.tocLevel = it }
            take(page.tocHighlighted, now.tocHighlighted) { page.tocHighlighted = it }
            take(page.bookmarked, now.bookmarked) { page.bookmarked = it }
            take(page.besideOf, now.besideOf) { page.besideOf = it }
            take(page.attachmentsHidden, now.attachmentsHidden) { page.attachmentsHidden = it }
            if (page.links != now.links) { page.links.clear(); page.links.putAll(now.links); metaChanged = true }
            if (page.attachments != now.attachments) { page.attachments.clear(); page.attachments.addAll(now.attachments); metaChanged = true }
            if (page.images.size != now.images.size || page.images.indices.any { !page.images[it].sameState(now.images[it]) }) {
                page.images.clear(); page.images.addAll(now.images); metaChanged = true
            }
            val inkChanged = inkPages == null || page.id in inkPages
            if (inkChanged && page.loaded) {
                // Let go as a page scrolled far away is; it is read in again from disk when drawn.
                page.strokes.clear()
                page.hiddenStrokes.clear()
                page.masks.clear()
                dry.dropStrokeIndex(page)
                dry.forgetPage(page)
                page.loaded = false
                page.tessellatedFor = -1f
            }
            if (inkChanged) {
                page.savedStrokeCount = now.savedStrokeCount
                page.dirty = false
            }
            if (metaChanged || inkChanged) {
                // A new revision: what was recorded or kept of this page for drawing and saving is out of date.
                page.revision++
                page.renderState = RenderState.Dirty
                changed = true
            }
        }
        if (inkPages == null || Document.BOARD_PAGE_ID in inkPages) {
            val board = document.board
            board.strokes.clear(); board.strokes.addAll(fresh.board.strokes)
            board.masks.clear(); board.masks.addAll(fresh.board.masks)
            board.revision++
            board.dirty = false
            changed = true
        }
        document.layers.copyFrom(fresh.layers)
        if (!changed) return true
        // The history here speaks of what was on the pages before the change; it is let go, as on any opening.
        undoStack.clear()
        redoStack.clear()
        document.invalidateLayout()
        requestLayout()
        dry.invalidate()
        scheduleRefine()
        return true
    }

    /**
     * The same note read again after a change made under it (an agent's or the
     * terminal's command; see LiveNotes): its pages as they are now, with the
     * view left where it was rather than fitted again to the first page. The
     * history of this screen goes with the old pages, as on any opening.
     */
    fun reload(document: Document) {
        val view = Matrix(documentToScreen)
        val wasFitted = fitted
        open(document, pdf, initialPage = currentPageIndex())
        if (wasFitted && width > 0) {
            fitted = true
            pageToRestore = null
            documentToScreen.set(view)
            clampTransform()
            onTransformChanged()
        }
    }

    /**
     * A pen stroke that starts at the screen's edge is writing, not the system's
     * back gesture. Android honours up to 200dp of each edge; ask for the middle.
     */
    internal fun excludeEdgesFromBackGesture(w: Int, h: Int) {
        val band = (resources.displayMetrics.density * EDGE_EXCLUSION_DP).toInt()
        val tall = (resources.displayMetrics.density * 200).toInt().coerceAtMost(h)
        val top = (h - tall) / 2
        systemGestureExclusionRects = listOf(
            android.graphics.Rect(0, top, band, top + tall),
            android.graphics.Rect(w - band, top, w, top + tall),
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        updateRotation()
        excludeEdgesFromBackGesture(w, h)
        super.onSizeChanged(w, h, oldw, oldh)
        if (!fitted && w > 0) {
            fitWidth()
            pendingZoom = 0f
            pageToRestore?.let(::scrollToPage)
            pageToRestore = null
            return
        }
        val pending = pendingZoom
        if (pending == 0f || w == 0) return
        pendingZoom = 0f
        if (!pendingFit) {
            // 팝업 폭이 바뀌면 최소 배율의 기준도 새 폭으로 함께 이동합니다.
            fitScale = w * FIT_MARGIN / document.fitWidth()
            zoomBy(pending)
            return
        }
        fitWidth()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        MemoryTrim.register(this)
        InteractionGovernor.init(context)
        readRefreshRate()
        InteractionGovernor.addListener(prefetchWhenQuiet)
        runCatching {
            context.getSystemService(android.hardware.display.DisplayManager::class.java)
                ?.registerDisplayListener(displayListener, null)
        }
    }

    /**
     * The display's refresh rate, for the prediction horizon and the
     * afterimage. Asked of the Display once per stroke and whenever it says it
     * changed, not on every pen sample: on older Android each ask is a call
     * into the system, and at 240Hz that was several a frame.
     */
    internal var displayHz = 60f

    internal val displayListener = object : android.hardware.display.DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == display?.displayId) readRefreshRate()
        }
    }

    internal fun readRefreshRate() {
        val hz = display?.refreshRate
        if (hz != null && hz.isFinite() && hz >= 20f) displayHz = hz
        InteractionGovernor.noteRefreshRate(hz)
    }

    internal val boost = WritingBoost()
    internal val boostIdle = Runnable { boost.end() }

    /** What the diagnostics say about showing wet ink through buffers of our own. */
    internal val nativePresentStatus: String get() = compatWet.ownBufferStatus

    /** What the diagnostics say about the performance hint for the pen's threads. */
    internal val writingBoostStatus: String get() = boost.status

    /**
     * The pen is here - hovering over the page or down on it: the system is
     * told which threads work for it. Opened at the hover, not at the touch,
     * since opening a session is a call to another process and the first ink
     * should not wait for it.
     */
    internal fun boostPen() {
        removeCallbacks(boostIdle)
        if (boost.active) return
        val presenter = compatWet.presenterThreadId()
        val threads = if (presenter > 0) intArrayOf(Process.myTid(), presenter) else intArrayOf(Process.myTid())
        if (!InkTuning.writingBoost) return
        boost.begin(context, threads, hintTargetNanos(displayHz))
    }

    /** Let go a little after the pen leaves, so a pause between words does not close and reopen it. */
    internal fun boostPenIdleSoon() {
        removeCallbacks(boostIdle)
        postDelayed(boostIdle, BOOST_IDLE_MS)
    }

    /**
     * The pen is down (or has just lifted). Work the pen does not need gives
     * way while it writes: PDF prefetch is put aside, page loads use fewer cores.
     */
    internal fun penWorking(active: Boolean) {
        if (active) boostPen() else boostPenIdleSoon()
        pdf?.penActive = active
        // Counted per canvas: the reference panel lifting its pen, or being
        // closed, no longer ends the note's own stroke for the background work.
        if (active) {
            dry.cancelGlassRefresh()
            InteractionGovernor.beginWriting(this)
        } else {
            InteractionGovernor.endWriting(this)
        }
        // The pen has lifted: the page is drawn once more so the glass over it
        // takes what was just written or erased, an erase leaving no redraw of
        // its own behind. Only where glass looks through the page.
        if (!active && dry.glassWatching && !holdGlassBackdrop() && LabPerformance.glassInk != GLASS_INK_AFTER_PAUSE) {
            dry.postInvalidateOnAnimation()
        }
    }

    /**
     * How hot the device says it is. From moderate on, background work is cut
     * back - fewer cores for page loads, no prefetch of the pages around - so
     * the tablet spends its budget on the ink on screen and cools.
     */
    internal val thermalHot: Boolean get() = InteractionGovernor.thermalStatus >= THERMAL_MODERATE

    /** Android wants memory back: everything here that a redraw can rebuild goes. */
    override fun trimMemory(severe: Boolean) {
        pdf?.trimMemory(severe)
        dry.trimCaches(severe, inView = isShown && windowVisibility == VISIBLE && !disposed)
        if (!disposed) dry.postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        endBenchmarkInk()
        removeCallbacks(boostIdle)
        boost.end()
        if (erasing) finishEraseGesture()
        cancelEraseFrame()
        super.onDetachedFromWindow()
        MemoryTrim.unregister(this)
        runCatching {
            context.getSystemService(android.hardware.display.DisplayManager::class.java)
                ?.unregisterDisplayListener(displayListener)
        }
        // Detached mid-stroke would leave background work waiting for a lift that never comes.
        pdf?.penActive = false
        stopFling(resumeDetail = false)
        movingHeld = false
        InteractionGovernor.forget(this)
        InteractionGovernor.removeListener(prefetchWhenQuiet)
        if (document.latency === latency) document.latency = null
        registeredDocument?.detachCanvas(sharedInkChanged)
        registeredDocument?.removePeer(canvasPeer)
        registeredDocument = null
        removeCallbacks(refineRunnable)
        removeCallbacks(prefetchRunnable)
        removeCallbacks(holdReady)
        removeCallbacks(viewportFrame)
        viewportFramePosted = false
        prefetchWanted = false
        prefetchedPending.clear()
        removeCallbacks(inkCacheRunnable)
        dry.discardInkNodes()
        pagePictures.clear()
        opening = null
        disposed = true
        refineRequestSerial++
        viewportRenderGeneration++
        refineFuture?.cancel(true)
        refineFuture = null
        refiningPages = emptyList()
        refiner.shutdownNow()
        selectionWorker.shutdownNow()
        thumbnailWorker.shutdownNow()
        predictionHead.clear(); subframe.clear(); subframeTrack.reset()
        pdf?.diagnostics = null
        pdf?.let(releasePdf)
        pdf = null
    }

    /**
     * 가장 넓은 페이지의 폭을 뷰의 폭과 정확히 맞춥니다.
     *
     * 세로 위치까지 0으로 초기화하면 맞춤 버튼을 누르는 한 프레임 동안 첫
     * 페이지가 현재 페이지가 되어 버립니다. 현재 페이지의 Y 이동을 새 배율과
     * 같은 행렬에 넣고 한 번만 알리므로 페이지 번호와 저장 위치가 바뀌지 않습니다.
     */
    fun fitWidth() {
        if (width == 0) return
        fitted = true
        val scale = width * FIT_MARGIN / document.fitWidth()
        fitScale = scale
        val here = currentPage.coerceIn(document.pages.indices)
        documentToScreen.reset()
        documentToScreen.postScale(scale, scale)
        documentToScreen.getValues(matrixValues)
        val page = document.pages[here]
        if (page.background == PageBackground.INFINITE_ALL) {
            // A sheet that runs every way opens where it was started: its first
            // middle, which stays put as the sheet grows right and down.
            val x = minOf(Page.A4_WIDTH * ENDLESS_ALL_START / 2f, page.width / 2f)
            val y = minOf(Page.A4_HEIGHT * ENDLESS_ALL_START / 2f, page.height / 2f)
            matrixValues[Matrix.MTRANS_X] = width / 2f - (document.leftOf(here) + x) * scale
            matrixValues[Matrix.MTRANS_Y] = height / 2f - (document.topOf(here) + y) * scale
        } else {
            matrixValues[Matrix.MTRANS_X] = -document.leftOf(here) * scale +
                (width - page.width * scale) / 2f
            matrixValues[Matrix.MTRANS_Y] = -document.topOf(here) * scale + PAGE_TOP_MARGIN_PX
        }
        documentToScreen.setValues(matrixValues)
        onTransformChanged()
        // Pay the native brush-construction cost now, not on the next pen down.
        prepareBrush()
    }

    /**
     * What to do to the page the next time this view is resized: zoom it by
     * [factor], or fit it to the new width instead.
     *
     * The host resizes this view by changing what it asks for in a layout that
     * has not happened yet, so doing the zoom when the host asks for it does it
     * against the old size - the page is scaled up and then clamped back inside
     * a view that is still small, and the whole thing jumps twice as the layout
     * catches up. That was the lurch when a hand came off a panel spread. Held
     * here instead, and spent at the exact moment the new size arrives.
     */
    fun onNextResize(factor: Float, fitInstead: Boolean) {
        pendingZoom = factor
        pendingFit = fitInstead
    }

    internal var pendingZoom = 0f
    internal var pendingFit = false

    /**
     * Where a pinch takes the scale. Up to [LINEAR_ZOOM_FROM] times the fit it
     * multiplies, as pinches do, so the page stays under the fingers. Past it
     * the same spread of the fingers adds the same amount of zoom wherever it
     * starts: multiplying all the way made each pinch worth more than the last,
     * so the percentage shot up and 1000% came after barely any movement.
     * Measured in the log of the spread so that pinching in undoes exactly
     * what spreading out did.
     */
    internal fun pinchedScale(current: Float, scaleFactor: Float): Float {
        if (fitScale <= 0f || scaleFactor <= 0f) return current * scaleFactor
        val knee = fitScale * LINEAR_ZOOM_FROM
        val natural = current * scaleFactor
        return when {
            current < knee && natural <= knee -> natural
            // Crossing upward: only the part past the knee goes linear.
            current < knee -> knee + knee * ln(natural / knee)
            else -> {
                val next = current + knee * ln(scaleFactor)
                // Crossing downward: what is left below the knee multiplies again.
                if (next >= knee) next else knee * exp((next - knee) / knee)
            }
        }
    }

    /** Zooms to [zoom] times fit-to-width, about the middle of the view. */
    fun zoomTo(zoom: Float) {
        if (fitScale <= 0f || width == 0 || zoom <= 0f) return
        zoomBy(fitScale * zoom / currentScale(), width / 2f, height / 2f)
        reportZoom(force = true)
    }

    /** Zooms about the top-left corner by default, which is the corner a resize keeps. */
    internal fun zoomBy(factor: Float, pivotX: Float = 0f, pivotY: Float = 0f) {
        if (factor <= 0f || abs(factor - 1f) < 1e-4f) return
        val current = currentScale()
        val minimum = if (minimumScaleIsFitWidth && fitScale > 0f) fitScale else MIN_SCALE
        val applied = (current * factor).coerceIn(minimum, maxScale()) / current
        documentToScreen.postScale(applied, applied, pivotX, pivotY)
        onTransformChanged()
    }

    /**
     * A hardware keyboard: Ctrl/Cmd+Z, Ctrl/Cmd+Shift+Z or +Y, Ctrl/Cmd and +/-
     * to zoom, arrows to move, Alt+arrows and Page Up/Down for the next page.
     */
    /** App-level keyboard commands the canvas does not own: tools, go-to-page. True when handled. */
    var onShortcut: ((Int, KeyEvent) -> Boolean)? = null

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (onShortcut?.invoke(keyCode, event) == true) return true
        val command = event.isCtrlPressed || event.isMetaPressed
        val step = min(width, height) * KEY_PAN_FRACTION
        when {
            command && keyCode == KeyEvent.KEYCODE_Z ->
                if (event.isShiftPressed) onRedo?.invoke() else onUndo?.invoke()
            command && keyCode == KeyEvent.KEYCODE_Y -> onRedo?.invoke()
            command && (keyCode == KeyEvent.KEYCODE_EQUALS || keyCode == KeyEvent.KEYCODE_PLUS ||
                keyCode == KeyEvent.KEYCODE_NUMPAD_ADD) -> zoomBy(KEY_ZOOM_STEP, width / 2f, height / 2f)
            command && (keyCode == KeyEvent.KEYCODE_MINUS || keyCode == KeyEvent.KEYCODE_NUMPAD_SUBTRACT) ->
                zoomBy(1f / KEY_ZOOM_STEP, width / 2f, height / 2f)
            keyCode == KeyEvent.KEYCODE_PAGE_UP ||
                (event.isAltPressed && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -> scrollToPage(currentPage - 1)
            keyCode == KeyEvent.KEYCODE_PAGE_DOWN ||
                (event.isAltPressed && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) -> scrollToPage(currentPage + 1)
            keyCode == KeyEvent.KEYCODE_DPAD_UP -> panBy(0f, step)
            keyCode == KeyEvent.KEYCODE_DPAD_DOWN -> panBy(0f, -step)
            keyCode == KeyEvent.KEYCODE_DPAD_LEFT -> panBy(step, 0f)
            keyCode == KeyEvent.KEYCODE_DPAD_RIGHT -> panBy(-step, 0f)
            else -> return super.onKeyDown(keyCode, event)
        }
        return true
    }

    internal fun panBy(dx: Float, dy: Float) {
        documentToScreen.postTranslate(dx, dy)
        onTransformChanged()
    }

    /**
     * A mouse wheel or a trackpad's two-finger scroll: the wheel moves the
     * page, Shift+wheel moves it sideways, and Ctrl (or Cmd)+wheel zooms
     * about the pointer, so the spot under it stays put.
     */
    override fun onGenericMotionEvent(event: MotionEvent): Boolean = inLayoutFrame(event) { onGenericInLayout(it) }

    internal fun onGenericInLayout(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_SCROLL ||
            !event.isFromSource(android.view.InputDevice.SOURCE_CLASS_POINTER)
        ) return super.onGenericMotionEvent(event)
        val vertical = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
        val horizontal = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
        val meta = event.metaState
        if (meta and (KeyEvent.META_CTRL_ON or KeyEvent.META_META_ON) != 0) {
            if (vertical != 0f) zoomBy(exp(vertical * WHEEL_ZOOM_PER_NOTCH), event.x, event.y)
            return true
        }
        val config = android.view.ViewConfiguration.get(context)
        var dx = -horizontal * config.scaledHorizontalScrollFactor
        var dy = vertical * config.scaledVerticalScrollFactor
        if (meta and KeyEvent.META_SHIFT_ON != 0 && horizontal == 0f) {
            dx = dy
            dy = 0f
        }
        if (dx != 0f || dy != 0f) panBy(dx, dy)
        return true
    }

    // One per worker: two pages are drawn at once, and a renderer keeps scratch state between strokes.
    internal val thumbnailRenderer = ThreadLocal.withInitial { CanvasStrokeRenderer.create(PencilTextureStore) }
    // By size, not count: the page panel's grid holds a screenful of pages, and a
    // dozen pictures went round and round as it scrolled.
    internal val thumbnailCache = object : android.util.LruCache<String, Bitmap>(THUMBNAIL_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    internal val thumbnailPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    /**
     * Draws thumbnails off the UI thread: a dense page's ink took long enough to
     * stall a pinch. Newest first: after a fling through the page panel the
     * cards now on screen are drawn before the ones it passed. Background
     * priority rather than the lowest, at which the panel waited on every
     * other thread in the app.
     */
    internal val thumbnailWorker = java.util.concurrent.ThreadPoolExecutor(
        THUMBNAIL_WORKERS, THUMBNAIL_WORKERS, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
        object : java.util.concurrent.LinkedBlockingDeque<Runnable>() {
            override fun offer(e: Runnable): Boolean = offerFirst(e)
        },
    ) { runnable -> Thread(runnable, "notesis-thumbnails").apply { priority = THUMBNAIL_THREAD_PRIORITY } }
    internal val thumbnailsPending = HashSet<String>()
    /** Who is waiting on each picture being drawn, by key; main thread only. */
    internal val thumbnailWaiters = HashMap<String, MutableList<() -> Unit>>()
    /** Pictures someone still waits on; the worker skips one nobody wants any more. */
    internal val thumbnailsWanted = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** The last picture drawn of each page, by page id: shown while a newer one is drawn. */
    internal val lastThumbnailKey = HashMap<String, String>()

    /** A thumbnail asked for with [requestPageThumbnail]: the picture if it is ready, and a way to stop waiting. */
    class ThumbnailRequest(val picture: Bitmap?, val cancel: () -> Unit)

    /**
     * [pageThumbnail] for a list that shows many: [onReady] is called on the
     * main thread once the picture is drawn, instead of being asked again and
     * again; [ThumbnailRequest.cancel] when the card leaves, so a page scrolled
     * past is not drawn at all.
     */
    fun requestPageThumbnail(index: Int, widthPx: Int, renderPdf: Boolean, onReady: () -> Unit): ThumbnailRequest {
        val key = thumbnailKey(index, widthPx) ?: return ThumbnailRequest(null) {}
        // Wanted before it is queued, so the worker cannot pass it over in between.
        thumbnailsWanted += key
        val ready = pageThumbnail(index, widthPx, renderPdf, skipWhenUnwanted = true)
        if (ready != null || key !in thumbnailsPending) {
            if (thumbnailWaiters[key].isNullOrEmpty()) thumbnailsWanted -= key
            return ThumbnailRequest(ready) {}
        }
        thumbnailWaiters.getOrPut(key) { mutableListOf() } += onReady
        return ThumbnailRequest(null) {
            thumbnailWaiters[key]?.let { waiting ->
                waiting.remove(onReady)
                if (waiting.isEmpty()) { thumbnailWaiters.remove(key); thumbnailsWanted -= key }
            }
        }
    }

    /** Gives the canvas priority before the worker starts a thumbnail. */
    internal fun waitForThumbnailBudget(key: String, sidebar: Boolean) {
        fun busy(): Boolean {
            val interaction = InteractionGovernor.state
            return if (sidebar) interaction != Interaction.IDLE else interaction == Interaction.WRITING
        }
        if (!busy()) return
        WorkStats.thumbnailsHeld.incrementAndGet()
        var waited = 0L
        while (!disposed && busy() && waited < THUMBNAIL_WRITING_WAIT_MS &&
            (!sidebar || key in thumbnailsWanted)
        ) {
            try {
                Thread.sleep(THUMBNAIL_WRITING_POLL_MS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
            waited += THUMBNAIL_WRITING_POLL_MS
        }
    }

    /** The last picture drawn of page [index], at any width or count of strokes; null if none is kept. */
    fun stalePageThumbnail(index: Int): Bitmap? {
        val page = document.pages.getOrNull(index) ?: return null
        return lastThumbnailKey[page.id]?.let { thumbnailCache.get(it) }?.takeIf { !it.isRecycled }
    }

    internal fun thumbnailKey(index: Int, widthPx: Int): String? {
        val page = document.pages.getOrNull(index) ?: return null
        return "${page.id}:${page.strokes.size}:${page.loaded}:$widthPx"
    }

    /**
     * A small picture of page [index] - its paper or PDF and its ink - [widthPx]
     * wide, for the page scrubber and the minimap. Null until it has been
     * drawn, which happens on a worker; ask again shortly. Kept per page,
     * stroke count and size, so a page drawn on is pictured afresh.
     */
    fun pageThumbnail(index: Int, widthPx: Int, renderPdf: Boolean = false, skipWhenUnwanted: Boolean = false): Bitmap? {
        val page = document.pages.getOrNull(index) ?: return null
        if (page.width <= 0f || page.height <= 0f || widthPx <= 0) return null
        val key = "${page.id}:${page.strokes.size}:${page.loaded}:$widthPx"
        thumbnailCache.get(key)?.let { return it }
        if (key in thumbnailsPending) return null
        // Only a page already in memory, unless [renderPdf] asks: a thumbnail
        // that asked for renders put them in the queue ahead of the pages
        // actually on screen, and every page the scrubber passed over slowed
        // the PDF that came after. The page panel's grid, held open to be
        // looked at, does ask - one small page at a time, on the worker.
        val pdfIndex = if (page.background == PageBackground.PDF) page.pdfPageIndex else -1
        // Within a quarter of the width asked for: a card a little wider than
        // the preview still takes it, a large picture renders its own.
        val pdfPicture = if (pdfIndex >= 0) pdf?.cachedPage(pdfIndex, minWidth = widthPx * 3 / 4) else null
        if (pdfIndex >= 0 && pdfPicture == null && !renderPdf) return null
        val source = pdf
        // Snapshot on the UI thread; the drawing happens on the worker. A page
        // not read in yet has its ink read there for the picture alone, coarse,
        // and left off the page: the canvas reads it properly when it is shown.
        val strokes = if (page.loaded) page.strokes.toList() else null
        val loader = if (page.loaded) null else pageLoader
        // Coarse for a card; as fine as the picture is large for a big one.
        val coarse = epsilonFor(maxOf(THUMBNAIL_TESSELLATION_SCALE, widthPx / page.width))
        val look = document.layers.translucentLook()
        val pageWidth = page.width
        val pageHeight = page.height
        thumbnailsPending += key
        if (skipWhenUnwanted) skippable += key
        val pageId = page.id
        val accepted = runCatching {
            thumbnailWorker.execute {
                // Sidebar pictures also give way to panning and its settle work.
                waitForThumbnailBudget(key, sidebar = skipWhenUnwanted)
                // Asked for by a card that has since left: nobody to show it to.
                if (key in skippable && key !in thumbnailsWanted) {
                    post { thumbnailsPending -= key; skippable -= key }
                    return@execute
                }
                val bitmap = runCatching {
                    val height = (widthPx * pageHeight / pageWidth).toInt().coerceAtLeast(1)
                    val ink = strokes ?: loader?.let { read -> runCatching { read(page, coarse) }.getOrNull() }.orEmpty()
                    val rendered = if (pdfIndex >= 0 && pdfPicture == null) {
                        runCatching { source?.renderNow(pdfIndex, widthPx) }.getOrNull()
                    } else null
                    val paint = { canvas: Canvas, spent: MutableList<Bitmap> ->
                        canvas.drawColor(Color.WHITE)
                        (pdfPicture ?: rendered)?.takeIf { !it.isRecycled }?.let {
                            canvas.drawBitmap(it, null, RectF(0f, 0f, widthPx.toFloat(), height.toFloat()), thumbnailPaint)
                        }
                        rendered?.let { spent += it }
                        val scale = widthPx / pageWidth
                        val transform = Matrix().apply { setScale(scale, scale) }
                        canvas.scale(scale, scale)
                        val renderer = thumbnailRenderer.get()!!
                        drawLayered(canvas, ink, look, null) { stroke ->
                            runCatching { renderer.draw(canvas, stroke, transform) }
                        }
                    }
                    // Through the GPU, so pencil and the particle brushes show: see
                    // [renderOnGpu]. A page with none of those is drawn straight onto
                    // the bitmap, without standing a renderer up for it.
                    val drawn = (if (ink.any { needsGpuPicture(it) }) renderOnGpu(widthPx, height, paint) else null)
                        ?: Bitmap.createBitmap(widthPx, height, Bitmap.Config.ARGB_8888).also {
                            val spent = ArrayList<Bitmap>()
                            paint(Canvas(it), spent)
                            spent.forEach(Bitmap::recycle)
                        }
                    // On white paper, so nothing is lost without alpha; half the memory,
                    // and twice the pages the cache holds. Not for a large picture,
                    // looked at closely, where 16-bit colour bands pale pencil and highlighter.
                    if (widthPx > LARGE_THUMBNAIL_PX) drawn
                    else drawn.copy(Bitmap.Config.RGB_565, false)?.also { drawn.recycle() } ?: drawn
                }.getOrNull()
                post {
                    thumbnailsPending -= key
                    skippable -= key
                    thumbnailsWanted -= key
                    if (bitmap != null) {
                        thumbnailCache.put(key, bitmap)
                        lastThumbnailKey[pageId] = key
                    }
                    thumbnailWaiters.remove(key)?.forEach { runCatching { it() } }
                }
            }
        }.isSuccess
        if (!accepted) { thumbnailsPending -= key; skippable -= key }
        return null
    }

    /** Keys whose drawing is skipped if no card waits on them by then; main thread writes, worker reads. */
    internal val skippable = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    /** The part of page [index] on screen, in page units clamped to the page, or null if none of it is. */
    fun visiblePartOf(index: Int): RectF? {
        val page = document.pages.getOrNull(index) ?: return null
        val bounds = FloatArray(4)
        layoutViewport(bounds)
        screenToDocument.mapPoints(bounds)
        val left = document.leftOf(index)
        val top = document.topOf(index)
        val rect = RectF(
            minOf(bounds[0], bounds[2]) - left, minOf(bounds[1], bounds[3]) - top,
            maxOf(bounds[0], bounds[2]) - left, maxOf(bounds[1], bounds[3]) - top,
        )
        return if (rect.intersect(0f, 0f, page.width, page.height)) rect else null
    }

    /** Moves the view so page [index]'s point ([x], [y]), in page units, is in the middle of it. */
    fun centerOn(index: Int, x: Float, y: Float) {
        if (index !in document.pages.indices) return
        val point = floatArrayOf(document.leftOf(index) + x, document.topOf(index) + y)
        documentToScreen.mapPoints(point)
        documentToScreen.postTranslate(width / 2f - point[0], height / 2f - point[1])
        onTransformChanged()
    }

    fun scrollToPage(index: Int) {
        if (index !in document.pages.indices) return
        val scale = currentScale()
        documentToScreen.getValues(matrixValues)
        matrixValues[Matrix.MTRANS_X] = -document.leftOf(index) * scale +
            (width - document.pages[index].width * scale) / 2f
        matrixValues[Matrix.MTRANS_Y] = -document.topOf(index) * scale + PAGE_TOP_MARGIN_PX
        documentToScreen.setValues(matrixValues)
        onTransformChanged()
    }

    fun canUndo(): Boolean = undoStack.isNotEmpty()

    fun canRedo(): Boolean = redoStack.isNotEmpty()

    fun undo() {
        if (benchWriting) return
        flushPartialErase()
        sealEraseHistory()
        val edit = undoStack.removeLastOrNull() ?: return
        // A lasso selection describes where strokes are now. Stepping history
        // moves them, so the box would sit over nothing and drag ghosts.
        clearLassoSelection()
        clearImageSelection()
        applyInverse(edit)
        redoStack += edit
        val touched = arrayListOf(edit.page)
        var layerStep = edit is Edit.LayerEntry
        val group = edit.groupId()
        if (group != 0L) while (undoStack.lastOrNull()?.groupId() == group) {
            val part = undoStack.removeAt(undoStack.lastIndex)
            applyInverse(part)
            redoStack += part
            // A layer step spans pages; each one it touched is settled, not only the first.
            if (touched.none { it === part.page }) touched += part.page
            if (part is Edit.LayerEntry) layerStep = true
        }
        afterEdit(*touched.toTypedArray())
        if (layerStep) layersChanged()
        showPageEdit(edit)
    }

    /** A page that came back, moved or changed is brought into view; one that went, its neighbour. */
    internal fun showPageEdit(edit: Edit) {
        if (edit !is Edit.PageInserted && edit !is Edit.PageRemoved &&
            edit !is Edit.PageMoved && edit !is Edit.PagePaper && edit !is Edit.PageRotated) return
        val at = document.pages.indexOf(edit.page)
        scrollToPage(if (at >= 0) at else currentPage.coerceIn(document.pages.indices))
    }

    fun redo() {
        if (benchWriting) return
        flushPartialErase()
        sealEraseHistory()
        val edit = redoStack.removeLastOrNull() ?: return
        clearLassoSelection()
        clearImageSelection()
        val parts = mutableListOf(edit)
        val group = edit.groupId()
        if (group != 0L) while (redoStack.lastOrNull()?.groupId() == group) {
            parts += redoStack.removeAt(redoStack.lastIndex)
        }
        val touched = ArrayList<Page>()
        for (part in parts) {
            applyForward(part)
            undoStack += part
            if (touched.none { it === part.page }) touched += part.page
        }
        afterEdit(*touched.toTypedArray())
        if (parts.any { it is Edit.LayerEntry }) layersChanged()
        showPageEdit(edit)
    }

    fun setPageLayout(mode: PageLayoutMode) {
        if (document.layoutMode == mode) return
        document.layoutMode = mode
        fitWidth()
        scrollToPage(currentPage.coerceIn(document.pages.indices))
    }

    internal fun Edit.groupId(): Long = when (this) {
        is Edit.Drawn -> group
        is Edit.Erased -> group
        is Edit.MaskAdded -> group
        is Edit.MaskRemoved -> group
        is Edit.PagePaper -> group
        is Edit.Moved -> group
        is Edit.ImageReplaced -> group
        is Edit.ImageRemoved -> group
        is Edit.ImageAddedInGroup -> group
        is Edit.LayerInk -> group
        is Edit.LayerEntry -> group
        else -> 0L
    }

    internal fun applyForward(edit: Edit) {
        when (edit) {
            is Edit.Drawn -> redoInkAt(edit.page.strokes, edit.stroke, edit.position)
            is Edit.Erased -> edit.page.strokes.removeAll(edit.strokes)
            is Edit.ImageReplaced -> { edit.page.images[edit.at] = edit.after; clearImageSelection() }
            is Edit.ImageAdded -> edit.page.images += edit.image
            is Edit.ImageAddedInGroup -> edit.page.images += edit.image
            is Edit.ImageRemoved -> edit.page.images.remove(edit.image)
            is Edit.MaskAdded -> edit.page.masks += edit.mask
            is Edit.MaskRemoved -> edit.page.masks.remove(edit.mask)
            is Edit.Moved -> swapStrokes(edit.page, edit.before, edit.after)
            is Edit.PageInserted -> putPageBack(edit.page, edit.at)
            is Edit.PageRemoved -> takePageOut(edit.page)
            is Edit.PageMoved -> movePageObject(edit.page, edit.to)
            is Edit.PagePaper -> { edit.page.setPaper(edit.after); document.invalidateLayout() }
            is Edit.PageRotated -> turnPage(edit.page, edit.clockwise)
            is Edit.LayerInk -> applyLayerInk(edit, forward = true)
            is Edit.LayerEntry -> applyLayerEntry(edit, forward = true)
        }
    }

    /**
     * A page coming back after an autosave may have had its files swept away,
     * so its ink is written whole again rather than appended to what was there.
     */
    internal fun putPageBack(page: Page, at: Int) {
        page.savedOnDisk = 0
        document.pages.add(at.coerceIn(0, document.pages.size), page)
        document.invalidateLayout()
    }

    internal fun takePageOut(page: Page) {
        document.pages.remove(page)
        dry.dropStrokeIndex(page)
        document.invalidateLayout()
    }

    internal fun movePageObject(page: Page, to: Int) {
        document.pages.remove(page)
        document.pages.add(to.coerceIn(0, document.pages.size), page)
        document.invalidateLayout()
        currentPage = document.pages.indexOf(page)
    }

    internal fun applyInverse(edit: Edit) {
        when (edit) {
            is Edit.Drawn -> edit.page.strokes.remove(edit.stroke)
            is Edit.Erased -> restoreEraseOrder(edit.page.strokes, edit.strokes, edit.positions)
            is Edit.Moved -> swapStrokes(edit.page, edit.after, edit.before)
            is Edit.MaskAdded -> edit.page.masks.remove(edit.mask)
            is Edit.MaskRemoved ->
                edit.page.masks.add(edit.at.coerceIn(0, edit.page.masks.size), edit.mask)
            is Edit.ImageReplaced -> { edit.page.images[edit.at] = edit.before; clearImageSelection() }
            is Edit.ImageAdded -> edit.page.images.remove(edit.image)
            is Edit.ImageAddedInGroup -> edit.page.images.remove(edit.image)
            is Edit.ImageRemoved ->
                edit.page.images.add(edit.at.coerceIn(0, edit.page.images.size), edit.image)
            is Edit.PageInserted -> takePageOut(edit.page)
            is Edit.PageRemoved -> putPageBack(edit.page, edit.at)
            is Edit.PageMoved -> movePageObject(edit.page, edit.from)
            is Edit.PagePaper -> { edit.page.setPaper(edit.before); document.invalidateLayout() }
            is Edit.PageRotated -> turnPage(edit.page, !edit.clockwise)
            is Edit.LayerInk -> applyLayerInk(edit, forward = false)
            is Edit.LayerEntry -> applyLayerEntry(edit, forward = false)
        }
    }

    /**
     * History holds strokes - meshes and all - for as long as the note is open,
     * so a long session grew without bound. Drop the oldest entries, whole
     * groups at a time so one undo never restores half a gesture.
     */
    internal fun trimHistory() {
        if (undoStack.size <= MAX_UNDO_EDITS) return
        var cut = undoStack.size - MAX_UNDO_EDITS
        val group = undoStack[cut - 1].groupId()
        if (group != 0L) while (cut < undoStack.size && undoStack[cut].groupId() == group) cut++
        undoStack.subList(0, cut).clear()
    }

    internal fun afterEdit(vararg changed: Page) {
        trimHistory()
        inkCacheWorkGeneration++
        lastInkEditMillis = SystemClock.uptimeMillis()
        removeCallbacks(inkCacheRunnable)
        postDelayed(inkCacheRunnable, INK_CACHE_IDLE_MS)
        document.markEdited()
        if (changed.isNotEmpty()) Trace.beginSection(TRACE_LAYER_SETTLE)
        for (page in changed) {
            page.settleLayers(document.layers)
            page.dirty = true
            page.revision++
            page.renderState = RenderState.Dirty
        }
        if (changed.isNotEmpty()) Trace.endSection()
        dry.invalidate()
        document.notifyOtherCanvases(sharedInkChanged)
        onStrokesChanged?.invoke()
        // An undone erase puts back strokes built at whatever zoom they were
        // erased at, so history changes need a refine too.
        scheduleRefine(afterInk = true)
    }

    fun addPage(after: Int) {
        val template = document.pages.getOrNull(after)
        val page = Page(
            width = template?.width ?: Page.A4_WIDTH,
            height = template?.height ?: Page.A4_HEIGHT,
            // A new page is paper even in a PDF note; it is an insertion, not a
            // second copy of a PDF page.
            background = template?.background?.takeIf { it != PageBackground.PDF }
                ?: PageBackground.BLANK,
            templateId = template?.templateId,
        )
        insertPage(page, (after + 1).coerceIn(0, document.pages.size))
    }

    /**
     * Adds a page after [after], or at the end with [atEnd]: [width] by
     * [height] in page units (null keeps the size of the page it follows),
     * on [paper]. An endless paper starts at its own size, as when a page is
     * turned endless.
     */
    internal fun addPage(after: Int, width: Float?, height: Float?, paper: NewPagePaper, atEnd: Boolean): Int {
        val template = document.pages.getOrNull(after)
        val baseWidth = width ?: template?.width?.takeIf { template.background != PageBackground.INFINITE_ALL } ?: Page.A4_WIDTH
        val baseHeight = height ?: template?.height?.takeIf { !template.background.isEndless } ?: Page.A4_HEIGHT
        val (background, templateId) = when (paper) {
            NewPagePaper.Same -> (template?.background?.takeIf { it != PageBackground.PDF } ?: PageBackground.BLANK) to
                template?.templateId
            is NewPagePaper.Plain -> paper.background to null
            is NewPagePaper.Template -> PageBackground.CUSTOM to paper.id
        }
        val (w, h) = if (background.isEndless) endlessStartSize(background, baseWidth) else baseWidth to baseHeight
        val page = Page(width = w, height = h, background = background, templateId = templateId)
        val at = if (atEnd) document.pages.size else (after + 1).coerceIn(0, document.pages.size)
        insertPage(page, at)
        return at
    }

    internal fun insertPage(page: Page, at: Int) {
        putPageBack(page, at)
        recordPageEdit(Edit.PageInserted(page, at))
    }

    internal fun recordPageEdit(edit: Edit) {
        clearLassoSelection()
        undoStack += edit
        redoStack.clear()
        afterEdit(edit.page)
    }

    /** Reads a page's ink in now if it has not been yet. False when there is no way to. */
    internal fun ensureLoaded(page: Page): Boolean {
        if (page.loaded) return true
        val loader = pageLoader ?: return false
        val bucket = minOf(lodBucket(currentScale()), LOAD_TESSELLATION_SCALE)
        val epsilon = lodEpsilonFor(bucket)
        page.strokes.addAll(0, loader(page, epsilon))
        maskLoader?.let { page.masks.addAll(0, it(page, epsilon)) }
        page.savedOnDisk = if (page.dirty) 0 else page.strokes.size
        page.loaded = true
        page.settleLayers(document.layers)
        page.tessellatedFor = bucket
        return true
    }

    /**
     * Inserts a copy of page [index] right after it: paper, ink, tape and
     * pictures. Strokes are immutable, so the copy shares them; tape and
     * pictures carry per-page state and get their own objects.
     */
    fun duplicatePage(index: Int) {
        val source = document.pages.getOrNull(index) ?: return
        // Nothing of a page not read in yet is in memory to copy.
        if (!ensureLoaded(source)) return
        val copy = Page(
            width = source.width,
            height = source.height,
            background = source.background,
            templateId = source.templateId,
            pdfPageIndex = source.pdfPageIndex,
        )
        copy.strokes += source.strokes
        copy.hiddenStrokes += source.hiddenStrokes
        copy.masks += source.masks.map { PageMask(it.stroke) }
        copy.images += source.images.map {
            it.copy()
        }
        insertPage(copy, index + 1)
        scrollToPage(index + 1)
    }

    /**
     * Copies of the pages at [indices] with their ink read in, safe to hand to
     * another thread: their lists are their own.
     */
    fun snapshotPages(indices: List<Int>): List<Page> = indices.sorted().mapNotNull { index ->
        val page = document.pages.getOrNull(index) ?: return@mapNotNull null
        if (!ensureLoaded(page)) return@mapNotNull null
        Page(
            id = page.id, width = page.width, height = page.height, background = page.background,
            templateId = page.templateId, pdfPageIndex = page.pdfPageIndex, tocTitle = page.tocTitle,
            tocHighlighted = page.tocHighlighted, tocLevel = page.tocLevel, bookmarked = page.bookmarked,
            attachments = page.attachments.toMutableList(), attachmentsHidden = page.attachmentsHidden,
            links = page.links.toMutableMap(),
            images = page.images.map { it.copy() }.toMutableList(),
            masks = page.masks.map { PageMask(it.stroke) }.toMutableList(),
            strokes = page.strokes.toMutableList(),
            hiddenStrokes = page.hiddenStrokes.toMutableList(),
        )
    }

    /** Removes several pages, last first so each index still means what it did. */
    fun deletePages(indices: List<Int>) {
        for (index in indices.distinct().sortedDescending()) deletePage(index)
    }

    fun deletePage(index: Int) {
        if (document.pages.size <= 1 || index !in document.pages.indices) return
        val removed = document.pages[index]
        // Undo puts the page object back, so its ink has to be in it: autosave
        // deletes the files of a page that is no longer in the note.
        val keepable = ensureLoaded(removed)
        takePageOut(removed)
        if (keepable) {
            recordPageEdit(Edit.PageRemoved(removed, index))
        } else {
            // Nothing to put back, so drop history that would resurrect strokes onto nothing.
            undoStack.removeAll { it.page === removed }
            redoStack.removeAll { it.page === removed }
            afterEdit()
        }
    }

    fun setPageToc(index: Int, title: String?) {
        val page = document.pages.getOrNull(index) ?: return
        val normalized = title?.trim()?.takeIf { it.isNotEmpty() }
        if (page.tocTitle == normalized) return
        page.tocTitle = normalized
        if (normalized == null) page.tocHighlighted = false
        afterEdit()
    }

    fun setPageTocHighlighted(index: Int, highlighted: Boolean) {
        val page = document.pages.getOrNull(index) ?: return
        if (page.tocTitle == null || page.tocHighlighted == highlighted) return
        page.tocHighlighted = highlighted
        afterEdit()
    }

    fun setBackground(index: Int, background: PageBackground) {
        val page = document.pages.getOrNull(index) ?: return
        if (page.background == PageBackground.PDF) return
        val (width, height) = paperSizeFor(page, background)
        val template = if (background == PageBackground.CUSTOM) page.templateId else null
        changePaper(page, PaperState(background, template, height, width))
        if (background == PageBackground.INFINITE_ALL && page.background == PageBackground.INFINITE_ALL) fitWidth()
    }

    /**
     * The size page [page] takes with [background]: an endless page's start
     * (see [endlessStartSize]); a page that was endless back to a page's own
     * size; any other as it is.
     */
    internal fun paperSizeFor(page: Page, background: PageBackground): Pair<Float, Float> = when {
        background.isEndless -> if (page.background == background) page.width to page.height
            else endlessStartSize(background, if (page.background == PageBackground.INFINITE_ALL) Page.A4_WIDTH else page.width)
        page.background == PageBackground.INFINITE_ALL -> Page.A4_WIDTH to Page.A4_HEIGHT
        page.height > Page.A4_HEIGHT * 2f -> page.width to Page.A4_HEIGHT
        else -> page.width to page.height
    }

    /**
     * An endless page grows before the view reaches its end: down, and on a
     * sheet that runs every way also to the right, by [ENDLESS_GROWTH] pages
     * at a time once the view comes within a page of the edge. Nothing on it
     * moves; there is only more of it. Not an edit: no undo, but it is saved.
     */
    internal fun growEndlessPages() {
        if (width == 0 || height == 0) return
        val pages = document.pages
        if (pages.none { it.background.isEndless }) return
        layoutViewport(endlessProbe)
        screenToDocument.mapPoints(endlessProbe)
        val viewRight = maxOf(endlessProbe[0], endlessProbe[2])
        val viewTop = minOf(endlessProbe[1], endlessProbe[3])
        val viewBottom = maxOf(endlessProbe[1], endlessProbe[3])
        var grew = false
        for ((index, page) in pages.withIndex()) {
            if (!page.background.isEndless) continue
            val top = viewTop - document.topOf(index)
            val bottom = viewBottom - document.topOf(index)
            // Only on screen: a page grown while the view is past it would push
            // the pages after it away for as long as anyone tried to reach them.
            if (bottom <= 0f || top >= page.height) continue
            // Down only as the note's last page, for the same reason.
            if (index == pages.lastIndex && bottom > page.height - Page.A4_HEIGHT) {
                page.height += Page.A4_HEIGHT * ENDLESS_GROWTH
                grew = true
            }
            if (page.background == PageBackground.INFINITE_ALL) {
                val right = viewRight - document.leftOf(index)
                if (right > 0f && right > page.width - Page.A4_WIDTH) {
                    page.width += Page.A4_WIDTH * ENDLESS_GROWTH
                    grew = true
                }
            }
        }
        if (!grew) return
        document.invalidateLayout()
        document.markEdited()
        dry.invalidate()
        onStrokesChanged?.invoke()
    }

    internal val endlessProbe = FloatArray(4)

    internal fun changePaper(page: Page, after: PaperState) {
        val before = page.paper()
        if (before == after) return
        page.setPaper(after)
        document.invalidateLayout()
        recordPageEdit(Edit.PagePaper(page, before, after))
    }

    fun movePage(index: Int, delta: Int) {
        val to = index + delta
        if (index !in document.pages.indices || to !in document.pages.indices) return
        val page = document.pages[index]
        movePageObject(page, to)
        recordPageEdit(Edit.PageMoved(page, index, to))
        scrollToPage(to)
    }

    fun setPageTemplate(index: Int, templateId: String) {
        val page = document.pages.getOrNull(index) ?: return
        if (page.background == PageBackground.PDF) return
        changePaper(page, page.paper().copy(background = PageBackground.CUSTOM, templateId = templateId))
    }

    /** One template for every page that can take one; a single undo puts them all back. */
    /**
     * Gives page [index] - or every page that is not a PDF page, with [all] -
     * a new size in page units. Ink stays where it is on the paper. One undo.
     */
    fun setPageSize(index: Int, width: Float, height: Float, all: Boolean) {
        val targets = if (all) document.pages.filter { it.background != PageBackground.PDF }
            else listOfNotNull(document.pages.getOrNull(index)?.takeIf { it.background != PageBackground.PDF })
        val group = nextEditGroup++
        var changed = false
        for (page in targets) {
            val before = page.paper()
            val after = before.copy(width = width, height = height)
            if (before == after) continue
            page.setPaper(after)
            undoStack += Edit.PagePaper(page, before, after, group)
            changed = true
        }
        if (!changed) return
        clearLassoSelection()
        redoStack.clear()
        document.invalidateLayout()
        fitWidth()
        afterEdit(*targets.toTypedArray())
    }

    fun setBackgroundAll(background: PageBackground, templateId: String? = null) {
        val group = nextEditGroup++
        var changed = false
        for (page in document.pages) {
            if (page.background == PageBackground.PDF) continue
            val (width, height) = paperSizeFor(page, background)
            val before = page.paper()
            val after = PaperState(background, templateId, height, width)
            if (before == after) continue
            page.setPaper(after)
            undoStack += Edit.PagePaper(page, before, after, group)
            changed = true
        }
        if (!changed) return
        clearLassoSelection()
        redoStack.clear()
        document.invalidateLayout()
        afterEdit(*document.pages.toTypedArray())
    }

    /** Keeps [attachment] with page [index], and shows the page's tabs if they were put away. */
    fun addPageAttachment(index: Int, attachment: PageAttachment) {
        val page = document.pages.getOrNull(index) ?: return
        page.attachments += attachment
        document.hostOf(page).attachmentsHidden = false
        attachmentsChanged()
    }

    fun updatePageAttachment(index: Int, at: Int, attachment: PageAttachment) {
        val page = document.pages.getOrNull(index) ?: return
        if (at !in page.attachments.indices || page.attachments[at] == attachment) return
        page.attachments[at] = attachment
        attachmentsChanged()
    }

    fun removePageAttachment(index: Int, at: Int) {
        val page = document.pages.getOrNull(index) ?: return
        if (at !in page.attachments.indices) return
        page.attachments.removeAt(at)
        attachmentsChanged()
    }

    /**
     * Puts away page [index]'s attachments - its comments in the margin, the
     * practice pages beside it, any tabs - or brings them back. Nothing is
     * deleted either way.
     */
    fun setPageAttachmentsHidden(index: Int, hidden: Boolean) {
        val page = document.pages.getOrNull(index) ?: return
        // A practice page's attachments go with its host's.
        val host = document.hostOf(page)
        if (host.attachmentsHidden == hidden) return
        host.attachmentsHidden = hidden
        attachmentsChanged()
    }

    /** Whether page [index] has anything to put away: comments, tabs, or practice pages beside it. */
    fun hasAttachments(index: Int): Boolean = document.hasAttachments(index)

    /** Whether page [index]'s attachments, or its host's, are put away. */
    fun attachmentsHidden(index: Int): Boolean {
        val page = document.pages.getOrNull(index) ?: return false
        return document.hostOf(page).attachmentsHidden
    }

    /** A margin opened or closed, a practice page shown or put away: the column is laid out again. */
    internal fun attachmentsChanged() {
        document.invalidateLayout()
        memoLayouts.clear()
        afterEdit()
        onTransformChanged()
    }

    /**
     * Lays a blank practice page beside page [index] - beside its host, if it
     * is a practice page itself - after any it already has there, as the other
     * half of a spread for that page alone. Undone like any added page.
     * Returns where it went, or -1.
     */
    fun addSidePage(index: Int): Int {
        val page = document.pages.getOrNull(index) ?: return -1
        val hostId = page.besideOf ?: page.id
        val hostIndex = document.pages.indexOfFirst { it.id == hostId }.takeIf { it >= 0 } ?: return -1
        val host = document.pages[hostIndex]
        var at = hostIndex + 1
        while (at < document.pages.size && document.pages[at].besideOf == hostId) at++
        host.attachmentsHidden = false
        insertPage(Page(width = host.width, height = host.height, besideOf = hostId), at)
        memoLayouts.clear()
        onTransformChanged()
        return at
    }

    /** The page under a point in this view and the point on it, page-local; null off every page. */
    fun pagePointAt(viewX: Float, viewY: Float): Pair<Int, android.graphics.PointF>? {
        scratch[0] = viewX
        scratch[1] = viewY
        screenToDocument.mapPoints(scratch)
        val index = document.pageAt(scratch[0], scratch[1])
        if (index < 0) return null
        return index to android.graphics.PointF(scratch[0] - document.leftOf(index), scratch[1] - document.topOf(index))
    }

    /** A tab on a page's edge was tapped: the page and which of its attachments. */
    var onAttachmentTapped: ((pageIndex: Int, attachment: Int) -> Unit)? = null

    /**
     * The tab under a point on screen, as page and attachment, or null. The
     * tabs stand out from a page's right edge at a size fixed on screen, see
     * [attachmentTab].
     */
    internal fun attachmentTabAt(screenX: Float, screenY: Float): Pair<Int, Int>? {
        if (onAttachmentTapped == null) return null
        scratch[0] = screenX
        scratch[1] = screenY
        screenToDocument.mapPoints(scratch)
        val x = scratch[0]
        val y = scratch[1]
        val unit = resources.displayMetrics.density / currentScale().coerceAtLeast(0.001f)
        for (index in document.pagesIntersecting(y, y)) {
            val page = document.pages.getOrNull(index) ?: continue
            if (page.attachments.isEmpty() || document.hostOf(page).attachmentsHidden || !document.isShown(index)) continue
            val localX = x - document.leftOf(index)
            val localY = y - document.topOf(index)
            memosOf(index)?.let { memos ->
                memos.boxes.forEachIndexed { k, box -> if (box.contains(localX, localY)) return index to memos.indices[k] }
            }
            var tab = 0
            for (at in page.attachments.indices) {
                if (!hasTab(page.attachments[at])) continue
                attachmentTab(page, tab++, unit, tabRect)
                // A little more than the tab, for a fingertip.
                tabRect.inset(-ATTACHMENT_TAB_REACH_DP * unit, -ATTACHMENT_TAB_REACH_DP * unit)
                if (tabRect.contains(localX, localY)) return index to at
            }
        }
        return null
    }

    internal val tabRect = RectF()

    /** A page's comments as laid in its margin, in page units: each one's box, its words, and which attachment it is. */
    internal class MemoLayout(
        val stamp: List<PageAttachment>, val left: Float,
        val boxes: List<RectF>, val texts: List<StaticLayout>, val indices: IntArray,
    )

    internal val memoLayouts = java.util.WeakHashMap<Page, MemoLayout>()
    internal val memoText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = MEMO_TEXT
        color = MEMO_INK
    }

    /**
     * Page [index]'s comments in the margin past its row, as the word
     * processors set them: each box as near the height of what it points at
     * as the one above it allows, the words wrapped to the margin.
     */
    /**
     * Comments have a margin only down the column: pages side by side or in a
     * grid have none to spare, and there a comment is a tab on its page's edge.
     */
    internal fun commentsInMargin() = document.layoutMode == PageLayoutMode.VERTICAL

    internal fun hasTab(attachment: PageAttachment) =
        attachment.kind == PageAttachment.Kind.PAGE || !commentsInMargin()

    internal fun memosOf(index: Int): MemoLayout? {
        if (!commentsInMargin()) return null
        val page = document.pages.getOrNull(index) ?: return null
        if (document.hostOf(page).attachmentsHidden || !document.isShown(index)) return null
        if (page.attachments.none { it.kind == PageAttachment.Kind.COMMENT }) return null
        val left = document.memoLeftOf(index)
        memoLayouts[page]?.takeIf { it.stamp == page.attachments && it.left == left }?.let { return it }
        val comments = page.attachments.withIndex()
            .filter { it.value.kind == PageAttachment.Kind.COMMENT }
            .sortedBy { if (it.value.anchored) it.value.y else -1f }
        val boxes = ArrayList<RectF>(comments.size)
        val texts = ArrayList<StaticLayout>(comments.size)
        var floor = MEMO_TOP
        for ((_, comment) in comments) {
            val words = listOf(comment.text, comment.url).filter { it.isNotBlank() }.joinToString("\n")
            val inner = (Document.MEMO_COLUMN - 2 * MEMO_PAD).toInt()
            val text = StaticLayout.Builder.obtain(words, 0, words.length, memoText, inner)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).setMaxLines(MEMO_MAX_LINES)
                .setEllipsize(android.text.TextUtils.TruncateAt.END).build()
            val wanted = if (comment.anchored) comment.y - MEMO_PAD - memoText.textSize * 0.6f else floor
            val top = maxOf(wanted, floor)
            val box = RectF(left, top, left + Document.MEMO_COLUMN, top + text.height + 2 * MEMO_PAD)
            boxes += box
            texts += text
            floor = box.bottom + MEMO_GAP
        }
        return MemoLayout(page.attachments.toList(), left, boxes, texts, comments.map { it.index }.toIntArray())
            .also { memoLayouts[page] = it }
    }

    /** Opens the attachment whose tab is under a pen or a tap. True when there was one. */
    internal fun openAttachmentAt(screenX: Float, screenY: Float): Boolean {
        val (page, at) = attachmentTabAt(screenX, screenY) ?: return false
        onAttachmentTapped?.invoke(page, at)
        performClick()
        return true
    }

    internal fun attachmentTap(event: MotionEvent): Boolean {
        val duration = System.currentTimeMillis() - gestureStartTime
        if (gestureMaxPointers != 1 || duration >= TAP_MAX_MS || gestureMoved >= TAP_SLOP_PX) return false
        return openAttachmentAt(event.x, event.y)
    }

    fun setPageBookmarked(index: Int, bookmarked: Boolean) {
        val page = document.pages.getOrNull(index) ?: return
        if (page.bookmarked == bookmarked) return
        page.bookmarked = bookmarked
        afterEdit()
    }

    /** Moves an outline entry in or out one level, never deeper than one below the entry above it. */
    fun setPageTocLevel(index: Int, level: Int) {
        val page = document.pages.getOrNull(index) ?: return
        if (page.tocTitle == null) return
        val above = document.pages.subList(0, index).lastOrNull { it.tocTitle != null }
        val clamped = level.coerceIn(0, (above?.tocLevel ?: -1) + 1)
        if (page.tocLevel == clamped) return
        page.tocLevel = clamped
        afterEdit()
    }

    /**
     * Turns a page a quarter. PDF pages are left alone: the PDF draws itself
     * the way it was printed, and ink turned over it would no longer line up.
     */
    fun rotatePage(index: Int, clockwise: Boolean) {
        val page = document.pages.getOrNull(index) ?: return
        if (page.background == PageBackground.PDF || page.pdfPageIndex >= 0) return
        if (!ensureLoaded(page)) return
        clearLassoSelection()
        clearImageSelection()
        turnPage(page, clockwise)
        recordPageEdit(Edit.PageRotated(page, clockwise))
        scrollToPage(document.pages.indexOf(page))
    }

    fun canRotatePage(index: Int): Boolean =
        document.pages.getOrNull(index)?.let { it.background != PageBackground.PDF && it.pdfPageIndex < 0 } == true

    /**
     * Turns everything on [page] - and every stroke history still holds for it -
     * so undoing an erase made before the turn puts the ink back where it now belongs.
     * Pictures keep their own orientation; only where they sit turns.
     */
    internal fun turnPage(page: Page, clockwise: Boolean) {
        val w = page.width
        val h = page.height
        fun turn(x: Float, y: Float, out: FloatArray) {
            if (clockwise) { out[0] = h - y; out[1] = x } else { out[0] = y; out[1] = w - x }
        }
        val replacements = IdentityHashMap<Stroke, Stroke>()
        fun turned(stroke: Stroke): Stroke =
            replacements.getOrPut(stroke) { mapInputs(stroke, map = ::turn).also { StrokeTags.carry(stroke, it) } }
        for (i in page.strokes.indices) page.strokes[i] = turned(page.strokes[i])
        // Ink on hidden layers turns too, or showing the layer brings it back sideways.
        for (i in page.hiddenStrokes.indices) page.hiddenStrokes[i] = turned(page.hiddenStrokes[i])
        val masks = Collections.newSetFromMap(IdentityHashMap<PageMask, Boolean>())
        val images = Collections.newSetFromMap(IdentityHashMap<PageImage, Boolean>())
        masks += page.masks
        images += page.images
        for (edit in undoStack + redoStack) {
            if (edit.page !== page) continue
            when (edit) {
                is Edit.Drawn -> turned(edit.stroke)
                is Edit.Erased -> edit.strokes.forEach { turned(it) }
                is Edit.LayerInk -> edit.strokes.forEach { turned(it) }
                is Edit.Moved -> { edit.before.forEach { turned(it) }; edit.after.forEach { turned(it) } }
                is Edit.MaskAdded -> masks += edit.mask
                is Edit.MaskRemoved -> masks += edit.mask
                is Edit.ImageAdded -> images += edit.image
                is Edit.ImageAddedInGroup -> images += edit.image
                is Edit.ImageRemoved -> images += edit.image
                is Edit.ImageReplaced -> { images += edit.before; images += edit.after }
                else -> Unit
            }
        }
        for (mask in masks) mask.stroke = turned(mask.stroke)
        val center = FloatArray(2)
        for (image in images) {
            turn(image.x + image.width / 2f, image.y + image.height / 2f, center)
            image.x = center[0] - image.width / 2f
            image.y = center[1] - image.height / 2f
        }
        remapHistory(replacements)
        page.savedOnDisk = 0
        page.width = h
        page.height = w
        page.tessellatedFor = 0f
        dry.dropStrokeIndex(page)
        document.invalidateLayout()
    }

    fun currentPageIndex(): Int = currentPage

    fun strokeCount(): Int = document.pages.sumOf { it.strokes.size }

    fun debugPerformanceReport(): String {
        if (latency.enabled) {
            val allocated = Debug.getRuntimeStat("art.gc.bytes-allocated")?.toLongOrNull() ?: -1L
            val collections = Debug.getRuntimeStat("art.gc.gc-count")?.toLongOrNull() ?: -1L
            latency.addRuntimeSample(allocated, collections, System.nanoTime())
        }
        return latency.render(strokeCount()) + "\n" + WorkStats.render() +
            "\ntiles deferred ${WorkStats.tilesDeferred.get()} · save pages reused ${WorkStats.savePagesReused.get()}"
    }

    fun currentScale(): Float {
        documentToScreen.getValues(matrixValues)
        return matrixValues[Matrix.MSCALE_X]
    }

    /** Fired whenever the page moves under the view: what a minimap needs to follow. */
    var onViewportChanged: (() -> Unit)? = null

    internal fun onTransformChanged() {
        viewportRenderGeneration++
        clampTransform()
        // Mapping has to be current at once: the next touch or pen down
        // is placed with it.
        documentToScreen.invert(screenToDocument)
        // Input can arrive several times inside one display interval. Ask for
        // one paint on the next vsync instead of repeatedly invalidating now.
        dry.postInvalidateOnAnimation()
        // The rest only has to be right once per frame. While fingers or a
        // fling move the page it runs from the frame itself, once, however
        // many samples came in since; a jump from code still runs it now.
        if (viewportInteracting || flinging) {
            if (!viewportFramePosted) {
                viewportFramePosted = true
                postOnAnimation(viewportFrame)
            }
            return
        }
        removeCallbacks(viewportFrame)
        viewportFramePosted = false
        afterTransform()
    }

    /** Everything a new viewport means beyond its matrix, at most once a frame while it moves. */
    internal fun afterTransform() {
        growEndlessPages()
        onViewportChanged?.invoke()
        if (hasLassoSelection()) onLassoScreenMoved?.invoke()
        updateCurrentPage()
        if (!pdfPriorityInitialized && pdf != null) {
            pdfPriorityInitialized = true
            prioritizePdf(0)
        }
        // A pinch is not a stop. Replacing these delayed jobs for every touch
        // sample used to add queue churn precisely while zoom frames were due.
        if (!zooming) {
            scheduleStoppedPrefetch()
        }
        reportZoom()
        // New pages need their stored ink even while the viewport is moving.
        // Detail rebuilding still waits for the movement to settle.
        if (!holdingDetail() || anyVisibleUnloaded()) scheduleRefine()
    }

    internal fun reportZoom(force: Boolean = false) {
        if (fitScale <= 0f) return
        val zoom = currentScale() / fitScale
        // The canvas remains fully event-driven. Only the toolbar label is
        // capped at 30Hz during a pinch, avoiding a full Compose state update
        // for 120-240Hz touch streams.
        val now = System.nanoTime()
        if (!force && zooming && now - lastZoomReportNanos < ZOOM_REPORT_INTERVAL_NS) return
        // A percent point of slack: the fling settles by thousandths and there
        // is no reading to be had from those.
        if (force || abs(zoom - reportedZoom) > 0.005f) {
            reportedZoom = zoom
            lastZoomReportNanos = now
            onZoomChanged?.invoke(zoom)
        }
    }

    /** Keeps the document from being flung off into empty space. */
    internal fun clampTransform() {
        if (width == 0 || height == 0) return
        val scale = currentScale()
        val docWidth = document.widestPage() * scale
        val docHeight = document.totalHeight() * scale
        documentToScreen.getValues(matrixValues)
        var x = matrixValues[Matrix.MTRANS_X]
        var y = matrixValues[Matrix.MTRANS_Y]

        // 0.8 of a note's width of slack past either side, so the edge of the
        // page can be brought to the middle of the screen to write on.
        // With the whiteboard on, as much as its margin says - near nothing
        // keeps the page from sliding sideways at all.
        val slack = if (keepPageAcross) 0f
            else document.fitWidth() * scale * (if (whiteboard) boardMargin else 0.8f)
        val centred = (width - docWidth) / 2f
        x = x.coerceIn(minOf(width - docWidth, centred) - slack, maxOf(0f, centred) + slack)
        y = if (docHeight <= height) {
            (height - docHeight) / 2f
        } else {
            // Half a screen of overscroll at each end, so the last page is
            // reachable without fighting the edge.
            y.coerceIn(height - docHeight - height / 2f, height / 2f)
        }
        // At the far end, a pull further on is asking for another page.
        atDocumentEnd = if (document.layoutMode == PageLayoutMode.HORIZONTAL) {
            docWidth > width && x <= width - docWidth + 1f
        } else {
            docHeight <= height || y <= height - docHeight - height / 2f + 1f
        }

        matrixValues[Matrix.MTRANS_X] = x
        matrixValues[Matrix.MTRANS_Y] = y
        documentToScreen.setValues(matrixValues)
    }

    internal fun updateCurrentPage() {
        pageProbe[0] = width / 2f
        pageProbe[1] = height / 2f
        screenToDocument.mapPoints(pageProbe)
        val index = document.pageAt(pageProbe[0], pageProbe[1]).takeIf { it >= 0 }
            ?: document.nearestPage(pageProbe[0], pageProbe[1]).coerceAtLeast(0)
        if (index != currentPage) {
            lastPageDirection = if (index > currentPage) 1 else -1
            currentPage = index
            // Back at the page a jump was made from, by scrolling: nothing left to go back to.
            if (linkBackStack.lastOrNull() == index) {
                linkBackStack.removeAt(linkBackStack.lastIndex)
                onLinkBackChanged?.invoke(linkBackStack.isNotEmpty())
            }
            val fast = flinging || viewportSpeedPxPerSecond > FAST_VIEWPORT_PX_PER_SECOND
            prioritizePdf(movingPdfRadius(fast, InteractionGovernor.thermalStatus))
            onCurrentPageChanged?.invoke(index)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = inLayoutFrame(event) { onTouchEventInLayout(it) }

    internal fun onTouchEventInLayout(event: MotionEvent): Boolean {
        // Samsung reports a touch made with the S Pen side button held through
        // its own action codes instead of DOWN/MOVE/UP with a button state, so
        // without this the barrel-button eraser never sees a single event.
        val sideButtonAction = samsungSidePenAction(event.actionMasked)
            ?: run {
                // Normally turned into standard actions by the activity
                // already, which marks the gesture as the button's.
                // Replayed input has no hardware button; an earlier S Pen gesture can leave this mark set.
                samsungSideButton = !dispatchingBenchmark && SamsungSidePen.gesture
                return onTouch(event)
            }
        samsungSideButton = true
        val normalized = MotionEvent.obtain(event)
        normalized.action = sideButtonAction
        return try { onTouch(normalized) } finally { normalized.recycle() }
    }

    /** True while the gesture in progress came in as Samsung's side-button actions. */
    internal var samsungSideButton = false

    /** A finger or pen came down on the page; see [onTouch]. */
    var onTouchDown: (() -> Unit)? = null

    /** Whether a keyboard with keys is attached and open, for the shortcuts. */
    internal fun hasKeysKeyboard(): Boolean = resources.configuration.let {
        it.keyboard != android.content.res.Configuration.KEYBOARD_NOKEYS &&
            it.hardKeyboardHidden == android.content.res.Configuration.HARDKEYBOARDHIDDEN_NO
    }

    internal fun onTouch(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            // Whatever text field had the keyboard lets it go, for good: taking
            // focus from it here and handing focus back to the bar later let
            // the bar's side bring that field - and the keyboard - straight
            // back, so the keyboard flickered up and down between touches.
            onTouchDown?.invoke()
            // Keyboard shortcuts need focus, and only a keyboard with keys needs them.
            if (!isFocused && hasKeysKeyboard()) requestFocus()
        }
        if (activeStylusPointer == null && eyedropper.onTouch(event)) return true
        val stylus = event.getToolType(event.actionIndex) == MotionEvent.TOOL_TYPE_STYLUS
        // A pen landing while fingers still hold the page: the pen wins, and
        // the rest of that hand's events go the pen's way, so the finger
        // gesture would never see its own lift.
        if (stylus && viewportInteracting && (event.actionMasked == MotionEvent.ACTION_DOWN ||
                event.actionMasked == MotionEvent.ACTION_POINTER_DOWN)) {
            endFingerGestureForPen()
        }
        if (!stylus && activeStylusPointer == null) {
            // A finger set to write takes the pen's path, until a second finger says otherwise.
            if (oneFinger == FINGER_DRAW && event.actionMasked == MotionEvent.ACTION_DOWN) {
                fingerDrawing = true
                return onStylus(event)
            }
            return onFingers(event)
        }
        if (fingerDrawing && !stylus && event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            // Two fingers are for moving the page: drop the line and start a pan.
            fingerDrawing = false
            val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
            val down = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_DOWN }
            try {
                onStylus(cancel)
                onFingers(down)
            } finally {
                cancel.recycle()
                down.recycle()
            }
            return onFingers(event)
        }
        if (fingerDrawing && (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL)) {
            fingerDrawing = false
        }
        // The pen's frame for the system's performance hint: one move's handling.
        val timed = boost.active && event.actionMasked == MotionEvent.ACTION_MOVE
        val startedNanos = if (timed) System.nanoTime() else 0L
        if (!latencyMonitoringEnabled) {
            if (!timed) return onStylus(event)
            return try { onStylus(event) } finally { boost.report(System.nanoTime() - startedNanos) }
        }
        Trace.beginSection(when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> TRACE_STYLUS_DOWN
            MotionEvent.ACTION_MOVE -> TRACE_STYLUS_MOVE
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> TRACE_STYLUS_UP
            else -> TRACE_STYLUS_OTHER
        })
        return try { onStylus(event) } finally {
            Trace.endSection()
            if (timed) boost.report(System.nanoTime() - startedNanos)
            // Every pen move - ink, eraser, lasso - from its newest sample's
            // timestamp, so a queue backing up behind a long frame shows too.
            if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                latency.record(PerformanceMetric.INPUT_HANDLED, System.nanoTime() - event.eventTime * 1_000_000L)
            }
        }
    }

    override fun onHoverEvent(event: MotionEvent): Boolean = inLayoutFrame(event) { onHoverInLayout(it) }

    internal fun superOnHoverEvent(event: MotionEvent): Boolean = super.onHoverEvent(event)

    /** Whether the stroke in progress has real pen pressure; see [reportsRealPressure]. */
    internal var strokePressureReal = true

    /** The pen in hand has its pressure switched off: every sample is drawn at one pressure. */
    var flatPressure = false
    internal var pressureAxisDevice = Int.MIN_VALUE
    internal var pressureAxisKnown: Boolean? = null

    internal var curvePointerProperties = emptyArray<MotionEvent.PointerProperties>()
    internal var curvePointerCoordinates = emptyArray<MotionEvent.PointerCoords>()
    // ---- inertia ------------------------------------------------------------

    internal fun trackVelocity(event: MotionEvent) {
        val tracker = velocityTracker ?: VelocityTracker.obtain().also { velocityTracker = it }
        tracker.addMovement(event)
    }

    internal fun releaseVelocity() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    // ---- the Lab's benchmark (see LabBenchmark.kt) ------------------------------

    /**
     * Set while the Lab's benchmark replays strokes: they are kept from being
     * read as a hold, a circle to select with, a scribble to erase with or a
     * shape, so the page gets the ink it was sent and loses none of its own.
     */
    internal val benchmarkInk = BenchmarkInk<Page, Stroke>()
    internal val benchWriting: Boolean get() = benchmarkInk.active
    internal val benchmarkStrokeCount: Int get() = benchmarkInk.size
    internal val benchmarkCommitsPending: Boolean get() = wetStarts.values.any { it.benchmarkSession != 0L }
    internal var dispatchingBenchmark = false

    internal fun beginBenchmarkInk(): Boolean {
        if (disposed || benchWriting || activeStylusPointer != null || pendingStrokeCommits.isNotEmpty() ||
            wet.hasUnfinishedStrokes() || document.pages.getOrNull(currentPage)?.loaded != true ||
            readMode || lassoMode || captureMode || imageMode || maskMode || shapeKind != null ||
            !(tool.isFreehandPen() || tool == Tool.HIGHLIGHTER)) return false
        clearLassoSelection()
        benchmarkInk.begin()
        return true
    }

    internal fun endBenchmarkInk() {
        benchmarkInk.end()
        dry.invalidate()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (benchWriting && !dispatchingBenchmark) return true
        return super.dispatchTouchEvent(event)
    }

    internal fun dispatchBenchmarkEvent(event: MotionEvent): Boolean {
        if (!benchWriting) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN && (readMode || lassoMode || captureMode ||
            imageMode || maskMode || shapeKind != null || !(tool.isFreehandPen() || tool == Tool.HIGHLIGHTER))) return false
        dispatchingBenchmark = true
        return try { dispatchTouchEvent(event) } finally { dispatchingBenchmark = false }
    }

    internal fun stopBenchmarkGlide() = stopFling(resumeDetail = false)

    /** Whether the page is still gliding. */
    internal val gliding: Boolean get() = flinging

    /** Lets the page go at [velocityY] pixels a second, exactly as a flick does. */
    internal fun benchFling(velocityY: Float) {
        stopFling(resumeDetail = false)
        flingVx = 0f
        flingVy = velocityY
        flingLastNanos = 0L
        onViewportInteractionChanged?.invoke(true)
        flinging = true
        holdMoving()
        Choreographer.getInstance().postFrameCallback(flingStep)
    }

    internal fun startFling() {
        val tracker = velocityTracker ?: return
        // Pinching ends with the fingers moving in opposite directions, which
        // averages into a velocity that has nothing to do with a flick.
        if (scaleDetector.isInProgress) return
        tracker.computeCurrentVelocity(1000, MAX_FLING_VELOCITY)
        val multiplier = viewportPanMultiplier.coerceIn(0.5f, 3f)
        val vx = tracker.xVelocity * multiplier
        val vy = tracker.yVelocity * multiplier
        if (hypot(vx, vy) < MIN_FLING_VELOCITY) return
        flingVx = vx
        flingVy = vy
        // Frame times from here on; the first frame steps one whole frame
        // (see [flingStepSeconds]).
        flingLastNanos = 0L
        if (!flinging) {
            flinging = true
            holdMoving()
            Choreographer.getInstance().postFrameCallback(flingStep)
        }
    }

    /**
     * Ends a fling, if there is one. Any touch or pen landing calls this
     * first: a new contact always wins over the glide.
     */
    internal fun stopFling(resumeDetail: Boolean = true) {
        val wasFlinging = flinging
        flinging = false
        Choreographer.getInstance().removeFrameCallback(flingStep)
        if (!wasFlinging) return
        // Only a fling ending says the page has come to rest; a finger that
        // owns it now says otherwise straight after.
        if (!viewportInteracting) {
            releaseMoving()
            onViewportInteractionChanged?.invoke(false)
        }
        if (resumeDetail && !viewportInteracting) resumeViewportDetail()
    }

    /**
     * One fling frame, moved by the vsync time rather than by when the
     * callback happened to run: frames that start a little late or early
     * still move the page by even steps, which is what reads as smooth at
     * 60Hz. The step after a long frame is clamped (see [flingDt]).
     */
    internal val flingStep = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!flinging || disposed) return
            val dt = flingStepSeconds(frameTimeNanos, flingLastNanos, displayHz)
            flingLastNanos = frameTimeNanos

            documentToScreen.getValues(matrixValues)
            val beforeX = matrixValues[Matrix.MTRANS_X]
            val beforeY = matrixValues[Matrix.MTRANS_Y]
            val stepX = flingDistance(flingVx, dt, FLING_FRICTION)
            val stepY = flingDistance(flingVy, dt, FLING_FRICTION)
            documentToScreen.postTranslate(stepX, stepY)
            onTransformChanged()

            // Exponential decay rather than a fixed per-frame factor, so the
            // glide feels the same whether the display is at 60Hz or 120Hz.
            flingVx = flingVelocityAfter(flingVx, dt, FLING_FRICTION)
            flingVy = flingVelocityAfter(flingVy, dt, FLING_FRICTION)

            documentToScreen.getValues(matrixValues)
            val movedX = matrixValues[Matrix.MTRANS_X] - beforeX
            val movedY = matrixValues[Matrix.MTRANS_Y] - beforeY
            // An axis held at the document's edge has spent its speed. Kept,
            // it pressed against the clamp for the rest of the glide while
            // the other axis crawled, a frame drawn each time for nothing.
            if (flingAxisBlocked(stepX, movedX)) flingVx = 0f
            if (flingAxisBlocked(stepY, movedY)) flingVy = 0f
            if (hypot(flingVx, flingVy) < MIN_FLING_VELOCITY || (dt > 0f && abs(movedX) + abs(movedY) < 0.05f)) {
                stopFling()
                return
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    internal fun leavingIndex(event: MotionEvent): Int =
        if (event.actionMasked == MotionEvent.ACTION_POINTER_UP) event.actionIndex else -1

    internal val focus = FloatArray(2)
    internal val rawFocus = FloatArray(2)
    internal val scratch = FloatArray(2)

    /** Each finger's angle about the hand's centre, in screen terms, for the next [trackNoteTurn]. */
    internal fun recordFingerAngles(event: MotionEvent) {
        val screen = screenEvent ?: event
        val count = min(screen.pointerCount, MAX_TURN_POINTERS)
        handCentre(screen)
        for (i in 0 until count) {
            fingerAngleIds[i] = screen.getPointerId(i)
            fingerAngles[i] = atan2(screen.getY(i) - handCentre[1], screen.getX(i) - handCentre[0])
        }
        fingerAngleCount = count
    }

    internal val handCentre = FloatArray(2)

    /** The fingers' centre, in the screen's frame - the turn is measured there, not in the turning one. */
    internal fun handCentre(screen: MotionEvent) {
        var x = 0f
        var y = 0f
        for (i in 0 until screen.pointerCount) {
            x += screen.getX(i)
            y += screen.getY(i)
        }
        handCentre[0] = x / screen.pointerCount
        handCentre[1] = y / screen.pointerCount
    }

    /**
     * How far the fingers turned about their centre since the last sample,
     * passed on as a turn of the note once it is clearly a turn and not a
     * slide: [ROTATE_START_DEGREES] of it before anything moves. Raw screen
     * coordinates, because the view itself is what is turning. True while
     * the gesture is a turn.
     */
    internal fun trackNoteTurn(event: MotionEvent): Boolean {
        val handler = onRotateNote ?: return false
        if (fingerAngleCount == 0) return rotating3f
        val screen = screenEvent ?: event
        handCentre(screen)
        var sum = 0f
        var counted = 0
        for (i in 0 until min(screen.pointerCount, MAX_TURN_POINTERS)) {
            val dx = screen.getX(i) - handCentre[0]
            val dy = screen.getY(i) - handCentre[1]
            // A finger near the centre swings wildly for no turn at all.
            if (hypot(dx, dy) < MIN_SPREAD_PX) continue
            val id = screen.getPointerId(i)
            var before = -1
            for (j in 0 until fingerAngleCount) if (fingerAngleIds[j] == id) { before = j; break }
            if (before < 0) continue
            var delta = atan2(dy, dx) - fingerAngles[before]
            if (delta > PI_F) delta -= 2f * PI_F
            if (delta < -PI_F) delta += 2f * PI_F
            sum += delta
            counted++
        }
        if (counted == 0) return rotating3f
        val turn = Math.toDegrees((sum / counted).toDouble()).toFloat()
        if (!rotating3f) {
            if (opened3fThisGesture || closed3fThisGesture) return false
            turn3fSoFar += turn
            if (abs(turn3fSoFar) < ROTATE_START_DEGREES) return false
            rotating3f = true
            turnedThisGesture = true
            handler(turn3fSoFar)
            return true
        }
        handler(turn)
        return true
    }

    internal fun endNoteTurn() {
        if (!rotating3f) return
        rotating3f = false
        turn3fSoFar = 0f
        onRotateNoteEnd?.invoke()
    }

    internal fun rawFingerFocus(turned: MotionEvent): FloatArray {
        // Raw from the touch as it came: the turned copy's raw is in the layout frame.
        val event = screenEvent ?: turned
        var x = 0f
        var y = 0f
        for (i in 0 until event.pointerCount) {
            x += event.getRawX(i)
            y += event.getRawY(i)
        }
        rawFocus[0] = x / event.pointerCount
        rawFocus[1] = y / event.pointerCount
        return rawFocus
    }

    internal fun focusOf(event: MotionEvent, skipPointerIndex: Int): FloatArray {
        var x = 0f
        var y = 0f
        var n = 0
        for (i in 0 until event.pointerCount) {
            if (i == skipPointerIndex) continue
            x += event.getX(i)
            y += event.getY(i)
            n++
        }
        focus[0] = if (n == 0) 0f else x / n
        focus[1] = if (n == 0) 0f else y / n
        return focus
    }

    /**
     * The desk round the pages as a whiteboard: ink and the eraser work on
     * it, the ink is kept with the note (see Document.board) and never goes
     * into a PDF. Off, the desk takes nothing, as before.
     */
    var whiteboard: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            clampTransform()
            dry.invalidate()
        }

    /**
     * How far past the pages the whiteboard reaches either side, in note
     * widths: how far the page can be slid sideways. Dragged at the desk's
     * edge from the note (see the host); near 0 it barely moves.
     */
    var boardMargin: Float = 0.8f
        set(value) {
            val clean = value.coerceIn(BOARD_MARGIN_MIN, BOARD_MARGIN_MAX)
            if (field == clean) return
            field = clean
            clampTransform()
            dry.invalidate()
        }

    /** The page's width on screen, for turning a drag into [boardMargin]. */
    fun noteWidthOnScreen(): Float = document.fitWidth() * currentScale()

    /** Whether a pen down off the pages writes on the whiteboard: ink or the eraser, nothing else. */
    /** Whether the pen coming down now starts a lasso: the lasso tool, or the barrel button set to it. */
    internal fun lassoStartsHere(event: MotionEvent, contactErases: Boolean): Boolean {
        if (lassoMode && !contactErases) return true
        val buttonHeld = samsungSideButton || (event.getToolType(event.actionIndex) != MotionEvent.TOOL_TYPE_ERASER &&
            event.isEraserGesture())
        return buttonHeld && penButton == PEN_BUTTON_LASSO
    }

    internal fun boardTakes(event: MotionEvent): Boolean {
        // Off the pages takes what the pages take - ink, tape, the lasso, shapes, a capture, text
        // boxes - and a hand on a picture or text box already put there. A picture is still put
        // on a page: it comes in at a page's middle.
        if (!whiteboard || readMode) return false
        if (imageMode) return textMode || document.board.images.isNotEmpty()
        if (lassoMode || captureMode || maskMode) return true
        if (shapeKind == ShapeKind.CHECKBOX) return false
        if (shapeKind != null) return true
        val eraserGesture = event.isEraserGesture() || samsungSideButton
        return eraserGesture || tool == Tool.ERASER || tool.isFreehandPen() || tool == Tool.HIGHLIGHTER
    }

    /** The whiteboard's strokes whose box meets the given one, in document units. */
    internal var boardIndex = StrokeGrid(boundedPage = false)

    internal fun prebuildBoardIndex(expected: Document) {
        val board = expected.board
        if (board.strokes.size < NativeBoundsTree.MIN_STROKES) return
        val revision = board.revision
        val snapshot = board.strokes.toList()
        runCatching { refiner.execute {
            if (disposed) return@execute
            val grid = StrokeGrid(boundedPage = false).also { it.prebuild(snapshot) }
            post {
                if (!disposed && document === expected && board.revision == revision && grid.adopt(board)) boardIndex = grid
            }
        } }
    }

    internal fun boardStrokesIn(left: Float, top: Float, right: Float, bottom: Float): List<Stroke> =
        boardIndex.visible(document.board, left, top, right, bottom)

    /** Index of the page under a pointer, or -1 in the gap between pages. */
    internal fun pageUnder(event: MotionEvent, pointerIndex: Int): Int {
        scratch[0] = event.getX(pointerIndex)
        scratch[1] = event.getY(pointerIndex)
        screenToDocument.mapPoints(scratch)
        return document.pageAt(scratch[0], scratch[1])
    }

    /**
     * The paper and the committed ink, for a glass backdrop to record - and
     * nothing else. Recording the whole view took its wet-ink SurfaceViews
     * along, and a SurfaceView sits wherever it was drawn last in a frame: the
     * glass bars draw their recording again, shifted and a little scaled, so
     * while the pen was down the wet ink showed there instead of under the
     * pen, and only the committed stroke, drawn by the page, landed where it
     * was written.
     */
    fun drawBackdrop(canvas: Canvas) {
        if (!canvas.isHardwareAccelerated) return
        val node = dry.holdForBackdrop() ?: return
        canvas.drawRenderNode(node)
    }

    /**
     * The page at [index], or the whiteboard for [BOARD_INDEX]: what the lasso,
     * shapes, tape and capture work on, so each works off the pages as on them.
     */
    internal fun pageOf(index: Int): Page? = if (index == BOARD_INDEX) document.board else document.pages.getOrNull(index)

    internal fun screenToPage(index: Int): Matrix {
        strokeTransform.set(screenToDocument)
        strokeTransform.postTranslate(-document.leftOf(index), -document.topOf(index))
        return strokeTransform
    }

    internal fun currentBrush(): Brush {
        val brushTool = if (tool.isFreehandPen() && !tool.isDabbed()) {
            when (dottedPattern) {
                1 -> Tool.DOTTED
                2 -> Tool.DASHED
                3 -> Tool.DASH_DOT
                else -> tool
            }
        } else tool
        // The bucketed zoom, the same one refineVisiblePages asks for. At the
        // raw zoom a new stroke's epsilon differed from what the refine wanted
        // at most zooms, so every stroke was rebuilt and its page re-recorded
        // just after the pen lifted - a visible hitch for broad pencil strokes.
        val epsilon = if (brushTool.isDabbed()) dabEpsilon(strokeWidth)
            else strokeEpsilon(strokeWidth, epsilonFor(tessellationBucket(currentScale())))
        // A nib's angle, or the pencil's density, which is saved in the same place.
        val nib = when {
            brushTool.hasNib() -> nibAngle
            brushTool == Tool.PENCIL -> pencilDensity?.takeIf { it != GRAPHITE_DENSITY_DEFAULT }
            else -> null
        } ?: Tool.NO_NIB
        cachedBrush?.takeIf {
            cachedBrushTool == brushTool &&
                cachedBrushColor == colorArgb &&
                cachedBrushSize == strokeWidth &&
                cachedBrushEpsilon == epsilon &&
                cachedBrushPattern == dottedPattern &&
                cachedBrushNib == nib
        }?.let { return it }
        // Not the last one: perhaps one of the last few - a pen and a highlighter
        // taken in turn, or the zoom that was in use a moment ago.
        val key = BrushKey(brushTool.ordinal, colorArgb, strokeWidth, epsilon, dottedPattern, nib)
        return recentBrushes.getOrPut(key) {
            Brush.createWithColorIntArgb(
                family = brushTool.brushFamily(nib.takeIf { it != Tool.NO_NIB }),
                // Alpha included: a highlighter is a saved pen that happens to be
                // translucent and wide, not a tool with its own hidden rules.
                colorIntArgb = colorArgb,
                // Sizes are page units, so a stroke keeps its size on the page and
                // zooming magnifies it like everything else on the paper.
                size = strokeWidth,
                // Drawn at the zoom in use, so a stroke made while zoomed in is
                // already fine enough and never needs rebuilding.
                epsilon = epsilon,
            )
        }.also {
            cachedBrushTool = brushTool
            cachedBrushColor = colorArgb
            cachedBrushSize = strokeWidth
            cachedBrushEpsilon = epsilon
            cachedBrushPattern = dottedPattern
            cachedBrushNib = nib
            cachedBrush = it
        }
    }

    // ---- mesh refinement -----------------------------------------------------

    /**
     * Rebuilds the geometry of the pages on screen for the zoom now in use.
     *
     * The strokes themselves are stored as vectors - the raw pen inputs - so the
     * outline can be generated again at any fidelity. That is the whole reason a
     * zoomed-in stroke can be made crisp instead of magnified soft.
     */
    internal fun refineVisiblePages() {
        // Never while a stroke is being drawn: the page list would be swapped
        // out from under the stroke that is about to land on it.
        if (activeStylusPointer != null) return
        val loadOnly = holdingDetail() || !peersCanAdopt()
        val target = sharedRefineBucket()
        val epsilon = lodEpsilonFor(target)
        val serial = refineRequestSerial

        releaseDistantPages()
        val visible = visiblePages()
        // Read in already and waiting for its frame: no second read from disk.
        takePrefetched(visible)
        val toLoad = openingLoads(visible.filter { !it.loaded }, document.pages.getOrNull(currentPage), opening != null)
        // Their kept pictures, at once: shown while the ink is rebuilt from disk, which on a dense page is the wait.
        requestStandIns(visible.filter { !it.loaded })

        // At deep zoom only a fraction of a page is visible. Rebuilding the
        // whole page there produced enormous meshes that were immediately off
        // screen. Refine the viewport plus a small pan margin; newly exposed
        // regions are picked up by the same debounced path.
        val viewport = FloatArray(4)
        dry.visibleDocumentBounds(viewport)
        val margin = REFINE_MARGIN_PX / currentScale().coerceAtLeast(0.01f)
        val work = visible.mapIndexedNotNull { _, page ->
            if (loadOnly || opening != null) return@mapIndexedNotNull null
            if (!page.loaded || page.strokes.isEmpty()) return@mapIndexedNotNull null
            val index = document.pages.indexOf(page)
            if (index < 0) return@mapIndexedNotNull null
            val left = viewport[0] - document.leftOf(index) - margin
            val top = viewport[1] - document.topOf(index) - margin
            val right = viewport[2] - document.leftOf(index) + margin
            val bottom = viewport[3] - document.topOf(index) + margin
            val strokes = dry.strokesIn(page, left, top, right, bottom).filter { stroke ->
                val wanted = inkEpsilon(stroke.brush.family, stroke.brush.size, epsilon)
                needsRetessellation(stroke.brush.epsilon, wanted)
            }
            (page to strokes).takeIf { strokes.isNotEmpty() }
        }
        if (toLoad.isEmpty() && work.isEmpty()) {
            for (page in visible) {
                page.renderState = completedRenderState(
                    page.loaded,
                    page.strokes.isEmpty() || bucketServes(page.tessellatedFor, target),
                )
            }
            return
        }

        val loader = pageLoader
        val pages = (toLoad + work.map { it.first }).distinct()
        pages.forEach { it.renderState = RenderState.Rendering }
        refiningPages = pages
        val future = runCatching { refiner.submit {
            fun obsolete(): Boolean = disposed || serial != refineRequestSerial ||
                Thread.currentThread().isInterrupted
            if (obsolete()) return@submit
            val refineStarted = if (latency.enabled) System.nanoTime() else 0L
            if (refineStarted != 0L) Trace.beginSection(TRACE_MESH_REFINE)
            val masksLoader = maskLoader
            // Loading a full dense page at maximum zoom creates maximum-detail
            // geometry for ink that may be far off screen. Establish a modest,
            // crisp base mesh first and refine only the visible part below.
            // Built once at the zoom in use, up to the scale where a whole page
            // is on screen: loading at 1 and rebuilding at 2 straight after
            // tessellated a dense page twice and re-recorded all its tiles.
            val loadEpsilon = lodEpsilonFor(minOf(target, LOAD_TESSELLATION_SCALE))
            val loaded = ArrayList<Pair<Page, List<Stroke>>>(toLoad.size)
            val loadedMasks = ArrayList<Pair<Page, List<PageMask>>>(toLoad.size)
            val built = ArrayList<Triple<Page, List<Stroke>, List<Stroke>>>(work.size)
            val twins = ArrayList<Pair<Stroke, Stroke?>>()
            val builtTwins = ArrayList<Pair<Stroke, Stroke?>>()
            // Each loaded page's stroke index, built here so the first frame
            // that shows the page does not build it.
            val grids = IdentityHashMap<Page, StrokeGrid>()
            var refinedCount = 0
            // Mesh rebuilding that a newer request overtook stops; pages
            // already read in still go to the screen.
            var meshesOvertaken = false
            // A page read in full is kept even when a newer request has come
            // in: throwing it away and reading it again was the same dense page
            // decoded and tessellated twice for one fling, on every core.
            var abandoned = false
            try {
                loading@ for (page in toLoad) {
                    if (obsolete()) { abandoned = true; break@loading }
                    loader?.let {
                        // The screen is waiting on this page: it keeps a
                        // couple of cores for its meshes even mid-gesture.
                        val strokes = StrokeBuilder.forScreen { it(page, loadEpsilon) }
                        // Interrupted, the reader hands back what it had: a partial page.
                        if (Thread.currentThread().isInterrupted || disposed) { abandoned = true; break@loading }
                        loaded += page to strokes
                        refinedCount += strokes.size
                    }
                    masksLoader?.let {
                        val pageMasks = it(page, loadEpsilon)
                        if (Thread.currentThread().isInterrupted || disposed) {
                            loaded.removeAll { entry -> entry.first === page }
                            abandoned = true
                            break@loading
                        }
                        loadedMasks += page to pageMasks
                    }
                }
                if (meshInk && !disposed) {
                    for ((_, strokes) in loaded) for (stroke in strokes) twins += stroke to meshTwinOf(stroke)
                }
                for ((page, strokes) in loaded) {
                    if (disposed) break
                    grids[page] = StrokeGrid().also { it.prebuild(strokes) }
                }
                if (!abandoned) rebuilding@ for ((page, snapshot) in work) {
                    if (obsolete()) { meshesOvertaken = true; break@rebuilding }
                    val rebuilt = ArrayList<Stroke>(snapshot.size)
                    for (stroke in snapshot) {
                        if (obsolete()) { meshesOvertaken = true; break@rebuilding }
                        rebuilt += Stroke(
                            stroke.brush.copy(epsilon = inkEpsilon(stroke.brush.family, stroke.brush.size, epsilon)),
                            stroke.inputs,
                        )
                        refinedCount++
                    }
                    built += Triple(page, snapshot, rebuilt)
                }
                // The mesh-rendered twins of what was just built, made here
                // rather than on the first frame that draws them: thousands of
                // Brush and Stroke allocations in one onDraw was a visible hitch
                // every time a dense page came on screen or was retessellated.
                if (meshInk && !abandoned && !meshesOvertaken) {
                    twinning@ for ((_, _, rebuilt) in built) for (stroke in rebuilt) {
                        if (obsolete()) { meshesOvertaken = true; break@twinning }
                        builtTwins += stroke to meshTwinOf(stroke)
                    }
                }
            } finally {
                if (refineStarted != 0L) {
                    val elapsed = System.nanoTime() - refineStarted
                    Trace.endSection()
                    latency.addRefine(elapsed, refinedCount)
                }
            }
            if (disposed || (loaded.isEmpty() && obsolete())) return@submit
            post {
                if (disposed) return@post
                val applyStarted = System.nanoTime()
                // Rebuilt meshes are for one zoom and one request; pages read
                // from disk are good whatever has happened since.
                val current = !abandoned && !meshesOvertaken && serial == refineRequestSerial &&
                    (loadOnly || sharedRefineBucket() == target && peersCanAdopt())
                if (abandoned) WorkStats.loadsAbandoned.incrementAndGet()
                if (!current && built.isNotEmpty()) WorkStats.refinesStale.incrementAndGet()
                if (!current && loaded.isNotEmpty()) WorkStats.pagesLoadedStale.addAndGet(loaded.size.toLong())
                WorkStats.pagesLoaded.addAndGet(loaded.size.toLong())
                Trace.beginSection(TRACE_REFINE_APPLY)
                for ((page, strokes) in loaded) {
                    if (page.loaded) continue
                    // A stroke can be drawn on a page while its own strokes are
                    // still being read. The ones from disk are older, so they go
                    // underneath - and the dirty flag is left alone, because
                    // clearing it here would throw that new stroke away at the
                    // next save.
                    page.strokes.addAll(0, strokes)
                    // The file and memory agree again from here, so the next
                    // save can append rather than rewrite the lot.
                    page.savedOnDisk = if (page.dirty) 0 else page.strokes.size
                    loadedMasks.firstOrNull { it.first === page }?.let { (_, masks) ->
                        page.masks.addAll(0, masks)
                    }
                    page.loaded = true
                    // Settling reorders by layer; an index built for the file's
                    // order is only good if it left the order alone.
                    if (!page.settleLayers(document.layers)) dry.adoptStrokeIndex(page, grids[page])
                    page.tessellatedFor = minOf(target, LOAD_TESSELLATION_SCALE)
                    page.renderState = RenderState.ViewportCached
                    scheduleNativeCache(page)
                }
                dry.adoptTwins(twins)
                if (!current) {
                    Trace.endSection()
                    latency.record(PerformanceMetric.PAGE_APPLY, System.nanoTime() - applyStarted)
                    if (loaded.isNotEmpty()) dry.postInvalidateOnAnimation()
                    // Nothing newer was asked for (the zoom moved on without a
                    // request, say): this job's pages still need their pass.
                    if (serial == refineRequestSerial) {
                        refiningPages = emptyList()
                        refineFuture = null
                        scheduleRefine()
                    }
                    return@post
                }
                // One map for every page, and history walked once with it:
                // walking the whole undo stack per refined page was most of
                // this apply on a page with a long history.
                val replacements = IdentityHashMap<Stroke, Stroke>()
                for ((page, snapshot, rebuilt) in built) {
                    val before = replacements.size
                    for (i in snapshot.indices) replacements[snapshot[i]] = rebuilt[i]
                    if (replacements.size == before) continue
                    var replaced = 0
                    for (i in page.strokes.indices) {
                        replacements[page.strokes[i]]?.let {
                            StrokeTags.carry(page.strokes[i], it)
                            page.strokes[i] = it
                            replaced++
                        }
                    }
                    if (replaced == 0) continue
                    // Mixed fidelity is intentional at deep zoom.
                    page.tessellatedFor = if (replaced == page.strokes.size) target else 0f
                    page.meshRevision++
                    // Nothing about the saved file changed: same inputs, same
                    // brush, only the generated outline. Do not dirty the page.
                }
                if (replacements.isNotEmpty()) {
                    remapHistory(replacements)
                    if (document.liveCanvasCount > 1) for (peer in document.peersBesides(canvasPeer)) peer.adoptRefine(replacements, builtTwins)
                }
                for (page in pages) {
                    page.renderState = completedRenderState(
                        page.loaded,
                        page.strokes.isEmpty() || bucketServes(page.tessellatedFor, target),
                    )
                }
                refiningPages = emptyList()
                refineFuture = null
                dry.adoptTwins(builtTwins)
                if (built.isNotEmpty()) WorkStats.refinesApplied.incrementAndGet()
                Trace.endSection()
                latency.record(PerformanceMetric.PAGE_APPLY, System.nanoTime() - applyStarted)
                dry.postInvalidateOnAnimation()
                // Read in at the zoom in use, a loaded page needs no second pass
                // unless the zoom is finer than a page is first read at.
                if (loaded.isNotEmpty() && (target > LOAD_TESSELLATION_SCALE || anyVisibleUnloaded())) scheduleRefine()
            }
        } }.getOrNull()
        if (future == null) {
            pages.forEach { if (it.renderState == RenderState.Rendering) it.renderState = RenderState.Dirty }
            refiningPages = emptyList()
        } else {
            refineFuture = future
        }
    }

    /**
     * Gives back the memory of pages nowhere near the screen. Loading was a one
     * way door: a page read once stayed in memory for the session, so paging to
     * the end of a 120 page book held every mesh in it at once.
     *
     * Three things keep a page: being near the viewport, having unsaved changes,
     * and being named by the undo history - putting a stroke back onto a page
     * whose strokes were dropped would duplicate it when the page reloads.
     */
    internal var lastReleaseStamp = LongArray(0)

    internal fun releaseDistantPages() {
        if (document.liveCanvasCount > 1) return
        if (document.pages.size <= KEEP_PAGES * 2 + 1) return
        val visible = visiblePages()
        if (visible.isEmpty()) return
        val first = document.pages.indexOf(visible.first())
        val last = document.pages.indexOf(visible.last())
        if (first < 0 || last < 0) return
        // Every refine came through here, building a set of the whole history
        // and walking every page, even while writing on one page. Nothing new
        // can be released until the view moves or another page is read in.
        val stamp = longArrayOf(first.toLong(), last.toLong(), document.pages.size.toLong(),
            document.pages.count { it.loaded && !it.dirty }.toLong())
        if (stamp.contentEquals(lastReleaseStamp)) return
        lastReleaseStamp = stamp
        val keep = (first - KEEP_PAGES)..(last + KEEP_PAGES)
        val pictureRequests = ArrayList<PagePictureRequest>()
        val translucent = document.layers.translucentLook() != null
        val protected = IdentityHashMap<Page, Boolean>()
        undoStack.forEach { protected[it.page] = true }
        redoStack.forEach { protected[it.page] = true }
        for ((index, page) in document.pages.withIndex()) {
            if (index in keep || !page.loaded || page.dirty) continue
            if (protected.containsKey(page)) continue
            // A dense page let go is kept as a picture first, for the next time it comes on screen.
            if (onPagePictures != null && page.width > 0f && page.height > 0f) {
                val strokes = page.strokes.filterNot { Tool.isVanishing(it.brush.family) }
                if (pagePictureWanted(strokes.size, page.masks.size, strokes.any(::needsGpuPicture), translucent)) {
                    pictureRequests += PagePictureRequest(page.id, page.width, page.height, strokes,
                        pagePictureWidth(width, page.width, page.height))
                }
            }
            page.savedStrokeCount = page.allStrokes.size
            page.strokes.clear()
            page.hiddenStrokes.clear()
            page.masks.clear()
            dry.dropStrokeIndex(page)
            // The tile cache and recorded page held their own list of the
            // page's strokes, keeping the ink alive after the page let go of it.
            dry.forgetPage(page)
            page.loaded = false
            page.tessellatedFor = -1f
        }
        if (pictureRequests.isNotEmpty()) onPagePictures?.invoke(pictureRequests)
        // Let ART schedule collection itself. Calling System.gc() here pauses
        // the UI thread precisely when a long note has just been scrolled.
    }

    internal fun remapHistory(replacements: IdentityHashMap<Stroke, Stroke>) {
        eraseTransaction.remap(replacements)
        for (edit in undoStack + redoStack) {
            when (edit) {
                is Edit.Drawn -> replacements[edit.stroke]?.let { edit.stroke = it }
                is Edit.Erased ->
                    edit.strokes = edit.strokes.map { replacements[it] ?: it }
                // Pictures are not rebuilt when a page is re-tessellated.
                is Edit.ImageAdded, is Edit.ImageRemoved, is Edit.ImageReplaced, is Edit.ImageAddedInGroup -> Unit
                is Edit.MaskAdded, is Edit.MaskRemoved -> Unit
                is Edit.PageInserted, is Edit.PageRemoved, is Edit.PageMoved, is Edit.PagePaper,
                is Edit.PageRotated, is Edit.LayerEntry -> Unit
                is Edit.LayerInk -> edit.strokes = edit.strokes.map { replacements[it] ?: it }
                is Edit.Moved -> {
                    edit.before = edit.before.map { replacements[it] ?: it }
                    edit.after = edit.after.map { replacements[it] ?: it }
                }
            }
        }
    }

    internal val visibleProbe = FloatArray(4)

    /**
     * Whether a page on screen still has its ink to read in. Asked on every
     * moving frame, so it walks the pages in view without building a list.
     */
    internal fun anyVisibleUnloaded(): Boolean {
        if (width == 0 || height == 0) return false
        val bounds = visibleProbe
        layoutViewport(bounds)
        screenToDocument.mapPoints(bounds)
        val top = minOf(bounds[1], bounds[3])
        val bottom = maxOf(bounds[1], bounds[3])
        val left = minOf(bounds[0], bounds[2])
        val right = maxOf(bounds[0], bounds[2])
        for (i in document.pagesIntersecting(top, bottom)) {
            val page = document.pages.getOrNull(i) ?: continue
            if (page.loaded) continue
            val pageTop = document.topOf(i)
            val pageLeft = document.leftOf(i)
            if (pageTop <= bottom && pageTop + page.height >= top &&
                pageLeft <= right && pageLeft + page.width >= left) return true
        }
        return false
    }

    internal fun visiblePages(): List<Page> {
        if (width == 0 || height == 0) return emptyList()
        val bounds = FloatArray(4)
        layoutViewport(bounds)
        screenToDocument.mapPoints(bounds)
        val top = minOf(bounds[1], bounds[3])
        val bottom = maxOf(bounds[1], bounds[3])
        val left = minOf(bounds[0], bounds[2])
        val right = maxOf(bounds[0], bounds[2])
        return document.pagesIntersecting(top, bottom).mapNotNull { i ->
            val page = document.pages.getOrNull(i) ?: return@mapNotNull null
            val pageTop = document.topOf(i)
            val pageLeft = document.leftOf(i)
            // Across too: in a row or spread layout the band of rows holds pages
            // well off either side, and each was being loaded and drawn.
            page.takeIf { pageTop <= bottom && pageTop + page.height >= top &&
                pageLeft <= right && pageLeft + page.width >= left }
        }
    }

    /** Warms the immutable Ink brush after tool settings or fit scale change. */
    fun prepareBrush() {
        if (tool != Tool.ERASER) currentBrush()
    }

    /** Current page first, then alternating in the travel direction and behind it. */
    internal fun nearbyPageIndices(span: PrefetchSpan): List<Int> =
        nearbyPages(currentPage, document.pages.size, span, lastPageDirection)

    internal fun prioritizePdf(radius: Int) = prioritizePdf(PrefetchSpan(radius, radius))

    internal fun prioritizePdf(span: PrefetchSpan) {
        val source = pdf ?: return
        val pages = nearbyPageIndices(span).mapNotNull { index ->
            document.pages[index].pdfPageIndex.takeIf { it >= 0 }
        }
        if (pages.isEmpty()) return
        val center = document.pages[currentPage.coerceIn(document.pages.indices)]
        val width = (center.width * currentScale())
            .toInt().coerceIn(PDF_PREFETCH_MIN_WIDTH, PdfSource.baseWidthLimit())
        source.prioritizePages(pages, width)
    }

    /**
     * Once movement settles, decode a small halo above and below the viewport.
     * The visible page remains the zero-delay path; this work only fills what
     * the next short scroll is likely to expose.
     */
    internal fun prefetchNearbyPages(span: PrefetchSpan) {
        if (disposed || thermalHot) return
        val visible = Collections.newSetFromMap(IdentityHashMap<Page, Boolean>())
        visible += visiblePages()
        val pages = nearbyPageIndices(span).map { document.pages[it] }
            .filter { !it.loaded && it !in visible }
        if (pages.isEmpty()) return
        val loader = pageLoader ?: return
        val masksLoader = maskLoader
        val scale = minOf(lodBucket(currentScale()), LOAD_TESSELLATION_SCALE)
        val epsilon = lodEpsilonFor(scale)
        val serial = refineRequestSerial
        val withTwins = meshInk
        runCatching { refiner.execute {
            val loaded = ArrayList<PrefetchedPage>(pages.size)
            for (page in pages) {
                // A new viewport has a zero-delay visible-page job waiting on
                // this same executor. Yield after at most one disk page instead
                // of making it wait for the old six-page halo.
                if (disposed || serial != refineRequestSerial) break
                val strokes = loader(page, epsilon)
                val pageMasks = masksLoader?.let { it(page, epsilon) }
                // Twins here too: made by the first frame that showed the page,
                // they were thousands of allocations inside one onDraw.
                val twins = if (withTwins) strokes.map { it to meshTwinOf(it) } else emptyList()
                val grid = StrokeGrid().also { it.prebuild(strokes) }
                loaded += PrefetchedPage(page, strokes, pageMasks, twins, grid, scale)
            }
            if (loaded.isEmpty()) return@execute
            post {
                // Kept even if the view has moved on: the pages are read, and a
                // page scrolled back to would only be read again.
                if (disposed) return@post
                WorkStats.prefetched.addAndGet(loaded.size.toLong())
                // Put in one page a frame: nothing on screen waits for these,
                // and several dense pages put in together were one long frame.
                // A page the screen reaches first is put in by the refine
                // that wants it (see takePrefetched).
                for (item in loaded) prefetchedPending[item.page] = item
                val queue = ArrayDeque(loaded)
                val step = object : Runnable {
                    override fun run() {
                        if (disposed) return
                        while (queue.isNotEmpty()) {
                            val item = queue.removeFirst()
                            if (prefetchedPending.remove(item.page) == null) continue
                            applyPrefetched(item)
                            break
                        }
                        if (queue.isNotEmpty()) postOnAnimation(this)
                    }
                }
                step.run()
            }
        } }
    }

    /** A page read in by the prefetch, waiting for its turn on the UI thread. */
    internal class PrefetchedPage(
        val page: Page,
        val strokes: List<Stroke>,
        val masks: List<PageMask>?,
        val twins: List<Pair<Stroke, Stroke?>>,
        val grid: StrokeGrid,
        val scale: Float,
    )

    internal val prefetchedPending = IdentityHashMap<Page, PrefetchedPage>()

    internal fun applyPrefetched(item: PrefetchedPage) {
        val page = item.page
        if (page.loaded || document.pages.none { it === page }) return
        val started = System.nanoTime()
        dry.adoptTwins(item.twins)
        page.strokes.addAll(0, item.strokes)
        page.savedOnDisk = if (page.dirty) 0 else page.strokes.size
        item.masks?.let { page.masks.addAll(0, it) }
        page.loaded = true
        if (!page.settleLayers(document.layers)) dry.adoptStrokeIndex(page, item.grid)
        page.tessellatedFor = item.scale
        page.renderState = RenderState.ViewportCached
        latency.record(PerformanceMetric.PAGE_APPLY, System.nanoTime() - started)
        // Off screen, as a prefetch is meant to be, there is nothing to redraw.
        if (visiblePages().any { it === page }) dry.postInvalidateOnAnimation()
    }

    /** Puts in at once any prefetched page among [pages], which the screen now wants. */
    internal fun takePrefetched(pages: List<Page>) {
        if (prefetchedPending.isEmpty()) return
        for (page in pages) prefetchedPending.remove(page)?.let(::applyPrefetched)
    }

    internal fun scheduleStoppedPrefetch() {
        if (disposed) return
        removeCallbacks(prefetchRunnable)
        postDelayed(prefetchRunnable, PREFETCH_SETTLE_MS)
    }

    /**
     * Drops the refine waiting to start or running for the viewport being
     * left. Not interrupted: a job reading a page finishes that page and
     * hands it over (see refineVisiblePages), and a job rebuilding meshes
     * stops at its next stroke when it sees the serial has moved on.
     */
    internal fun cancelDetailWork() {
        if (disposed) return
        removeCallbacks(refineRunnable)
        refineRunnablePosted = false
        refineRequestSerial++
        refineFuture?.cancel(false)
        refineFuture = null
        for (page in refiningPages) {
            if (page.renderState == RenderState.Rendering) page.renderState = RenderState.Dirty
        }
        refiningPages = emptyList()
    }

    internal fun scheduleRefine(afterInk: Boolean = false) {
        if (disposed) return
        if (holdingDetail() && (refineRunnablePosted || refineFuture?.isDone == false)) return
        cancelDetailWork()
        // Keep loading newly exposed pages during movement. Mesh refinement
        // still waits until the gesture ends.
        val missing = anyVisibleUnloaded()
        if (holdingDetail() && !missing) return
        // A page with nothing on it yet should not wait out the settle delay -
        // that delay exists to avoid rebuilding mid-pinch, not to hold up the
        // first paint of a note.
        // After an edit, the hand resting first: strokes just written are
        // already meshed at this zoom, and between strokes of handwriting the
        // check - every visible stroke against the zoom, and the far pages
        // let go - ran on the UI thread in the gap before the next one began.
        // The ink cache waits for the same rest (see [INK_CACHE_IDLE_MS]).
        val delay = when {
            missing -> 0L
            afterInk -> INK_CACHE_IDLE_MS
            else -> REFINE_DEBOUNCE_MS
        }
        refineRunnablePosted = true
        postDelayed(refineRunnable, delay)
    }

    // ---- PDF text selection -------------------------------------------------

    @Volatile internal var selectionSerial = 0

    /** Results from requests at or below this were cancelled and are never shown. */
    @Volatile internal var selectionCancelledAt = 0

    /** The newest request whose result is on screen. */
    internal var selectionShown = 0

    /**
     * Text selection's own worker. On the refiner it queued behind stroke
     * rebuilds; and a result was only shown if no newer request had come in
     * meanwhile, which while the pen was still dragging was never - so the
     * selection appeared only once the pen lifted. Now the newest request
     * waiting is the one worked out next, and each answer is shown as it
     * arrives unless something newer is already on screen.
     */
    internal val selectionWorker = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "notesis-text-select").apply { isDaemon = true }
    }

    internal fun requestSelection(source: PdfSource, pdfPage: Int, start: RectF, end: RectF) {
        val serial = ++selectionSerial
        if (selectionWorker.isShutdown) return
        selectionWorker.execute {
            // A newer request is queued behind this one: let it answer instead.
            if (serial != selectionSerial) return@execute
            val found = source.select(pdfPage, start, end)
            post {
                if (serial <= selectionCancelledAt || serial < selectionShown) return@post
                selectionShown = serial
                applyPdfSelection(found)
            }
        }
    }

    /**
     * The hold won: throw away the stroke it started and select the word under
     * the pen instead.
     */
    internal fun followLinkAt(index: Int, screenX: Float, screenY: Float) {
        val page = document.pages.getOrNull(index) ?: return
        val source = pdf ?: return
        if (page.background != PageBackground.PDF || page.pdfPageIndex < 0) return
        val point = pageLocal(screenX, screenY, index)
        val pdfIndex = page.pdfPageIndex
        // Off the UI thread: the renderer lock can be held by a page render.
        Thread {
            val link = source.linkAt(pdfIndex, point.left, point.top) ?: return@Thread
            post {
                if (disposed) return@post
                when (link) {
                    is PdfLink.Web -> {
                        clearSelection()
                        onLinkUrl?.invoke(link.url)
                    }
                    is PdfLink.Page -> {
                        val target = document.pages.indexOfFirst {
                            it.background == PageBackground.PDF && it.pdfPageIndex == link.pdfPageIndex
                        }
                        if (target >= 0) {
                            clearSelection()
                            jumpToPage(target)
                        }
                    }
                }
            }
        }.start()
    }

    internal fun beginTextSelection() {
        val index = selectingPage
        val source = pdf ?: return
        if (index !in document.pages.indices) return
        activeStrokeId?.let { wet.cancelStroke(it) }
        cancelCompatWet(activeStrokeId)
        activeStrokeId = null
        selectingText = true

        val point = pageLocal(pressX, pressY, index)
        selectionAnchor = point
        requestSelection(source, document.pages[index].pdfPageIndex, point, point)
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
    }

    /** Dragging after the hold runs the selection from the anchor to the pen. */
    internal fun extendTextSelection(event: MotionEvent, pointerIndex: Int) {
        val source = pdf ?: return
        val index = selectingPage
        val anchor = selectionAnchor ?: return
        if (index !in document.pages.indices) return
        val point = pageLocal(event.getX(pointerIndex), event.getY(pointerIndex), index)
        requestSelection(source, document.pages[index].pdfPageIndex, anchor, point)
    }

    internal fun applyPdfSelection(found: PdfSelection?) {
        selection = found
        dry.invalidate()
        onSelectionChanged?.invoke(found)
    }

    fun clearSelection() {
        selectionCancelledAt = ++selectionSerial
        readButtonGesture.reset()
        selectionAnchor = null
        if (selection == null) return
        applyPdfSelection(null)
    }

    /**
     * Turns the selected text boxes into real highlighter strokes, so a
     * highlight is ink on the page like any other and needs no new file format.
     */
    fun highlightSelection(color: Int = 0x66F9A825) {
        val found = selection ?: return
        val page = document.pages.getOrNull(selectingPage) ?: return
        if (refuseLockedTarget()) return
        val brush = Brush.createWithColorIntArgb(
            family = Tool.HIGHLIGHTER.brushFamily(),
            colorIntArgb = color,
            size = 1f,
            epsilon = epsilonFor(currentScale()),
        )
        val group = nextEditGroup++
        for (box in found.boxes) {
            if (box.width() <= 0f || box.height() <= 0f) continue
            val middle = box.centerY()
            val inputs = MutableStrokeInputBatch()
            // Two points is a stroke; the brush size covers the line height.
            inputs.add(InputToolType.STYLUS, box.left, middle, 0L)
            inputs.add(InputToolType.STYLUS, box.right, middle, 16L)
            val sized = brush.copy(size = box.height() * HIGHLIGHT_HEIGHT)
            val stroke = Stroke(sized, inputs.toImmutable())
            page.strokes += stroke
            undoStack += Edit.Drawn(page, stroke, group)
        }
        redoStack.clear()
        clearSelection()
        afterEdit(page)
    }

    /** A pen line through the middle of every selected line of text, one undo for all of them. */
    fun strikeSelection(color: Int = 0xFFE53935.toInt()) {
        val found = selection ?: return
        val page = document.pages.getOrNull(selectingPage) ?: return
        if (refuseLockedTarget()) return
        val group = nextEditGroup++
        for (box in found.boxes) {
            if (box.width() <= 0f || box.height() <= 0f) continue
            val brush = Brush.createWithColorIntArgb(
                family = Tool.PEN.brushFamily(),
                colorIntArgb = color,
                size = (box.height() * STRIKE_HEIGHT).coerceAtLeast(1f),
                epsilon = epsilonFor(currentScale()),
            )
            val inputs = MutableStrokeInputBatch()
            inputs.add(InputToolType.STYLUS, box.left, box.centerY(), 0L)
            inputs.add(InputToolType.STYLUS, box.right, box.centerY(), 16L)
            val stroke = Stroke(brush, inputs.toImmutable())
            page.strokes += stroke
            undoStack += Edit.Drawn(page, stroke, group)
        }
        redoStack.clear()
        clearSelection()
        afterEdit(page)
    }

    /**
     * The same selected boxes as [highlightSelection], but as tape rather than
     * ink: opaque, and on the mask list so it can be tapped up again later.
     */
    fun maskSelection(color: Int = PageMask.DEFAULT_MASK_COLOR) {
        val found = selection ?: return
        val page = document.pages.getOrNull(selectingPage) ?: return
        val brush = Brush.createWithColorIntArgb(
            family = Tool.MASK.brushFamily(),
            // Full alpha regardless of what the mask tool is set to: a strip
            // that only covers what the selection already showed through would
            // not be covering anything.
            colorIntArgb = (color and 0x00FFFFFF) or MASK_OPAQUE,
            size = 1f,
            epsilon = epsilonFor(currentScale()),
        )
        for (box in found.boxes) {
            if (box.width() <= 0f || box.height() <= 0f) continue
            val middle = box.centerY()
            val inputs = MutableStrokeInputBatch()
            inputs.add(InputToolType.STYLUS, box.left, middle, 0L)
            inputs.add(InputToolType.STYLUS, box.right, middle, 16L)
            // A hair over the line's own height, so the tape's rounded ends
            // do not leave a sliver of the letters showing at top and bottom.
            val sized = brush.copy(size = box.height() * MASK_SELECTION_HEIGHT)
            val stroke = Stroke(sized, inputs.toImmutable())
            val mask = PageMask(stroke)
            page.masks += mask
            undoStack += Edit.MaskAdded(page, mask)
        }
        redoStack.clear()
        clearSelection()
        afterEdit(page)
    }

    fun selectedText(): String? = selection?.text

    /** Screen point -> page-local world units, as a degenerate rect. */
    internal fun pageLocal(x: Float, y: Float, index: Int): RectF {
        val point = floatArrayOf(x, y)
        screenToPage(index).mapPoints(point)
        return RectF(point[0], point[1], point[0], point[1])
    }

    // ---- erasing ------------------------------------------------------------

    /** Erases along the segment travelled since the last event, not just at a point. */

    // ---- shapes, pictures and capture ---------------------------------------

    /** A screen point in the coordinates of one page. */
    internal fun pageLocalInto(x: Float, y: Float, index: Int, out: FloatArray) {
        out[0] = x
        out[1] = y
        screenToPage(index).mapPoints(out)
    }

    /**
     * Turns the dragged-out shape into a real stroke with the current brush, so
     * a drawn rectangle is ink like any other and erases, saves and zooms the
     * same way. Nothing new has to know what a shape is.
     */
    internal fun finishShape() {
        val kind = shapeKind
        val page = pageOf(shapePage)
        drawingShape = false
        if (kind == null || page == null) {
            dry.invalidate()
            return
        }
        if (kind == ShapeKind.CHECKBOX) {
            placeCheckbox(page, shapeStart, shapeEnd)
            return
        }
        val points = shapePoints(kind, shapeStart, shapeEnd)
        if (points.size < 2) {
            dry.invalidate()
            return
        }
        val group = nextEditGroup++
        // A straight line drawn with the mask tool covers exactly like any
        // other strip of tape - it goes on the mask list, not the ink list, or
        // it could never be lifted to read what is underneath.
        for (stroke in strokesThrough(points, currentBrush())) {
            if (tool == Tool.MASK) {
                val mask = PageMask(stroke)
                page.masks += mask
                undoStack += Edit.MaskAdded(page, mask, group)
            } else {
                page.strokes += stroke
                undoStack += Edit.Drawn(page, stroke, group)
            }
        }
        redoStack.clear()
        afterEdit(page)
    }

    /**
     * A checkbox where the pen went down: one line tall where it was only
     * tapped, centred on the tap, or the square the pen dragged out. In the
     * pen's colour, unticked.
     */
    internal fun placeCheckbox(page: Page, from: FloatArray, to: FloatArray) {
        val dx = to[0] - from[0]
        val dy = to[1] - from[1]
        val dragged = max(abs(dx), abs(dy))
        val box = if (dragged < CHECKBOX_MIN_SIZE) {
            val side = CHECKBOX_SIZE
            RectF(from[0] - side / 2f, from[1] - side / 2f, from[0] + side / 2f, from[1] + side / 2f)
        } else {
            val side = dragged
            val left = if (dx >= 0f) from[0] else from[0] - side
            val top = if (dy >= 0f) from[1] else from[1] - side
            RectF(left, top, left + side, top + side)
        }
        // Kept on the page, so a tap at the very edge does not hang off it.
        box.offset(
            (-box.left).coerceAtLeast(0f) - (box.right - page.width).coerceAtLeast(0f),
            (-box.top).coerceAtLeast(0f) - (box.bottom - page.height).coerceAtLeast(0f),
        )
        val image = PageImage(
            x = box.left,
            y = box.top,
            width = box.width(),
            height = box.height(),
            box = PageImage.BOX_CHECK,
            color = colorArgb or -0x1000000,
        )
        page.images += image
        undoStack += Edit.ImageAdded(page, image)
        redoStack.clear()
        afterEdit(page)
    }

    /**
     * Ticks or unticks the checkbox under a pen that has just landed at
     * ([screenX], [screenY]) on page [index]. True when there was one, and
     * the touch is then spent on it rather than on ink. Undoable, since a
     * ticked list is work too.
     */
    internal fun toggleCheckboxAt(screenX: Float, screenY: Float, index: Int): Boolean {
        val page = document.pages.getOrNull(index) ?: return false
        if (page.images.none { it.box == PageImage.BOX_CHECK }) return false
        pageLocalInto(screenX, screenY, index, scratch)
        val x = scratch[0]
        val y = scratch[1]
        // A little past the edge counts: the box is small and the pen is not.
        val slop = CHECKBOX_TOUCH_SLOP_PX / currentScale().coerceAtLeast(0.01f)
        val at = page.images.indexOfLast {
            it.box == PageImage.BOX_CHECK &&
                x >= it.x - slop && x <= it.x + it.width + slop &&
                y >= it.y - slop && y <= it.y + it.height + slop
        }
        if (at < 0) return false
        val before = page.images[at]
        val after = before.copy(checked = !before.checked)
        page.images[at] = after
        undoStack += Edit.ImageReplaced(page, before, after, at)
        redoStack.clear()
        afterEdit(page)
        return true
    }

    internal fun shapeStrokes(kind: ShapeKind, from: FloatArray, to: FloatArray, brush: Brush): List<Stroke> =
        strokesThrough(shapePoints(kind, from, to), brush)

    /**
     * One stroke along [points], written so the brush passes through every
     * corner and runs straight between them - see [shapeInputs]. [corners] are
     * indices that must stay sharp beyond those the outline's own turns show.
     */
    internal fun strokesThrough(points: List<FloatArray>, brush: Brush, corners: Collection<Int>? = null): List<Stroke> {
        if (points.size < 2) return emptyList()
        val inputs = MutableStrokeInputBatch()
        for (input in shapeInputs(points, corners, MAX_EDITABLE_INPUTS)) {
            inputs.add(InputToolType.STYLUS, input.x, input.y, input.timeMs)
        }
        return listOf(Stroke(brush, inputs.toImmutable()))
    }

    /**
     * A recognised shape that carries its own outline. A closed one has its
     * corners rounded like any polygon shape's when that is set; rounding
     * replaces the corners, so the builder then finds the sharp points itself.
     */
    internal fun recognizedStrokes(shape: RecognizedShape, outline: List<FloatArray>, brush: Brush): List<Stroke> {
        val closed = outline.size > 3 && outline.first()[0] == outline.last()[0] && outline.first()[1] == outline.last()[1]
        return if (closed && shapeCornerRadius > 0f) strokesThrough(roundCorners(outline, shapeCornerRadius), brush)
            else strokesThrough(outline, brush, shape.corners)
    }

    /** The outline of [kind]; a nearly square box is made square. See [squaredEnd]. */
    internal fun shapePoints(
        kind: ShapeKind,
        from: FloatArray,
        to: FloatArray,
    ): List<FloatArray> {
        val end = squaredShapeEnd(kind, from, to) ?: to
        val outline = shapeOutline(kind, from[0], from[1], end[0], end[1], axisSnapEnabled)
        return if (kind.cornered && shapeCornerRadius > 0f) roundCorners(outline, shapeCornerRadius) else outline
    }

    internal fun squaredShapeEnd(kind: ShapeKind, from: FloatArray, to: FloatArray): FloatArray? =
        if (kind.squarable) squaredEnd(from[0], from[1], to[0], to[1]) else null


    /** What the preview already knows of the loop being drawn; see [LassoHitCache]. */
    internal val lassoPreviewHits = LassoHitCache()

    /**
     * The page's grouped strokes by group, for the preview to bring whole
     * groups in without going over the page each time; built once per loop.
     */
    internal var lassoGroupMembers: HashMap<Int, ArrayList<Stroke>>? = null
    internal var lassoGroupPage: Page? = null
    internal var lassoGroupRevision = Long.MIN_VALUE
    internal var lassoGroupCount = -1

    /**
     * Called when the selection's box moves on screen - the page moved under
     * it, or it was moved, resized or changed - so its action bar can follow.
     */
    var onLassoScreenMoved: (() -> Unit)? = null

    internal val linkBox = RectF()

    /**
     * Called with a link when the pen has rested over a linked object for a
     * moment, and with null when it moves off: what is at the other end of
     * the link can be shown beside the pen. [x], [y] are window pixels.
     */
    var onLinkHover: ((target: String?, x: Float, y: Float) -> Unit)? = null
    internal var hoverLink: String? = null
    internal var hoverLinkX = 0f
    internal var hoverLinkY = 0f
    internal val hoverLinkShow = Runnable {
        val target = hoverLink ?: return@Runnable
        val at = IntArray(2)
        getLocationInWindow(at)
        onLinkHover?.invoke(target, hoverLinkX + at[0], hoverLinkY + at[1])
    }
    internal fun onActiveLayer(stroke: Stroke): Boolean = document.layers.editable(StrokeLayers.of(stroke))

    /** The note's layers, for the layer panel. Change them through the functions below, which save. */
    val layers: NoteLayers get() = document.layers

    /**
     * Bumped on every change to the layers made through this view, undo
     * included. Compose state, so the layer panel and the toolbar's layer chip
     * follow without polling; the layers themselves are plain objects.
     */
    val layersRevision = androidx.compose.runtime.mutableIntStateOf(0)

    /**
     * The lock and opacity tables the dry ink was last drawn with, when some
     * layer is translucent. Volatile: [renderRegion] reads it on a worker.
     */
    @Volatile internal var drawnLook: LayerLook? = null

    /** Saved, shared, announced: the end of every layer change. */
    internal fun layersSaved() {
        document.markEdited()
        document.notifyOtherCanvases(sharedInkChanged)
        onStrokesChanged?.invoke()
        layersRevision.intValue++
    }

    /**
     * Applies an edit of the layer list: what is shown, the order, and which
     * layer edits are held to. Selections that the new layer does not allow are
     * dropped. Only pages already in memory are settled; the rest are when read.
     */
    fun layersChanged() {
        clearLassoSelection()
        for (page in document.pages) if (page.loaded) {
            if (page.settleLayers(document.layers)) page.renderState = RenderState.Dirty
        }
        dry.invalidate()
        invalidate()
        layersSaved()
    }

    /**
     * Where new ink goes. Editing one layer, that layer becomes the one edits
     * are held to as well; editing all, only the target moves. A hidden layer
     * picked to write on is shown: ink vanishing as it is drawn helps no one.
     * A locked one stays locked - picking is not unlocking.
     */
    fun setWriteLayer(id: Int) {
        val layers = document.layers
        val layer = layers.layer(id) ?: return
        layers.writeTo = id
        if (layers.active != NoteLayers.ALL) layers.active = id
        layer.visible = true
        layersChanged()
    }

    /** Erase and select on every unlocked layer, or only on the target. */
    fun setEditAllLayers(all: Boolean) {
        val layers = document.layers
        if ((layers.active == NoteLayers.ALL) == all) return
        layers.active = if (all) NoteLayers.ALL else layers.target
        layersChanged()
    }

    fun setLayerVisible(id: Int, visible: Boolean) {
        val layer = document.layers.layer(id) ?: return
        if (layer.visible == visible) return
        layer.visible = visible
        layersChanged()
    }

    /**
     * Locks or unlocks a layer's ink against writing, erasing and selecting.
     * Neither the stroke lists nor their order change, so no page is settled
     * and none is read in; a selection that holds the layer's ink is let go.
     */
    fun setLayerLocked(id: Int, locked: Boolean) {
        if (!document.layers.setLocked(id, locked)) return
        if (locked && lassoStrokes.any { StrokeLayers.of(it) == id }) clearLassoSelection()
        lockedNoticeLayer = -1
        dry.invalidate()
        layersSaved()
    }

    /**
     * Shows a layer at [opacity] while a slider moves: the ink is composited
     * again, nothing is rebuilt, and nothing is saved until [commitLayerOpacity].
     */
    fun previewLayerOpacity(id: Int, opacity: Float) {
        if (!document.layers.setOpacity(id, opacity)) return
        dry.invalidate()
    }

    /** Saves what [previewLayerOpacity] showed. */
    fun commitLayerOpacity() {
        layersSaved()
    }

    fun renameLayer(id: Int, name: String) {
        val layer = document.layers.layer(id) ?: return
        val trimmed = name.trim().take(NoteLayers.MAX_NAME)
        if (trimmed.isEmpty() || trimmed == layer.name) return
        layer.name = trimmed
        layersSaved()
    }

    /** A new empty layer on top, which new ink then goes to. */
    fun addLayer(): NoteLayer? {
        val layers = document.layers
        val layer = layers.addOrNull() ?: return null
        layers.writeTo = layer.id
        if (layers.active != NoteLayers.ALL) layers.active = layer.id
        layersChanged()
        return layer
    }

    /**
     * Moves layer [id] to [to] in the drawing order, bottom first. Strokes keep
     * their layer id; only the rank changes, and loaded pages are re-sorted once.
     */
    fun moveLayer(id: Int, to: Int) {
        if (!document.layers.move(id, to)) return
        layersChanged()
    }

    /**
     * How many strokes layer [id] holds across the note, for the question
     * before deleting it. Pages not read in yet are read now: deleting has to
     * reach them anyway, and an estimate is no answer to "how much will I lose".
     */
    fun layerInkCount(id: Int): Int {
        var count = 0
        for (page in document.pages) {
            if (!ensureLoaded(page)) continue
            for (stroke in page.strokes) if (StrokeLayers.of(stroke) == id) count++
            for (stroke in page.hiddenStrokes) if (StrokeLayers.of(stroke) == id) count++
        }
        return count
    }

    /**
     * Removes a layer and its ink from every page, as one undo step: the
     * strokes and the layer are kept in history, so undo puts both back with
     * the layer at its old place. The rest of history is left as it is.
     */
    fun deleteLayer(id: Int): Boolean {
        val layers = document.layers
        if (layers.list.size <= 1 || layers.layer(id) == null) return false
        clearLassoSelection()
        val group = nextEditGroup++
        val changed = ArrayList<Page>()
        for (page in document.pages) {
            if (!ensureLoaded(page)) continue
            val doomed = page.allStrokes.filter { StrokeLayers.of(it) == id }
            if (doomed.isEmpty()) continue
            takeOut(page, doomed)
            undoStack += Edit.LayerInk(page, doomed, gone = true, group = group)
            changed += page
        }
        val removed = layers.remove(id) ?: return false
        undoStack += Edit.LayerEntry(historyPage(), removed, gone = true, group = group)
        redoStack.clear()
        afterEdit(*changed.toTypedArray())
        layersChanged()
        return true
    }

    /** Whether the newest step in history is a layer deletion, for the panel's undo offer. */
    fun canUndoLayerDelete(): Boolean = (undoStack.lastOrNull() as? Edit.LayerEntry)?.gone == true

    fun undoLayerDelete(): Boolean {
        if (!canUndoLayerDelete()) return false
        undo()
        return true
    }

    /**
     * Copies layer [id] and its ink on every page under a new id, placed
     * directly above it, as one undo step. The copies share the originals'
     * geometry, so nothing is rebuilt. Lock and group tags are carried, with
     * groups renumbered so a copy does not join its original's group.
     */
    fun duplicateLayer(id: Int): NoteLayer? {
        val layers = document.layers
        val at = layers.list.indexOfFirst { it.id == id }
        if (at < 0 || !layers.canAdd()) return null
        clearLassoSelection()
        // Read everything in before the list changes, so loading settles under the old layers.
        for (page in document.pages) ensureLoaded(page)
        val copy = layers.duplicate(id) ?: return null
        val group = nextEditGroup++
        val entry = NoteLayers.Removed(copy, at + 1, layers.active, layers.writeTo)
        undoStack += Edit.LayerEntry(historyPage(), entry, gone = false, group = group)
        val changed = ArrayList<Page>()
        val groups = HashMap<Int, Int>()
        for (page in document.pages) {
            if (!page.loaded) continue
            val source = page.allStrokes.filter { StrokeLayers.of(it) == id }
            if (source.isEmpty()) continue
            val copies = source.map { stroke ->
                val twin = runCatching { Stroke(stroke.brush, stroke.inputs, stroke.shape) }
                    .getOrElse { Stroke(stroke.brush, stroke.inputs) }
                val tagGroup = StrokeTags.group(stroke)
                val newGroup = if (tagGroup == 0) 0 else groups.getOrPut(tagGroup) { StrokeTags.newGroup() }
                StrokeTags.set(twin, StrokeTags.tag(StrokeTags.locked(stroke), newGroup))
                StrokeLayers.set(twin, copy.id)
                twin
            }
            page.strokes += copies
            undoStack += Edit.LayerInk(page, copies, gone = false, group = group)
            changed += page
        }
        redoStack.clear()
        afterEdit(*changed.toTypedArray())
        layersChanged()
        return copy
    }

    /** The page a note-wide history step is filed under; any page will do, the one in view reads best. */
    internal fun historyPage(): Page = document.pages[currentPage.coerceIn(document.pages.indices)]

    /** Takes [strokes] off [page], shown or hidden, in one pass over each list. */
    internal fun takeOut(page: Page, strokes: List<Stroke>) {
        val gone: MutableSet<Stroke> = Collections.newSetFromMap(IdentityHashMap())
        gone.addAll(strokes)
        page.strokes.removeAll(gone::contains)
        if (page.hiddenStrokes.isNotEmpty()) page.hiddenStrokes.removeAll(gone::contains)
        dry.dropStrokeIndex(page)
        page.savedOnDisk = 0
    }

    /** Applies a layer step of history forward ([forward]) or back. */
    internal fun applyLayerEntry(edit: Edit.LayerEntry, forward: Boolean) {
        val layers = document.layers
        val step = edit.removed
        if (forward == edit.gone) {
            // A deletion redone, or a duplicate undone: the layer goes.
            layers.remove(step.layer.id)
            if (!edit.gone) {
                // Undoing a duplicate puts the pen and the edit mode back where they were.
                layers.active = step.active.takeIf { a -> a == NoteLayers.ALL || layers.layer(a) != null }
                    ?: NoteLayers.ALL
                layers.writeTo = step.writeTo
            }
        } else if (edit.gone) {
            layers.restore(step)
        } else {
            layers.insert(step.layer, step.at)
        }
    }

    /** Applies a layer's ink step forward ([forward]) or back. */
    internal fun applyLayerInk(edit: Edit.LayerInk, forward: Boolean) {
        if (forward == edit.gone) takeOut(edit.page, edit.strokes)
        else {
            // Back at the end; settling puts them in layer order, or with the hidden ones.
            edit.page.strokes += edit.strokes
            dry.dropStrokeIndex(edit.page)
            edit.page.savedOnDisk = 0
        }
    }

    /** Layer [lockedNoticeLayer] was last said to be unwritable at [lockedNoticeAt]; see [refuseLockedTarget]. */
    internal var lockedNoticeLayer = -1
    internal var lockedNoticeAt = 0L

    /**
     * True when new ink would land on a layer that cannot take it - locked, or
     * hidden - and then nothing is drawn. Says why, once: again only for
     * another layer, after the lock is touched, or after a while, so a pen
     * tapping away at a locked layer does not stack up a message per stroke.
     */
    internal fun refuseLockedTarget(): Boolean {
        val layers = document.layers
        val target = layers.target
        val locked = layers.isLocked(target)
        if (!locked && layers.isVisible(target)) return false
        val now = SystemClock.uptimeMillis()
        if (target != lockedNoticeLayer || now - lockedNoticeAt > LOCKED_NOTICE_MS) {
            lockedNoticeLayer = target
            lockedNoticeAt = now
            val name = layers.layer(target)?.name ?: "This layer"
            val message = if (locked) "Layer '$name' is locked. Unlock it in Layers to write."
                else "Layer '$name' is hidden. Show it in Layers to write."
            KToast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
        }
        return true
    }

    /**
     * The brush wet ink is shown with for [brush]: the target layer's opacity
     * and the page tone, as the committed stroke will look; see [wetInkArgb].
     * Tape is not on a layer and takes the tone alone. The same brush object
     * when neither applies, so the default path allocates nothing.
     */
    internal fun wetBrushFor(brush: Brush): Brush {
        val opacity = if (strokeIsMask) 1f else document.layers.opacityOf(document.layers.target)
        val shown = wetInkArgb(brush.colorIntArgb, opacity, wetToneMatrix)
        if (shown == brush.colorIntArgb) return brush
        // By the brush shown for, so pens taken in turn each keep theirs; a new
        // layer opacity or page tone changes [shown] and makes a new one.
        wetBrushes[brush]?.takeIf { it.colorIntArgb == shown }?.let { return it }
        return brush.copyWithColorIntArgb(colorIntArgb = shown).also { wetBrushes.put(brush, it) }
    }
    internal val wetBrushes = RecentCache<Brush, Brush>(RECENT_BRUSHES)

    /**
     * Wet strokes started in a display colour, and the colour each really is.
     * The finished stroke gets its own colour back before it is kept, so the
     * note and its exports never see the display one.
     */
    internal val wetTrueColors = HashMap<InProgressStrokeId, Int>()

    /** The display colour of the stroke being written, for the prediction head and the afterimage. */
    internal var wetColorArgb = 0

    /** [colorArgb] at the target layer's opacity, for previews drawn inside the page (shapes, polygons). */
    internal fun previewArgb(colorArgb: Int): Int {
        val opacity = document.layers.opacityOf(document.layers.target)
        return if (opacity >= 1f) colorArgb else wetInkArgb(colorArgb, opacity, null)
    }

    /** Everything that can be erased on page [index] goes, in one undo step. Locked objects stay unless erasable. */
    fun clearPage(index: Int) {
        val page = document.pages.getOrNull(index) ?: return
        if (!ensureLoaded(page)) return
        clearLassoSelection()
        clearImageSelection()
        val group = nextEditGroup++
        val gone = page.strokes.filter { (eraseLocked || !StrokeTags.locked(it)) && onActiveLayer(it) }
        if (gone.isNotEmpty()) {
            val goneSet: MutableSet<Stroke> = Collections.newSetFromMap(IdentityHashMap())
            goneSet.addAll(gone)
            page.strokes.removeAll(goneSet::contains)
            dry.removeStrokesFromIndex(page, gone)
            undoStack += Edit.Erased(page, gone, group)
        }
        for (at in page.images.indices.reversed()) {
            val image = page.images[at]
            if (image.locked && !eraseLocked) continue
            page.images.removeAt(at)
            undoStack += Edit.ImageRemoved(page, image, at, group)
        }
        for (at in page.masks.indices.reversed()) {
            undoStack += Edit.MaskRemoved(page, page.masks[at], at, group)
            page.masks.removeAt(at)
        }
        redoStack.clear()
        afterEdit(page)
    }

    /**
     * The writing on every page goes - the strokes, on the layer being
     * written to, locked ones only when the eraser takes those - and the
     * pictures, tape and the PDF stay. One undo step brings it all back.
     * Returns how many pages had writing on them.
     */
    fun clearAllInk(): Int {
        clearLassoSelection()
        clearImageSelection()
        val group = nextEditGroup++
        val changed = ArrayList<Page>()
        for (page in document.pages) {
            if (!ensureLoaded(page)) continue
            val gone = page.strokes.filter { (eraseLocked || !StrokeTags.locked(it)) && onActiveLayer(it) }
            if (gone.isEmpty()) continue
            val goneSet: MutableSet<Stroke> = Collections.newSetFromMap(IdentityHashMap())
            goneSet.addAll(gone)
            page.strokes.removeAll(goneSet::contains)
            dry.removeStrokesFromIndex(page, gone)
            undoStack += Edit.Erased(page, gone, group)
            changed += page
        }
        if (changed.isEmpty()) return 0
        redoStack.clear()
        afterEdit(*changed.toTypedArray())
        return changed.size
    }

    /** Every input of [stroke] inside the loop, judged on at most [WHOLE_CHECK_SAMPLES] of them. */
    internal fun tapStrokeAt(screenX: Float, screenY: Float, index: Int): Boolean {
        val callback = onStrokeTapped ?: return false
        val page = document.pages[index]
        pageLocalInto(screenX, screenY, index, maskProbe)
        val half = MASK_TAP_PX / currentScale() / 2f
        val tip = ImmutableBox.fromCenterAndDimensions(
            ImmutableVec(maskProbe[0], maskProbe[1]), half * 2f, half * 2f,
        )
        val candidates = dry.strokesIn(
            page, maskProbe[0] - half, maskProbe[1] - half, maskProbe[0] + half, maskProbe[1] + half,
        )
        val stroke = with(Intersection) {
            candidates.lastOrNull { tip.intersects(it.shape, IDENTITY) }
        } ?: return false
        return callback(index, stroke)
    }

    internal fun toggleMaskAt(screenX: Float, screenY: Float, index: Int): Boolean {
        val page = pageOf(index) ?: return false
        if (page.masks.isEmpty()) return false
        pageLocalInto(screenX, screenY, index, maskProbe)
        // The tape is a stroke, so what counts as a hit is the same question the
        // eraser asks: does this little box touch the shape.
        val tip = ImmutableBox.fromCenterAndDimensions(
            ImmutableVec(maskProbe[0], maskProbe[1]),
            MASK_TAP_PX / currentScale(),
            MASK_TAP_PX / currentScale(),
        )
        val mask = with(Intersection) {
            page.masks.lastOrNull { tip.intersects(it.stroke.shape, IDENTITY) }
        } ?: return false
        mask.revealed = !mask.revealed
        dry.invalidate()
        return true
    }

    /** Puts every strip on one page up or down at once, for the page list. */
    fun setMasksRevealed(pageIndex: Int, revealed: Boolean) {
        val page = document.pages.getOrNull(pageIndex) ?: return
        for (mask in page.masks) mask.revealed = revealed
        dry.invalidate()
    }

    /** One strip, not the whole page - the list shows each separately. */
    fun setMaskRevealed(pageIndex: Int, maskIndex: Int, revealed: Boolean) {
        val page = document.pages.getOrNull(pageIndex) ?: return
        page.masks.getOrNull(maskIndex)?.revealed = revealed
        dry.invalidate()
    }

    /** Peels every strip off one page. Undoable, one strip at a time. */
    fun clearMasks(pageIndex: Int) {
        val page = document.pages.getOrNull(pageIndex) ?: return
        if (page.masks.isEmpty()) return
        // Backwards, so each recorded index is still the one to put it back at.
        for (at in page.masks.indices.reversed()) {
            undoStack += Edit.MaskRemoved(page, page.masks[at], at)
        }
        page.masks.clear()
        redoStack.clear()
        afterEdit(page)
    }

    /** One strip lifted off for good, undoable like any other edit. */
    fun deleteMask(pageIndex: Int, maskIndex: Int) {
        val page = document.pages.getOrNull(pageIndex) ?: return
        val mask = page.masks.getOrNull(maskIndex) ?: return
        undoStack += Edit.MaskRemoved(page, mask, maskIndex)
        page.masks.removeAt(maskIndex)
        redoStack.clear()
        afterEdit(page)
    }


    /** A text box was resized by hand: the host draws its text again to the box's new width. */
    var onTextBoxResized: ((PageImage) -> Unit)? = null

    /** A text box or sticky note was tapped twice; open it for editing. */
    var onEditTextBox: (() -> Unit)? = null
    internal var lastImageTap = 0L
    internal var pendingTextEdit = false

    /** The page the last capture was taken from, for linking a pasted copy back to it. */
    var lastCapturePage = -1
        private set
    // ---- in-note search results ------------------------------------------

    /** The page an in-note search result is being shown on, or -1. */
    internal var searchHitPage = -1
    /** Its boxes in page-local units; empty flashes the whole page instead. */
    internal var searchHitRects: List<RectF> = emptyList()
    internal val clearSearchHit = Runnable {
        searchHitPage = -1
        searchHitRects = emptyList()
        dry.invalidate()
    }

    /**
     * Brings a search result into view and marks it for a moment: [rects]
     * (page-local) when its place on the page is known, the whole page
     * flashed when it is not. Two redraws, on and off - nothing animates.
     */
    fun showSearchHit(pageIndex: Int, rects: List<RectF>) {
        if (pageIndex !in document.pages.indices) return
        scrollToPage(pageIndex)
        if (rects.isNotEmpty()) {
            val union = RectF(rects[0])
            for (rect in rects) union.union(rect)
            val left = document.leftOf(pageIndex)
            val top = document.topOf(pageIndex)
            val corners = floatArrayOf(left + union.left, top + union.top, left + union.right, top + union.bottom)
            documentToScreen.mapPoints(corners)
            // Paging puts the top of the page in view; a match further down is
            // brought up to a third of the way down the screen.
            val dy = if (corners[1] < 0f || corners[3] > height) height / 3f - corners[1] else 0f
            val dx = if (corners[0] < 0f || corners[2] > width) width / 2f - (corners[0] + corners[2]) / 2f else 0f
            if (dx != 0f || dy != 0f) {
                documentToScreen.postTranslate(dx, dy)
                onTransformChanged()
            }
        }
        searchHitPage = pageIndex
        searchHitRects = rects.map { RectF(it) }
        removeCallbacks(clearSearchHit)
        postDelayed(clearSearchHit, if (rects.isEmpty()) SEARCH_FLASH_MS else SEARCH_HIT_MS)
        dry.invalidate()
    }

    /**
     * Where the [occurrence]th match of [query] is on PDF page [pdfPageIndex],
     * in page-local units; empty when the PDF cannot say. Blocking: call it off
     * the main thread.
     */
    fun pdfMatchBounds(pdfPageIndex: Int, query: String, occurrence: Int): List<RectF> =
        pdf?.matchBounds(pdfPageIndex, query, occurrence).orEmpty()

    /** [pdfMatchBounds] if that page was already searched for [query]; null if not. Does not block. */
    fun cachedPdfMatchBounds(pdfPageIndex: Int, query: String, occurrence: Int): List<RectF>? =
        pdf?.cachedMatchBounds(pdfPageIndex, query, occurrence)

    /** The text of PDF page [pdfPageIndex], from the PDF already open here. Blocking. */
    fun pdfPageText(pdfPageIndex: Int): String = pdf?.textOf(pdfPageIndex).orEmpty()

    /**
     * The last capture's region, kept so the capture dialog can render it again
     * at whatever size is picked for it. Holds its own snapshot of the ink and
     * pictures, so it stays valid while the page carries on being written on.
     */
    @Volatile var lastCapture: CaptureRegion? = null
        private set

    /**
     * The page in view, whole, as a capture, handed to [onCaptured] as a
     * region drawn by hand would be: what a one-tap "send this page" takes.
     */
    fun captureWholePage(index: Int = currentPage) {
        val page = document.pages.getOrNull(index) ?: return
        capturePage = index
        captureRect.set(0f, 0f, page.width, page.height)
        finishCapture()
    }

    internal fun finishCapture() {
        capturing = false
        lastCapturePage = capturePage
        val page = document.pages.getOrNull(capturePage)
        val rect = RectF(captureRect)
        captureRect.setEmpty()
        dry.invalidate()
        if (rect.width() < 8f || rect.height() < 8f) return
        if (capturePage == BOARD_INDEX) { finishBoardCapture(rect); return }
        if (page == null) return

        // Snapshot on the UI thread: the render runs on a worker, and a stroke
        // arriving on the page mid-render would otherwise be a concurrent
        // modification of the list being walked.
        val region = CaptureRegion(
            pageIndex = capturePage,
            rect = rect,
            screenScale = currentScale(),
            pageWidth = page.width,
            pageHeight = page.height,
            pdfIndex = if (page.background == PageBackground.PDF) page.pdfPageIndex else -1,
            strokes = page.strokes.toList(),
            images = page.images.map { it to imageLoader?.invoke(it.id) },
        )
        lastCapture = region
        // What the dialog shows: small and quick. The file that is saved, shared
        // or pasted is rendered again from the region at the size picked there.
        val preview = (CAPTURE_PREVIEW_PX / max(rect.width(), rect.height())).coerceAtMost(CAPTURE_MAX_SCALE)
        refiner.execute {
            val bitmap = renderCapture(region, preview)
            if (bitmap != null) onCaptured?.invoke(bitmap)
        }
    }

    /**
     * A capture taken off the pages: [rect] in document units, with each page it
     * reaches over taken as a region of its own, and the board's ink over them.
     */
    internal fun finishBoardCapture(rect: RectF) {
        val pieces = document.pages.indices.mapNotNull { index ->
            val page = document.pages[index]
            val left = document.leftOf(index)
            val top = document.topOf(index)
            val local = RectF(rect.left - left, rect.top - top, rect.right - left, rect.bottom - top)
            if (!local.intersect(0f, 0f, page.width, page.height)) return@mapNotNull null
            CapturePiece(left, top, CaptureRegion(index, local, currentScale(), page.width, page.height,
                if (page.background == PageBackground.PDF) page.pdfPageIndex else -1,
                page.strokes.toList(), page.images.map { it to imageLoader?.invoke(it.id) }))
        }
        val region = CaptureRegion(BOARD_INDEX, rect, currentScale(), rect.width(), rect.height(), -1,
            boardStrokesIn(rect.left, rect.top, rect.right, rect.bottom) +
                document.board.masks.filter { !it.revealed }.map { it.stroke },
            document.board.images.filter { RectF.intersects(rect, RectF(it.x, it.y, it.x + it.width, it.y + it.height)) }
                .map { it to imageLoader?.invoke(it.id) },
            pieces)
        lastCapture = region
        val preview = (CAPTURE_PREVIEW_PX / max(rect.width(), rect.height())).coerceAtMost(CAPTURE_MAX_SCALE)
        refiner.execute {
            val bitmap = renderCapture(region, preview)
            if (bitmap != null) onCaptured?.invoke(bitmap)
        }
    }

    /**
     * Renders [region] at [scale] pixels per page unit - from the vectors and
     * the PDF, never by enlarging a smaller picture. Blocking: call it off the
     * main thread. The size should come from [planCapture]; the bitmap budget
     * is applied again here as a backstop.
     */
    fun renderCapture(region: CaptureRegion, scale: Float): Bitmap? =
        if (region.pageIndex == BOARD_INDEX) renderBoardRegion(region, scale)
        else renderRegion(region.rect, region.pageWidth, region.pageHeight, region.pdfIndex, region.strokes, region.images, scale)

    /**
     * A capture off the pages: the desk white, each page piece drawn as a page's
     * capture is, then the board's ink, built near the region's corner (the
     * board's numbers are large; see the board's own drawing).
     */
    internal fun renderBoardRegion(region: CaptureRegion, requestedScale: Float): Bitmap? = runCatching {
        val rect = region.rect
        val wanted = requestedScale.takeIf { it.isFinite() && it > 0f } ?: 1f
        val scale = wanted * BitmapBudget.scaleFor(capturePixels(rect.width(), wanted), capturePixels(rect.height(), wanted))
        val width = capturePixels(rect.width(), scale)
        val height = capturePixels(rect.height(), scale)
        val paint = { canvas: Canvas, spent: MutableList<Bitmap> ->
            canvas.drawColor(Color.WHITE)
            for (piece in region.pieces) {
                val local = piece.region.rect
                val w = capturePixels(local.width(), scale)
                val h = capturePixels(local.height(), scale)
                canvas.save()
                canvas.translate((piece.left + local.left - rect.left) * scale, (piece.top + local.top - rect.top) * scale)
                canvas.clipRect(0f, 0f, local.width() * scale, local.height() * scale)
                paintRegion(canvas, local, piece.region.pageWidth, piece.region.pageHeight, piece.region.pdfIndex,
                    piece.region.strokes, piece.region.images, scale, w, h, spent)
                canvas.restore()
            }
            // The board's own text boxes and pictures, under its ink, from their kept pictures.
            for ((image, bitmap) in region.images) {
                if (bitmap == null || bitmap.isRecycled) continue
                val box = RectF((image.x - rect.left) * scale, (image.y - rect.top) * scale,
                    (image.x + image.width - rect.left) * scale, (image.y + image.height - rect.top) * scale)
                canvas.save()
                if (image.rotation != 0f) canvas.rotate(image.rotation, box.centerX(), box.centerY())
                canvas.drawBitmap(bitmap, null, box, Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (image.opacity * 255).toInt() })
                canvas.restore()
            }
            val renderer = CanvasStrokeRenderer.create(PencilTextureStore)
            val transform = Matrix()
            val epsilon = epsilonFor(scale)
            canvas.save()
            canvas.scale(scale, scale)
            for (stroke in region.strokes) {
                val near = nearOrigin(stroke, rect.left, rect.top, epsilon) ?: continue
                renderer.draw(canvas, near, transform)
            }
            canvas.restore()
        }
        renderOnGpu(width, height, paint) ?: run {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val spent = ArrayList<Bitmap>()
            paint(Canvas(bitmap), spent)
            spent.forEach { it.recycle() }
            bitmap
        }
    }.getOrNull()

    /** [stroke] built again moved by (-[dx], -[dy]), at [epsilon]: small numbers for a board stroke far down a note. */
    internal fun nearOrigin(stroke: Stroke, dx: Float, dy: Float, epsilon: Float): Stroke? = runCatching {
        val scratch = StrokeInput()
        val inputs = MutableStrokeInputBatch()
        for (i in 0 until stroke.inputs.size) {
            val input = stroke.inputs.populate(i, scratch)
            inputs.add(type = input.toolType, x = input.x - dx, y = input.y - dy, elapsedTimeMillis = input.elapsedTimeMillis,
                pressure = input.pressure, tiltRadians = input.tiltRadians, orientationRadians = input.orientationRadians)
        }
        Stroke(stroke.brush.copy(epsilon = inkEpsilon(stroke.brush.family, stroke.brush.size, epsilon)), inputs.toImmutable())
    }.getOrNull()

    /**
     * Draws one page's [rect] into a bitmap at [requestedScale]: background,
     * pictures, then ink. Through the GPU, as the page on screen is, so every
     * brush comes out as it is seen; on a bitmap of its own only where that
     * is not available.
     */
    internal fun renderRegion(
        rect: RectF,
        pageWidth: Float,
        pageHeight: Float,
        pdfIndex: Int,
        strokes: List<Stroke>,
        images: List<Pair<PageImage, Bitmap?>>,
        requestedScale: Float,
    ): Bitmap? = runCatching {
        val wanted = requestedScale.takeIf { it.isFinite() && it > 0f } ?: 1f
        val scale = wanted * BitmapBudget.scaleFor(
            capturePixels(rect.width(), wanted), capturePixels(rect.height(), wanted))
        // Counted the way the capture dialog counts, so what it promised is what comes out.
        val width = capturePixels(rect.width(), scale)
        val height = capturePixels(rect.height(), scale)
        val paint = { canvas: Canvas, spent: MutableList<Bitmap> ->
            paintRegion(canvas, rect, pageWidth, pageHeight, pdfIndex, strokes, images, scale, width, height, spent)
        }
        renderOnGpu(width, height, paint) ?: run {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val spent = ArrayList<Bitmap>()
            paint(Canvas(bitmap), spent)
            spent.forEach { it.recycle() }
            bitmap
        }
    }.getOrNull()

    /** [renderRegion]'s drawing, on whichever canvas it is given; see [renderOnGpu] for [spent]. */
    internal fun paintRegion(
        canvas: Canvas,
        rect: RectF,
        pageWidth: Float,
        pageHeight: Float,
        pdfIndex: Int,
        strokes: List<Stroke>,
        images: List<Pair<PageImage, Bitmap?>>,
        scale: Float,
        width: Int,
        height: Int,
        spent: MutableList<Bitmap>,
    ) {
        canvas.drawColor(Color.WHITE)
        canvas.scale(scale, scale)
        canvas.translate(-rect.left, -rect.top)

        if (pdfIndex >= 0) {
            // Only the region, rasterised at the output size: the whole page at
            // a 4x capture's density was many times the pixels, and the source
            // of the blur when the budget then shrank it.
            val crop = pdf?.renderCropNow(pdfIndex, rect, width, height)
            if (crop != null) {
                canvas.drawBitmap(crop, null, rect, null)
                spent += crop
            } else {
                pdf?.renderNow(pdfIndex, (pageWidth * scale).toInt().coerceIn(1, PdfSource.baseWidthLimit()))?.let {
                    canvas.drawBitmap(it, null, RectF(0f, 0f, pageWidth, pageHeight), null)
                }
            }
        }
        for ((placement, picture) in images) {
            if (picture == null) continue
            // A picture kept on the GPU cannot be drawn on a bitmap's own canvas.
            if (!canvas.isHardwareAccelerated && picture.config == Bitmap.Config.HARDWARE) continue
            canvas.drawBitmap(
                picture,
                null,
                RectF(
                    placement.x,
                    placement.y,
                    placement.x + placement.width,
                    placement.y + placement.height,
                ),
                null,
            )
        }
        val renderer = CanvasStrokeRenderer.create(PencilTextureStore)
        val transform = Matrix()
        // Each stroke's mesh was built for the zoom it was last seen at; one
        // inside the region and coarser than this scale needs is rebuilt from
        // its inputs, so a 4x capture is sharp ink rather than magnified facets.
        val epsilon = epsilonFor(scale)
        drawLayered(canvas, strokes, drawnLook, null, include = { stroke ->
            val box = stroke.shape.computeBoundingBox()
            box == null || !(box.xMax < rect.left || box.xMin > rect.right ||
                box.yMax < rect.top || box.yMin > rect.bottom)
        }) { stroke ->
            val fine = inkEpsilon(stroke.brush.family, stroke.brush.size, epsilon)
            val drawn = if (stroke.brush.epsilon > fine + EPSILON_SLOP) {
                runCatching { Stroke(stroke.brush.copy(epsilon = fine), stroke.inputs) }.getOrDefault(stroke)
            } else stroke
            renderer.draw(canvas, drawn, transform)
        }
    }

    internal var erasePartialAtStart = false
    internal val partialEraseBatch = EraseBatch()
    internal val eraseTransaction = EraseTransaction<Stroke>()
    internal var eraseFramePosted = false
    internal val eraseFrame = Choreographer.FrameCallback {
        eraseFramePosted = false
        if (!disposed && erasing) flushPartialErase()
    }

    internal fun cancelEraseFrame() {
        if (eraseFramePosted) Choreographer.getInstance().removeFrameCallback(eraseFrame)
        eraseFramePosted = false
    }

    internal fun eraseAlong(event: MotionEvent, pointerIndex: Int, force: Boolean = false) {
        if (!erasePartialAtStart) { eraseWholeAlong(event, pointerIndex, force); return }
        val page = activePage ?: return
        val index = if (page === document.board) BOARD_INDEX else document.pages.indexOf(page)
        if (index == -1) return
        fun queue(x: Float, y: Float, pressure: Float, time: Long) {
            pageLocalInto(x, y, index, erasePagePoint)
            val scale = if (pressureEraser && strokePressureReal && event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_STYLUS)
                pressureEraserScale(pressure) else 1f
            partialEraseBatch.append(erasePagePoint[0], erasePagePoint[1], eraserPageWidth() * scale / 2f, time)
        }
        for (h in 0 until event.historySize) queue(event.getHistoricalX(pointerIndex,h), event.getHistoricalY(pointerIndex,h),
            event.getHistoricalPressure(pointerIndex,h), event.getHistoricalEventTime(h))
        queue(event.getX(pointerIndex), event.getY(pointerIndex), event.getPressure(pointerIndex), event.eventTime)
        val scale = if (pressureEraser && strokePressureReal && event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_STYLUS)
            pressureEraserScale(event.getPressure(pointerIndex)) else 1f
        showEraserCursor(event.getX(pointerIndex), event.getY(pointerIndex), eraserScreenRadius() * scale)
        if (partialEraseBatch.count > 0 && !eraseFramePosted) {
            eraseFramePosted = true
            Choreographer.getInstance().postFrameCallback(eraseFrame)
        }
    }

    /** Classify every sweep against the original stroke, then rebuild each retained piece once. */
    internal fun flushPartialErase() {
        cancelEraseFrame()
        val k = partialEraseBatch.count
        if (k == 0) return
        val page = activePage ?: run { partialEraseBatch.reset(); return }
        val started = if (latencyMonitoringEnabled) System.nanoTime() else 0L
        val oldest = partialEraseBatch.oldestMillis
        val sweeps = partialEraseBatch.data
        var left = Float.POSITIVE_INFINITY; var top = left
        var right = Float.NEGATIVE_INFINITY; var bottom = right
        for (i in 0 until k) {
            val p=i*5;val r=sweeps[p+4]
            left=min(left,min(sweeps[p],sweeps[p+2])-r);top=min(top,min(sweeps[p+1],sweeps[p+3])-r)
            right=max(right,max(sweeps[p],sweeps[p+2])+r);bottom=max(bottom,max(sweeps[p+1],sweeps[p+3])+r)
        }
        val candidates = if (page === document.board) boardStrokesIn(left,top,right,bottom) else dry.strokesIn(page,left,top,right,bottom)
        val replacements = IdentityHashMap<Stroke,List<Stroke>>()
        var built = 0
        for (stroke in candidates) {
            if (((!eraseInk || !eraseHighlighter) && !erasable(stroke)) || (!eraseLocked && StrokeTags.locked(stroke)) || !onActiveLayer(stroke)) continue
            val parts = splitStroke(stroke, sweeps, k) ?: continue
            parts.forEach { StrokeTags.carry(stroke,it) }
            built += parts.size; replacements[stroke] = parts
        }
        var changed = replacements.isNotEmpty()
        if (replacements.isNotEmpty()) {
            val current = page.strokes
            val next = ArrayList<Stroke>(current.size + built)
            for (i in current.indices) {
                val stroke=current[i];val pieces=replacements[stroke]
                if (pieces == null) next += stroke
                else {
                    eraseTransaction.record(current,stroke,pieces)
                    next.addAll(pieces)
                }
            }
            current.clear();current.addAll(next)
            page.savedOnDisk=0
        }
        if (eraseTape) for (i in page.masks.indices.reversed()) {
            val mask=page.masks[i]
            prepareErasePoints(mask.stroke)
            if (partialEraseWorkspace.fragments(sweeps,k,mask.stroke.brush.size/2f) != null) {
                page.masks.removeAt(i);undoStack+=Edit.MaskRemoved(page,mask,i,activeEraseGroup);changed=true
            }
        }
        if (eraseImages || eraseText) for (i in page.images.indices.reversed()) {
            val image=page.images[i]
            if (image.locked && !eraseLocked) continue
            if (if (image.textContent != null) !eraseText else !eraseImages) continue
            if ((0 until k).any { sweepHitsBox(sweeps,it*5,image.x,image.y,image.x+image.width,image.y+image.height) }) {
                page.images.removeAt(i);undoStack+=Edit.ImageRemoved(page,image,i,activeEraseGroup);changed=true
            }
        }
        partialEraseBatch.drained()
        if (changed) {
            redoStack.clear();eraseChanged=true;page.dirty=true;page.revision++
            // Even equal-count replacements must invalidate tile, bitmap and display-list caches.
            inkCacheWorkGeneration++
            dry.invalidate()
        }
        if (started != 0L) {
            val now=System.nanoTime()
            latency.record(PerformanceMetric.ERASE_WORK,now-started)
            latency.record(PerformanceMetric.ERASE_APPLY,now-oldest*1_000_000L)
        }
    }

    internal fun eraseWholeAlong(event: MotionEvent, pointerIndex: Int, force: Boolean = false) {
        val page = activePage ?: return
        val onBoard = page === document.board
        val index = if (onBoard) BOARD_INDEX else document.pages.indexOf(page)
        if (index == -1) return
        val screenX = event.getX(pointerIndex)
        val screenY = event.getY(pointerIndex)
        // A finger reports no real pressure, so only the pen's grows. The set
        // size is the lightest touch: pressing only ever makes it bigger, so a
        // pen landing on a stroke - at next to no pressure - already erases at
        // full size instead of starting as a pinprick.
        val squeeze = if (pressureEraser && strokePressureReal &&
            event.getToolType(pointerIndex) == MotionEvent.TOOL_TYPE_STYLUS) {
            pressureEraserScale(event.getPressure(pointerIndex))
        } else 1f
        showEraserCursor(screenX, screenY, eraserScreenRadius() * squeeze)
        val eraserSize = eraserPageWidth() * squeeze
        pageLocalInto(screenX, screenY, index, erasePagePoint)
        val x = erasePagePoint[0]
        val y = erasePagePoint[1]
        if (hasLastErasePoint) {
            val dx = x - lastEraseX
            val dy = y - lastEraseY
            // The previous square tip already covers this movement. Waiting for
            // a useful distance avoids dense-page intersection work at 240 Hz;
            // the next segment, or the forced UP sample, covers the whole gap.
            if (!shouldProcessEraserMove(dx, dy, eraserSize, force)) return
        }
        val hadPrevious = hasLastErasePoint
        val previousX = lastEraseX
        val previousY = lastEraseY
        lastEraseX = x
        lastEraseY = y
        hasLastErasePoint = true
        val segment = if (hadPrevious) {
            ImmutableSegment(
                ImmutableVec(previousX, previousY),
                ImmutableVec(x, y),
            )
        } else null
        // The tip is a square of eraserSize around where the pen is now; the
        // segment covers the gap to the previous sample, so a fast swipe still
        // erases along its whole path instead of leaving holes between samples.
        val tip = ImmutableBox.fromCenterAndDimensions(
            ImmutableVec(x, y),
            eraserSize,
            eraserSize,
        )
        val radius = eraserSize / 2f
        val candidateLeft = min(if (hadPrevious) previousX else x, x) - radius
        val candidateTop = min(if (hadPrevious) previousY else y, y) - radius
        val candidateRight = max(if (hadPrevious) previousX else x, x) + radius
        val candidateBottom = max(if (hadPrevious) previousY else y, y) + radius
        val candidates = if (onBoard) boardStrokesIn(candidateLeft, candidateTop, candidateRight, candidateBottom)
            else dry.strokesIn(page, candidateLeft, candidateTop, candidateRight, candidateBottom)
        // Whole-stroke by default; [partialEraser] then cuts the hits apart
        // below instead of removing them.
        //
        // intersects() is a member extension on the Intersection object, so it
        // only resolves inside its scope.
        eraseStrokeHits.clear()
        eraseStrokeHitSet.clear()
        // Both on is the default and costs nothing; only a filter asks about families.
        val filtered = !eraseInk || !eraseHighlighter
        with(Intersection) {
            for (candidate in candidates) {
                if (filtered && !erasable(candidate)) continue
                if (!eraseLocked && StrokeTags.locked(candidate)) continue
                if (!onActiveLayer(candidate)) continue
                if ((segment?.intersects(candidate.shape, IDENTITY) == true) ||
                    tip.intersects(candidate.shape, IDENTITY)
                ) {
                    eraseStrokeHits += candidate
                    eraseStrokeHitSet += candidate
                }
            }
        }
        eraseMaskHits.clear()
        if (eraseTape) with(Intersection) {
            for (mask in page.masks) {
                if ((segment?.intersects(mask.stroke.shape, IDENTITY) == true) ||
                    tip.intersects(mask.stroke.shape, IDENTITY)
                ) eraseMaskHits += mask
            }
        }
        // Pictures and text boxes go whole, when asked for, if the tip's sweep reaches their box.
        var imagesErased = false
        if (eraseImages || eraseText) {
            val sweepLeft = candidateLeft
            val sweepTop = candidateTop
            val sweepRight = candidateRight
            val sweepBottom = candidateBottom
            for (at in page.images.indices.reversed()) {
                val image = page.images[at]
                if (image.locked && !eraseLocked) continue
                if (if (image.textContent != null) !eraseText else !eraseImages) continue
                if (image.x > sweepRight || image.x + image.width < sweepLeft ||
                    image.y > sweepBottom || image.y + image.height < sweepTop) continue
                page.images.removeAt(at)
                undoStack += Edit.ImageRemoved(page, image, at, activeEraseGroup)
                imagesErased = true
            }
        }
        if (eraseStrokeHits.isEmpty() && eraseMaskHits.isEmpty()) {
            if (imagesErased) {
                redoStack.clear()
                eraseChanged = true
                page.dirty = true
                dry.postInvalidateOnAnimation()
            }
            return
        }
        // Backwards, so each recorded index is still where it goes back.
        for (i in eraseMaskHits.lastIndex downTo 0) {
            val mask = eraseMaskHits[i]
            val at = page.masks.indexOfFirst { it === mask }
            if (at < 0) continue
            page.masks.removeAt(at)
            undoStack += Edit.MaskRemoved(page, mask, at, activeEraseGroup)
        }
        val erased = if (eraseStrokeHits.isEmpty()) null else ArrayList(eraseStrokeHits)
        if (erased != null) {
            removeByIdentity(page.strokes, erased, eraseStrokeHitSet::contains)
            // Before the pieces go in: removal marks the index current, and
            // the appended pieces must still read as new to it.
            dry.removeStrokesFromIndex(page, erased)
            undoStack += Edit.Erased(page, erased, activeEraseGroup)
        }
        redoStack.clear()
        // Keep the hot eraser loop local to the View. A Compose state write,
        // autosave restart and mesh-refine request for every 240 Hz sample was
        // the dominant pause on dense pages; commit the gesture once at lift.
        eraseChanged = true
        page.dirty = true
        dry.postInvalidateOnAnimation()
    }

    internal val highlighterFamily by lazy { Tool.HIGHLIGHTER.brushFamily() }

    internal fun isHighlighter(stroke: Stroke): Boolean =
        stroke.brush.family.let { it === highlighterFamily || it == highlighterFamily }

    internal fun erasable(stroke: Stroke): Boolean =
        if (isHighlighter(stroke)) eraseHighlighter else eraseInk

    /** The pieces of [stroke] the eraser swept a→b did not reach, or null if it reached none. */
    internal val partialEraseWorkspace = PartialEraseWorkspace()

    internal fun prepareErasePoints(stroke: Stroke) {
        val inputs = stroke.inputs
        partialEraseWorkspace.prepare(inputs.size)
        val sample = StrokeInput()
        for (i in 0 until inputs.size) {
            inputs.populate(i, sample)
            partialEraseWorkspace.put(i, sample.x, sample.y)
        }
    }

    @OptIn(androidx.ink.brush.ExperimentalInkCustomBrushApi::class)
    internal fun splitStroke(stroke: Stroke, sweeps: FloatArray, sweepCount: Int): List<Stroke>? {
        val inputs = stroke.inputs
        val count = inputs.size
        if (count == 0) return null
        prepareErasePoints(stroke)
        val spans = partialEraseWorkspace.fragments(sweeps, sweepCount, stroke.brush.size / 2f) ?: return null
        val a = StrokeInput(); val b = StrokeInput()
        return spans.map { span ->
            val batch = MutableStrokeInputBatch()
            batch.setNoiseSeed(inputs.getNoiseSeed())
            fun at(position: Double) {
                val index = kotlin.math.floor(position).toInt().coerceIn(0, count - 1)
                val t = (position - index).toFloat().coerceIn(0f, 1f)
                inputs.populate(index, a)
                if (t <= 0f || index == count - 1) batch.add(a)
                else {
                    inputs.populate(index + 1, b)
                    batch.add(type = a.toolType, x = a.x + (b.x - a.x) * t, y = a.y + (b.y - a.y) * t,
                        elapsedTimeMillis = a.elapsedTimeMillis + ((b.elapsedTimeMillis - a.elapsedTimeMillis) * t).toLong(),
                        strokeUnitLengthCm = a.strokeUnitLengthCm, pressure = lerpInput(a.pressure, b.pressure, t),
                        tiltRadians = lerpInput(a.tiltRadians, b.tiltRadians, t),
                        orientationRadians = inkOrientationBetween(a.orientationRadians, b.orientationRadians, t))
                }
            }
            fun snap(value: Double): Double {
                val rounded = kotlin.math.round(value)
                return if (kotlin.math.abs(value-rounded) <= 1e-9) rounded else value
            }
            val from=snap(span.from);val to=snap(span.to)
            at(from)
            var index = kotlin.math.floor(from).toInt() + 1
            while (index.toDouble() < to - 1e-9) { inputs.populate(index++, a); batch.add(a) }
            at(to)
            Stroke(stroke.brush, batch)
        }
    }

    /** Pressure, tilt and orientation are absent as -1; between absent and present stays absent. */
    internal fun lerpInput(a: Float, b: Float, t: Float): Float =
        if (a < 0f || b < 0f) a else a + (b - a) * t

    internal fun sealEraseHistory() {
        val page = activePage ?: return
        val patch = eraseTransaction.finish(page.strokes) ?: return
        undoStack += Edit.Erased(page,patch.removed,activeEraseGroup,patch.removedAt)
        patch.added.forEachIndexed { i,stroke -> undoStack += Edit.Drawn(page,stroke,activeEraseGroup,patch.addedAt[i]) }
    }

    internal fun finishEraseGesture() {
        flushPartialErase()
        sealEraseHistory()
        if (!eraseChanged) return
        activePage?.let { afterEdit(it) }
    }

    /** Removes finished live strokes after the frame that draws them dry is committed; see CompatWetInkView.handOff. */
    internal fun retireWetAfterFrame(ids: Set<InProgressStrokeId>) {
        if (ids.isEmpty()) return
        if (!isAttachedToWindow || disposed) { wet.removeFinishedStrokes(ids); return }
        var retired = false
        val retire = Runnable {
            if (retired) return@Runnable
            retired = true
            if (!disposed) wet.removeFinishedStrokes(ids)
        }
        viewTreeObserver.registerFrameCommitCallback { Choreographer.getInstance().postFrameCallback { retire.run() } }
        postDelayed(retire, WET_HANDOFF_TIMEOUT_MS)
    }

    override fun onStrokesFinished(finished: Map<InProgressStrokeId, Stroke>) {
        val commitStarted = if (latencyMonitoringEnabled) System.nanoTime() else 0L
        pendingStrokeCommits.removeAll(finished.keys)
        // Ink hands finished strokes back in batches: one lifted while the next
        // is already being written waits for that one. So each goes to the page
        // it was started on, as what it was started as - not to the page and
        // mode of whichever stroke happens to be newest when the batch lands.
        val group = nextEditGroup++
        val committedByPage = LinkedHashMap<Page, ArrayList<Stroke>>(2)
        val lifted = LongArray(if (commitStarted != 0L) finished.size else 0)
        var liftedCount = 0
        for ((wetId, wetStroke) in finished) {
            val start = wetStarts.remove(wetId)
            if (commitStarted != 0L && start != null && start.liftedNanos != 0L) {
                lifted[liftedCount++] = start.liftedNanos
                latency.record(PerformanceMetric.PEN_FINALIZE_WAIT, commitStarted - start.liftedNanos)
            }
            val page = start?.page ?: activePage ?: continue
            val asMask = start?.mask ?: strokeIsMask
            val recognize = start?.recognize ?: recognizeOnFinish
            // Back to the saved family and the stroke's own colour if it was
            // shown in another; the tip is unchanged, so the mesh is reused.
            val storedFamily = Tool.storedFamilyOf(wetStroke.brush.family)
            val trueColor = wetTrueColors.remove(wetId)
            val familyBrush = if (storedFamily === wetStroke.brush.family) wetStroke.brush
                else wetStroke.brush.copy(family = storedFamily)
            val storedBrush = if (trueColor == null || trueColor == familyBrush.colorIntArgb) familyBrush
                else familyBrush.copyWithColorIntArgb(colorIntArgb = trueColor)
            val restyled = if (storedBrush === wetStroke.brush) wetStroke
                else wetStroke.copy(storedBrush)
            // A board stroke written near its origin goes back to where it is.
            val finishedStroke = if (start == null || (start.originX == 0f && start.originY == 0f)) restyled
                else translate(restyled, start.originX, start.originY)
            val finishedTool = Tool.ofBrushFamily(finishedStroke.brush.family)
            val stroke = when {
                // Developer mode can leave every stroke exactly as it was written.
                !InkTuning.tidyAtLift -> finishedStroke
                // One pass, one rebuild at most: the spur and the dwell tidying
                // used to build a stroke each, so a pen-up tessellated twice.
                finishedTool == Tool.PEN -> tidiedPenStroke(finishedStroke)
                // Dabs are laid by distance from the first input; dropping
                // one would move every dab after it, and a cap spur cannot
                // be seen under a scatter anyway.
                finishedTool.isDabbed() -> finishedStroke
                finishedTool.isFreehandPen() -> withoutSpursAndDwells(finishedStroke)
                else -> finishedStroke
            }

            if (start != null && start.benchmarkSession != 0L) {
                // A late callback from a cancelled run must never become a real note edit.
                benchmarkInk.add(start.benchmarkSession, page, stroke)
                continue
            }
            val committed = committedByPage.getOrPut(page) { ArrayList(1) }
            if (asMask) {
                val mask = PageMask(stroke)
                page.masks += mask
                undoStack += Edit.MaskAdded(page, mask, group)
            } else if (page !== document.board && scribbleErase && !benchWriting && finishedTool.isFreehandPen() &&
                scribbleOut(page, stroke, group)) {
                // The scribble took the ink under it and is not kept itself.
            } else {
                val shape = when {
                    // A held highlighter only ever straightens: it marks lines of text.
                    recognize && finishedTool == Tool.HIGHLIGHTER && stroke.inputs.size >= 2 -> {
                        val first = stroke.inputs.get(0)
                        val last = stroke.inputs.get(stroke.inputs.size - 1)
                        RecognizedShape(ShapeKind.LINE, first.x, first.y, last.x, last.y)
                    }
                    // Unheld, only the few shapes writing is unlikely to look
                    // like; held, every shape the recogniser knows.
                    (autoShapeRecognitionEnabled || recognize) && !benchWriting &&
                        Tool.ofBrushFamily(stroke.brush.family).isFreehandPen() ->
                        recognizeStroke(stroke, held = recognize)?.let { fit ->
                            stroke.inputs.get(0).let { first -> startingAt(fit, first.x, first.y) }
                        }
                    else -> null
                }
                if (shape != null) {
                    val parts = shape.outline?.let { recognizedStrokes(shape, it, stroke.brush) } ?: shapeStrokes(
                        shape.kind, floatArrayOf(shape.fromX, shape.fromY),
                        floatArrayOf(shape.toX, shape.toY), stroke.brush,
                    )
                    for (part in parts) {
                        page.strokes += part
                        undoStack += Edit.Drawn(page, part, group)
                        committed += part
                    }
                } else {
                    // Wet ink, shape recognition and the saved stroke now
                    // share the same stabilized streaming trajectory.
                    page.strokes += stroke
                    undoStack += Edit.Drawn(page, stroke, group)
                    committed += stroke
                }
            }
        }
        if (committedByPage.isNotEmpty()) redoStack.clear()
        recognizeOnFinish = false
        // Let go of the live strokes only once a frame showing them on the page has been committed: removed
        // at once, a dense page whose next frame took longer showed the stroke in neither, a blink at pen-up.
        retireWetAfterFrame(finished.keys.toSet())
        if (compatWetStrokeId in finished.keys) compatWetStrokeId = null
        for ((page, committed) in committedByPage) {
            if (committed.isNotEmpty() && page !== document.board) {
                onStrokesCommitted?.invoke(document.pages.indexOf(page), committed)
            }
        }
        // One edit for the batch, whatever pages it touched: one redraw, one save request.
        if (committedByPage.isNotEmpty()) afterEdit(*committedByPage.keys.toTypedArray()) else dry.invalidate()
        // After the page was invalidated: the compatible ink waits for the
        // frame that draws these strokes before it lets go of them.
        compatWet.handOff(finished.keys)
        // Each stroke from its own lift: a batch that waited on a later stroke
        // shows as the wait it was, not as the newest stroke's.
        if (liftedCount > 0) {
            val now = System.nanoTime()
            for (i in 0 until liftedCount) latency.addPenFinalize(now - lifted[i])
        }
        if (commitStarted != 0L) latency.record(PerformanceMetric.PEN_COMMIT_WORK, System.nanoTime() - commitStarted)
        if (pendingClose != null) completePendingClose()
    }

    /** Where a pen stroke was started, and as what, until Ink hands it back finished. */
    internal class WetStart(
        val page: Page,
        val mask: Boolean,
        /** Where a board stroke was built from; it goes back by this at pen-up. */
        val originX: Float = 0f,
        val originY: Float = 0f,
        val benchmarkSession: Long = 0L,
    ) {
        /** When its pen lifted, for PEN_FINALIZE; 0 when not measured. */
        var liftedNanos = 0L
        /** Held still at its end long enough to be straightened or recognised; see holdToDraw. */
        var recognize = false
    }
    internal val wetStarts = HashMap<InProgressStrokeId, WetStart>()

    /**
     * Erases the ink [scribble] scribbles over, as part of edit [group]. Runs
     * once per stroke at pen-up, never while writing. Only strokes whose middle
     * lies under the scribble and whose ink it touches go, so a scribble across
     * the end of a long line does not take the whole line with it.
     */
    internal fun scribbleOut(page: Page, scribble: Stroke, group: Long): Boolean {
        val inputs = scribble.inputs
        val count = inputs.size
        if (count < 8) return false
        val xs = FloatArray(count)
        val ys = FloatArray(count)
        val sample = StrokeInput()
        for (i in 0 until count) {
            inputs.populate(i, sample)
            xs[i] = sample.x
            ys[i] = sample.y
        }
        if (!isScribble(xs, ys, count)) return false
        val box = scribble.shape.computeBoundingBox() ?: return false
        val hits = ArrayList<Stroke>()
        with(Intersection) {
            for (candidate in dry.strokesIn(page, box.xMin, box.yMin, box.xMax, box.yMax)) {
                if (!eraseLocked && StrokeTags.locked(candidate)) continue
                if (!onActiveLayer(candidate)) continue
                val bounds = candidate.shape.computeBoundingBox() ?: continue
                val cx = (bounds.xMin + bounds.xMax) / 2f
                val cy = (bounds.yMin + bounds.yMax) / 2f
                if (cx < box.xMin || cx > box.xMax || cy < box.yMin || cy > box.yMax) continue
                if (candidate.shape.intersects(scribble.shape, IDENTITY, IDENTITY)) hits += candidate
            }
        }
        if (hits.isEmpty()) return false
        val gone: MutableSet<Stroke> = Collections.newSetFromMap(IdentityHashMap())
        gone.addAll(hits)
        page.strokes.removeAll(gone::contains)
        dry.removeStrokesFromIndex(page, hits)
        undoStack += Edit.Erased(page, hits, group)
        return true
    }

    /** What [stroke] looks like as a shape; [held] strokes asked to be one, so more shapes qualify. */
    internal fun recognizeStroke(stroke: Stroke, held: Boolean): RecognizedShape? {
        val sample = StrokeInput()
        val points = (0 until stroke.inputs.size).map { index ->
            stroke.inputs.populate(index, sample)
            floatArrayOf(sample.x, sample.y)
        }
        return recognizeShape(points, held, axisSnapEnabled)
    }

    /** Committed ink and paper. Wet ink keeps its own front buffer above this. */
    internal inner class DryLayer(context: Context) : android.view.View(context) {
        var lastVisibleStrokes = 0
            private set
        var lastDrawMs = 0.0
            private set
        private val renderer = ViewStrokeRenderer(
            CanvasStrokeRenderer.create(PencilTextureStore),
            this,
        )
        private val viewport = FloatArray(4)
        private val pageRect = RectF()
        private val paper = Paint().apply { color = Color.WHITE; isAntiAlias = true }
        private val shadow = Paint().apply { color = 0x22000000; isAntiAlias = true }
        private val rule = Paint().apply {
            color = 0xFFD8E2EC.toInt()
            strokeWidth = 2f
            isAntiAlias = true
        }
        private val bitmapPaint = Paint().apply {
            // Filtering matters (the bitmap is scaled); antialiasing does not,
            // since the destination is an axis-aligned rect, and asking for it
            // pushes the draw onto a slower path.
            isFilterBitmap = true
        }
        private val selectionPaint = Paint().apply {
            isAntiAlias = true
            color = 0x553B7DDD
        }
        private val highlighterMultiply = Paint().apply { blendMode = BlendMode.MULTIPLY }
        private val crop = RectF()
        private val destination = RectF()
        private val imageRect = RectF()
        private val overlay = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
        }
        private val marquee = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            color = 0xFF3B7DDD.toInt()
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(12f, 10f), 0f)
        }
        private val marqueeFill = Paint().apply { color = 0x223B7DDD }
        private val searchHitFill = Paint().apply { color = 0x55FFC107 }
        private val searchHitEdge = Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            color = 0xFFFF9800.toInt()
        }
        private val searchFlash = Paint().apply { color = 0x223B7DDD }
        private val searchHitBox = RectF()

        /** Where an in-note search result is, over everything else on its page. */
        private fun drawSearchHit(canvas: Canvas, page: Page) {
            val rects = searchHitRects
            if (rects.isEmpty()) {
                canvas.drawRect(0f, 0f, page.width, page.height, searchFlash)
                return
            }
            val pad = SEARCH_HIT_PAD_PX / currentScale().coerceAtLeast(0.01f)
            searchHitEdge.strokeWidth = 2f / currentScale().coerceAtLeast(0.01f)
            for (rect in rects) {
                searchHitBox.set(rect.left - pad, rect.top - pad, rect.right + pad, rect.bottom + pad)
                canvas.drawRoundRect(searchHitBox, pad, pad, searchHitFill)
                canvas.drawRoundRect(searchHitBox, pad, pad, searchHitEdge)
            }
        }
        private val outlines = java.util.WeakHashMap<Stroke, android.graphics.Path>()
        private val outlinePoint = MutableVec()
        private val selectionBox = RectF()
        private val gapBox = RectF()
        private var lassoDashScale = Float.NaN
        private var lassoDashEffect: android.graphics.DashPathEffect? = null
        private val handle = Paint().apply { isAntiAlias = true; color = 0xFF3B7DDD.toInt() }

        // Twins share the stroke's inputs and mesh, so they cost a Brush and a
        // Stroke wrapper each. Weak keys: a stroke that leaves the page goes.
        private val meshTwins = java.util.WeakHashMap<Stroke, Stroke>()
        private val noMeshTwin: MutableSet<Stroke> =
            Collections.newSetFromMap(java.util.WeakHashMap())

        private val highlightStates = IdentityHashMap<Page, HighlightState>()

        /**
         * Whether any stroke on the page is highlighter ink. Asked every frame,
         * and comparing brush families stroke by stroke was a full pass over a
         * dense page each time; the answer only changes when the strokes do.
         */
        fun pageHasHighlighter(page: Page): Boolean {
            highlightStates[page]?.takeIf {
                it.revision == page.revision && it.meshRevision == page.meshRevision &&
                    it.size == page.strokes.size
            }?.let { return it.has }
            val family = Tool.HIGHLIGHTER.brushFamily()
            val has = page.strokes.any { it.brush.family == family }
            highlightStates[page] = HighlightState(page.revision, page.meshRevision, page.strokes.size, has)
            return has
        }

        private var playbackAllowed: Set<Stroke> = emptySet()
        private var playbackAllowedPage: Page? = null
        private var playbackAllowedCount = -1

        private fun playbackStrokes(page: Page, count: Int): Set<Stroke> {
            if (playbackAllowedPage !== page || playbackAllowedCount != count) {
                val allowed: MutableSet<Stroke> = Collections.newSetFromMap(IdentityHashMap())
                for (i in 0 until minOf(count, page.strokes.size)) allowed += page.strokes[i]
                playbackAllowed = allowed
                playbackAllowedPage = page
                playbackAllowedCount = count
            }
            return playbackAllowed
        }

        /** Takes twins prepared off the UI thread; a null twin means draw the stroke as is. */
        fun adoptTwins(prepared: List<Pair<Stroke, Stroke?>>) {
            for ((stroke, twin) in prepared) {
                if (twin != null) meshTwins[stroke] = twin else noMeshTwin += stroke
            }
        }

        private val inkNodes = object : LinkedHashMap<Page, InkNode>(8, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Page, InkNode>): Boolean {
                val evict = size > MAX_INK_NODES
                if (evict) eldest.value.node.discardDisplayList()
                return evict
            }
        }
        private val nodeRenderer = CanvasStrokeRenderer.create(PencilTextureStore)
        private val nodeTransform = Matrix()

        fun discardInkNodes() {
            for (ink in inkNodes.values) ink.node.discardDisplayList()
            inkNodes.clear()
            for (cell in boardCells.values) cell.node.discardDisplayList()
            boardCells.clear()
            inkTiles.clear()
        }

        private val inkTileViewport = RectF()
        private val rasterHandler = android.os.Handler(android.os.Looper.getMainLooper())
        private val inkTiles = InkTileCache(
            byteBudget = inkTileBudget(context),
            screenStroke = ::onScreen,
            query = ::strokesIn,
            // A tile painted on a worker comes back here and is shown in the next frame.
            onRasterReady = { work -> rasterHandler.post { work.run(); postInvalidateOnAnimation() } },
            nativeSource = { page -> nativeSourceOf(page) },
        )

        fun clearInkTiles() = inkTiles.clear()

        /** Ink bitmaps always; when [severe], the recorded ink tiles and page nodes too. */
        fun trimCaches(severe: Boolean, inView: Boolean = false) {
            inkBitmaps.evictAll()
            if (!severe) return
            if (inView) {
                // In view, only what is not on screen goes; see InkTileCache.trimToVisible.
                inkTiles.trimToVisible()
                val shown = visiblePages().toSet()
                val gone = inkNodes.keys.filter { it !in shown }
                for (page in gone) inkNodes.remove(page)?.node?.discardDisplayList()
                return
            }
            inkTiles.clear()
            discardInkNodes()
        }

        /**
         * The page's ink node, re-recorded when it no longer matches. Strokes
         * appended since the recording are left for the caller to draw, so a
         * pen-up on a dense page does not re-record the whole page; that waits
         * until writing pauses. During a pinch or fling a recording made at the
         * previous zoom is replayed scaled rather than re-recorded every frame.
         */
        private fun inkNodeFor(page: Page, scale: Float, look: LayerLook?): InkNode {
            val ink = inkNodes.getOrPut(page) { InkNode(android.graphics.RenderNode("ink")) }
            val strokes = page.strokes
            val prefix = ink.prefix
            // Finer meshes for the same ink (the refine after a page comes in or a zoom settles): the old
            // recording is the same picture, a touch softer. Recording a dense page again for it, in the
            // frame that shows the page, was the stutter on arriving at one; it waits for a frame with
            // nothing else to do, one page a frame.
            val meshOnly = ink.node.hasDisplayList() && prefix != null && ink.revision == page.revision &&
                prefix.strokes.size == strokes.size && ink.meshRevision != page.meshRevision &&
                ink.meshInk == meshInk && ink.highlighterAbove == highlighterAboveInk && sameLook(ink.look, look) &&
                abs(ink.scale / scale - 1f) < 0.001f
            if (meshOnly && (nodeRecordedThisFrame || activeStylusPointer != null || zooming || viewportInteracting || flinging)) {
                postInvalidateOnAnimation()
                return ink
            }
            // Re-recorded when a layer's opacity changes: a display list, no geometry.
            val sameContent = ink.node.hasDisplayList() && prefix != null && ink.meshRevision == page.meshRevision &&
                ink.meshInk == meshInk && ink.highlighterAbove == highlighterAboveInk &&
                sameLook(ink.look, look) && prefix.matches(strokes, page.revision)
            var record = !sameContent
            if (!record) {
                val recorded = prefix!!.strokes.size
                val appended = strokes.size - recorded
                if (appended > 0) {
                    val idle = activeStylusPointer == null &&
                        SystemClock.uptimeMillis() - lastInkEditMillis >= INK_CACHE_IDLE_MS
                    val family = Tool.HIGHLIGHTER.brushFamily()
                    // Appended highlighter would land on the wrong side of the
                    // recorded ink and miss its multiply layer; record it in.
                    // So would ink on a translucent layer, drawn at full strength
                    // outside its layer's composite. Ink on an opaque layer
                    // draws the same either way: the list is in layer order,
                    // so what was appended is on top, and a stroke that went in
                    // lower reorders the list and fails the prefix above. A
                    // translucent layer elsewhere on the note no longer makes
                    // every pen-up re-record the whole page.
                    record = idle || appended > MAX_NODE_APPENDED ||
                        (recorded until strokes.size).any {
                            strokes[it].brush.family == family ||
                                (look != null && look.alphaOf(StrokeLayers.of(strokes[it])) < 255)
                        }
                }
            }
            if (!record && abs(ink.scale / scale - 1f) >= 0.001f && !zooming && !viewportInteracting && !flinging) {
                record = true
            }
            if (record) {
                recordInk(ink, page, scale, look)
                nodeRecordedThisFrame = true
            }
            return ink
        }

        /** A page's whole recording was made this frame; another that can wait does. */
        private var nodeRecordedThisFrame = false

        private fun recordInk(ink: InkNode, page: Page, scale: Float, look: LayerLook?) {
            val snapshot = page.strokes.toList()
            val width = kotlin.math.ceil(page.width * scale).toInt().coerceAtLeast(1)
            val height = kotlin.math.ceil(page.height * scale).toInt().coerceAtLeast(1)
            ink.node.setPosition(0, 0, width, height)
            val canvas = ink.node.beginRecording(width, height)
            try {
                canvas.scale(scale, scale)
                nodeTransform.setScale(scale, scale)
                if (!pageHasHighlighter(page)) {
                    drawLayered(canvas, snapshot, look, null) { nodeRenderer.draw(canvas, onScreen(it), nodeTransform) }
                } else {
                    val family = Tool.HIGHLIGHTER.brushFamily()
                    for (pass in 0..1) {
                        val highlightPass = if (pass == 0) !highlighterAboveInk else highlighterAboveInk
                        val layer = if (highlightPass) {
                            canvas.saveLayer(0f, 0f, page.width, page.height, highlighterMultiply)
                        } else -1
                        drawLayered(canvas, snapshot, look, null,
                            include = { (it.brush.family == family) == highlightPass }) {
                            nodeRenderer.draw(canvas, onScreen(it), nodeTransform)
                        }
                        if (layer >= 0) canvas.restoreToCount(layer)
                    }
                }
            } finally {
                ink.node.endRecording()
            }
            ink.scale = scale
            ink.prefix = InkRenderPrefix(snapshot).also { it.matches(snapshot, page.revision) }
            ink.revision = page.revision
            ink.meshRevision = page.meshRevision
            ink.meshInk = meshInk
            ink.highlighterAbove = highlighterAboveInk
            ink.look = look
        }

        /** A whiteboard stroke as drawn: built at [epsilon], near the origin, to be drawn moved by ([dx], [dy]). */
        private inner class BoardDrawn(val epsilon: Float, val stroke: Stroke, val dx: Float, val dy: Float)

        /** Each whiteboard stroke as drawn; see [boardStroke]. */
        private val boardDrawn = java.util.IdentityHashMap<Stroke, BoardDrawn>()

        /**
         * The whiteboard's ink recorded a square of [BOARD_ORIGIN_STEP] at a time, as a
         * page's is recorded whole (see [inkNodeFor]): drawn stroke by stroke every frame,
         * a board with a lot on it made every scroll and zoom slow, where a page with as
         * much on it was one draw. A square is recorded again when its strokes change or,
         * once the hand is off, when the zoom has; while zooming it is replayed scaled.
         */
        private inner class BoardCell(val node: android.graphics.RenderNode) {
            var scale = 0f
            var epsilon = 0f
            var strokes: List<Stroke> = emptyList()
            /** The board's own list this square was recorded from, while the board has not changed since. */
            var group: List<Stroke>? = null
            var meshInk = false
            /** Where the recording's corner sits, in the square's own units. */
            var left = 0f
            var top = 0f
        }

        private val boardCells = HashMap<Long, BoardCell>()
        /** The board's strokes by the square each is drawn from, and the board they were sorted for. */
        private var boardGroups: Map<Long, List<Stroke>> = emptyMap()
        private var boardGroupsRevision = Long.MIN_VALUE
        private var boardGroupsSize = -1
        private val boardOrigins = java.util.IdentityHashMap<Stroke, Long>()
        private val boardScratch = StrokeInput()

        /** The square a board stroke is drawn from: where its first point falls, as [boardStroke] places it. */
        private fun boardKey(stroke: Stroke): Long = boardOrigins.getOrPut(stroke) {
            if (stroke.inputs.size == 0) return@getOrPut 0L
            val first = stroke.inputs.populate(0, boardScratch)
            val cx = kotlin.math.floor(first.x / BOARD_ORIGIN_STEP).toInt()
            val cy = kotlin.math.floor(first.y / BOARD_ORIGIN_STEP).toInt()
            (cx.toLong() shl 32) or (cy.toLong() and 0xffffffffL)
        }

        private fun boardGroupsFor(board: Page): Map<Long, List<Stroke>> {
            if (boardGroupsRevision == board.revision && boardGroupsSize == board.strokes.size) return boardGroups
            val alive = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Stroke, Boolean>()).apply { addAll(board.strokes) }
            boardOrigins.keys.retainAll(alive)
            // Erased or moved strokes take their built copies with them.
            boardDrawn.keys.retainAll(alive)
            boardPending.keys.retainAll(alive)
            boardGroups = board.strokes.groupBy(::boardKey)
            boardGroupsRevision = board.revision
            boardGroupsSize = board.strokes.size
            val keys = boardGroups.keys
            boardCells.entries.removeAll { (key, cell) -> (key !in keys).also { if (it) cell.node.discardDisplayList() } }
            return boardGroups
        }

        /**
         * Draws the board's squares that meet the viewport (document units, [canvas]
         * in document units); false when a square could not be recorded yet, its
         * strokes then drawn as they are.
         */
        private fun drawBoardCells(
            canvas: Canvas, scope: androidx.ink.rendering.android.canvas.StrokeDrawScope, board: Page, epsilon: Float, budget: IntArray,
            /** Strokes the lasso has lifted: drawn where they are being carried, so left out here. */
            lifted: Set<Stroke>?,
        ): Int {
            var drawnCount = 0
            val interacting = zooming || viewportInteracting || flinging
            val scale = currentScale()
            for ((key, strokes) in boardGroupsFor(board)) {
                val cx = (key shr 32).toInt() * BOARD_ORIGIN_STEP
                val cy = key.toInt() * BOARD_ORIGIN_STEP
                val cell = boardCells.getOrPut(key) { BoardCell(android.graphics.RenderNode("board")) }
                // The board's lists stay the same objects until it changes, so a square
                // recorded from this one is known to be current without going through
                // its strokes - which, every frame of a scroll, was every board stroke.
                val same = cell.node.hasDisplayList() && cell.meshInk == meshInk && (cell.group === strokes ||
                    (cell.strokes.size == strokes.size && cell.strokes.indices.all { cell.strokes[it] === strokes[it] })
                        .also { if (it) cell.group = strokes })
                // Off screen is skipped. A recorded square knows how far its ink runs; one not recorded yet
                // is given room round its square, since a stroke may run on well past where it began.
                val l: Float; val t: Float; val r: Float; val b: Float
                if (same) {
                    l = cx + cell.left; t = cy + cell.top
                    r = l + cell.node.width / cell.scale; b = t + cell.node.height / cell.scale
                } else {
                    l = cx - BOARD_ORIGIN_STEP * 2; t = cy - BOARD_ORIGIN_STEP * 2
                    r = cx + BOARD_ORIGIN_STEP * 3; b = cy + BOARD_ORIGIN_STEP * 3
                }
                if (l > viewport[2] || t > viewport[3] || r < viewport[0] || b < viewport[1]) continue
                // A square with strokes being carried is drawn stroke by stroke without them until they are put down.
                if (lifted != null && strokes.any { it in lifted }) {
                    for (stroke in strokes) if (stroke !in lifted) drawBoardStroke(canvas, scope, stroke, epsilon, budget, 0f, 0f)
                    drawnCount += strokes.size
                    continue
                }
                val stale = !same || (!interacting && (abs(cell.scale / scale - 1f) >= 0.001f || abs(cell.epsilon - epsilon) >= EPSILON_SLOP))
                if (stale && (!same || !interacting)) {
                    // Built at this zoom's fidelity, each near the square's corner; all of them, or it waits a frame.
                    val built = strokes.map { boardStroke(it, epsilon, budget) }
                    if (built.any { it == null || it.dx != cx || it.dy != cy || abs(it.epsilon - epsilon) >= EPSILON_SLOP }) {
                        // Strokes only added since the square was recorded (one just written):
                        // the recording, and the new ones over it, until they are built.
                        if (!same && cell.node.hasDisplayList() && cell.meshInk == meshInk && cell.strokes.size < strokes.size) {
                            val current = java.util.Collections.newSetFromMap(IdentityHashMap<Stroke, Boolean>()).apply { addAll(strokes) }
                            if (cell.strokes.all { it in current }) {
                                drawBoardCellNode(canvas, cell, cx, cy)
                                val recorded = java.util.Collections.newSetFromMap(IdentityHashMap<Stroke, Boolean>()).apply { addAll(cell.strokes) }
                                for (stroke in strokes) if (stroke !in recorded) drawBoardStroke(canvas, scope, stroke, epsilon, budget, 0f, 0f)
                                drawnCount += strokes.size
                                continue
                            }
                        }
                        if (!same) {
                            for (stroke in strokes) {
                                val drawn = boardDrawn[stroke]
                                if (drawn == null) scope.drawStroke(onScreen(stroke)) else {
                                    canvas.save(); canvas.translate(drawn.dx, drawn.dy); scope.drawStroke(drawn.stroke); canvas.restore()
                                }
                            }
                            drawnCount += strokes.size
                            continue
                        }
                    } else recordBoardCell(cell, built.map { it!!.stroke }, strokes, scale, epsilon)
                }
                if (!cell.node.hasDisplayList()) continue
                drawBoardCellNode(canvas, cell, cx, cy)
                drawnCount += strokes.size
            }
            flushBoardBuilds()
            return drawnCount
        }

        /** A square's recording, placed where its ink is, at the zoom it was recorded for. */
        private fun drawBoardCellNode(canvas: Canvas, cell: BoardCell, cx: Float, cy: Float) {
            canvas.save()
            canvas.translate(cx + cell.left, cy + cell.top)
            val inverse = 1f / cell.scale
            canvas.scale(inverse, inverse)
            canvas.drawRenderNode(cell.node)
            canvas.restore()
        }

        /** One board stroke, built near its square's corner for precision (see [boardStroke]), moved by ([dx], [dy]). */
        private fun drawBoardStroke(
            canvas: Canvas, scope: androidx.ink.rendering.android.canvas.StrokeDrawScope, stroke: Stroke,
            epsilon: Float, budget: IntArray, dx: Float, dy: Float,
        ) {
            val drawn = boardStroke(stroke, epsilon, budget)
            canvas.save()
            if (drawn == null) {
                canvas.translate(dx, dy)
                scope.drawStroke(onScreen(stroke))
            } else {
                canvas.translate(drawn.dx + dx, drawn.dy + dy)
                scope.drawStroke(drawn.stroke)
            }
            canvas.restore()
        }

        /** The board's tape, over its ink, as [drawMasks] draws a page's: whole, or only its edge when lifted. */
        private fun drawBoardMasks(
            canvas: Canvas, scope: androidx.ink.rendering.android.canvas.StrokeDrawScope, epsilon: Float, budget: IntArray,
        ) {
            val masks = document.board.masks
            if (masks.isEmpty()) return
            for (mask in masks) {
                val box = mask.stroke.shape.computeBoundingBox()
                if (box != null && (box.xMax < viewport[0] || box.xMin > viewport[2] || box.yMax < viewport[1] || box.yMin > viewport[3])) continue
                if (!mask.revealed) { drawBoardStroke(canvas, scope, mask.stroke, epsilon, budget, 0f, 0f); continue }
                val path = outlineOf(mask.stroke)
                if (path.isEmpty) continue
                overlay.color = mask.stroke.brush.colorIntArgb
                overlay.strokeWidth = MASK_OUTLINE_PX / currentScale()
                canvas.drawPath(path, overlay)
            }
        }

        private fun recordBoardCell(cell: BoardCell, drawn: List<Stroke>, strokes: List<Stroke>, scale: Float, epsilon: Float) {
            var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
            for (stroke in drawn) stroke.shape.computeBoundingBox()?.let { box ->
                minX = minOf(minX, box.xMin); minY = minOf(minY, box.yMin); maxX = maxOf(maxX, box.xMax); maxY = maxOf(maxY, box.yMax)
            }
            if (minX > maxX) { minX = 0f; minY = 0f; maxX = 1f; maxY = 1f }
            val width = kotlin.math.ceil((maxX - minX) * scale).toInt().coerceIn(1, MAX_BOARD_NODE_PX)
            val height = kotlin.math.ceil((maxY - minY) * scale).toInt().coerceIn(1, MAX_BOARD_NODE_PX)
            cell.node.setPosition(0, 0, width, height)
            // Kept as a texture the GPU draws once and then only places, while it is
            // not too big to keep: a square is ink in meshes, which were all drawn
            // again for every frame of a scroll or a zoom, where a page's ink is a
            // picture. Too big, it is drawn as it was rather than hold the memory.
            cell.node.setUseCompositingLayer(width.toLong() * height <= MAX_BOARD_LAYER_PIXELS, null)
            val canvas = cell.node.beginRecording(width, height)
            try {
                canvas.scale(scale, scale)
                canvas.translate(-minX, -minY)
                nodeTransform.setScale(scale, scale)
                for (stroke in drawn) nodeRenderer.draw(canvas, stroke, nodeTransform)
            } finally {
                cell.node.endRecording()
            }
            cell.scale = scale
            cell.epsilon = epsilon
            cell.strokes = strokes.toList()
            cell.group = strokes
            cell.meshInk = meshInk
            cell.left = minX
            cell.top = minY
        }

        /**
         * A whiteboard stroke as it should be drawn: built afresh from its own
         * inputs, at the fidelity the zoom wants, in the mesh family for opaque
         * ink - and moved to near the origin, to be drawn translated back.
         *
         * The board keeps its ink in the document's own units, which far down a
         * long note run to tens of thousands. Ink's geometry and its mesh shader
         * work in single and, on these GPUs, half precision; at coordinates that
         * large the triangles of a quick scribble came out bent and its loops
         * filled in black. Page ink never showed it: it is kept per page, in
         * units of one page. Built near the origin, a board stroke is in the
         * same small numbers as a page's. At most [budget] are built in one
         * frame; the rest are drawn as they were and built in the frames after.
         */
        private fun boardStroke(stroke: Stroke, epsilon: Float, budget: IntArray): BoardDrawn? {
            boardDrawn[stroke]?.let { if (abs(it.epsilon - epsilon) < EPSILON_SLOP) return it }
            if (stroke.inputs.size == 0) return boardDrawn[stroke]
            // A stroke or two in the frame - the one just written shows at once -
            // and the rest on the board's own thread, the old ones drawn meanwhile.
            if (budget[0] <= 0) {
                queueBoardBuild(stroke, epsilon)
                return boardDrawn[stroke]
            }
            budget[0]--
            val drawn = buildBoardStroke(stroke, epsilon, meshInk) ?: return boardDrawn[stroke]
            boardDrawn[stroke] = drawn
            return drawn
        }

        /** Strokes waiting for the board's thread, with the fidelity each was asked for. */
        private val boardPending = java.util.IdentityHashMap<Stroke, Float>()
        private val boardBatch = ArrayList<Stroke>()

        private fun queueBoardBuild(stroke: Stroke, epsilon: Float) {
            val asked = boardPending[stroke]
            if (asked != null && abs(asked - epsilon) < EPSILON_SLOP) return
            boardPending[stroke] = epsilon
            boardBatch += stroke
        }

        /** Hands what [queueBoardBuild] gathered this frame to the board's thread, as one job. */
        private fun flushBoardBuilds() {
            if (boardBatch.isEmpty()) return
            val strokes = boardBatch.toList()
            val epsilons = FloatArray(strokes.size) { boardPending[strokes[it]] ?: 0f }
            val mesh = meshInk
            boardBatch.clear()
            BOARD_BUILDER.execute {
                val built = arrayOfNulls<BoardDrawn>(strokes.size)
                for (i in strokes.indices) {
                    if (disposed) return@execute
                    built[i] = runCatching { buildBoardStroke(strokes[i], epsilons[i], mesh) }.getOrNull()
                }
                post {
                    if (disposed) return@post
                    for (i in strokes.indices) {
                        val stroke = strokes[i]
                        val asked = boardPending[stroke] ?: continue
                        // Asked again at another fidelity meanwhile: that job brings it.
                        if (abs(asked - epsilons[i]) >= EPSILON_SLOP) continue
                        boardPending.remove(stroke)
                        built[i]?.let { boardDrawn[stroke] = it }
                    }
                    invalidate()
                }
            }
        }

        /** [stroke] built at [epsilon] near its square's corner; see [boardStroke]. Any thread. */
        private fun buildBoardStroke(stroke: Stroke, epsilon: Float, meshInk: Boolean): BoardDrawn? {
            val opaque = Color.alpha(stroke.brush.colorIntArgb) == 255
            val family = (if (meshInk && opaque) Tool.meshFamilyOf(stroke.brush.family) else null) ?: stroke.brush.family
            val drawn = runCatching {
                val scratch = StrokeInput()
                val first = stroke.inputs.populate(0, scratch)
                // A round origin near the stroke, so neighbouring strokes share one.
                val dx = kotlin.math.floor(first.x / BOARD_ORIGIN_STEP) * BOARD_ORIGIN_STEP
                val dy = kotlin.math.floor(first.y / BOARD_ORIGIN_STEP) * BOARD_ORIGIN_STEP
                val inputs = MutableStrokeInputBatch()
                for (i in 0 until stroke.inputs.size) {
                    val input = stroke.inputs.populate(i, scratch)
                    inputs.add(
                        type = input.toolType,
                        x = input.x - dx,
                        y = input.y - dy,
                        elapsedTimeMillis = input.elapsedTimeMillis,
                        pressure = input.pressure,
                        tiltRadians = input.tiltRadians,
                        orientationRadians = input.orientationRadians,
                    )
                }
                val brush = stroke.brush.copy(family = family,
                    epsilon = inkEpsilon(stroke.brush.family, stroke.brush.size, epsilon))
                BoardDrawn(epsilon, Stroke(brush, inputs.toImmutable()), dx, dy)
            }.getOrNull()
            return drawn
        }

        /** The stroke as it should be drawn on screen; see [meshInk]. */
        private fun onScreen(stroke: Stroke): Stroke {
            if (!meshInk) return stroke
            meshTwins[stroke]?.let { return it }
            if (stroke in noMeshTwin) return stroke
            val twin = meshTwinOf(stroke)
            if (twin == null) noMeshTwin += stroke else meshTwins[stroke] = twin
            return twin ?: stroke
        }

        internal val strokeIndexes = IdentityHashMap<Page, StrokeGrid>()
        internal val textLayouts = java.util.WeakHashMap<PageImage, TextRender>()
        private val foldPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val inkBitmaps = object : LruCache<String, CachedInk>(48 * 1024 * 1024) {
            override fun sizeOf(key: String, value: CachedInk): Int = value.bitmap.byteCount
        }
        private val inkBitmapPending = HashSet<String>()
        private var inkBitmapGeneration = 0

        fun clearStrokeIndexes() {
            boardIndex = StrokeGrid(boundedPage = false)
            boardDrawn.clear()
            strokeIndexes.clear()
            highlightStates.clear()
            discardInkNodes()
            textLayouts.clear()
            inkBitmaps.evictAll()
            inkBitmapPending.clear()
            inkBitmapGeneration++
            inkCacheWorkGeneration++
            viewportRenderGeneration++
        }

        fun dropStrokeIndex(page: Page) {
            strokeIndexes.remove(page)
        }

        /** An index built off the UI thread for what [page] now holds; dropped if it no longer matches. */
        fun adoptStrokeIndex(page: Page, grid: StrokeGrid?) {
            if (grid != null && grid.adopt(page)) strokeIndexes[page] = grid
        }

        /** Everything cached for a page that has been unloaded. It is off screen, so nothing drawn needs it. */
        fun forgetPage(page: Page) {
            inkTiles.forgetPage(page)
            inkNodes.remove(page)?.node?.discardDisplayList()
            linkBoxes.remove(page)
        }

        private val inkWeights = java.util.WeakHashMap<Page, InkWeight>()

        /**
         * What a page's ink costs to draw, in written pen strokes. A page
         * below [TILED_INK_WEIGHT] is drawn from a display list, every mesh
         * submitted again on every frame; that is cheap for pen writing and
         * was not for pencil. One dab stroke is hundreds or thousands of
         * little outlines, so a page of a few dozen pencil lines replayed
         * more geometry each frame - each pen-up, each scroll step - than
         * the densest pen page that is cached in tiles, and stayed off the
         * tiles because it had few strokes. Counted by weight, it is cached
         * as pixels like any other heavy page.
         */
        private fun inkDrawWeight(page: Page): Int {
            val strokes = page.strokes
            // At the stroke count alone it is tiled already; nothing to add up.
            if (strokes.size >= TILED_INK_WEIGHT) return strokes.size
            inkWeights[page]?.takeIf {
                it.revision == page.revision && it.meshRevision == page.meshRevision && it.size == strokes.size
            }?.let { return it.weight }
            var weight = 0
            for (stroke in strokes) {
                val family = stroke.brush.family
                weight += when {
                    PencilBrushes.isDab(family) -> {
                        val shape = stroke.shape
                        var outlines = 0
                        for (group in 0 until shape.getRenderGroupCount()) outlines += shape.getOutlineCount(group)
                        dabDrawWeight(outlines)
                    }
                    // Graphite is sampled through its paper texture and blended
                    // at a pressure-set opacity, every vertex, every frame: a
                    // page of pencil cost several pages of pen to replay.
                    PencilBrushes.isGraphite(family) -> GRAPHITE_DRAW_WEIGHT
                    else -> 1
                }
            }
            inkWeights[page] = InkWeight(page.revision, page.meshRevision, strokes.size, weight)
            return weight
        }

        fun strokesIn(page: Page, left: Float, top: Float, right: Float, bottom: Float): List<Stroke> =
            // The board has no edges: a page's grid would leave out everything past an A4 sheet.
            if (page === document.board) boardStrokesIn(left, top, right, bottom)
            else strokeIndexes.getOrPut(page) { StrokeGrid() }.visible(page, left, top, right, bottom)

        fun removeStrokesFromIndex(page: Page, strokes: Collection<Stroke>) {
            strokeIndexes[page]?.remove(page, strokes)
        }

        /**
         * The picture kept of [page]'s ink, drawn until the real ink is in and
         * for a moment after - under it, while its tiles are still being
         * recorded - so the page never blinks to bare paper in between.
         */
        private fun drawPageStandIn(canvas: Canvas, page: Page) {
            val standIn = pagePictures[page.id] ?: return
            if (page.loaded) {
                val now = SystemClock.uptimeMillis()
                if (standIn.loadedAt == 0L) {
                    standIn.loadedAt = now
                    standIn.revision = page.revision
                    // Let go of the picture once the moment has passed, drawn again or not.
                    postDelayed({ pagePictures.remove(page.id) }, PAGE_PICTURE_HOLD_MS + 50L)
                }
                // Changed since, or see-through ink that a copy underneath would darken: gone at once. Otherwise
                // it stays under the page until every tile of it is drawn (a dense page's take several frames).
                val drawn = now - standIn.loadedAt > PAGE_PICTURE_GRACE_MS && inkTiles.isComplete(page)
                if (drawn || now - standIn.loadedAt > PAGE_PICTURE_HOLD_MS || page.revision != standIn.revision ||
                    pageHasHighlighter(page)) {
                    pagePictures.remove(page.id)
                    return
                }
            }
            pageRect.set(0f, 0f, page.width, page.height)
            canvas.drawBitmap(standIn.bitmap, null, pageRect, bitmapPaint)
            opening?.let { if (it.inkShownMs < 0L) { it.inkShownMs = SystemClock.uptimeMillis() - it.startedAt; it.pictureUsed = true; NoteOpenClock.pageShown() } }
        }

        /** Notes how far the opening of a note has come as of this frame; see [NoteOpenClock]. */
        private fun noteOpenFrame(open: NoteOpenClock.Opening) {
            if (!fitted || width <= 0) return
            val elapsed = SystemClock.uptimeMillis() - open.startedAt
            if (open.firstFrameMs < 0L) open.firstFrameMs = elapsed
            val page = document.pages.getOrNull(currentPage) ?: return
            if (!page.loaded) return
            if (open.inkShownMs < 0L) { open.inkShownMs = elapsed; NoteOpenClock.pageShown() }
            open.geometryMs = elapsed
            open.strokes = page.strokes.size
            NoteOpenClock.finished(open)
            opening = null
            // Opening prioritised the base page; resume missing neighbours and finer zoom detail.
            if (anyVisibleUnloaded() || tessellationBucket(currentScale()) > LOAD_TESSELLATION_SCALE) scheduleRefine()
        }

        private fun cachedInk(page: Page, visibleCount: Int): CachedInk? {
            if (!page.loaded || visibleCount < 250 || page.strokes.size < 300 || movingLasso ||
                currentScale() < 1f) return null
            val scale = tessellationBucket(currentScale() * 1.5f)
            val pixels = page.width.toDouble() * page.height * scale * scale
            if (pixels > 12_000_000.0 || pixels <= 0.0) return null
            val key = "${page.id}:$scale"
            val cached = inkBitmaps.get(key)?.takeIf {
                it.meshRevision == page.meshRevision && it.prefix.matches(page.strokes, page.revision)
            }
            if (cached != null && cached.prefix.strokes.size == page.strokes.size) return cached
            // Keep the previous bitmap underneath the appended vector strokes.
            // Rebuilding a dense page between every pair of pen contacts is
            // quadratic in the amount of writing and competes with wet ink.
            if (activeStylusPointer == null && !viewportInteracting && !zooming && !flinging &&
                SystemClock.uptimeMillis() - lastInkEditMillis >= INK_CACHE_IDLE_MS &&
                !pageHasHighlighter(page) &&
                inkBitmapPending.add(key)
            ) {
                val snapshot = page.strokes.toList()
                val revision = page.revision
                val meshRevision = page.meshRevision
                val generation = inkBitmapGeneration
                val viewportGeneration = viewportRenderGeneration
                val workGeneration = inkCacheWorkGeneration
                runCatching { refiner.execute {
                    val bitmap = runCatching {
                        if (viewportGeneration != viewportRenderGeneration ||
                            workGeneration != inkCacheWorkGeneration) return@runCatching null
                        val width = (page.width * scale).toInt().coerceAtLeast(1)
                        val height = (page.height * scale).toInt().coerceAtLeast(1)
                        rasterizeInk(width, height, scale, snapshot) {
                            Thread.currentThread().isInterrupted ||
                                viewportGeneration != viewportRenderGeneration ||
                                workGeneration != inkCacheWorkGeneration
                        }
                    }.getOrNull()
                    // Build prefix membership on the worker too; publishing a
                    // dense page should not allocate its identity table on UI.
                    val rendered = bitmap?.let {
                        val prefix = InkRenderPrefix(snapshot)
                        prefix.matches(snapshot, revision)
                        CachedInk(it, prefix, meshRevision)
                    }
                    post {
                        inkBitmapPending.remove(key)
                        val visible = visiblePages().any { it === page }
                        if (!disposed && viewportGeneration == viewportRenderGeneration && visible &&
                            workGeneration == inkCacheWorkGeneration &&
                            generation == inkBitmapGeneration && page.revision == revision &&
                            page.meshRevision == meshRevision &&
                            page.strokes.size == snapshot.size && rendered != null
                        ) {
                            inkBitmaps.put(key, rendered)
                            invalidate()
                        } else bitmap?.recycle()
                    }
                } }.onFailure { inkBitmapPending.remove(key) }
            }
            return cached
        }

        /**
         * The page, recorded on its own so the glass above can show it
         * without drawing this whole view a second time. See [drawBackdrop].
         *
         * The glass records the node it is handed, and a recording of a node
         * follows whatever that node holds. With one node, every scroll frame,
         * every committed stroke and every tile that arrived re-recorded what
         * the glass looked through, and every pane of glass - the bar, each
         * of its buttons, the clock - ran its blur and lens again on the GPU,
         * while the pen wrote and the page moved, though the glass is meant to
         * keep its last picture then. So the page goes into one of three
         * nodes: the last two handed to the glass are held still, and the
         * page is recorded into the other. The glass follows the page again
         * when it next records, once the pen and the page are at rest.
         */
        private val glassBackdrop = GlassBackdropHost(
            view = this,
            isActive = { glassBackdropActive },
            holdBackdrop = { holdGlassBackdrop() },
            pageTone = { pageTone },
            pageTonePaint = { pageTonePaint },
            viewRotation = { viewRotation },
            contentSignature = { backdropContentSignature() },
        )

        fun notePenPoint(screenX: Float, screenY: Float) = glassBackdrop.notePenPoint(screenX, screenY)
        fun notePenUp(nowNanos: Long) = glassBackdrop.notePenUp(nowNanos)
        fun cancelGlassRefresh() = glassBackdrop.cancelGlassRefresh()
        override fun onDetachedFromWindow() { glassBackdrop.cancelGlassRefresh(); super.onDetachedFromWindow() }
        fun clearGlassHold() = glassBackdrop.clearGlassHold()
        val glassWatching: Boolean get() = glassBackdrop.glassWatching
        fun holdForBackdrop(): android.graphics.RenderNode? = glassBackdrop.holdForBackdrop()

        private fun backdropContentSignature(): Long {
            var h = 17L
            h = h * 31L + java.lang.Float.floatToRawIntBits(currentScale()).toLong()
            h = h * 31L + java.lang.Float.floatToRawIntBits(viewRotation).toLong()
            h = h * 31L + java.lang.Float.floatToRawIntBits(matrixValues[Matrix.MTRANS_X]).toLong()
            h = h * 31L + java.lang.Float.floatToRawIntBits(matrixValues[Matrix.MTRANS_Y]).toLong()
            h = h * 31L + width.toLong()
            h = h * 31L + height.toLong()
            h = h * 31L + pageTone.toLong()
            h = h * 31L + document.board.revision
            val current = document.pages.getOrNull(currentPage)
            if (current != null) h = h * 31L + current.revision + current.meshRevision * 7L
            return h
        }

        override fun draw(canvas: Canvas) = glassBackdrop.drawThroughBackdrop(canvas) { super.draw(it) }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val started = if (latencyMonitoringEnabled) System.nanoTime() else 0L
            var visibleCount = 0
            visibleDocumentBounds(viewport)

            // The scope has to be obtained while the canvas is still untransformed.
            // drawStroke reads the canvas matrix at draw time and composes it with
            // the one captured here, which is how the renderer learns the real
            // stroke-to-screen scale and picks a fidelity to match. Concatenating
            // the zoom before this call puts it into both halves, where it cancels
            // out - the renderer then draws a stroke magnified 8x as though it
            // were at 1:1, which is exactly what made zoomed-in ink look soft and
            // bend its corners.
            // Tiles with nothing recorded yet - a new zoom, rebuilt meshes, a
            // page just read in - take at most this much of the frame; the
            // rest follow in the frames after (see InkTileCache.backlog).
            // Tiles are only drawn on a hardware canvas; a software capture of
            // this view must not end a frame the screen's recording still uses.
            val tileFrame = canvas.isHardwareAccelerated
            if (tileFrame) inkTiles.beginFrame((tileRecordBudgetNanos(InteractionGovernor.frameMs, InteractionGovernor.state) *
                InkTuning.tileBudget).toLong())
            nodeRecordedThisFrame = false
            // Null unless some layer is translucent: then each such layer's
            // ink is composited once at its opacity (see drawLayered), and
            // every path below - tiles, page node, direct - does the same.
            val look = document.layers.translucentLook()
            drawnLook = look
            visiblePdfPages = 0
            for (i in document.pagesIntersecting(viewport[1], viewport[3])) {
                val page = document.pages.getOrNull(i) ?: continue
                if (!document.isShown(i)) continue
                val top = document.topOf(i)
                if (top > viewport[3] || top + page.height < viewport[1]) continue
                val left = document.leftOf(i)
                if (left > viewport[2] || left + page.width < viewport[0]) continue
                if (page.background == PageBackground.PDF) visiblePdfPages++
            }
            renderer.drawWithStrokes(canvas) { scoped, scope ->
                for (i in document.pagesIntersecting(viewport[1], viewport[3])) {
                    val page = document.pages.getOrNull(i) ?: continue
                    if (!document.isShown(i)) continue
                    val top = document.topOf(i)
                    if (top > viewport[3] || top + page.height < viewport[1]) continue
                    val left = document.leftOf(i)
                    // A spread or row of pages shares a band: the ones off to
                    // the side were painted, papered and asked of the PDF too.
                    if (left > viewport[2] || left + page.width < viewport[0]) continue

                    // Page-level culling alone still redraws every stroke on a page
                    // that is only half on screen. A zoomed-in page of dense notes
                    // is exactly when frames are tightest.
                    val cullLeft = viewport[0] - left
                    val cullTop = viewport[1] - top
                    val cullRight = viewport[2] - left
                    val cullBottom = viewport[3] - top
                    pageCull.set(cullLeft, cullTop, cullRight, cullBottom)

                    scoped.save()
                    scoped.concat(documentToScreen)
                    scoped.translate(left, top)
                    drawPaper(scoped, page, i)
                    drawImages(scoped, page)
                    if (pagePictures.isNotEmpty()) drawPageStandIn(scoped, page)
                    if (playbackHighlights.isNotEmpty()) drawPlaybackHighlights(scoped, page)
                    val lifted = i == lassoPage && movingLasso
                    val visibleLeft = cullLeft.coerceAtLeast(0f)
                    val visibleTop = cullTop.coerceAtLeast(0f)
                    val visibleRight = cullRight.coerceAtMost(page.width)
                    val visibleBottom = cullBottom.coerceAtMost(page.height)
                    val tiledInk = scoped.isHardwareAccelerated && meshInk &&
                        inkDrawWeight(page) >= TILED_INK_WEIGHT && playbackStrokeCount == null
                    // The tiles query the index themselves; a culled list here
                    // was built every frame and only ever counted.
                    val visibleStrokes = if (tiledInk) emptyList() else {
                        val indexedStrokes = strokeIndexes.getOrPut(page) { StrokeGrid() }.visible(
                            page, visibleLeft, visibleTop, visibleRight, visibleBottom,
                        )
                        if (i == playbackPage && playbackStrokeCount != null) {
                            val allowed = playbackStrokes(page, playbackStrokeCount!!)
                            indexedStrokes.filter { it in allowed }
                        } else indexedStrokes
                    }
                    visibleCount += if (tiledInk) page.strokes.size else visibleStrokes.size
                    val hasHighlighter = pageHasHighlighter(page) && (tiledInk || visibleStrokes.any {
                        it.brush.family == Tool.HIGHLIGHTER.brushFamily()
                    })
                    // While an eraser is drawn through the page its strokes change every frame: recording the
                    // whole page again each frame and then playing it back cost more than drawing it once, and
                    // a kept bitmap would still show what was just erased. Drawn as it is until the pen lifts.
                    val erasingHere = erasing && activePage === page
                    val inkNode = if (!tiledInk && scoped.isHardwareAccelerated && !lifted && playbackStrokeCount == null && !erasingHere)
                        inkNodeFor(page, currentScale(), look) else null
                    // The bitmap is drawn flat; translucent layers take the direct path instead.
                    val inkBitmap = if (look == null && !tiledInk && inkNode == null && !hasHighlighter && !lifted &&
                        playbackStrokeCount == null && !erasingHere) cachedInk(page, visibleStrokes.size) else null
                    // Put highlighter ink on the chosen side of handwriting.
                    // Keep the source list in its original order within each
                    // layer so overlapping strokes still look predictable.
                    if (tiledInk) {
                        inkTileViewport.set(visibleLeft, visibleTop, visibleRight, visibleBottom)
                        val interacting = zooming || viewportInteracting || flinging
                        val idle = activeStylusPointer == null && !interacting &&
                            SystemClock.uptimeMillis() - lastInkEditMillis >= INK_CACHE_IDLE_MS
                        inkTiles.draw(scoped, page, currentScale(), inkTileViewport,
                            interacting, idle, hasHighlighter, highlighterAboveInk, highlighterMultiply,
                            if (lifted) liftedLassoStrokes else null, look)
                    } else if (inkNode != null) {
                        // Recorded in pixels at its own zoom; undo that scale so
                        // it lands on the page exactly at the zoom in use.
                        val inverse = 1f / inkNode.scale
                        scoped.save()
                        scoped.scale(inverse, inverse)
                        scoped.drawRenderNode(inkNode.node)
                        scoped.restore()
                        val prefix = inkNode.prefix
                        if (prefix != null && prefix.strokes.size != page.strokes.size) {
                            for (stroke in visibleStrokes) {
                                if (!prefix.contains(stroke)) scope.drawStroke(onScreen(stroke))
                            }
                        }
                    } else if (inkBitmap != null) {
                        scoped.drawBitmap(inkBitmap.bitmap, null, pageRect, bitmapPaint)
                        for (stroke in visibleStrokes) {
                            if (!inkBitmap.prefix.contains(stroke)) scope.drawStroke(onScreen(stroke))
                        }
                    } else if (!hasHighlighter) {
                        drawLayered(scoped, visibleStrokes, look, pageRect,
                            include = { !(lifted && it in lassoStrokes) }) { scope.drawStroke(onScreen(it)) }
                    } else for (pass in 0..1) {
                        val highlightPass = if (pass == 0) !highlighterAboveInk else highlighterAboveInk
                        // A translucent layer's highlighter is composited inside
                        // the multiply layer, so it keeps its blend with the page.
                        val layer = if (highlightPass)
                            scoped.saveLayer(pageRect, highlighterMultiply) else -1
                        drawLayered(scoped, visibleStrokes, look, pageRect, include = { stroke ->
                            !(lifted && stroke in lassoStrokes) &&
                                (stroke.brush.family == Tool.HIGHLIGHTER.brushFamily()) == highlightPass
                        }) { scope.drawStroke(onScreen(it)) }
                        if (layer >= 0) scoped.restoreToCount(layer)
                    }
                    for (stroke in benchmarkInk.onPage(page)) scope.drawStroke(onScreen(stroke))
                    if (lifted) {
                        scoped.save()
                        scoped.translate(lassoDx, lassoDy)
                        drawLayered(scoped, lassoStrokes, look, null) { scope.drawStroke(onScreen(it)) }
                        scoped.restore()
                    }
                    if (showLinkOverlay && page.links.isNotEmpty()) drawLinks(scoped, page)
                    if (page.attachments.isNotEmpty() && !document.hostOf(page).attachmentsHidden) {
                        drawMemos(scoped, page, i)
                        drawAttachmentTabs(scoped, page)
                    }
                    if (i == lassoPage) drawLasso(scoped)
                    if (i == selectingPage) {
                        selection?.boxes?.forEach { scoped.drawRect(it, selectionPaint) }
                    }
                    if (i == shapePage && drawingShape) drawShapePreview(scoped)
                    heldShape?.let { if (i == it.pageIndex) drawHeldShape(scoped, it) }
                    if (i == polyPage && polyPoints.isNotEmpty()) {
                        overlay.color = previewArgb(colorArgb)
                        overlay.strokeWidth = strokeWidth
                        for (k in 1 until polyPoints.size) {
                            scoped.drawLine(polyPoints[k - 1][0], polyPoints[k - 1][1], polyPoints[k][0], polyPoints[k][1], overlay)
                        }
                        scoped.drawCircle(polyPoints[0][0], polyPoints[0][1], VERTEX_HANDLE_PX / currentScale(), vertexPaint)
                    }
                    if (i == searchHitPage) drawSearchHit(scoped, page)
                    if (i == capturePage && capturing) {
                        scoped.drawRect(captureRect, marqueeFill)
                        marquee.strokeWidth = 2f / currentScale()
                        scoped.drawRect(captureRect, marquee)
                    }
                    // Over the ink, because covering it is the entire job.
                    drawMasks(scoped, scope, page)
                    onDrawPageWorkspaceOverlay?.invoke(scoped, page, i, currentScale())
                    if (page === selectedImagePage) drawImageHandles(scoped)
                    scoped.restore()
                }
                // The whiteboard's ink, over the pages it may run onto, in
                // document units: recorded a square at a time (drawBoardCells),
                // then its tape and what the lasso, a shape or a capture is
                // doing off the pages, as each page draws its own.
                val board = document.board.strokes
                if (whiteboard) {
                    scoped.save()
                    scoped.concat(documentToScreen)
                    // Text boxes and pictures off the pages, under the board's ink as a page's are under its own.
                    if (document.board.images.isNotEmpty()) {
                        pageCull.set(viewport[0], viewport[1], viewport[2], viewport[3])
                        drawImages(scoped, document.board)
                    }
                    val boardEpsilon = epsilonFor(tessellationBucket(currentScale()))
                    val rebuilds = intArrayOf(BOARD_REBUILDS_PER_FRAME)
                    val boardLifted = lassoPage == BOARD_INDEX && movingLasso
                    val visibleBoard = when {
                        board.isEmpty() -> emptyList()
                        scoped.isHardwareAccelerated -> {
                            visibleCount += drawBoardCells(scoped, scope, document.board, boardEpsilon, rebuilds,
                                if (boardLifted) lassoStrokes else null)
                            emptyList()
                        }
                        else -> boardStrokesIn(viewport[0], viewport[1], viewport[2], viewport[3])
                            .filter { !(boardLifted && it in lassoStrokes) }
                    }
                    for (stroke in visibleBoard) drawBoardStroke(scoped, scope, stroke, boardEpsilon, rebuilds, 0f, 0f)
                    if (boardLifted) for (stroke in lassoStrokes) drawBoardStroke(scoped, scope, stroke, boardEpsilon, rebuilds, lassoDx, lassoDy)
                    drawBoardMasks(scoped, scope, boardEpsilon, rebuilds)
                    flushBoardBuilds()
                    if (document.board === selectedImagePage) drawImageHandles(scoped)
                    if (lassoPage == BOARD_INDEX) drawLasso(scoped)
                    if (shapePage == BOARD_INDEX && drawingShape) drawShapePreview(scoped)
                    if (polyPage == BOARD_INDEX && polyPoints.isNotEmpty()) {
                        overlay.color = previewArgb(colorArgb)
                        overlay.strokeWidth = strokeWidth
                        for (k in 1 until polyPoints.size) {
                            scoped.drawLine(polyPoints[k - 1][0], polyPoints[k - 1][1], polyPoints[k][0], polyPoints[k][1], overlay)
                        }
                        scoped.drawCircle(polyPoints[0][0], polyPoints[0][1], VERTEX_HANDLE_PX / currentScale(), vertexPaint)
                    }
                    if (capturePage == BOARD_INDEX && capturing) {
                        scoped.drawRect(captureRect, marqueeFill)
                        marquee.strokeWidth = 2f / currentScale()
                        scoped.drawRect(captureRect, marquee)
                    }
                    val masks = document.board.masks
                    if (boardDrawn.size > (board.size + masks.size) * 2 + 32) {
                        val kept = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Stroke, Boolean>()).apply {
                            addAll(board); masks.forEach { add(it.stroke) }
                        }
                        boardDrawn.keys.retainAll(kept)
                    }
                    scoped.restore()
                    visibleCount += visibleBoard.size
                }
            }
            if (tileFrame) {
                inkTiles.endFrame()
                // Ends by itself: once every tile on screen is recorded, nothing asks again.
                if (inkTiles.backlog) postInvalidateOnAnimation()
            }
            opening?.let { noteOpenFrame(it) }
            if (started != 0L) {
                lastVisibleStrokes = visibleCount
                lastDrawMs = (System.nanoTime() - started) / 1e6
                latency.addDraw((lastDrawMs * 1e6).toLong(), visibleCount)
                latency.addInkCache(inkTiles.stats())
                if (tileFrame) {
                    latency.record(PerformanceMetric.TILE_RECORD, inkTiles.recordingNanos)
                    latency.record(PerformanceMetric.TILE_CLEANUP, inkTiles.cleanupNanos)
                }
            }
        }

        private val playbackPaint = Paint().apply { color = 0x66FFD54F }
        private val playbackBox = RectF()

        /** A soft band behind the ink being heard, under the strokes so they stay legible. */
        private fun drawPlaybackHighlights(canvas: Canvas, page: Page) {
            val pad = PLAYBACK_HIGHLIGHT_PAD / currentScale().coerceAtLeast(0.01f)
            for (stroke in page.strokes) {
                if (stroke !in playbackHighlights) continue
                val box = stroke.shape.computeBoundingBox() ?: continue
                playbackBox.set(box.xMin - pad, box.yMin - pad, box.xMax + pad, box.yMax + pad)
                canvas.drawRoundRect(playbackBox, pad, pad, playbackPaint)
            }
        }

        /** This frame's viewport in the page being drawn, for skipping what is off screen. */
        private val pageCull = RectF()

        /**
         * Whether a picture can show on screen: its box grown to the circle it
         * sweeps when turned, so a rotated corner is never cut off.
         */
        private fun onScreenImage(image: PageImage): Boolean {
            var dx = 0f
            var dy = 0f
            if (movingLasso && lassoImages.any { it === image }) { dx = lassoDx; dy = lassoDy }
            val reach = if (image.rotation != 0f) hypot(image.width, image.height) / 2f else 0f
            val cx = image.x + image.width / 2f + dx
            val cy = image.y + image.height / 2f + dy
            val halfW = maxOf(image.width / 2f, reach) + IMAGE_CULL_MARGIN
            val halfH = maxOf(image.height / 2f, reach) + IMAGE_CULL_MARGIN
            return cx + halfW >= pageCull.left && cx - halfW <= pageCull.right &&
                cy + halfH >= pageCull.top && cy - halfH <= pageCull.bottom
        }

        private fun drawImages(canvas: Canvas, page: Page) {
            if (page.images.isEmpty()) return
            val loader = (if (canvas.isHardwareAccelerated) imagePreviewLoader else null) ?: imageLoader ?: return
            val liftedPage = movingLasso && lassoImages.isNotEmpty() &&
                pageOf(lassoPage) === page
            for (image in page.images) {
                // Before anything is decoded: a page of pictures zoomed in on
                // one corner read and uploaded every one of them.
                if (!onScreenImage(image)) continue
                if (image.collapsed) {
                    // Folded: a tab in the note's own colour, with its corner turned down.
                    imageRect.set(image.x, image.y, image.x + image.width, image.y + image.height)
                    if (liftedPage && lassoImages.any { it === image }) imageRect.offset(lassoDx, lassoDy)
                    foldPaint.color = image.textContent?.background?.takeIf { it != 0 } ?: 0xFFFFF59D.toInt()
                    canvas.drawRoundRect(imageRect, 6f, 6f, foldPaint)
                    foldPaint.color = 0x33000000
                    val corner = imageRect.width() * 0.35f
                    canvas.drawPath(android.graphics.Path().apply {
                        moveTo(imageRect.right - corner, imageRect.bottom)
                        lineTo(imageRect.right, imageRect.bottom - corner)
                        lineTo(imageRect.right - corner, imageRect.bottom - corner)
                        close()
                    }, foldPaint)
                    continue
                }
                if (image.box == PageImage.BOX_CHECK) {
                    imageRect.set(image.x, image.y, image.x + image.width, image.y + image.height)
                    if (liftedPage && lassoImages.any { it === image }) imageRect.offset(lassoDx, lassoDy)
                    val turned = image.rotation != 0f
                    if (turned) {
                        canvas.save()
                        canvas.rotate(image.rotation, imageRect.centerX(), imageRect.centerY())
                    }
                    drawCheckbox(canvas, imageRect, image.color, image.checked, image.opacity)
                    if (turned) canvas.restore()
                    continue
                }
                // A text box draws its glyphs as vectors directly from measureTextBox,
                // never reading or depending on the archival PNG bitmap's dimensions.
                val content = image.textContent
                val bitmap = if (content != null) null else loader(image.id) ?: continue
                imageRect.set(
                    image.x,
                    image.y,
                    image.x + image.width,
                    image.y + image.height,
                )
                if (liftedPage && lassoImages.any { it === image }) imageRect.offset(lassoDx, lassoDy)
                val turned = image.rotation != 0f
                if (turned) {
                    canvas.save()
                    canvas.rotate(image.rotation, imageRect.centerX(), imageRect.centerY())
                }
                if (content == null) {
                    val picture = bitmap!!
                    if (image.opacity < 1f) {
                        bitmapPaint.alpha = (image.opacity * 255).toInt()
                        canvas.drawBitmap(picture, null, imageRect, bitmapPaint)
                        bitmapPaint.alpha = 255
                    } else canvas.drawBitmap(picture, null, imageRect, bitmapPaint)
                } else {
                    // Unified layout metrics: screen placement and bitmap sizing use the exact
                    // same measureTextBox() output, so no glyph, formula or table ever clips.
                    val text = textLayouts.getOrPut(image) {
                        TextRender(measureTextBox(content, TEXT_BOX_SCALE))
                    }
                    val metrics = text.metrics
                    val boxW = metrics.boxWidthPx.toFloat()
                    val boxH = metrics.boxHeightPx.toFloat()
                    // Keep box dimensions aligned with the measured metrics unless the user is
                    // actively dragging a resize handle on this box right now.
                    val resizingNow = image === selectedImage && resizingImage
                    val drawW = if (resizingNow) image.width else maxOf(image.width, metrics.pageWidth)
                    val drawH = if (resizingNow) image.height else maxOf(image.height, metrics.pageHeight)
                    if (!resizingNow && (drawW != image.width || drawH != image.height)) {
                        image.width = drawW
                        image.height = drawH
                    }
                    canvas.save()
                    canvas.translate(imageRect.left, imageRect.top)
                    canvas.scale(drawW / boxW, drawH / boxH)
                    drawTextBox(canvas, content, metrics)
                    canvas.restore()
                }
                if (turned) canvas.restore()
            }
        }

        private val linkWash = Paint().apply { color = 0x332196F3 }
        private val lassoPreviewWash = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x403B7DDD }
        /** The orange corner handles of a shape being edited. */
        private val vertexPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF9800.toInt() }

        /**
         * Each link group's box, kept until the page changes. Worked out per
         * frame it was a walk of every stroke on the page for every link.
         */
        private inner class LinkBoxes(val stamp: List<Long>, val boxes: List<RectF>)
        private val linkBoxes = java.util.WeakHashMap<Page, LinkBoxes>()

        private fun drawLinks(canvas: Canvas, page: Page) {
            val stamp = listOf(page.revision, page.meshRevision, page.strokes.size.toLong(),
                page.images.size.toLong(), page.links.size.toLong())
            val cached = linkBoxes[page]?.takeIf { it.stamp == stamp } ?: LinkBoxes(stamp,
                page.links.keys.mapNotNull { group ->
                    groupBounds(page, group, linkBox)
                    if (linkBox.isEmpty) null else RectF(linkBox)
                }).also { linkBoxes[page] = it }
            val pad = 4f / currentScale()
            for (box in cached.boxes) {
                linkBox.set(box)
                linkBox.inset(-pad, -pad)
                canvas.drawRoundRect(linkBox, pad, pad, linkWash)
            }
        }

        /**
         * A tab for each of the page's attachments, standing out from its
         * right edge at a fixed size on screen: orange for a page to work on,
         * blue for a comment, with a mark on it saying which.
         */
        private fun drawAttachmentTabs(canvas: Canvas, page: Page) {
            val unit = resources.displayMetrics.density / currentScale().coerceAtLeast(0.001f)
            val radius = ATTACHMENT_TAB_CORNER_DP * unit
            var tab = 0
            for (at in page.attachments.indices) {
                // Comments are in the margin; only an attached page of another note is a tab.
                if (!hasTab(page.attachments[at])) continue
                attachmentTab(page, tab++, unit, tabRect)
                val comment = page.attachments[at].kind == PageAttachment.Kind.COMMENT
                tabPaint.color = if (comment) ATTACHMENT_COMMENT_COLOR else ATTACHMENT_PAGE_COLOR
                // Begun under the page's edge, so only its rounded end shows past it.
                canvas.drawRoundRect(tabRect.left - radius, tabRect.top, tabRect.right, tabRect.bottom, radius, radius, tabPaint)
                tabMark.strokeWidth = 1.6f * unit
                val cx = tabRect.left + tabRect.width() * 0.55f
                val cy = tabRect.centerY()
                val half = tabRect.width() * 0.22f
                if (comment) {
                    // Two lines of text.
                    canvas.drawLine(cx - half, cy - half * 0.6f, cx + half, cy - half * 0.6f, tabMark)
                    canvas.drawLine(cx - half, cy + half * 0.6f, cx + half * 0.5f, cy + half * 0.6f, tabMark)
                } else {
                    // A sheet of paper.
                    canvas.drawRect(cx - half * 0.8f, cy - half * 1.1f, cx + half * 0.8f, cy + half * 1.1f, tabMark)
                }
            }
        }

        /**
         * The page's comments in its margin, each in a box with a line back
         * to the place it points at - a dot there, along to the margin and
         * across to the box - as a word processor draws its memos.
         */
        private fun drawMemos(canvas: Canvas, page: Page, index: Int) {
            val memos = memosOf(index) ?: return
            for (k in memos.boxes.indices) {
                val comment = page.attachments.getOrNull(memos.indices[k]) ?: continue
                val box = memos.boxes[k]
                val endY = box.top + MEMO_PAD + memoText.textSize * 0.6f
                memoPath.reset()
                if (comment.anchored) {
                    canvas.drawCircle(comment.x, comment.y, MEMO_DOT, memoDot)
                    memoPath.moveTo(comment.x, comment.y)
                    memoPath.lineTo(box.left - MEMO_ELBOW, comment.y)
                } else {
                    memoPath.moveTo(page.width, endY)
                    memoPath.lineTo(box.left - MEMO_ELBOW, endY)
                }
                memoPath.lineTo(box.left, endY)
                canvas.drawPath(memoPath, memoLine)
                canvas.drawRoundRect(box, MEMO_CORNER, MEMO_CORNER, memoFill)
                canvas.drawRoundRect(box, MEMO_CORNER, MEMO_CORNER, memoBorder)
                canvas.save()
                canvas.translate(box.left + MEMO_PAD, box.top + MEMO_PAD)
                memos.texts[k].draw(canvas)
                canvas.restore()
            }
        }

        private val memoPath = Path()
        private val memoLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MEMO_LINE
            style = Paint.Style.STROKE
            strokeWidth = 2f
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(10f, 6f), 0f)
        }
        private val memoDot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MEMO_LINE }
        private val memoFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = MEMO_PAPER }
        private val memoBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = MEMO_LINE
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }

        private val tabPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tabMark = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }

        /** The loop as it is drawn, and the box around what it caught. */
        private fun drawLasso(canvas: Canvas) {
            val scale = currentScale()
            if (drawingLasso && lassoPath.size >= 4) {
                // What lifting the pen now would take, washed in the loop's blue.
                if (lassoPreviewStrokes.isNotEmpty() || lassoPreviewImages.isNotEmpty()) {
                    val pad = LASSO_PREVIEW_PAD_PX / scale
                    for (stroke in lassoPreviewStrokes) {
                        val box = stroke.shape.computeBoundingBox() ?: continue
                        selectionBox.set(box.xMin - pad, box.yMin - pad, box.xMax + pad, box.yMax + pad)
                        canvas.drawRoundRect(selectionBox, pad, pad, lassoPreviewWash)
                    }
                    for (image in lassoPreviewImages) {
                        selectionBox.set(image.x - pad, image.y - pad, image.x + image.width + pad, image.y + image.height + pad)
                        canvas.drawRoundRect(selectionBox, pad, pad, lassoPreviewWash)
                    }
                }
                overlay.color = 0xFF3B7DDD.toInt()
                overlay.strokeWidth = 2f / scale
                overlay.pathEffect = lassoDashes(scale)
                var i = 0
                while (i + 3 < lassoPath.size) {
                    canvas.drawLine(
                        lassoPath[i],
                        lassoPath[i + 1],
                        lassoPath[i + 2],
                        lassoPath[i + 3],
                        overlay,
                    )
                    i += 2
                }
                overlay.pathEffect = null
                return
            }
            if (!hasLassoSelection() || lassoBounds.isEmpty) return
            editableShape()?.let { shape ->
                val sample = StrokeInput()
                for (i in 0 until shape.inputs.size) {
                    shape.inputs.populate(i, sample)
                    canvas.drawCircle(sample.x, sample.y, VERTEX_HANDLE_PX / scale, vertexPaint)
                }
            }
            selectionBox.set(lassoBounds)
            selectionBox.offset(lassoDx, lassoDy)
            val pad = LASSO_PADDING / scale
            selectionBox.inset(-pad, -pad)
            overlay.color = 0xFF3B7DDD.toInt()
            overlay.strokeWidth = 2f / scale
            overlay.pathEffect = lassoDashes(scale)
            canvas.drawRect(selectionBox, overlay)
            overlay.pathEffect = null
            if (movingLasso) {
                val page = pageOf(lassoPage) ?: return
                overlay.color = 0xFFE91E63.toInt()
                overlay.strokeWidth = 1f / scale
                if (!guideX.isNaN()) canvas.drawLine(guideX, 0f, guideX, page.height, overlay)
                if (!guideY.isNaN()) canvas.drawLine(0f, guideY, page.width, guideY, overlay)
                // The gaps it matched, drawn across them at the selection's middle.
                overlay.strokeWidth = 2f / scale
                val box = gapBox.apply { set(lassoBounds); offset(lassoDx, lassoDy) }
                if (!spacingX[0].isNaN()) canvas.drawLine(spacingX[0], box.centerY(), box.left, box.centerY(), overlay)
                if (!spacingX[1].isNaN()) canvas.drawLine(box.right, box.centerY(), spacingX[1], box.centerY(), overlay)
                if (!spacingY[0].isNaN()) canvas.drawLine(box.centerX(), spacingY[0], box.centerX(), box.top, overlay)
                if (!spacingY[1].isNaN()) canvas.drawLine(box.centerX(), box.bottom, box.centerX(), spacingY[1], overlay)
            }
        }

        private fun lassoDashes(scale: Float): android.graphics.DashPathEffect {
            lassoDashEffect?.takeIf { lassoDashScale == scale }?.let { return it }
            return android.graphics.DashPathEffect(floatArrayOf(8f / scale, 6f / scale), 0f)
                .also {
                    lassoDashScale = scale
                    lassoDashEffect = it
                }
        }

        private fun drawMasks(
            canvas: Canvas,
            scope: androidx.ink.rendering.android.canvas.StrokeDrawScope,
            page: Page,
        ) {
            if (page.masks.isEmpty()) return
            val scale = currentScale()
            for (mask in page.masks) {
                // Tape off screen is not drawn; its box is cheap beside its mesh.
                val box = mask.stroke.shape.computeBoundingBox()
                if (box != null && (box.xMax < pageCull.left || box.xMin > pageCull.right ||
                        box.yMax < pageCull.top || box.yMin > pageCull.bottom)) continue
                if (!mask.revealed) {
                    scope.drawStroke(mask.stroke)
                    continue
                }
                // Lifted: only the edge of the shape is drawn, so what it covers
                // can be read and there is still something there to tap again.
                val path = outlineOf(mask.stroke)
                if (path.isEmpty) continue
                overlay.color = mask.stroke.brush.colorIntArgb
                overlay.strokeWidth = MASK_OUTLINE_PX / scale
                canvas.drawPath(path, overlay)
            }
        }

        /**
         * The silhouette of a stroke: its mesh loops unioned into one region, so
         * a strip that doubled back over itself is outlined once around the
         * outside rather than showing the seam where it crossed. Kept per
         * stroke, because this is geometry that only changes when the mesh does.
         */
        private fun outlineOf(stroke: Stroke): android.graphics.Path =
            outlines.getOrPut(stroke) {
                val union = android.graphics.Path()
                val loop = android.graphics.Path()
                val shape = stroke.shape
                for (group in 0 until shape.getRenderGroupCount()) {
                    for (index in 0 until shape.getOutlineCount(group)) {
                        val vertices = shape.getOutlineVertexCount(group, index)
                        if (vertices < 3) continue
                        loop.reset()
                        for (v in 0 until vertices) {
                            shape.populateOutlinePosition(group, index, v, outlinePoint)
                            if (v == 0) {
                                loop.moveTo(outlinePoint.x, outlinePoint.y)
                            } else {
                                loop.lineTo(outlinePoint.x, outlinePoint.y)
                            }
                        }
                        loop.close()
                        union.op(loop, android.graphics.Path.Op.UNION)
                    }
                }
                union
            }

        /** Border and corner grip for the picture currently picked up. */
        private fun drawImageHandles(canvas: Canvas) {
            val image = selectedImage ?: return
            imageRect.set(image.x, image.y, image.x + image.width, image.y + image.height)
            // Sized in screen pixels and divided back out, so the border stays
            // the same weight however far the page is zoomed.
            val scale = currentScale()
            overlay.color = 0xFF3B7DDD.toInt()
            overlay.strokeWidth = 2f / scale
            canvas.drawRect(imageRect, overlay)
            canvas.drawCircle(imageRect.right, imageRect.bottom, IMAGE_HANDLE_PX / scale, handle)
        }

        /** The shape as it is being dragged out, before it becomes a stroke. */
        /** The shape a held stroke became, as it will be kept: corners rounded like the commit's. */
        private fun drawHeldShape(canvas: Canvas, held: HeldShapeEdit) {
            val drawn = held.outline
            val points = if (held.reshape == HeldReshape.SIMILAR && shapeCornerRadius > 0f && isClosedOutline(drawn))
                roundCorners(drawn, shapeCornerRadius) else drawn
            if (points.size < 2) return
            overlay.color = previewArgb(colorArgb)
            overlay.strokeWidth = strokeWidth
            overlay.strokeCap = Paint.Cap.ROUND
            overlay.strokeJoin = Paint.Join.ROUND
            for (i in 0 until points.size - 1) {
                canvas.drawLine(points[i][0], points[i][1], points[i + 1][0], points[i + 1][1], overlay)
            }
        }

        private fun drawShapePreview(canvas: Canvas) {
            val kind = shapeKind
            if (kind == null) return
            val points = shapePoints(kind, shapeStart, shapeEnd)
            if (points.size < 2) return
            // Squared up: a red guide round the box says the sides are now equal.
            squaredShapeEnd(kind, shapeStart, shapeEnd)?.let { end ->
                overlay.color = 0xFFE53935.toInt()
                overlay.strokeWidth = 1.5f / currentScale()
                overlay.pathEffect = lassoDashes(currentScale())
                canvas.drawRect(min(shapeStart[0], end[0]), min(shapeStart[1], end[1]),
                    max(shapeStart[0], end[0]), max(shapeStart[1], end[1]), overlay)
                overlay.pathEffect = null
            }
            // At the target layer's opacity, as the shape will be; the tone comes with the page.
            overlay.color = previewArgb(colorArgb)
            overlay.strokeWidth = strokeWidth
            overlay.strokeCap = Paint.Cap.ROUND
            overlay.strokeJoin = Paint.Join.ROUND
            for (i in 0 until points.size - 1) {
                canvas.drawLine(
                    points[i][0],
                    points[i][1],
                    points[i + 1][0],
                    points[i + 1][1],
                    overlay,
                )
            }
        }

        private fun drawPaper(canvas: Canvas, page: Page, index: Int) {
            pageRect.set(0f, 0f, page.width, page.height)
            // Two slivers down the right and along the bottom, rather than a
            // full-page rect the page then covers. That rect was a whole extra
            // screen of fill per page per frame, for four pixels of edge.
            canvas.drawRect(
                page.width, SHADOW, page.width + SHADOW, page.height + SHADOW, shadow,
            )
            canvas.drawRect(SHADOW, page.height, page.width, page.height + SHADOW, shadow)

            if (page.background == PageBackground.PDF) {
                // The rendered page is opaque and covers the paper exactly, so
                // filling underneath it is another wasted screen of fill. Only
                // fall back to blank paper when the bitmap is not ready yet.
                if (drawPdf(canvas, page, index)) return
                canvas.drawRect(pageRect, paper)
                return
            }
            canvas.drawRect(pageRect, paper)
            // Draw only visible pattern cells, retaining their original page
            // coordinates and a margin for antialiasing at the viewport edges.
            val left = viewport[0] - document.leftOf(index)
            val top = viewport[1] - document.topOf(index)
            val right = minOf(page.width, viewport[2] - document.leftOf(index) + 4f)
            val bottom = minOf(page.height, viewport[3] - document.topOf(index) + 4f)
            when (page.background) {
                PageBackground.BLANK -> Unit
                PageBackground.INFINITE -> Unit
                PageBackground.INFINITE_ALL -> Unit
                PageBackground.LINED -> {
                    var y = firstVisiblePaperRule(top, RULE_SPACING)
                    while (y < bottom) {
                        canvas.drawLine(0f, y, page.width, y, rule)
                        y += RULE_SPACING
                    }
                }

                PageBackground.GRID -> {
                    var y = firstVisiblePaperRule(top, RULE_SPACING)
                    while (y < bottom) {
                        canvas.drawLine(0f, y, page.width, y, rule)
                        y += RULE_SPACING
                    }
                    var x = firstVisiblePaperRule(left, RULE_SPACING)
                    while (x < right) {
                        canvas.drawLine(x, 0f, x, page.height, rule)
                        x += RULE_SPACING
                    }
                }

                PageBackground.DOT -> {
                    var y = firstVisiblePaperRule(top, RULE_SPACING)
                    while (y < bottom) {
                        var x = firstVisiblePaperRule(left, RULE_SPACING)
                        while (x < right) {
                            canvas.drawCircle(x, y, 2.5f, rule)
                            x += RULE_SPACING
                        }
                        y += RULE_SPACING
                    }
                }

                PageBackground.NARROW_LINED -> {
                    var y = firstVisiblePaperRule(top, RULE_SPACING / 2f)
                    while (y < bottom) {
                        canvas.drawLine(0f, y, page.width, y, rule)
                        y += RULE_SPACING / 2f
                    }
                }

                PageBackground.CORNELL -> {
                    canvas.drawLine(page.width * 0.30f, 0f,
                        page.width * 0.30f, page.height * 0.82f, rule)
                    canvas.drawLine(0f, page.height * 0.82f,
                        page.width, page.height * 0.82f, rule)
                    var y = firstVisiblePaperRule(top, RULE_SPACING)
                    while (y < minOf(bottom, page.height * 0.82f)) {
                        canvas.drawLine(0f, y, page.width, y, rule)
                        y += RULE_SPACING
                    }
                }

                PageBackground.CUSTOM -> {
                    val loader = (if (canvas.isHardwareAccelerated) templatePreviewLoader else null) ?: templateLoader
                    page.templateId?.let { id -> loader?.invoke(id) }?.let { bitmap ->
                        canvas.drawBitmap(bitmap, null, pageRect, bitmapPaint)
                    }
                }

                PageBackground.PDF -> Unit
            }
        }

        /** PDF pages on screen this frame: they share the page cache. */
        private var visiblePdfPages = 1

        /** Returns true when the page was actually painted. */
        private fun drawPdf(canvas: Canvas, page: Page, index: Int): Boolean {
            val source = pdf ?: return false
            val scale = currentScale()
            // Mid-pinch, take what is cached and ask for nothing: rendering a
            // page or a screenful of tiles at each size the zoom passes through
            // is work thrown away by the next frame, and it is thrown away by
            // competing with the frame that is being pinched.
            val render = !holdingDetail()

            // The whole page at modest resolution is the floor: it is cheap, it
            // is always there, and it means a tile that has not arrived yet
            // shows slightly soft rather than blank.
            val base = source.bitmap(
                page.pdfPageIndex,
                (page.width * scale).toInt(),
                render,
                sharing = visiblePdfPages,
                aspect = if (page.width > 0f) page.height / page.width else 1.414f,
            )
            if (base != null) {
                canvas.drawBitmap(base, null, pageRect, bitmapPaint)
            } else {
                canvas.drawRect(pageRect, paper)
            }

            // Past the point where the whole-page bitmap can hold the detail,
            // lay sharp tiles of the visible region over it.
            if (page.width * scale > PdfSource.baseWidthLimit()) {
                visibleCropOf(page, index, crop)
                if (crop.width() > 0f && crop.height() > 0f) {
                    for (tile in source.tiles(
                        page.pdfPageIndex,
                        crop,
                        page.width,
                        page.height,
                        scale,
                        render,
                        sharing = visiblePdfPages,
                    )) {
                        canvas.drawBitmap(tile.bitmap, null, tile.source, bitmapPaint)
                    }
                }
            }
            return true
        }

        /** The part of this page currently on screen, in page-local units. */
        private fun visibleCropOf(page: Page, index: Int, out: RectF) {
            val left = document.leftOf(index)
            val top = document.topOf(index)
            out.set(
                viewport[0] - left,
                viewport[1] - top,
                viewport[2] - left,
                viewport[3] - top,
            )
            if (out.left < 0f) out.left = 0f
            if (out.top < 0f) out.top = 0f
            if (out.right > page.width) out.right = page.width
            if (out.bottom > page.height) out.bottom = page.height
        }

        /** Screen rect mapped back into document space: [xMin, yMin, xMax, yMax]. */
        fun visibleDocumentBounds(out: FloatArray) {
            layoutViewport(out)
            screenToDocument.mapPoints(out)
            val xMin = minOf(out[0], out[2])
            val xMax = maxOf(out[0], out[2])
            val yMin = minOf(out[1], out[3])
            val yMax = maxOf(out[1], out[3])
            out[0] = xMin
            out[1] = yMin
            out[2] = xMax
            out[3] = yMax
        }
    }

}

internal fun inkTileBudget(context: Context): Int {
    val manager = context.getSystemService(android.app.ActivityManager::class.java)
    if (manager?.isLowRamDevice == true) return 24 * 1024 * 1024
    val info = android.app.ActivityManager.MemoryInfo()
    val total = runCatching { manager?.getMemoryInfo(info); info.totalMem }.getOrDefault(0L)
    return if (total >= 7L * 1024 * 1024 * 1024) 96 * 1024 * 1024 else 48 * 1024 * 1024
}

/** How far the page's blur runs at most while it scrolls, in dp. */
internal const val PAGE_BLUR_MAX_DP = 6f

/** How long after the page's last moving frame its blur is taken away. */
internal const val PAGE_BLUR_CLEAR_MS = 80L
