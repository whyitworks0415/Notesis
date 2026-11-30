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
 * Deepest zoom worth sharpening for, in screen pixels per page unit.
 *
 * Not the zoom limit - that is [InkCanvasView.MAX_ZOOM], and it is a multiple
 * of fit-to-width, because a limit in page units means a different amount of
 * magnification on every screen. This is where the mesh and the PDF tiles stop
 * being rebuilt finer: past it the picture is magnified rather than redrawn,
 * which costs nothing and is the right trade at the far end of the range.
 */
const val MAX_CANVAS_SCALE = 16f

/** Keep the pen outline well below one screen pixel before path antialiasing. */
const val TESSELLATION_TARGET_PX = 0.1f

/**
 * Mesh fidelity for a stroke about to be shown at [scale] screen pixels per page
 * unit, expressed in page units.
 *
 * Ink bakes a stroke's outline - antialiasing band included - when the stroke is
 * created, so magnifying the mesh magnifies the softness with it. Pinning
 * epsilon at the deepest zoom would keep every stroke sharp, but it also makes
 * every stroke carry that vertex count forever, which costs memory on a long
 * note and time on every stroke drawn. Choosing it from the zoom in use, and
 * rebuilding when the zoom moves, gets the same picture for what the picture
 * actually needs.
 */
/** The whiteboard's side room, in note widths: see InkCanvasView.boardMargin. */
internal const val BOARD_MARGIN_MIN = 0.02f
internal const val BOARD_MARGIN_MAX = 3f

fun epsilonFor(scale: Float): Float =
    tunedEpsilon(TESSELLATION_TARGET_PX, InkTuning.meshDetail) / scale.coerceIn(1f, MAX_CANVAS_SCALE)

/**
 * Powers of two, so a pinch settles onto one of a handful of fidelities instead
 * of asking for a slightly different mesh at every zoom level along the way.
 */
fun tessellationBucket(scale: Float): Float {
    var bucket = 1f
    while (bucket < scale && bucket < MAX_CANVAS_SCALE) bucket *= 2f
    return bucket.coerceAtMost(MAX_CANVAS_SCALE)
}

/**
 * Reads kept page pictures for every canvas, one at a time. One worker for the
 * app rather than one per view: a thread each would stay behind for every note
 * opened, and it idles away when there is nothing to read.
 */
/**
 * Builds whiteboard strokes at a new fidelity off the UI thread. A note with a
 * lot off its pages rebuilt two dozen strokes in every frame after each zoom,
 * on the UI thread, until all were done: a stutter as long as the board was big.
 */
internal val BOARD_BUILDER = java.util.concurrent.ThreadPoolExecutor(
    0, 1, 5L, java.util.concurrent.TimeUnit.SECONDS, java.util.concurrent.LinkedBlockingQueue(),
) { runnable -> Thread(runnable, "notesis-board").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }

internal val STAND_IN_WORKER = java.util.concurrent.ThreadPoolExecutor(
    0, 1, 5L, java.util.concurrent.TimeUnit.SECONDS, java.util.concurrent.LinkedBlockingQueue(),
) { runnable -> Thread(runnable, "notesis-stand-in").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }

/**
 * The mesh fidelity pages are read in and refined at: [tessellationBucket]
 * above 1, and below it halves down to [MIN_LOD_SCALE] - zoomed out to a
 * third, a page's strokes need a third of the detail, and building them at
 * full detail was most of what a page coming on screen cost there.
 */
fun lodBucket(scale: Float): Float {
    if (scale >= 1f) return tessellationBucket(scale)
    var bucket = 1f
    while (bucket / 2f >= scale && bucket / 2f >= MIN_LOD_SCALE) bucket /= 2f
    return bucket
}

/** The epsilon for a [lodBucket], which may be below 1. */
fun lodEpsilonFor(bucket: Float): Float =
    tunedEpsilon(TESSELLATION_TARGET_PX, InkTuning.meshDetail) / bucket.coerceIn(MIN_LOD_SCALE, MAX_CANVAS_SCALE)

const val MIN_LOD_SCALE = 0.25f

/**
 * Whether a stroke built at epsilon [have] is rebuilt for [want]: when it is
 * coarser than wanted, or more than [FINER_KEPT] times finer (a deep zoom
 * left behind, its meshes far bigger than the screen needs). Zooming out a
 * step or two keeps the finer meshes rather than rebuilding every stroke on
 * screen for less detail and rebuilding them again on the way back.
 */
fun needsRetessellation(have: Float, want: Float): Boolean =
    have > want * (1f + RELATIVE_SLOP) || have * FINER_KEPT * (1f + RELATIVE_SLOP) < want

/** Whether a page built for bucket [have] serves bucket [want]; see [needsRetessellation]. */
fun bucketServes(have: Float, want: Float): Boolean =
    have > 0f && have * (1f + RELATIVE_SLOP) >= want && have <= want * FINER_KEPT * (1f + RELATIVE_SLOP)

const val FINER_KEPT = 4f
internal const val RELATIVE_SLOP = 0.001f

/** 급회전 한 프레임에서는 예측점이 코너 바깥으로 튀지 않게 합니다. */
internal fun shouldSuppressPrediction(
    previousDx: Float,
    previousDy: Float,
    nextDx: Float,
    nextDy: Float,
): Boolean {
    val previousLength = hypot(previousDx, previousDy)
    val nextLength = hypot(nextDx, nextDy)
    if (previousLength < 0.5f || nextLength < 0.5f) return false
    val cosine = (previousDx * nextDx + previousDy * nextDy) /
        (previousLength * nextLength)
    return cosine < PREDICTION_CORNER_COSINE
}

/** Fraction of the predictor's path that lands at the requested fixed horizon. */
internal fun predictionLeadFraction(realTimeMs: Long, predictedTimeMs: Long, leadMs: Long): Float {
    val available = predictedTimeMs - realTimeMs
    if (available <= 0L || available <= leadMs) return 1f
    return (leadMs.toFloat() / available).coerceIn(0f, 1f)
}

internal const val PREDICTION_CORNER_COSINE = 0.57f

/** Fidelity for a stroke that has no zoom context yet, such as one just loaded. */
const val STROKE_EPSILON = TESSELLATION_TARGET_PX

/** Long edge of the picture a selection keeps in the library. */
internal const val LIBRARY_PREVIEW_PX = 512f
internal const val STROKE_GRID_CELL = 256f
internal const val MAX_GRID_CELLS_PER_STROKE = 64
/** Below this fraction of the tip width, the previous eraser tip still covers the move. */
internal const val ERASER_SAMPLE_DISTANCE_FRACTION = 0.08f

/** A page's ink draw weight, until its strokes or their meshes change; see DryLayer.inkDrawWeight. */
internal class InkWeight(val revision: Long, val meshRevision: Long, val size: Int, val weight: Int)

/**
 * A page's committed ink recorded once into a hardware display list.
 *
 * Ink's mesh renderer sets a dozen shader uniforms and makes several JNI calls
 * per stroke per draw, so redrawing a dense page directly cost tens of
 * milliseconds every frame it moved. The mesh shader depends on the zoom but
 * not on the pan, so a recording made at one zoom can be replayed at any scroll
 * position for the price of a single draw call.
 */
internal class InkNode(val node: android.graphics.RenderNode) {
    var scale = 0f
    var prefix: InkRenderPrefix<Stroke>? = null
    /** The page's revision when recorded: the same ink, whatever meshes it was drawn from since. */
    var revision = Long.MIN_VALUE
    var meshRevision = Long.MIN_VALUE
    var meshInk = false
    var highlighterAbove = false
    /** The translucent layer look it was recorded under, or null for all opaque. */
    var look: LayerLook? = null
}

/** Whether a page held highlighter ink, as of the stroke list it was computed for. */
internal class HighlightState(val revision: Long, val meshRevision: Long, val size: Int, val has: Boolean)

/** A page-local spatial index used by both dense-page drawing and culling. */
internal class StrokeGrid(private val boundedPage: Boolean = true) {
    private class Entry(
        val stroke: Stroke,
        val bounds: RectF,
        var order: Int,
        var cellKeys: LongArray = LongArray(0),
    )

    private val cells = HashMap<Long, MutableList<Entry>>()
    private val spanning = ArrayList<Entry>()
    private val entries = IdentityHashMap<Stroke, Entry>()
    private val ordered = ArrayList<Entry?>()
    private val included = java.util.BitSet()
    private val result = ArrayList<Stroke>()
    private var revision = Long.MIN_VALUE
    private var meshRevision = Long.MIN_VALUE
    private var indexedSize = 0
    private var firstStroke: Stroke? = null
    private var lastStroke: Stroke? = null

    private var tree: NativeBoundsTree? = null
    private var treeOrders = 0
    private var treeEntries = 0
    private var queryValid = false
    private val lastQuery = FloatArray(4)

    fun visible(page: Page, left: Float, top: Float, right: Float, bottom: Float): List<Stroke> {
        sync(page)
        if (queryValid && lastQuery[0] == left && lastQuery[1] == top && lastQuery[2] == right && lastQuery[3] == bottom) return result
        result.clear()
        queryValid = false
        if (!left.isFinite() || !top.isFinite() || !right.isFinite() || !bottom.isFinite() || right < left || bottom < top) return result
        if (boundedPage && left <= 0f && top <= 0f && right >= page.width && bottom >= page.height) {
            return page.strokes
        }
        included.clear()
        prepareTree()
        val native = tree?.takeIf { nativeBoundsUseful(entries.size, treeEntries, ordered.size - treeOrders) }
        val found = native?.query(left, top, right, bottom) ?: -1
        if (found >= 0 && native != null) {
            for (i in 0 until found) included.set(native.ids.get(i))
            // New strokes remain a cheap tail until there is enough work to rebuild.
            for (i in treeOrders until ordered.size) ordered[i]?.let { include(it, left, top, right, bottom) }
        } else {
            val firstX = cell(left)
            val lastX = cell(right)
            val firstY = cell(top)
            val lastY = cell(bottom)
            val cellCount = (lastX.toLong() - firstX + 1).toDouble() * (lastY.toLong() - firstY + 1)
            if (cellCount > 4096) {
                // An unbounded board can span billions of empty cells when zoomed out.
                for (entry in ordered) entry?.let { include(it, left, top, right, bottom) }
            } else {
                for (y in firstY..lastY) for (x in firstX..lastX) {
                    cells[key(x, y)]?.forEach { entry -> include(entry, left, top, right, bottom) }
                }
                spanning.forEach { entry -> include(entry, left, top, right, bottom) }
            }
        }
        var order = included.nextSetBit(0)
        while (order >= 0) {
            ordered.getOrNull(order)?.let { result += it.stroke }
            order = included.nextSetBit(order + 1)
        }
        lastQuery[0] = left; lastQuery[1] = top; lastQuery[2] = right; lastQuery[3] = bottom
        queryValid = true
        return result
    }

    /** The initial load builds this on its worker; later appends are amortised. */
    private fun prepareTree(offThread: Boolean = false) {
        // A dense tree can take longer than a display frame to build. The page
        // loader builds it; a UI query only builds small trees and uses the grid otherwise.
        if (entries.size !in NativeBoundsTree.MIN_STROKES..NativeBoundsTree.MAX_STROKES) {
            tree = null; treeOrders = 0; treeEntries = 0; return
        }
        if (!offThread && (entries.size > 2048 || InteractionGovernor.state != Interaction.IDLE)) return
        if (!SpatialNative.ready) return
        if (tree != null && nativeBoundsUseful(entries.size, treeEntries, ordered.size - treeOrders)) return
        val built = NativeBoundsTree.build(entries.size) { buffer ->
            for (entry in ordered) if (entry != null) {
                buffer.putFloat(entry.bounds.left).putFloat(entry.bounds.top)
                    .putFloat(entry.bounds.right).putFloat(entry.bounds.bottom).putInt(entry.order)
            }
        }
        if (built != null) { tree = built; treeOrders = ordered.size; treeEntries = entries.size }
    }

    private fun include(entry: Entry, left: Float, top: Float, right: Float, bottom: Float) {
        if (included[entry.order]) return
        val box = entry.bounds
        if (box.right >= left && box.left <= right && box.bottom >= top && box.top <= bottom) {
            included.set(entry.order)
        }
    }

    private fun sync(page: Page) {
        val strokes = page.strokes
        val endpointsMatch = indexedSize == 0 || strokes.isNotEmpty() &&
            firstStroke === strokes.first() && lastStroke === strokes.last()
        if (revision == page.revision && meshRevision == page.meshRevision &&
            indexedSize == strokes.size && endpointsMatch) return

        queryValid = false
        // The dominant edit is one stroke appended at pen-up. Index just that
        // suffix; erase, lasso, load-at-front, and retessellation rebuild once.
        val appendOnly = meshRevision == page.meshRevision && strokes.size > indexedSize &&
            (indexedSize == 0 || strokes.getOrNull(indexedSize - 1) === lastStroke)
        if (!appendOnly) {
            tree = null; treeOrders = 0; treeEntries = 0
            included.clear(); ordered.clear()
            val present = java.util.Collections.newSetFromMap(IdentityHashMap<Stroke,Boolean>())
            present.addAll(strokes)
            val old = entries.entries.iterator()
            while (old.hasNext()) {
                val entry = old.next().value
                if (entry.stroke in present) continue
                if (entry.cellKeys.isEmpty()) spanning.remove(entry)
                else for (key in entry.cellKeys) {
                    val cell = cells[key] ?: continue
                    cell.remove(entry)
                    if (cell.isEmpty()) cells.remove(key)
                }
                old.remove()
            }
            for (stroke in strokes) {
                val kept = entries[stroke]
                if (kept == null) index(stroke, ordered.size)
                else { kept.order = ordered.size; ordered += kept }
            }
        } else for (i in indexedSize until strokes.size) index(strokes[i], ordered.size)
        indexedSize = strokes.size
        firstStroke = strokes.firstOrNull()
        lastStroke = strokes.lastOrNull()
        revision = page.revision
        meshRevision = page.meshRevision
    }

    /**
     * Indexes [strokes] ahead of the page that will hold them, off the UI
     * thread: a page read in used to build its whole index inside the first
     * frame that drew it. [adopt] binds it to the page once it is applied.
     */
    fun prebuild(strokes: List<Stroke>) {
        for (i in strokes.indices) index(strokes[i], ordered.size)
        indexedSize = strokes.size
        firstStroke = strokes.firstOrNull()
        lastStroke = strokes.lastOrNull()
        prepareTree(offThread = true)
    }

    /** True, and current for [page], if [page] holds exactly what was [prebuild]-indexed. */
    fun adopt(page: Page): Boolean {
        val strokes = page.strokes
        if (strokes.size != indexedSize || strokes.firstOrNull() !== firstStroke || strokes.lastOrNull() !== lastStroke) {
            return false
        }
        revision = page.revision
        meshRevision = page.meshRevision
        return true
    }

    fun remove(page: Page, removed: Collection<Stroke>) {
        queryValid = false
        for (stroke in removed) {
            val entry = entries.remove(stroke) ?: continue
            if (entry.cellKeys.isEmpty()) {
                spanning.remove(entry)
            } else {
                for (key in entry.cellKeys) {
                    val cell = cells[key] ?: continue
                    cell.remove(entry)
                    if (cell.isEmpty()) cells.remove(key)
                }
            }
            ordered[entry.order] = null
            included.clear(entry.order)
        }
        indexedSize = page.strokes.size
        firstStroke = page.strokes.firstOrNull()
        lastStroke = page.strokes.lastOrNull()
        revision = page.revision
        meshRevision = page.meshRevision
    }

    private fun index(stroke: Stroke, order: Int) {
        val box = stroke.shape.computeBoundingBox() ?: return
        val bounds = RectF(box.xMin, box.yMin, box.xMax, box.yMax)
        val entry = Entry(stroke, bounds, order)
        entries[stroke] = entry
        while (ordered.size < order) ordered += null
        ordered += entry
        val firstX = cell(bounds.left)
        val lastX = cell(bounds.right)
        val firstY = cell(bounds.top)
        val lastY = cell(bounds.bottom)
        val count = (lastX.toLong() - firstX + 1L) * (lastY.toLong() - firstY + 1L)
        if (count > MAX_GRID_CELLS_PER_STROKE) {
            spanning += entry
            return
        }
        val keys = LongArray(count.toInt())
        var at = 0
        for (y in firstY..lastY) for (x in firstX..lastX) {
            val key = key(x, y)
            keys[at++] = key
            cells.getOrPut(key) { ArrayList() } += entry
        }
        entry.cellKeys = keys
    }

    private fun cell(value: Float): Int = kotlin.math.floor(value / STROKE_GRID_CELL).toInt()
    private fun key(x: Int, y: Int): Long = (x.toLong() shl 32) xor (y.toLong() and 0xFFFFFFFFL)
}

/** Primitive lasso storage: no boxed Float is created for every stylus sample. */
internal class FloatPointBuffer(initialCapacity: Int = 2048) {
    private var values = FloatArray(initialCapacity.coerceAtLeast(2))
    var size: Int = 0
        private set

    operator fun get(index: Int): Float {
        require(index in 0 until size)
        return values[index]
    }

    fun clear() {
        size = 0
    }

    fun add(x: Float, y: Float) {
        ensureCapacity(size + 2)
        values[size++] = x
        values[size++] = y
    }

    /** Keeps enough geometry for the loop while discarding sub-pixel input noise. */
    fun addIfFarEnough(x: Float, y: Float, minimumDistance: Float): Boolean {
        if (size >= 2) {
            val dx = x - values[size - 2]
            val dy = y - values[size - 1]
            if (dx * dx + dy * dy < minimumDistance * minimumDistance) return false
        }
        add(x, y)
        return true
    }

    fun contains(x: Float, y: Float): Boolean {
        val count = size / 2
        if (count < 3) return false
        var inside = false
        var j = count - 1
        for (i in 0 until count) {
            if (edgeCrosses(i, j, x, y)) inside = !inside
            j = i
        }
        return inside
    }

    /**
     * Whether the edge from point [j] to point [i] crosses the ray going right
     * from (x, y): one step of [contains], which [LassoHitCache] takes edge
     * by edge and so gets exactly the same answer.
     */
    fun edgeCrosses(i: Int, j: Int, x: Float, y: Float): Boolean {
        val xi = values[i * 2]
        val yi = values[i * 2 + 1]
        val xj = values[j * 2]
        val yj = values[j * 2 + 1]
        return (yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi
    }

    private fun ensureCapacity(wanted: Int) {
        if (wanted <= values.size) return
        values = values.copyOf(maxOf(wanted, values.size * 2))
    }
}

internal class TextRender(
    val metrics: TextBoxMetrics,
)


enum class Tool {
    PEN,
    HIGHLIGHTER,
    ERASER,

    /**
     * Masking tape. A marker in everything but one respect: where a stroke
     * crosses itself the crossing is not drawn twice. Appended rather than
     * inserted, because a tool's ordinal is what is written into saved notes.
     */
    MASK,

    /**
     * The pen, with the pressure the stylus is already reporting mapped to
     * width. Kept as its own tool rather than changing what PEN means, so a
     * note written before this existed still draws the way it was written.
     */
    PRESSURE_PEN,
    PENCIL,

    /** Patterned lines remain one Ink stroke instead of hundreds of marks. */
    DOTTED,
    DASHED,
    DASH_DOT,

    /** A pressure nib cut at an angle, so the line swells and thins with direction and weight. */
    FOUNTAIN,
    /** A flat nib held at 45 degrees: broad on the down-strokes, hairline across. */
    CALLIGRAPHY,
    /** Translucent wash whose overlaps build up, like layers of paint. */
    WATERCOLOR,
    /** A broad, squarish, pressure-loaded bristle laid on opaque. */
    OIL,

    /** The pencil's dab looks. See [PencilBrushes]. */
    STAMP,
    BUBBLE,
    SPRAY,

    // Added after the rest so every saved stroke keeps the tool it was made with.

    /** The fountain pen whose line thins as it moves faster. */
    SPEED_FOUNTAIN,
    /** A soft, grainy lead whose darkness follows pressure. See [PencilBrushes.soft]. */
    SOFT_PENCIL,
    /**
     * The pressure pen, for writing that is not meant to stay: its strokes are
     * never written to disk, so they are gone once the note is left. See
     * [NoteStore.save].
     */
    VANISHING_PEN;

    fun brushFamily(): BrushFamily = when (this) {
        HIGHLIGHTER -> highlighter
        MASK -> masking
        PRESSURE_PEN -> pressurePen
        PENCIL -> pencil
        DOTTED -> dotted
        DASHED -> dashed
        DASH_DOT -> dashDot
        FOUNTAIN -> fountain
        CALLIGRAPHY -> calligraphy
        WATERCOLOR -> watercolor
        OIL -> oil
        STAMP -> PencilBrushes.stamp
        BUBBLE -> PencilBrushes.bubble
        SPRAY -> PencilBrushes.spray
        SPEED_FOUNTAIN -> speedFountain
        SOFT_PENCIL -> PencilBrushes.soft
        VANISHING_PEN -> vanishing
        else -> pen
    }

    /** A cut nib, whose angle can be set: the fountain pens and the calligraphy pen. */
    fun hasNib(): Boolean = this == FOUNTAIN || this == SPEED_FOUNTAIN || this == CALLIGRAPHY

    /** The angle the nib is held at when none has been chosen, in degrees. */
    fun defaultNibAngle(): Int = if (this == CALLIGRAPHY) CALLIGRAPHY_NIB_DEGREES else FOUNTAIN_NIB_DEGREES

    /**
     * [brushFamily] with the nib turned to [nibAngle] degrees. Null, the
     * default angle or a tool without a nib is the family as it always was, so
     * notes written before the angle could be set draw exactly as they did.
     */
    fun brushFamily(nibAngle: Int?): BrushFamily {
        // The graphite pencil has no nib; the same saved byte holds its
        // density instead (see [nibAngleOf]), so no new page format was needed.
        if (this == PENCIL) return nibAngle?.let(PencilBrushes::graphiteAt) ?: brushFamily()
        if (nibAngle == null || !hasNib() || nibAngle == defaultNibAngle()) return brushFamily()
        return angled(this, nibAngle.coerceIn(NIB_ANGLES))
    }

    companion object {
        /** No angle of its own: the nib at its tool's default, or no nib. Fits a signed byte, as it is saved. */
        const val NO_NIB = -128
        const val FOUNTAIN_NIB_DEGREES = -30
        const val CALLIGRAPHY_NIB_DEGREES = -45
        /** The angles a nib can be turned to, in degrees from the page's horizontal. */
        val NIB_ANGLES = -90..90

        /** Written into an angled family's id, before its angle. */
        private const val NIB_MARK = "@nib"
        private val angledFamilies = java.util.concurrent.ConcurrentHashMap<Pair<Tool, Int>, BrushFamily>()

        @OptIn(ExperimentalInkCustomBrushApi::class)
        private fun angled(tool: Tool, angle: Int): BrushFamily = angledFamilies.getOrPut(tool to angle) {
            val base = tool.brushFamily()
            val coat = base.coats.first()
            base.copy(coat = coat.copy(tip = coat.tip.copy(rotationDegrees = angle.toFloat())))
                .copy(clientBrushFamilyId = base.clientBrushFamilyId + NIB_MARK + angle)
        }

        /** The angle [family]'s nib was turned to, or null for a family at its tool's own angle. */
        fun nibAngleOf(family: BrushFamily): Int? {
            // A pencil's density rides in the nib's byte; see [brushFamily].
            PencilBrushes.densityOf(family)?.let { return it }
            val id = family.clientBrushFamilyId
            val at = id.indexOf(NIB_MARK)
            if (at < 0) return null
            return id.substring(at + NIB_MARK.length).toIntOrNull()
        }

        /** The tool an angled family belongs to, by the id it was given; null for any other. */
        private fun ofAngled(family: BrushFamily): Tool? {
            val id = family.clientBrushFamilyId
            val at = id.indexOf(NIB_MARK)
            if (at < 0) return null
            val base = id.substring(0, at)
            return entries.firstOrNull { it.hasNib() && it.brushFamily().clientBrushFamilyId == base }
        }

        @OptIn(ExperimentalInkCustomBrushApi::class)
        private fun roundTip(stock: BrushFamily): BrushFamily {
            val coat = stock.coats.first()
            return stock.copy(coat = coat.copy(tip = coat.tip.copy(
                scaleX = 1f, scaleY = 1f, cornerRounding = 1f,
                slantDegrees = 0f, pinch = 0f, rotationDegrees = 0f,
            )))
        }

        // The saved families. DISCARD makes CanvasStrokeRenderer fill the
        // outline as an antialiased Path, the same rule the PDF exporter uses.
        @OptIn(ExperimentalInkCustomBrushApi::class)
        private val pen by lazy { merged(roundTip(StockBrushes.marker())).copy(clientBrushFamilyId = "notesis.pen") }
        @OptIn(ExperimentalInkCustomBrushApi::class)
        private val pressurePen by lazy { merged(roundTip(StockBrushes.pressurePen())).copy(clientBrushFamilyId = "notesis.pressure-pen") }
        @OptIn(ExperimentalInkCustomBrushApi::class)
        private val vanishing by lazy { merged(roundTip(StockBrushes.pressurePen())).copy(clientBrushFamilyId = "notesis.vanishing") }

        /** Whether a stroke is the vanishing pen's, which is kept only while the note is open. */
        fun isVanishing(family: BrushFamily): Boolean = family == vanishing

        // Screen-only twins: same tip, so Stroke.copy keeps the mesh, but a
        // self-overlap the mesh renderer accepts. Its shader antialiases in
        // screen space; the Path fill above is left to the GPU path renderer.
        // Overlap only shows through translucent ink, so opaque pens lose
        // nothing. Never saved - see [storedFamilyOf].
        @OptIn(ExperimentalInkCustomBrushApi::class)
        private val penMesh by lazy {
            withSelfOverlap(pen, SelfOverlap.ANY)
        }
        @OptIn(ExperimentalInkCustomBrushApi::class)
        private val pressurePenMesh by lazy {
            withSelfOverlap(pressurePen, SelfOverlap.ANY)
        }

        /**
         * The mesh-rendered twin of a saved family whose ink fills its outline
         * (DISCARD), or null for any other family. Not only the two pens: a
         * pen given a nib angle, the fountain pen, the calligraphy nib and the
         * oil brush fill their outlines too, and an outline that doubles back
         * on itself in a quick scribble fills the loops it makes - the black
         * wedges in fast circles. The twin is the same tip with an overlap the
         * mesh renderer draws as the ink actually went.
         */
        @OptIn(ExperimentalInkCustomBrushApi::class)
        fun meshFamilyOf(family: BrushFamily): BrushFamily? = when (family) {
            pen -> penMesh
            pressurePen -> pressurePenMesh
            else -> synchronized(meshTwinsByFamily) {
                meshTwinsByFamily[family]?.let { return@synchronized it.takeIf { twin -> twin !== family } }
                val fills = family.coats.isNotEmpty() && family.coats.all { coat ->
                    coat.paintPreferences.isNotEmpty() && coat.paintPreferences.all { it.selfOverlap == SelfOverlap.DISCARD }
                }
                val twin = if (fills) withAllSelfOverlap(family, SelfOverlap.ANY) else family
                if (meshTwinsByFamily.size > MAX_MESH_TWIN_FAMILIES) { meshTwinsByFamily.clear(); storedByTwin.clear() }
                meshTwinsByFamily[family] = twin
                if (twin !== family) storedByTwin[twin] = family
                twin.takeIf { it !== family }
            }
        }

        /** Undo [meshFamilyOf], so notes on disk keep the families they always had. */
        fun storedFamilyOf(family: BrushFamily): BrushFamily = when (family) {
            penMesh -> pen
            pressurePenMesh -> pressurePen
            else -> synchronized(meshTwinsByFamily) { storedByTwin[family] } ?: family
        }

        private val meshTwinsByFamily = HashMap<BrushFamily, BrushFamily>()
        private val storedByTwin = HashMap<BrushFamily, BrushFamily>()
        private const val MAX_MESH_TWIN_FAMILIES = 256

        /** [family] with every coat's paints drawn at [overlap]. */
        @OptIn(ExperimentalInkCustomBrushApi::class)
        private fun withAllSelfOverlap(family: BrushFamily, overlap: SelfOverlap): BrushFamily {
            val coats = family.coats.map { coat ->
                coat.copy(paintPreferences = coat.paintPreferences.map { BrushPaint(it.textureLayers, it.colorFunctions, overlap) })
            }
            return runCatching { family.copy(coats = coats) }.getOrDefault(family)
        }
        /** Graphite through paper tooth, answering pressure and tilt. See [PencilBrushes]. */
        private val pencil by lazy { PencilBrushes.graphite }

        @OptIn(ExperimentalInkCustomBrushApi::class)
        private val dashed by lazy { StockBrushes.dashedLine() }

        @OptIn(ExperimentalInkCustomBrushApi::class)
        private val dotted by lazy {
            val stock = StockBrushes.dashedLine()
            val coat = stock.coats.first()
            stock.copy(coat = coat.copy(tip = coat.tip.copy(
                scaleX = 0.34f,
                scaleY = 0.34f,
                cornerRounding = 1f,
                particleGapDistanceScale = 1.65f,
            )))
        }

        @OptIn(ExperimentalInkCustomBrushApi::class)
        private val dashDot by lazy {
            val stock = StockBrushes.dashedLine()
            val coat = stock.coats.first()
            // A tighter, shorter secondary rhythm keeps this visibly distinct
            // from both round dots and the regular long-dash stock brush while
            // retaining one mesh/one history entry.
            stock.copy(coat = coat.copy(tip = coat.tip.copy(
                scaleX = 0.62f,
                scaleY = 0.62f,
                cornerRounding = 1f,
                particleGapDistanceScale = 2.8f,
            )))
        }

        @OptIn(ExperimentalInkCustomBrushApi::class)
        private fun nib(
            stock: BrushFamily, id: String, scaleY: Float, rotation: Float, rounding: Float, overlap: SelfOverlap,
        ): BrushFamily {
            val coat = stock.coats.first()
            return withSelfOverlap(stock.copy(coat = coat.copy(tip = coat.tip.copy(
                scaleX = 1f, scaleY = scaleY, cornerRounding = rounding,
                slantDegrees = 0f, pinch = 0f, rotationDegrees = rotation,
            ))), overlap).copy(clientBrushFamilyId = id)
        }

        private val fountain by lazy {
            nib(StockBrushes.pressurePen(), "notesis.fountain", 0.55f, -30f, 0.8f, SelfOverlap.DISCARD)
        }
        @OptIn(ExperimentalInkCustomBrushApi::class)
        private val speedFountain by lazy {
            val base = nib(StockBrushes.pressurePen(), "notesis.fountain.speed", 0.55f, -30f, 0.8f, SelfOverlap.DISCARD)
            val coat = base.coats.first()
            base.copy(coat = coat.copy(tip = coat.tip.copy(
                behaviors = coat.tip.behaviors + PencilBrushes.speedThinning(),
            )))
        }
        private val calligraphy by lazy {
            nib(StockBrushes.marker(), "notesis.calligraphy", 0.18f, -45f, 0.25f, SelfOverlap.DISCARD)
        }
        private val watercolor by lazy {
            nib(StockBrushes.pressurePen(), "notesis.watercolor", 1f, 0f, 1f, SelfOverlap.ACCUMULATE)
        }
        private val oil by lazy {
            nib(StockBrushes.pressurePen(), "notesis.oil", 0.8f, 0f, 0.3f, SelfOverlap.DISCARD)
        }

        /**
         * A centred round marker with merged self-overlap keeps a highlighter
         * aligned to the pen and avoids dark seams where it crosses itself.
         */
        @OptIn(ExperimentalInkCustomBrushApi::class)
        private val highlighter by lazy {
            // The stock chisel brush carries an offset tip. A centred marker
            // tip keeps the committed line under the stylus at every angle.
            val stock = StockBrushes.marker()
            val coat = stock.coats.first()
            merged(
                stock.copy(
                    coat = coat.copy(
                        tip = coat.tip.copy(
                            scaleX = 1f,
                            scaleY = 1f,
                            cornerRounding = 1f,
                            slantDegrees = 0f,
                            pinch = 0f,
                            rotationDegrees = 0f,
                        ),
                    ),
                ),
            ).copy(clientBrushFamilyId = "notesis.highlighter")
        }

        @OptIn(ExperimentalInkCustomBrushApi::class)
        private val masking by lazy { merged(StockBrushes.marker()).copy(clientBrushFamilyId = "notesis.mask") }

        /**
         * One stroke that doubles back over itself is still one stroke, so the
         * overlap is drawn once. Without this a highlighter darkens wherever the
         * hand crossed its own line, and tape shows every seam - the ink library
         * calls it self overlap, and DISCARD is the "merge" of the two options.
         */
        private fun merged(family: BrushFamily): BrushFamily =
            withSelfOverlap(family, SelfOverlap.DISCARD)

        @OptIn(ExperimentalInkCustomBrushApi::class)
        private fun withSelfOverlap(family: BrushFamily, overlap: SelfOverlap): BrushFamily {
            val coat = family.coats.firstOrNull() ?: return family
            val paints = coat.paintPreferences.map { paint ->
                BrushPaint(paint.textureLayers, paint.colorFunctions, overlap)
            }
            if (paints.isEmpty()) return family
            return family.copy(coat = coat.copy(paintPreferences = paints))
        }

        /** Reverse lookup for reload: an erased stroke was never saved. */
        fun ofBrushFamily(family: BrushFamily): Tool = when (family) {
            highlighter -> HIGHLIGHTER
            masking -> MASK
            pressurePen, pressurePenMesh -> PRESSURE_PEN
            pencil -> PENCIL
            dotted -> DOTTED
            dashed -> DASHED
            dashDot -> DASH_DOT
            fountain -> FOUNTAIN
            calligraphy -> CALLIGRAPHY
            watercolor -> WATERCOLOR
            oil -> OIL
            PencilBrushes.stamp -> STAMP
            PencilBrushes.bubble -> BUBBLE
            PencilBrushes.spray -> SPRAY
            speedFountain -> SPEED_FOUNTAIN
            PencilBrushes.soft -> SOFT_PENCIL
            vanishing -> VANISHING_PEN
            else -> ofAngled(family) ?: if (PencilBrushes.isGraphite(family)) PENCIL else PEN
        }
    }
}

internal fun Tool.isFreehandPen(): Boolean =
    this == Tool.PEN || this == Tool.PRESSURE_PEN || this == Tool.PENCIL || this == Tool.FOUNTAIN ||
        this == Tool.CALLIGRAPHY || this == Tool.WATERCOLOR || this == Tool.OIL || this == Tool.SPEED_FOUNTAIN ||
        this == Tool.VANISHING_PEN || isDabbed()

/**
 * Where attachment [at]'s tab is on [page], in page units, at [unit] page units
 * to a dp: out from the page's right edge, one under another from near its
 * top, the same size on screen at any zoom.
 */
internal fun attachmentTab(page: Page, at: Int, unit: Float, out: RectF) {
    val top = (ATTACHMENT_TAB_TOP_DP + at * (ATTACHMENT_TAB_HEIGHT_DP + ATTACHMENT_TAB_GAP_DP)) * unit
    out.set(page.width, top, page.width + ATTACHMENT_TAB_WIDTH_DP * unit, top + ATTACHMENT_TAB_HEIGHT_DP * unit)
}

internal const val ATTACHMENT_TAB_TOP_DP = 40f
internal const val ATTACHMENT_TAB_WIDTH_DP = 22f
internal const val ATTACHMENT_TAB_HEIGHT_DP = 40f
internal const val ATTACHMENT_TAB_GAP_DP = 8f
internal const val ATTACHMENT_TAB_CORNER_DP = 8f
/** How far past a tab a touch still counts as on it. */
internal const val ATTACHMENT_TAB_REACH_DP = 6f
internal const val ATTACHMENT_PAGE_COLOR = 0xFFF5A623.toInt()

/** A comment in the margin, in page units: its words, its box, and the line back to its place. */
internal const val MEMO_TEXT = 22f
internal const val MEMO_PAD = 14f
internal const val MEMO_GAP = 16f
internal const val MEMO_TOP = 24f
internal const val MEMO_CORNER = 10f
internal const val MEMO_DOT = 6f
internal const val MEMO_ELBOW = 24f
internal const val MEMO_MAX_LINES = 12
internal const val MEMO_INK = 0xFF3A3324.toInt()
internal const val MEMO_PAPER = 0xFFFFF6D5.toInt()
internal const val MEMO_LINE = 0xFFE0A93B.toInt()
internal const val ATTACHMENT_COMMENT_COLOR = 0xFF3B82F6.toInt()

/**
 * Whether a round, solid head ahead of the line - the softened prediction, the
 * sub-frame lead - looks like the line it leads. Not for a cut nib, whose line
 * is thin across and broad down while the head was a full-width round blob at
 * the tip, nor for graphite, pale and grainy where the head was solid.
 */
internal fun Tool.takesRoundHead(): Boolean = !hasNib() && this != Tool.PENCIL

/**
 * Drawn as scattered particles rather than one line. A line pattern would
 * replace the look outright, and the solid predicted head would show as a
 * plain line ahead of the dabs, so neither applies to these.
 */
internal fun Tool.isDabbed(): Boolean =
    this == Tool.STAMP || this == Tool.BUBBLE || this == Tool.SPRAY || this == Tool.SOFT_PENCIL

// ---- InkCanvasView constants ----
internal const val MIN_SCALE = 0.1f

/** How far past fit-to-width the zoom goes: 10x, which reads as 1000%. */
internal const val MAX_ZOOM = 10f
/** The zoom, as a multiple of the fit, past which a pinch adds rather than multiplies. See [pinchedScale]. */
internal const val LINEAR_ZOOM_FROM = 2.5f
// 페이지 폭과 태블릿의 실제 콘텐츠 폭을 1:1로 맞춥니다.
internal const val FIT_MARGIN = 1f
internal const val HIGHLIGHT_ALPHA = 0x66000000
internal const val RULE_SPACING = 60f
internal const val PAGE_TOP_MARGIN_PX = 24f
/** How many pages' worth an endless page grows by when the view nears its end. */
internal const val ENDLESS_GROWTH = 4f
internal const val REFINE_DEBOUNCE_MS = 200L
// Staggered past InteractionTracker.SETTLE_MS (700 ms) so tile folding
// does not collide with settle and PDF refinement in the same frame.
internal const val INK_CACHE_IDLE_MS = 950L
internal const val ZOOM_REPORT_INTERVAL_NS = 33_000_000L
internal const val REFINE_MARGIN_PX = 160f
internal const val MAX_UNDO_EDITS = 1000
internal const val LASSO_DUPLICATE_OFFSET = 24f
internal const val LINK_TAP_MS = 350L
internal const val PLAYBACK_HIGHLIGHT_PAD = 6f
/** Pages whose ink recordings are kept; the rest re-record when they come back. */
internal const val MAX_INK_NODES = 6
/** Strokes drawn live on top of a recording before it is re-recorded anyway. */
internal const val MAX_NODE_APPENDED = 48

/** Pen strokes' worth of ink (see inkDrawWeight) from which a page is drawn from cached tiles. */
internal const val TILED_INK_WEIGHT = 256
/** What one graphite pencil stroke counts for in [TILED_INK_WEIGHT], in pen strokes. */
internal const val GRAPHITE_DRAW_WEIGHT = 4
internal const val BASE_TESSELLATION_SCALE = 1f
/** The finest zoom a page is first read in at; see refineVisiblePages. */
internal const val LOAD_TESSELLATION_SCALE = 2f
/** The page index ink on the whiteboard is taken under: document coordinates, no page offset. */
internal const val BOARD_INDEX = -2
/** How long the pen rests over a link before what it leads to is shown. */
internal const val LINK_PREVIEW_HOLD_MS = 600L
internal const val MAX_SCREEN_BRUSHES = 256
/** How many whiteboard strokes may be built afresh in one frame; see boardStroke. */
/** Whiteboard strokes built in the frame itself; the rest go to [BOARD_BUILDER]. */
internal const val BOARD_REBUILDS_PER_FRAME = 2
/** Kept pictures held at once while their pages load; each is up to a screenful. */
internal const val MAX_STAND_INS = 4
/** Longest side, in pixels, a page is drawn at from its mesh cache to stand in while it loads. */
internal const val NATIVE_STAND_IN_PX = 2048f
/** The longest a finished live stroke waits for the frame that draws it on the page. */
internal const val WET_HANDOFF_TIMEOUT_MS = 250L
/** The widest a recorded square of the board is drawn at; past it the recording is cut, never the ink lost. */
internal const val MAX_BOARD_NODE_PX = 8192
/** The most pixels a board square is kept as a texture at: 2048 square, 16 MB. */
internal const val MAX_BOARD_LAYER_PIXELS = 2048L * 2048L
/** The grid whiteboard strokes are moved to an origin on: see boardStroke. */
internal const val BOARD_ORIGIN_STEP = 512f
/** A few pens, colours and zoom levels; see [currentBrush]. */
internal const val RECENT_BRUSHES = 8
/** Page units round a picture still drawn when just off screen: shadows, handles. */
internal const val IMAGE_CULL_MARGIN = 24f
internal const val EPSILON_SLOP = 0.00001f
internal const val PREFETCH_SETTLE_MS = 280L
internal const val FAST_VIEWPORT_PX_PER_SECOND = 2200f
internal const val PDF_PREFETCH_MIN_WIDTH = 1024
internal const val LONG_PRESS_MS = 350L
internal const val HIGHLIGHT_HEIGHT = 0.85f
internal const val MIN_FLING_VELOCITY = 80f
internal const val MAX_FLING_VELOCITY = 12000f
/** Higher is stickier; this lands close to the platform list fling. */
internal const val FLING_FRICTION = 3.2f
internal const val DETAIL_THRESHOLD_PX = 2048
internal const val SHADOW = 4f
internal const val SNAP_ALIGN_PX = 10f
/** Strokes closer than this, in page units, stand in one block for the guides: a word, a line. */
internal const val INK_BLOCK_GAP = 24f
internal const val PULL_FOR_PAGE_PX = 90f
internal const val VERTEX_HANDLE_PX = 9f
internal const val MAX_EDITABLE_INPUTS = SHAPE_EDITABLE_INPUTS
internal const val EDGE_EXCLUSION_DP = 32f
internal const val DOUBLE_TAP_ZOOM_FACTOR = 2f
internal const val STRIKE_HEIGHT = 0.08f
// Page units are A4 at 150dpi, so a real millimetre of page is this many of them.
internal const val IMAGE_INSERT_FRACTION = 0.5f
internal const val IMAGE_HANDLE_PX = 22f
internal const val IMAGE_MIN_SIZE = 32f
/** The long edge of the picture the capture dialog shows. */
internal const val CAPTURE_PREVIEW_PX = 1280f
/** How long a found search result stays marked, and how long a page without a known place flashes. */
/** How far in from the page's right edge a tap counts as the edge's. */
internal const val EDGE_TAP_ZONE_DP = 56f
/** How long after a tap on the edge another still adds to the run. */
internal const val EDGE_TAP_GAP_MS = 320L
internal const val SEARCH_HIT_MS = 1800L
internal const val SEARCH_FLASH_MS = 450L
/** Screen pixels round a marked search result. */
internal const val SEARCH_HIT_PAD_PX = 4f
internal const val CAPTURE_MAX_SCALE = 4f
internal const val LASSO_MIN_POINTS = 6
internal const val LASSO_PADDING = 10f
internal const val LASSO_SAMPLE_DISTANCE_PX = 2f
/** How long the pen rests at the end of a loop before it becomes a lasso. */
internal const val CIRCLE_HOLD_MS = 500L
/** How long the pen's performance hint outlasts the pen. */
internal const val BOOST_IDLE_MS = 2500L
/** A page's stand-in picture is dropped this long after the note was opened, used or not. */
internal const val PAGE_PICTURE_LIFETIME_MS = 10_000L
/** Room for a held stroke's samples before the buffer doubles: a few seconds of 240 Hz. */
internal const val HOLD_POINTS_INITIAL = 1024
/** Of touch slop: a resting pen still shakes this much. */
internal const val HOLD_SLOP_FRACTION = 0.5f
/** On screen: a loop smaller than this both ways is a letter o, not a lasso. */
internal const val CIRCLE_MIN_EXTENT_PX = 48f
internal const val WHOLE_CHECK_SAMPLES = 32
internal const val KEY_ZOOM_STEP = 1.25f
/** The reading-mode trail and tap ring: the selection's blue. */
/** How often the lasso's live catch is re-collected while it is drawn. */
internal const val LASSO_PREVIEW_MS = 50L
/** The wash's margin round each caught stroke, in screen pixels. */
internal const val LASSO_PREVIEW_PAD_PX = 3f
/** Degrees three fingers must turn before the note follows. */
internal const val ROTATE_START_DEGREES = 12f
internal const val MAX_TURN_POINTERS = 10
internal const val PI_F = Math.PI.toFloat()
internal const val THUMBNAIL_CACHE_BYTES = 24 * 1024 * 1024
/** Java priority 4: Android's background priority, below the UI but not starved by it. */
internal const val THUMBNAIL_THREAD_PRIORITY = 4
/** How many pages are pictured at once. The PDF behind them still renders one page at a time. */
internal const val THUMBNAIL_WORKERS = 2
/** The longest a thumbnail waits for the pen to lift; after that it is drawn anyway. */
internal const val THUMBNAIL_WRITING_WAIT_MS = 4_000L
internal const val THUMBNAIL_WRITING_POLL_MS = 16L
/** The zoom a page's ink is read at for its picture alone: far coarser than any page on screen. */
internal const val THUMBNAIL_TESSELLATION_SCALE = 0.25f
/** Wider than this, a page picture is a close look (the page peek), kept in full colour. */
internal const val LARGE_THUMBNAIL_PX = 640
internal const val GESTURE_TRAIL_COLOR = 0xFF3B7DDD.toInt()
internal const val MEASURED_LATENCY_REFRESH_MS = 500L
/** How far outside a checkbox, in screen pixels, a tap still ticks it. */
internal const val CHECKBOX_TOUCH_SLOP_PX = 14f
/** ln(1.15): a wheel notch zooms by about 15%. */
internal const val WHEEL_ZOOM_PER_NOTCH = 0.1398f
internal const val KEY_PAN_FRACTION = 0.15f
/** Pages this far either side of the screen stay in memory. */
internal const val KEEP_PAGES = 3
/** What every LatencyData field holds until it is filled in. */
internal const val LATENCY_UNSET = Long.MIN_VALUE
internal const val MIN_REPORT_MS = 2
internal const val MAX_REPORT_MS = 40
internal const val MASK_TAP_PX = 6f
internal const val MASK_OUTLINE_PX = 2f
internal const val MASK_OPAQUE = 0xFF000000.toInt()
internal const val MASK_SELECTION_HEIGHT = 1.15f

internal const val TRACE_STYLUS_DOWN = "Notesis stylus DOWN"
internal const val TRACE_STYLUS_MOVE = "Notesis stylus MOVE"
internal const val TRACE_STYLUS_UP = "Notesis stylus UP"
internal const val TRACE_STYLUS_OTHER = "Notesis stylus other"
internal const val TRACE_MESH_REFINE = "Notesis mesh/refine"
internal const val TRACE_LAYER_SETTLE = "Notesis layers/settle"
/** How long one "this layer is locked" message holds for the same layer. */
internal const val LOCKED_NOTICE_MS = 6_000L
internal const val TRACE_REFINE_APPLY = "Notesis refine/apply"

/** A tap this fast, moved this little, is a tap and not the start of a pan. */
internal const val TAP_MAX_MS = 250L
internal const val TAP_SLOP_PX = 28f
internal const val DOUBLE_TAP_MS = 400L
internal const val DOUBLE_TAP_SLOP_PX = 140f

/** How far up three fingers have to travel before that reads as "open it". */
internal const val OPEN_DRAG_PX = 120f

/** Below this the fingers are practically on top of each other; no factor. */
internal const val MIN_SPREAD_PX = 8f
internal val IDENTITY = ImmutableAffineTransform(1f, 0f, 0f, 0f, 1f, 0f)
