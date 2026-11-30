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


import com.notesis.InkCanvasView.WetStart

internal class GestureTrailView(context: Context) : View(context) {
    private val xs = FloatArray(CAPACITY)
    private val ys = FloatArray(CAPACITY)
    private val times = LongArray(CAPACITY)
    /** Whether each sample starts a stroke: no line is drawn into it from the one before. */
    private val breaks = BooleanArray(CAPACITY)
    private var start = 0
    private var count = 0
    private var touching = false

    /** A fading line behind the pen; off, only the dot where the pen is. */
    var trail = true
    private val density = resources.displayMetrics.density
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF3B30.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFE0DC.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF3B30.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var tapX = 0f
    private var tapY = 0f
    private var tapTime = Long.MIN_VALUE

    /** The trail's colour: a glow of it, with a pale core. */
    fun tint(color: Int) {
        glow.color = color
        dot.color = color
        ring.color = color
        core.color = blend(color, 0xFFFFFFFF.toInt(), 0.78f)
    }

    /** A ring spreading from where a tap landed, so the tap shows where it was. */
    fun tapAt(x: Float, y: Float, time: Long) {
        tapX = x
        tapY = y
        tapTime = time
        postInvalidateOnAnimation()
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) * (1 - t) + ((b shr shift) and 0xFF) * t).toInt() shl shift
        return -0x1000000 or ch(16) or ch(8) or ch(0)
    }

    init {
        setWillNotDraw(false)
    }

    fun add(x: Float, y: Float, time: Long, down: Boolean, startsStroke: Boolean = false) {
        touching = down
        if (count == CAPACITY) {
            start = (start + 1) % CAPACITY
            count--
        }
        val at = (start + count) % CAPACITY
        xs[at] = x
        ys[at] = y
        times[at] = time
        breaks[at] = startsStroke
        count++
        postInvalidateOnAnimation()
    }

    fun lift() {
        touching = false
        postInvalidateOnAnimation()
    }

    fun clear() {
        count = 0
        touching = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        // Event times share this clock.
        val now = SystemClock.uptimeMillis()
        while (count > 0 && now - times[start] > LIFE_MS) {
            start = (start + 1) % CAPACITY
            count--
        }
        val tapAge = now - tapTime
        val tapping = tapTime != Long.MIN_VALUE && tapAge in 0..TAP_LIFE_MS
        if (tapping) {
            val t = tapAge.toFloat() / TAP_LIFE_MS
            ring.alpha = (220 * (1f - t)).toInt()
            ring.strokeWidth = 2.5f * density
            canvas.drawCircle(tapX, tapY, (10f + 22f * t) * density, ring)
            dot.alpha = (200 * (1f - t)).toInt()
            canvas.drawCircle(tapX, tapY, 4f * density, dot)
            dot.alpha = 255
        }
        if (count == 0) {
            if (tapping) postInvalidateOnAnimation()
            return
        }
        for (i in 1 until count) {
            if (!trail) break
            val a = (start + i - 1) % CAPACITY
            val b = (start + i) % CAPACITY
            // A new stroke is not joined to the last one's end.
            if (breaks[b]) continue
            val fade = (1f - (now - times[b]).toFloat() / LIFE_MS).coerceIn(0f, 1f)
            glow.alpha = (110 * fade).toInt()
            glow.strokeWidth = 12f * density * (0.35f + 0.65f * fade)
            canvas.drawLine(xs[a], ys[a], xs[b], ys[b], glow)
            core.alpha = (255 * fade).toInt()
            core.strokeWidth = 3f * density * (0.35f + 0.65f * fade)
            canvas.drawLine(xs[a], ys[a], xs[b], ys[b], core)
        }
        if (touching) {
            val head = (start + count - 1) % CAPACITY
            canvas.drawCircle(xs[head], ys[head], 6f * density, dot)
        }
        postInvalidateOnAnimation()
    }

    private companion object {
        const val CAPACITY = 512
        const val LIFE_MS = 650L
        const val TAP_LIFE_MS = 600L
    }
}

/**
 * A tiny, allocation-free visual cap over the platform's transient prediction.
 *
 * The predicted geometry itself still belongs to [InProgressStrokesView] and
 * is replaced by the next real event. This view only softens the last few
 * pixels of a fast predicted tip with two translucent antialiased strokes. It
 * never uses a blur mask and never participates in committed stroke geometry.
 */
internal class PredictionHeadView(context: Context) : View(context) {
    private val outer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private var startX = 0f
    private var startY = 0f
    private var endX = 0f
    private var endY = 0f
    private var visibleHead = false
    private val box = IntArray(4)
    private val hide = Runnable {
        if (visibleHead) {
            visibleHead = false
            postInvalidateOnAnimation()
        }
    }

    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(
        realX: Float,
        realY: Float,
        predictedX: Float,
        predictedY: Float,
        colorArgb: Int,
        widthPx: Float,
    ) {
        val dx = predictedX - realX
        val dy = predictedY - realY
        val length = hypot(dx, dy)
        if (length < MIN_LENGTH_PX || !length.isFinite()) {
            clear()
            return
        }
        val density = resources.displayMetrics.density
        val cap = maxOf(widthPx * 2.2f, density * MIN_CAP_DP)
            .coerceAtMost(density * MAX_LENGTH_DP)
        val shown = minOf(length, cap)
        startX = predictedX - dx * shown / length
        startY = predictedY - dy * shown / length
        endX = predictedX
        endY = predictedY

        val sourceAlpha = Color.alpha(colorArgb)
        outer.color = Color.argb(sourceAlpha * OUTER_ALPHA / 255,
            Color.red(colorArgb), Color.green(colorArgb), Color.blue(colorArgb))
        inner.color = Color.argb(sourceAlpha * INNER_ALPHA / 255,
            Color.red(colorArgb), Color.green(colorArgb), Color.blue(colorArgb))
        outer.strokeWidth = maxOf(1f, widthPx * 1.45f)
        inner.strokeWidth = maxOf(1f, widthPx * 0.72f)
        // Only the head's own box is redrawn per pen frame, not the window; see placeOver.
        val host = parent as? View
        if (host != null && host.width > 0) {
            if (!overlayBounds(startX, startY, endX, endY, outer.strokeWidth / 2f + EDGE_PX,
                    host.width, host.height, box)) {
                clear()
                return
            }
            placeOver(box)
        }
        visibleHead = true
        removeCallbacks(hide)
        postDelayed(hide, MAX_LIFETIME_MS)
        postInvalidateOnAnimation()
    }

    fun clear() {
        removeCallbacks(hide)
        if (!visibleHead) return
        visibleHead = false
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        if (!visibleHead) return
        overlayOrigin(canvas)
        canvas.drawLine(startX, startY, endX, endY, outer)
        canvas.drawLine(startX, startY, endX, endY, inner)
    }

    private companion object {
        const val MIN_LENGTH_PX = 1.25f
        /** Antialiasing past the round cap. */
        const val EDGE_PX = 2f
        const val MIN_CAP_DP = 4f
        const val MAX_LENGTH_DP = 12f
        const val MAX_LIFETIME_MS = 24L
        const val OUTER_ALPHA = 28
        const val INNER_ALPHA = 48
    }
}

internal fun InkCanvasView.onHoverInLayout(event: MotionEvent): Boolean {
    val stylus = event.getToolType(event.actionIndex) == MotionEvent.TOOL_TYPE_STYLUS
    if (!stylus) return superOnHoverEvent(event)
    when (event.actionMasked) {
        MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> {
            if (event.actionMasked == MotionEvent.ACTION_HOVER_ENTER) {
                boostPen()
                boostPenIdleSoon()
            }
            // The pen hovers before it lands: the brush its first point needs
            // - new after a zoom or a tool's first use - is made now, not then.
            if (event.actionMasked == MotionEvent.ACTION_HOVER_ENTER && !readMode &&
                tool != Tool.ERASER && !event.isEraserGesture()) {
                val stored = currentBrush()
                if (strokeIsMask == maskMode) wetBrushFor(stored)
            }
            val show = !readMode && (tool == Tool.ERASER || event.isEraserGesture())
            // The cursor has a view of its own: drawn with the page, every
            // hover sample re-recorded the whole page and its glass backdrop.
            if (show) showEraserCursor(event.x, event.y, eraserScreenRadius())
            else compatWet.hideCursor()
        }
        MotionEvent.ACTION_HOVER_EXIT -> {
            compatWet.hideCursor()
            trackLinkHover(0f, 0f, leaving = true)
        }
    }
    if (event.actionMasked != MotionEvent.ACTION_HOVER_EXIT) trackLinkHover(event.x, event.y, leaving = false)
    return true
}


internal fun InkCanvasView.onStylus(event: MotionEvent): Boolean {
    val masked = event.actionMasked
    if (activeStylusPointer == null &&
        (masked == MotionEvent.ACTION_DOWN || masked == MotionEvent.ACTION_POINTER_DOWN)
    ) {
        // Judged once per stroke, at the sample that starts it: every
        // sample of one stroke has to agree on whether pressure is real.
        strokePressureReal = reportsRealPressure(
            event.getToolType(event.actionIndex),
            hasPressureAxis(event),
            event.getPressure(event.actionIndex),
        )
    }
    // Erasing always uses the same raw pressure path, whether selected or held on the barrel.
    if (eraseContact(tool == Tool.ERASER, samsungSideButton || event.isEraserGesture())) return onStylusEvent(event)
    // A pen whose pressure switch is off draws every sample at one
    // pressure: the fountain, calligraphy and vanishing nibs read the
    // pen's pressure in their own brushes, so the switch did nothing for
    // them. The barrel button's eraser keeps its pressure.
    val flat = !strokePressureReal || (flatPressure && !samsungSideButton && !event.isEraserGesture())
    if (!flat && (pressureResponse == PRESSURE_RESPONSE_DEFAULT ||
        event.getToolType(event.actionIndex) != MotionEvent.TOOL_TYPE_STYLUS)
    ) return onStylusEvent(event)
    // Every sample through the curve once, here, so the wet ink, the
    // stabilizer, the predictor and the saved stroke all see one pressure.
    // Input without real pressure gets one steady value the same way, so
    // a pressure brush under a finger or a mouse does not throb.
    // Timed while the diagnostics are on: a pen with its pressure switched
    // off copies every sample here, and the Lab wants to know what that costs.
    val copyStarted = if (latency.enabled) System.nanoTime() else 0L
    val curved = withPressureCurve(event, flat)
    if (copyStarted != 0L) latency.record(PerformanceMetric.PRESSURE_CURVE, System.nanoTime() - copyStarted)
    return try { onStylusEvent(curved) } finally { curved.recycle() }
}


/** What the device says about its pressure axis, asked once per device rather than once per stroke. */
internal fun InkCanvasView.hasPressureAxis(event: MotionEvent): Boolean? {
    if (event.deviceId != pressureAxisDevice) {
        pressureAxisDevice = event.deviceId
        pressureAxisKnown = event.device?.let { device ->
            val range = device.getMotionRange(MotionEvent.AXIS_PRESSURE)
            range != null && range.range > 0f
        }
    }
    return pressureAxisKnown
}


/**
 * A copy of [event], history included, with each pressure passed through
 * [pressureCurve], or set to [NEUTRAL_PRESSURE] when [flat].
 */
internal fun InkCanvasView.withPressureCurve(event: MotionEvent, flat: Boolean = false): MotionEvent {
    val count = event.pointerCount
    if (curvePointerProperties.size < count) {
        curvePointerProperties = Array(count) { MotionEvent.PointerProperties() }
        curvePointerCoordinates = Array(count) { MotionEvent.PointerCoords() }
    }
    // Longer arrays are fine: obtain and addBatch read only the first [count].
    val properties = curvePointerProperties
    val coordinates = curvePointerCoordinates
    for (i in 0 until count) event.getPointerProperties(i, properties[i])
    fun fill(history: Int) {
        for (i in 0 until count) {
            if (history < 0) event.getPointerCoords(i, coordinates[i])
            else event.getHistoricalPointerCoords(i, history, coordinates[i])
            coordinates[i].pressure = if (flat) normalizedPressure(coordinates[i].pressure, false)
                else pressureCurve(coordinates[i].pressure, pressureResponse)
        }
    }
    val samples = event.historySize
    fill(if (samples > 0) 0 else -1)
    val result = MotionEvent.obtain(
        event.downTime,
        if (samples > 0) event.getHistoricalEventTime(0) else event.eventTime,
        event.action,
        count,
        properties,
        coordinates,
        event.metaState,
        event.buttonState,
        event.xPrecision,
        event.yPrecision,
        event.deviceId,
        event.edgeFlags,
        event.source,
        event.flags,
    )
    if (samples > 0) {
        for (history in 1 until samples) {
            fill(history)
            result.addBatch(event.getHistoricalEventTime(history), coordinates, event.metaState)
        }
        fill(-1)
        result.addBatch(event.eventTime, coordinates, event.metaState)
    }
    return result
}


internal fun InkCanvasView.onStylusEvent(event: MotionEvent): Boolean {
    when (event.actionMasked) {
        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
            if (activeStylusPointer != null) return true
            dry.notePenPoint(event.getX(event.actionIndex), event.getY(event.actionIndex))
            val contactErases = eraseContact(tool == Tool.ERASER, event.isEraserGesture() || samsungSideButton)
            // A pen may land while a finger fling still owns an animation
            // frame. Freeze the page before capturing screenToPage; if the
            // page moves afterwards, wet ink and the physical tip no longer
            // share the same coordinate system for the rest of the stroke.
            stopFling(resumeDetail = false)
            releaseVelocity()
            zooming = false
            // Unbuffered dispatch hands the front buffer each sample as it
            // comes, so it can draw between frames. The compatible ink is
            // drawn once a frame whatever arrives: there the samples come
            // batched with their history - every one still there - and a
            // slow tablet handles one event a frame instead of one per
            // sample, with the stroke built and predicted once, not five
            // times, per frame anyone sees.
            if (!compatWetInk) requestUnbufferedDispatch(event)
            // A tab on a page's edge opens what is kept there, in any tool.
            if (!contactErases && !benchWriting &&
                openAttachmentAt(event.getX(event.actionIndex), event.getY(event.actionIndex))) return true
            val underPen = pageUnder(event, event.actionIndex)
            // With the whiteboard off, a lasso begun beside the pages belongs
            // to the nearest one, so a loop can start in the margin round ink
            // near the edge instead of doing nothing.
            val pageIndex = if (underPen < 0 && !whiteboard && !readMode && lassoStartsHere(event, contactErases)) {
                scratch[0] = event.getX(event.actionIndex)
                scratch[1] = event.getY(event.actionIndex)
                screenToDocument.mapPoints(scratch)
                document.nearestPage(scratch[0], scratch[1])
            } else underPen
            // Off the pages: the whiteboard takes ink and the eraser, when it is on.
            val onBoard = pageIndex < 0
            // Reading, a tap on tape off the pages lifts it, as on a page.
            if (onBoard && whiteboard && readMode) {
                if (!contactErases) toggleMaskAt(event.getX(event.actionIndex), event.getY(event.actionIndex), BOARD_INDEX)
                return true
            }
            if (onBoard && !boardTakes(event)) return true
            val index = if (onBoard) BOARD_INDEX else pageIndex
            val pointerId = event.getPointerId(event.actionIndex)
            activeStylusPointer = pointerId
            inkCacheWorkGeneration++
            if (Build.VERSION.SDK_INT >= 35) {
                requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
            }
            // While the pen is down, background work gives way: PDF
            // prefetch waits, and page loads use fewer cores.
            penWorking(true)
            // Built per gesture: the Kalman filter is tied to one pointer on
            // one device, and a new stroke is a new pointer.
            if (latencyMonitoringEnabled && !frameClockRunning) {
                frameClockRunning = true
                lastFrameNanos = 0L
                Choreographer.getInstance().postFrameCallback(frameCallback)
            }
            activePage = if (onBoard) document.board else document.pages[index]
            // The barrel button held (not the pen turned to its eraser end) can mean something else.
            val buttonHeld = samsungSideButton || (event.getToolType(event.actionIndex) != MotionEvent.TOOL_TYPE_ERASER &&
                event.isEraserGesture())
            if (buttonHeld && !readMode && penButton == PEN_BUTTON_LASSO) {
                onDrawingChanged?.invoke(true)
                beginLasso(event, index)
                return true
            }
            val eraserGesture = event.isEraserGesture() || samsungSideButton
            if (readMode) startGestureTrail(event, eraserGesture)
            if (readMode && eraserGesture) {
                onDrawingChanged?.invoke(true)
                readingWithButton = true
                compatWet.hideCursor()
                capturePage = index
                val x = event.getX(event.actionIndex)
                val y = event.getY(event.actionIndex)
                pageLocalInto(x, y, index, shapeStart)
                readButtonGesture.begin(ReadTextPoint(index, shapeStart[0], shapeStart[1]), x, y)
                captureRect.setEmpty()
                dry.invalidate()
                return true
            }
            readButtonGesture.reset()
            if (captureMode && !contactErases) {
                onDrawingChanged?.invoke(true)
                capturePage = index
                capturing = true
                pageLocalInto(event.x, event.y, index, shapeStart)
                captureRect.set(shapeStart[0], shapeStart[1], shapeStart[0], shapeStart[1])
                dry.invalidate()
                return true
            }
            // A selection made without the lasso tool (circle to lasso, a
            // paste): the pen inside it carries on moving it, and anywhere
            // else lets it go and writes as usual.
            if (!lassoMode && !readMode && !contactErases && hasLassoSelection()) {
                pageLocalInto(event.x, event.y, index, shapeStart)
                if (index == lassoPage && lassoBounds.contains(shapeStart[0], shapeStart[1])) {
                    onDrawingChanged?.invoke(true)
                    beginLasso(event, index)
                    return true
                }
                clearLassoSelection()
            }
            if (lassoMode && !contactErases) {
                onDrawingChanged?.invoke(true)
                beginLasso(event, index)
                return true
            }
            if (imageMode && !contactErases) {
                onDrawingChanged?.invoke(true)
                beginImageGesture(event, index)
                return true
            }
            if (!onBoard && !contactErases && tool != Tool.ERASER &&
                !benchWriting && toggleCheckboxAt(event.getX(event.actionIndex), event.getY(event.actionIndex), index)
            ) return true
            // Ink - pen, shape, polygon - on a locked or hidden
            // layer is refused before any of it is drawn. Tape is not on a
            // layer, and the eraser only ever skips what it may not touch.
            if (!readMode && !contactErases && tool != Tool.ERASER && !maskMode && refuseLockedTarget()) {
                return true
            }
            val shape = shapeKind
            if (shape == ShapeKind.POLYGON && !readMode && !contactErases && tool != Tool.ERASER) {
                onDrawingChanged?.invoke(true)
                onWritingStarted?.invoke()
                tapPolygon(event, index)
                return true
            }
            if (shape != null && !readMode && !contactErases &&
                tool != Tool.ERASER
            ) {
                onDrawingChanged?.invoke(true)
                onWritingStarted?.invoke()
                shapePage = index
                drawingShape = true
                pageLocalInto(event.x, event.y, index, shapeStart)
                shapeEnd[0] = shapeStart[0]
                shapeEnd[1] = shapeStart[1]
                dry.invalidate()
                return true
            }
            if (readMode && !contactErases) {
                readPressTime = event.eventTime
                onDrawingChanged?.invoke(true)
                if (onStrokeTapped != null && tapStrokeAt(event.x, event.y, index)) return true
                // Reading is where a covered answer gets looked at.
                if (toggleMaskAt(event.x, event.y, index)) return true
                if (followObjectLink(event.x, event.y)) return true
                pressX = event.x
                pressY = event.y
                selectingPage = index
                if (document.pages[index].background == PageBackground.PDF) {
                    beginTextSelection()
                }
                return true
            }
            strokeIsMask = maskMode
            erasing = contactErases
            // Past every tap, selection and capture above: this is ink.
            // onWritingStarted is told below, once the first mark is
            // down: what it does (closing a panel) is for the host's
            // next frame, and the pen's first point must not wait on it.
            if (erasing) {
                onDrawingChanged?.invoke(true)
                clearLassoSelection()
                erasePartialAtStart = partialEraser
                partialEraseBatch.reset()
                eraseTransaction.reset()
                hasLastErasePoint = false
                activeEraseGroup = nextEditGroup++
                eraseChanged = false
                eraseAlong(event, event.actionIndex, force = true)
                onWritingStarted?.invoke()
            } else {
                lastStylusX = event.x
                lastStylusY = event.y
                lastStylusDx = 0f
                lastStylusDy = 0f
                stabilizingStroke = tool.isFreehandPen() && stabilizer > 0
                streamingStabilizer.slidingWindow = windowedStabilizer
                streamingStabilizer.reset(stabilizer, event.getX(event.actionIndex),
                    event.getY(event.actionIndex), event.eventTime)
                pressureStabilizer.reset(
                    stabilizer,
                    event.getPressure(event.actionIndex),
                    event.eventTime,
                )
                predictionPolicy.reset(
                    event.getX(event.actionIndex),
                    event.getY(event.actionIndex),
                    event.eventTime,
                )
                predictionHead.clear(); subframe.clear(); subframeTrack.reset()
                // Keep front-buffer authoring on the stable path renderer.
                // Mesh twins are used by the committed-ink RenderNodes;
                // asynchronous mesh draws must not outlive the wet surface.
                // Shown in the colour the committed stroke will have (layer
                // opacity, page tone); its own colour is put back at pen-up.
                val stored = currentBrush()
                val brush = wetBrushFor(stored)
                wetColorArgb = brush.colorIntArgb
                if (pendingStrokeCommits.isEmpty()) {
                    wetTrueColors.clear()
                    // Cancelled strokes never come back; nothing else is waiting.
                    wetStarts.clear()
                }
                // "World" here is the page, so the finished stroke comes
                // back in page-local coordinates and stays with its page.
                var toPage = screenToPage(index)
                // The board runs to tens of thousands of units in a long
                // note, where float ink geometry breaks into wedges while
                // it is written. So its live stroke is built near an origin
                // on the same grid the dry board uses, and moved back at
                // pen-up; the saved stroke stays in document coordinates.
                var originX = 0f
                var originY = 0f
                if (onBoard) {
                    pageProbe[0] = event.getX(event.actionIndex)
                    pageProbe[1] = event.getY(event.actionIndex)
                    toPage.mapPoints(pageProbe)
                    originX = kotlin.math.floor(pageProbe[0] / BOARD_ORIGIN_STEP) * BOARD_ORIGIN_STEP
                    originY = kotlin.math.floor(pageProbe[1] / BOARD_ORIGIN_STEP) * BOARD_ORIGIN_STEP
                    if (originX != 0f || originY != 0f) {
                        boardWetTransform.set(toPage)
                        boardWetTransform.postTranslate(-originX, -originY)
                        toPage = boardWetTransform
                    }
                }
                // Both wet layers sit in the screen's frame, so a turned
                // note's compatible ink can keep its surface too; see drawChild.
                activeStrokeId = withWetEvent(event) { screen ->
                    val id = wet.startStroke(
                        event = screen,
                        pointerId = pointerId,
                        brush = brush,
                        motionEventToWorldTransform = wetTransformOf(toPage),
                    )
                    if (compatWetInk) {
                        compatWet.start(id, screen, pointerId, brush, wetTransformOf(toPage))
                        compatWetStrokeId = id
                    }
                    id
                }
                // The front buffer shows the ink only as often as the screen refreshes,
                // and a window that draws nothing while the pen moves lets it slow down.
                if (activeStrokeId != null && InkTuning.heartbeat &&
                    penHeartbeatWanted(compatWetInk, inkStreakNow() || subframe.mode != SUBFRAME_OFF)) {
                    penPulse.start(displayHz)
                }
                // This returns before asynchronous front-buffer rendering finishes.
                if (latencyMonitoringEnabled && !compatWetInk) {
                    latency.record(PerformanceMetric.PEN_START_HANDLED, System.nanoTime() - event.eventTime * 1_000_000L)
                }
                if (brush !== stored) activeStrokeId?.let { wetTrueColors[it] = stored.colorIntArgb }
                activeStrokeId?.let { wetStarts[it] = WetStart(if (onBoard) document.board else document.pages[index], strokeIsMask, originX, originY, benchmarkInk.session) }
                // Everything below waits until the first mark is handed on.
                onWritingStarted?.invoke()
                // MotionEventPredictor is useful only for wet freehand ink.
                // Recording eraser/lasso/shape gestures ran its filter at
                // full S Pen rate even though those tools never call predict().
                if (predictionEnabled) predictor.record(event)
                // Once a stroke, after its first point: the rate may have moved
                // since the last change was heard (the pen asks for a high one).
                readRefreshRate()
                holdingStationaryStart = !onBoard && tool == Tool.PEN && !stabilizingStroke && dottedPattern == 0
                stationaryStartX = event.getX(event.actionIndex)
                stationaryStartY = event.getY(event.actionIndex)
                stationaryStartTime = event.eventTime
                // The Lab's replayed strokes are ink and nothing else: never a gesture.
                circleTracking = !benchWriting && !onBoard && circleToLasso && tool.isFreehandPen() && !strokeIsMask
                holdTracking = !benchWriting && !onBoard && holdToDraw &&
                    (tool.isFreehandPen() || tool == Tool.HIGHLIGHTER || strokeIsMask)
                recognizeOnFinish = false
                if (holdTracking) {
                    holdX = stationaryStartX
                    holdY = stationaryStartY
                    holdSince = event.eventTime
                    holdPage = index
                    holdCount = 0
                    recordHoldPoint(stationaryStartX, stationaryStartY)
                    removeCallbacks(holdReady)
                    postDelayed(holdReady, CIRCLE_HOLD_MS)
                }
                if (circleTracking) {
                    lassoPage = index
                    lassoPath.clear()
                    pageLocalInto(stationaryStartX, stationaryStartY, index, shapeStart)
                    lassoPath.add(shapeStart[0], shapeStart[1])
                    holdX = stationaryStartX
                    holdY = stationaryStartY
                    holdSince = event.eventTime
                    postDelayed(circleHold, CIRCLE_HOLD_MS)
                }
                // Put the first wet-ink mark on the front buffer before a
                // Compose state write freezes the toolbar backdrop.
                onDrawingChanged?.invoke(true)
                // A pen held still while writing used to start selecting the
                // PDF text under it. Text is selected in gesture (read) mode
                // only now: a held pen while writing means hold-to-shape.
            }
            return true
        }

        MotionEvent.ACTION_MOVE -> {
            val pointerId = activeStylusPointer ?: return false
            val index = event.findPointerIndex(pointerId)
            if (index < 0) return false
            dry.notePenPoint(event.getX(index), event.getY(index))
            if (gestureTrail) addGestureTrail(event, index)
            if (readingWithButton) {
                updateReadButtonCapture(event, index)
                return true
            }
            if (capturing) {
                pageLocalInto(event.getX(index), event.getY(index), capturePage, shapeEnd)
                captureRect.set(
                    min(shapeStart[0], shapeEnd[0]),
                    min(shapeStart[1], shapeEnd[1]),
                    max(shapeStart[0], shapeEnd[0]),
                    max(shapeStart[1], shapeEnd[1]),
                )
                dry.postInvalidateOnAnimation()
                return true
            }
            if (movingLasso) {
                pageLocalInto(event.getX(index), event.getY(index), lassoPage, shapeEnd)
                lassoDx = shapeEnd[0] - lassoGrab[0]
                lassoDy = shapeEnd[1] - lassoGrab[1]
                if (snapToAlign) snapLassoMove()
                dry.postInvalidateOnAnimation()
                return true
            }
            if (drawingLasso) {
                appendLassoSamples(event, index)
                return true
            }
            if (polyPoints.isNotEmpty() && polyPage != -1 && shapeKind == ShapeKind.POLYGON) {
                pageLocalInto(event.getX(index), event.getY(index), polyPage, polyPoints.last())
                dry.postInvalidateOnAnimation()
                return true
            }
            if (vertexInputs != null) {
                dragVertex(event, index)
                return true
            }
            if (drawingShape) {
                pageLocalInto(event.getX(index), event.getY(index), shapePage, shapeEnd)
                dry.postInvalidateOnAnimation()
                return true
            }
            if (movingImage || resizingImage) {
                dragImage(event, index)
                return true
            }
            if (erasing) {
                eraseAlong(event, index)
                return true
            }
            if (selectingText) {
                extendTextSelection(event, index)
                return true
            }
            if (heldShape != null) {
                reshapeHeld(event.getX(index), event.getY(index))
                return true
            }
            if (holdTracking) {
                for (h in 0 until event.historySize) {
                    recordHoldPoint(event.getHistoricalX(index, h), event.getHistoricalY(index, h))
                }
                recordHoldPoint(event.getX(index), event.getY(index))
            }
            if (circleTracking) trackCircle(event, index)
            else if (holdTracking) trackHold(event.getX(index), event.getY(index), event.eventTime)
            val strokeId = activeStrokeId ?: return false
            if (latencyMonitoringEnabled) latency.addSamples(1 + event.historySize)
            // Hold back the digitizer's near-stationary samples at contact,
            // the same cluster withoutStationaryStart drops at pen-up, so
            // the wet start already looks like the committed one.
            var firstMove: MotionEvent? = null
            if (holdingStationaryStart) {
                val x = event.getX(index)
                val y = event.getY(index)
                val threshold = wetStartHoldThreshold(strokeWidth) * currentScale()
                if (event.eventTime - stationaryStartTime > STATIONARY_START_MS) {
                    holdingStationaryStart = false
                } else if (hypot(x - stationaryStartX, y - stationaryStartY) < threshold) {
                    return true
                } else {
                    holdingStationaryStart = false
                    firstMove = eventWithActivePoint(event, pointerId, x, y)
                }
            }
            val inkEvent = if (stabilizingStroke) {
                stabilizedMoveEvent(event, pointerId)
            } else firstMove ?: event
            val sharpTurn = if (stabilizingStroke) {
                false
            } else {
                val x = event.getX(index)
                val y = event.getY(index)
                val dx = if (lastStylusX.isFinite()) x - lastStylusX else 0f
                val dy = if (lastStylusY.isFinite()) y - lastStylusY else 0f
                val turn = shouldSuppressPrediction(lastStylusDx, lastStylusDy, dx, dy)
                if (hypot(dx, dy) >= 0.5f) {
                    lastStylusDx = dx
                    lastStylusDy = dy
                    lastStylusX = x
                    lastStylusY = y
                }
                turn
            }
            val compatStroke = compatWetStrokeId == strokeId
            val refreshRate = displayHz
            val fixedLeadMs = predictionLeadForRefresh(
                predictionLeadMs,
                refreshRate,
                vsyncBoundInk = compatStroke,
                measuredLatencyMs = measuredInkLatencyMs(event.eventTime),
                // The same clock as the event's timestamp.
                handlingDelayMs = (System.nanoTime() - event.eventTime * 1_000_000L) / 1e6,
            )
            // Automatic horizon on the compatible path: as far ahead as
            // this sample will wait to be seen, from where it fell in the frame.
            val maximumLeadMs = if (compatStroke && predictionLeadMs !in 1..MAX_LEAD_MS) {
                vsyncAlignedLeadMs(fixedLeadMs, event.eventTime * 1_000_000L, compatWet.lastVsyncNanos, refreshRate)
            } else fixedLeadMs
            var leadMs = predictionLeadForEvent(inkEvent, pointerId, maximumLeadMs)
            if (sharpTurn || (stabilizingStroke && !streamingStabilizer.predictionAllowed)) {
                leadMs = 0
            } else if (stabilizingStroke) {
                leadMs = stabilizedLeadMs(leadMs, stabilizer)
            }
            if (predictionEnabled) predictor.record(inkEvent)
            // Turned, no prediction: the predictor's guess came back in a
            // frame the turn had not been applied to, and its head shot
            // off from the pen in a direction that followed the angle.
            val rawPrediction = if (predictionEnabled && leadMs > 0 && viewRotation == 0f) predictor.predict() else null
            val predicted = rawPrediction?.let { predictionAtLead(inkEvent, it, leadMs.toLong()) }
            try {
                if (latencyMonitoringEnabled && predicted != null) {
                    // Ground truth for the tip's steadiness: the distance
                    // the prediction reaches past the newest real sample.
                    latency.addPredictionLead(
                        (predicted.eventTime - event.eventTime).toDouble(),
                    )
                }
                // Where the front buffer is not what the panel shows, it
                // still renders; spare it the prediction it would redraw on
                // every sample, and a stale head when HWUI does reveal it.
                withWetEvent(inkEvent) { screen ->
                    val head = if (compatStroke) null else predicted?.let(::wetEvent)
                    try {
                        wet.addToStroke(screen, pointerId, strokeId, head)
                    } finally {
                        if (head != null && head !== predicted) head.recycle()
                    }
                    // The prediction is already part of the compatible
                    // stroke. A separate head View would put every pen
                    // frame back into the window the surface avoids.
                    // Turned there is no prediction, so [predicted] is
                    // only ever passed in the upright frame it was made in.
                    if (compatStroke) compatWet.add(strokeId, screen, pointerId, predicted)
                }
                if (!compatStroke) {
                    updatePredictionHead(inkEvent, predicted, pointerId, leadMs)
                    updateSubframe(inkEvent, pointerId)
                }
            } finally {
                if (predicted !== rawPrediction) predicted?.recycle()
                rawPrediction?.recycle()
                if (inkEvent !== event) inkEvent.recycle()
            }
            return true
        }

        MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
            val pointerId = activeStylusPointer ?: return false
            // A palm/finger lifting must not finish the stylus stroke.
            if (event.getPointerId(event.actionIndex) != pointerId) return true
            finishGestureTrail(event)
            predictionHead.clear(); subframe.clear(); subframeTrack.reset()
            if (heldShape != null) {
                finishHeldShape()
                endStylus()
                return true
            }
            if (readingWithButton) {
                // Include the lift position even when no final MOVE was delivered.
                updateReadButtonCapture(event, event.actionIndex)
                when (val result = readButtonGesture.finish()) {
                    ReadButtonGesture.Result.Capture -> finishCapture()
                    is ReadButtonGesture.Result.Select -> {
                        val page = document.pages.getOrNull(result.end.page)
                        val source = pdf
                        if (page?.background == PageBackground.PDF && source != null) {
                            selectingPage = result.end.page
                            selectionAnchor = RectF(result.start.x, result.start.y,
                                result.start.x, result.start.y)
                            requestSelection(source, page.pdfPageIndex,
                                RectF(result.start.x, result.start.y, result.start.x, result.start.y),
                                RectF(result.end.x, result.end.y, result.end.x, result.end.y))
                        } else {
                            readButtonGesture.reset()
                        }
                    }
                    null -> Unit
                }
                endStylus()
                return true
            }
            pendingTextPlacement?.let { position ->
                endStylus()
                onTextRequested?.invoke(position.first, position.second, position.third)
                return true
            }
            if (pendingTextEdit) {
                // After the lift, so the dialog cannot take ACTION_UP from the canvas.
                pendingTextEdit = false
                endStylus()
                onEditTextBox?.invoke()
                return true
            }
            if (capturing) {
                finishCapture()
                endStylus()
                return true
            }
            if (vertexInputs != null) {
                finishVertexDrag()
                endStylus()
                return true
            }
            if (polyPoints.isNotEmpty() && shapeKind == ShapeKind.POLYGON) {
                endStylus()
                return true
            }
            if (movingLasso) {
                finishLassoMove()
                endStylus()
                return true
            }
            if (drawingLasso) {
                finishLasso()
                endStylus()
                return true
            }
            if (drawingShape) {
                finishShape()
                endStylus()
                return true
            }
            if (movingImage || resizingImage) {
                val resized = resizingImage
                movingImage = false
                resizingImage = false
                selectedImagePage?.let { afterEdit(it) }
                // A text box made bigger or smaller wraps its text to the new
                // width rather than keeping it stretched; the host draws it again.
                val image = selectedImage
                if (resized && image?.textContent != null) {
                    onTextBoxResized?.invoke(image)
                }
                endStylus()
                return true
            }
            if (selectingText) {
                // A quick tap that did not travel is also how a link is
                // followed; the word it selected is dropped if it was one.
                val pointer = event.actionIndex
                val tapped = event.eventTime - readPressTime < LINK_TAP_MS &&
                    hypot(event.getX(pointer) - pressX, event.getY(pointer) - pressY) < touchSlop
                if (tapped) followLinkAt(selectingPage, pressX, pressY)
                endStylus()
                return true
            }
            if (erasing) {
                eraseAlong(event, event.actionIndex, force = true)
                finishEraseGesture()
                endStylus()
                if (tool == Tool.ERASER) onEraseFinished?.invoke()
                return true
            }
            activeStrokeId?.let { strokeId ->
                wetStarts[strokeId]?.liftedNanos = if (latency.enabled) System.nanoTime() else 0L
                val pointerIndex = event.findPointerIndex(pointerId)
                val penStroke = tool.isFreehandPen()
                if (stabilizingStroke) {
                    stabilizedHistoryEvent(event, pointerId, endingStroke = true)?.let { history ->
                        try {
                            if (predictionEnabled) predictor.record(history)
                            withWetEvent(history) {
                                wet.addToStroke(it, pointerId, strokeId, null)
                                if (compatWetStrokeId == strokeId) compatWet.add(strokeId, it, pointerId, null)
                            }
                        } finally { history.recycle() }
                    }
                }
                val unstable = penStroke && pointerIndex >= 0 && if (stabilizingStroke) {
                    streamingStabilizer.shouldRejectLift(
                        event.getX(pointerIndex), event.getY(pointerIndex))
                } else {
                    lastStylusX.isFinite() && unstableLift(
                        event.getX(pointerIndex) - lastStylusX,
                        event.getY(pointerIndex) - lastStylusY, lastStylusDx, lastStylusDy)
                }
                val end = when {
                    stabilizingStroke -> stabilizedFinalEvent(
                        event,
                        pointerId,
                        rejectPosition = unstable,
                    )
                    unstable -> eventWithActivePoint(event, pointerId, lastStylusX, lastStylusY)
                    else -> event
                }
                try {
                    if (predictionEnabled) predictor.record(end)
                    pendingStrokeCommits.add(strokeId)
                    withWetEvent(end) {
                        wet.finishStroke(it, pointerId, strokeId)
                        if (compatWetStrokeId == strokeId) compatWet.finish(strokeId, it, pointerId)
                    }
                } finally {
                    if (end !== event) end.recycle()
                }
            }
            endStylus()
            return true
        }

        MotionEvent.ACTION_CANCEL -> {
            if (gestureTrail) {
                gestureTrail = false
                gestureTrailView.lift()
            }
            if (readingWithButton) {
                readButtonGesture.reset()
                capturing = false
                captureRect.setEmpty()
            }
            predictionHead.clear(); subframe.clear(); subframeTrack.reset()
            if (heldShape != null) {
                heldShape = null
                dry.invalidate()
            }
            if (predictionEnabled && activeStrokeId != null) predictor.record(event)
            activeStrokeId?.let { id -> withWetEvent(event) { wet.cancelStroke(id, it) } }
            cancelCompatWet(activeStrokeId)
            if (erasing) finishEraseGesture()
            endStylus()
            return true
        }
    }
    return false
}


internal fun InkCanvasView.ensureStabilizedPointerCapacity(count: Int) {
    if (stabilizedPointerProperties.size >= count) return
    stabilizedPointerProperties = Array(count) { MotionEvent.PointerProperties() }
    stabilizedPointerCoordinates = Array(count) { MotionEvent.PointerCoords() }
}


internal fun InkCanvasView.eventWithActivePoint(
    event: MotionEvent,
    pointerId: Int,
    x: Float,
    y: Float,
    pressure: Float? = null,
): MotionEvent {
    ensureStabilizedPointerCapacity(event.pointerCount)
    for (i in 0 until event.pointerCount) {
        event.getPointerProperties(i, stabilizedPointerProperties[i])
        event.getPointerCoords(i, stabilizedPointerCoordinates[i])
        if (event.getPointerId(i) == pointerId) {
            stabilizedPointerCoordinates[i].x = x
            stabilizedPointerCoordinates[i].y = y
            if (pressure != null) stabilizedPointerCoordinates[i].pressure = pressure
        }
    }
    return MotionEvent.obtain(
        event.downTime,
        event.eventTime,
        event.action,
        event.pointerCount,
        stabilizedPointerProperties,
        stabilizedPointerCoordinates,
        event.metaState,
        event.buttonState,
        event.xPrecision,
        event.yPrecision,
        event.deviceId,
        event.edgeFlags,
        event.source,
        event.flags,
    )
}


/** Rebuilds one MOVE while preserving every historical S Pen sample. */
internal fun InkCanvasView.stabilizedMoveEvent(event: MotionEvent, pointerId: Int): MotionEvent {
    val activeIndex = event.findPointerIndex(pointerId)
    if (activeIndex < 0) return MotionEvent.obtain(event)
    val result = stabilizedHistoryEvent(event, pointerId)
    if (result == null) {
        streamingStabilizer.add(
            event.getX(activeIndex), event.getY(activeIndex), event.eventTime)
        val pressure = pressureStabilizer.add(
            event.getPressure(activeIndex), event.eventTime)
        return eventWithActivePoint(
            event, pointerId, streamingStabilizer.x, streamingStabilizer.y, pressure)
    }

    for (i in 0 until event.pointerCount) {
        event.getPointerCoords(i, stabilizedPointerCoordinates[i])
    }
    streamingStabilizer.add(event.getX(activeIndex), event.getY(activeIndex), event.eventTime)
    val pressure = pressureStabilizer.add(
        event.getPressure(activeIndex), event.eventTime)
    stabilizedPointerCoordinates[activeIndex].x = streamingStabilizer.x
    stabilizedPointerCoordinates[activeIndex].y = streamingStabilizer.y
    stabilizedPointerCoordinates[activeIndex].pressure = pressure
    result.addBatch(event.eventTime, stabilizedPointerCoordinates, event.metaState)
    return result
}


/** Converts only history; ACTION_UP's current sample is finalized separately. */
internal fun InkCanvasView.stabilizedHistoryEvent(
    event: MotionEvent,
    pointerId: Int,
    endingStroke: Boolean = false,
): MotionEvent? {
    if (event.historySize == 0) return null
    val activeIndex = event.findPointerIndex(pointerId)
    if (activeIndex < 0) return null
    ensureStabilizedPointerCapacity(event.pointerCount)
    for (i in 0 until event.pointerCount) {
        event.getPointerProperties(i, stabilizedPointerProperties[i])
        event.getHistoricalPointerCoords(i, 0, stabilizedPointerCoordinates[i])
    }
    val firstX = event.getHistoricalX(activeIndex, 0)
    val firstY = event.getHistoricalY(activeIndex, 0)
    val firstTime = event.getHistoricalEventTime(0)
    val rejectFirst = endingStroke && streamingStabilizer.shouldRejectLift(firstX, firstY)
    if (!rejectFirst) {
        streamingStabilizer.add(
            firstX,
            firstY,
            firstTime,
            finalSample = endingStroke && event.historySize == 1,
        )
    }
    val firstPressure = pressureStabilizer.add(
        event.getHistoricalPressure(activeIndex, 0),
        firstTime,
        finalSample = endingStroke && event.historySize == 1,
    )
    stabilizedPointerCoordinates[activeIndex].x = streamingStabilizer.x
    stabilizedPointerCoordinates[activeIndex].y = streamingStabilizer.y
    stabilizedPointerCoordinates[activeIndex].pressure = firstPressure
    val result = MotionEvent.obtain(
        event.downTime,
        event.getHistoricalEventTime(0),
        MotionEvent.ACTION_MOVE,
        event.pointerCount,
        stabilizedPointerProperties,
        stabilizedPointerCoordinates,
        event.metaState,
        event.buttonState,
        event.xPrecision,
        event.yPrecision,
        event.deviceId,
        event.edgeFlags,
        event.source,
        event.flags,
    )
    for (history in 1 until event.historySize) {
        for (i in 0 until event.pointerCount) {
            event.getHistoricalPointerCoords(i, history, stabilizedPointerCoordinates[i])
        }
        val rawX = event.getHistoricalX(activeIndex, history)
        val rawY = event.getHistoricalY(activeIndex, history)
        val time = event.getHistoricalEventTime(history)
        val reject = endingStroke && streamingStabilizer.shouldRejectLift(rawX, rawY)
        if (!reject) {
            streamingStabilizer.add(
                rawX,
                rawY,
                time,
                finalSample = endingStroke && history == event.historySize - 1,
            )
        }
        val pressure = pressureStabilizer.add(
            event.getHistoricalPressure(activeIndex, history),
            time,
            finalSample = endingStroke && history == event.historySize - 1,
        )
        stabilizedPointerCoordinates[activeIndex].x = streamingStabilizer.x
        stabilizedPointerCoordinates[activeIndex].y = streamingStabilizer.y
        stabilizedPointerCoordinates[activeIndex].pressure = pressure
        result.addBatch(
            time, stabilizedPointerCoordinates, event.metaState)
    }
    return result
}


internal fun InkCanvasView.stabilizedFinalEvent(
    event: MotionEvent,
    pointerId: Int,
    rejectPosition: Boolean,
): MotionEvent {
    val index = event.findPointerIndex(pointerId)
    if (index < 0) return MotionEvent.obtainNoHistory(event)
    if (!rejectPosition) {
        streamingStabilizer.add(
            event.getX(index), event.getY(index), event.eventTime, finalSample = true)
    }
    val pressure = pressureStabilizer.add(
        event.getPressure(index), event.eventTime, finalSample = true)
    return eventWithActivePoint(
        event,
        pointerId,
        streamingStabilizer.x,
        streamingStabilizer.y,
        pressure,
    )
}


/** Feeds every real historical sample to the common raw/stabilized gate. */
internal fun InkCanvasView.predictionLeadForEvent(
    event: MotionEvent,
    pointerId: Int,
    maximumLeadMs: Int,
): Int {
    val index = event.findPointerIndex(pointerId)
    if (index < 0) return 0
    for (history in 0 until event.historySize) {
        predictionPolicy.add(
            event.getHistoricalX(index, history),
            event.getHistoricalY(index, history),
            event.getHistoricalEventTime(history),
            maximumLeadMs,
        )
    }
    return predictionPolicy.add(
        event.getX(index),
        event.getY(index),
        event.eventTime,
        maximumLeadMs,
    )
}


/**
 * Feeds every sample of the event, history included, to the sub-frame
 * track and shows how far the pen will have gone by the next frame.
 */
/** Whether motion blur's writing streak is drawn now: on 60 Hz screens, or everywhere where developer mode asks. */
internal fun InkCanvasView.inkStreakNow(): Boolean {
    val blur = MotionPrefs.blurs(BlurPart.INK)
    return autoInkStreak(blur, displayHz) || (blur && InkTuning.streakAtAllRates)
}


internal fun InkCanvasView.updateSubframe(real: MotionEvent, pointerId: Int) {
    // Motion blur's Writing part draws the same streak when the pen has
    // none of its own: read here, a field each, nothing allocated.
    subframe.autoBlur = inkStreakNow()
    subframe.blurStrength = MotionPrefs.blurStrength
    if (subframe.active == SUBFRAME_OFF) return
    // Decoration only, and a redraw of its own every pen frame: battery
    // saver goes without it. The setting itself is left as chosen.
    if (InteractionGovernor.powerSave || !softPredictionHead || viewRotation != 0f ||
        !tool.isFreehandPen() || tool.isDabbed() || !tool.takesRoundHead() || dottedPattern != 0) {
        subframe.clear()
        return
    }
    val index = real.findPointerIndex(pointerId)
    if (index < 0) return
    for (h in 0 until real.historySize) {
        subframeTrack.add(real.getHistoricalX(index, h), real.getHistoricalY(index, h), real.getHistoricalEventTime(h))
    }
    subframeTrack.add(real.getX(index), real.getY(index), real.eventTime)
    val frameMs = 1000f / displayHz
    val lead = subframeTrack.lead(frameMs) ?: run { subframe.clear(); return }
    val pressureScale = if (tool == Tool.PRESSURE_PEN || tool == Tool.VANISHING_PEN) {
        0.35f + real.getPressure(index).coerceIn(0f, 1f) * 0.65f
    } else 1f
    subframe.show(real.getX(index), real.getY(index), lead[0], lead[1], wetColorArgb,
        strokeWidth * currentScale() * pressureScale)
}


internal fun InkCanvasView.updatePredictionHead(
    real: MotionEvent,
    predicted: MotionEvent?,
    pointerId: Int,
    leadMs: Int,
) {
    if (predicted == null || !softPredictionHead || !softPredictionHeadAllowed(displayHz) ||
        !predictionPolicy.shouldShowSoftHead(leadMs) ||
        !tool.isFreehandPen() || tool.isDabbed() || !tool.takesRoundHead() || dottedPattern != 0
    ) {
        predictionHead.clear()
        return
    }
    val realIndex = real.findPointerIndex(pointerId)
    val predictedIndex = predicted.findPointerIndex(pointerId)
    if (realIndex < 0 || predictedIndex < 0) {
        predictionHead.clear()
        return
    }
    val pressureScale = if (tool == Tool.PRESSURE_PEN || tool == Tool.VANISHING_PEN) {
        0.35f + real.getPressure(realIndex).coerceIn(0f, 1f) * 0.65f
    } else 1f
    predictionHead.show(
        real.getX(realIndex),
        real.getY(realIndex),
        predicted.getX(predictedIndex),
        predicted.getY(predictedIndex),
        wetColorArgb,
        strokeWidth * currentScale() * pressureScale,
    )
}


/**
 * MotionEventPredictor has no horizon argument. Keep its filtered direction,
 * but interpolate an overlong result back to the selected adaptive lead.
 */
internal fun InkCanvasView.predictionAtLead(
    real: MotionEvent,
    predicted: MotionEvent,
    leadMs: Long,
): MotionEvent {
    val fraction = predictionLeadFraction(real.eventTime, predicted.eventTime, leadMs)
    if (fraction >= 1f) return predicted
    // Grown once for a palm resting beside the pen, then reused: obtain reads only the first pointerCount.
    if (predictedPointerProperties.size < predicted.pointerCount) {
        predictedPointerProperties = Array(predicted.pointerCount) { MotionEvent.PointerProperties() }
        predictedPointerCoordinates = Array(predicted.pointerCount) { MotionEvent.PointerCoords() }
    }
    val properties = predictedPointerProperties
    val coordinates = predictedPointerCoordinates
    for (i in 0 until predicted.pointerCount) {
        predicted.getPointerProperties(i, properties[i])
        predicted.getPointerCoords(i, coordinates[i])
        val realIndex = real.findPointerIndex(properties[i].id)
        if (realIndex < 0) continue
        val realX = real.getX(realIndex)
        val realY = real.getY(realIndex)
        coordinates[i].x = realX + (coordinates[i].x - realX) * fraction
        coordinates[i].y = realY + (coordinates[i].y - realY) * fraction
    }
    return MotionEvent.obtain(
        real.downTime,
        real.eventTime + leadMs,
        MotionEvent.ACTION_MOVE,
        predicted.pointerCount,
        properties,
        coordinates,
        predicted.metaState,
        predicted.buttonState,
        predicted.xPrecision,
        predicted.yPrecision,
        predicted.deviceId,
        predicted.edgeFlags,
        predicted.source,
        predicted.flags,
    )
}


internal fun InkCanvasView.endStylus() {
    removeCallbacks(holdReady)
    if (holdTracking) {
        holdTracking = false
        recognizeOnFinish = activeStrokeId != null &&
            SystemClock.uptimeMillis() - holdSince >= CIRCLE_HOLD_MS
        // Kept with the stroke too: the next one may start before this one is handed back.
        activeStrokeId?.let { wetStarts[it]?.recognize = recognizeOnFinish }
    }
    readingWithButton = false
    pendingTextPlacement = null
    if (circleTracking) {
        circleTracking = false
        removeCallbacks(circleHold)
        lassoPath.clear()
    }
    selectingText = false
    if (activeStylusPointer != null) {
        dry.notePenUp(System.nanoTime())
        onDrawingChanged?.invoke(false)
    }
    predictionHead.clear(); subframe.clear(); subframeTrack.reset()
    activeStylusPointer = null
    if (Build.VERSION.SDK_INT >= 35) {
        // Let an idle note fall back to the display's normal adaptive rate.
        requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
    }
    penWorking(false)
    // A pen stroke on its way back from Ink redraws the page when it lands
    // (afterEdit). Redrawing it at the lift as well recorded every page on
    // screen once more per stroke, with nothing new on them to show.
    val landing = activeStrokeId?.let { it in pendingStrokeCommits } == true
    activeStrokeId = null
    stabilizingStroke = false
    lastStylusX = Float.NaN
    lastStylusY = Float.NaN
    lastStylusDx = 0f
    lastStylusDy = 0f
    cancelEraseFrame()
    partialEraseBatch.reset()
    eraseTransaction.reset()
    erasing = false
    eraseChanged = false
    activeEraseGroup = 0L
    hasLastErasePoint = false
    compatWet.hideCursor()
    if (!landing) dry.postInvalidateOnAnimation()
    if (pendingClose != null) completePendingClose()
}


internal fun InkCanvasView.onFingers(event: MotionEvent): Boolean {
    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
        suppressScaleUntilGestureEnd = false
    }
    if (event.pointerCount >= 3 && !suppressScaleUntilGestureEnd) {
        // ScaleGestureDetector otherwise zooms the page with its first two
        // pointers while all three are opening, closing or turning something else.
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        try {
            scaleDetector.onTouchEvent(cancel)
        } finally {
            cancel.recycle()
        }
        suppressScaleUntilGestureEnd = true
    } else if (!suppressScaleUntilGestureEnd && !zoomLocked && twoFingers == TWO_ZOOM_PAN) {
        scaleDetector.onTouchEvent(event)
    }
    trackVelocity(event)
    when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
            // Owned before the fling stops, so stopping it does not tell
            // the host the page has come to rest for the moment between.
            viewportInteracting = true
            // Give the first MOVE room too, rather than waiting until it
            // arrives to ask optional background work to yield.
            holdMoving()
            stopFling(resumeDetail = false)
            pendingPinch = 1f
            // A delayed idle refine may still be waiting from the previous
            // viewport, or running: its meshes would land mid-gesture and
            // have every tile on screen recorded again. Cancel it as soon
            // as a new interaction begins; a page it was reading in is
            // still kept (see refineVisiblePages).
            cancelDetailWork()
            onViewportInteractionChanged?.invoke(true)
            val focus = focusOf(event, skipPointerIndex = -1)
            lastFocusX = focus[0]
            lastFocusY = focus[1]
            lastFingerEventTime = event.eventTime
            viewportSpeedPxPerSecond = 0f
            viewportWasFast = false
            gestureMaxPointers = 1
            gestureStartTime = System.currentTimeMillis()
            gestureStartScale = currentScale()
            gestureMoved = 0f
            have3Fingers = false
            rotating3f = false
            turnedThisGesture = false
            turn3fSoFar = 0f
            fingerAngleCount = 0
            opened3fThisGesture = false
            closed3fThisGesture = false
            zooming = false
            longPressFired = false
            if (onLongPressCanvas != null) postDelayed(fingerLongPress, LONG_PRESS_MS)
            return true
        }

        MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
            removeCallbacks(fingerLongPress)
            stopFling(resumeDetail = false)
            // Whatever the detector made of the old set of fingers is not
            // a factor between this set's spread and the next.
            pendingPinch = 1f
            gestureMaxPointers = maxOf(gestureMaxPointers, event.pointerCount)
            // A second finger is the start of a pinch, and from here until
            // the hand lifts the page is drawn from what is already in hand.
            if (event.pointerCount >= 2) zooming = true
            // The centroid jumps when a finger joins or leaves, so re-anchor
            // instead of translating by that jump - and don't count the jump
            // itself as movement for the tap check below.
            val focus = focusOf(event, skipPointerIndex = leavingIndex(event))
            lastFocusX = focus[0]
            lastFocusY = focus[1]
            // A pointer-count change is a fresh anchor; never compare its
            // centroid/spread with the previous set of fingers.
            have3Fingers = false
            fingerAngleCount = 0
            endNoteTurn()
            return true
        }

        MotionEvent.ACTION_MOVE -> {
            // Taken first, so a sample that returns early below never
            // leaves its factor for the next one.
            val pinch = pendingPinch
            pendingPinch = 1f
            gestureMaxPointers = maxOf(gestureMaxPointers, event.pointerCount)
            val focus = focusOf(event, skipPointerIndex = -1)
            val moved = hypot(focus[0] - lastFocusX, focus[1] - lastFocusY)
            gestureMoved += moved
            val elapsed = (event.eventTime - lastFingerEventTime).coerceAtLeast(1L)
            val wasFast = viewportWasFast
            viewportSpeedPxPerSecond = moved * 1000f / elapsed
            viewportWasFast = viewportSpeedPxPerSecond > FAST_VIEWPORT_PX_PER_SECOND
            lastFingerEventTime = event.eventTime
            if (wasFast && !viewportWasFast) prioritizePdf(movingPdfRadius(false, InteractionGovernor.thermalStatus))

            // Three fingers are a zone the page itself never used, so they
            // never pan or zoom it - they only ever move the reference
            // panel, or, held still, redo.
            if (event.pointerCount >= 3) {
                if (!threeFingerGestures) {
                    lastFocusX = focus[0]
                    lastFocusY = focus[1]
                    return true
                }
                val rawFocus = rawFingerFocus(event)
                // Turning the hand turns the note; sliding it up or down opens or closes the panel.
                if (have3Fingers && trackNoteTurn(event)) {
                    recordFingerAngles(event)
                    lastFocusX = focus[0]
                    lastFocusY = focus[1]
                    return true
                }
                if (!have3Fingers) {
                    have3Fingers = true
                    gestureStart3fY = rawFocus[1]
                } else if (referenceOpen) {
                    // The panel is already open, and this is the page under
                    // it or the panel itself: the same drag that opened it,
                    // the other way up, puts it away. The panel is moved by
                    // its top bar and sized by its corners, never by three
                    // fingers, so nothing else here wants them going down.
                    if (!closed3fThisGesture && rawFocus[1] - gestureStart3fY > OPEN_DRAG_PX) {
                        onCloseReference?.invoke()
                        closed3fThisGesture = true
                    }
                } else if (!opened3fThisGesture && gestureStart3fY - rawFocus[1] > OPEN_DRAG_PX) {
                    onOpenReference?.invoke(focus[0], focus[1])
                    opened3fThisGesture = true
                }
                recordFingerAngles(event)
                lastFocusX = focus[0]
                lastFocusY = focus[1]
                return true
            }

            if (suppressScaleUntilGestureEnd) {
                lastFocusX = focus[0]
                lastFocusY = focus[1]
                return true
            }
            val panAllowed = if (event.pointerCount == 1) oneFinger == FINGER_SCROLL
                else twoFingers != TWO_IGNORED
            if (panAllowed && event.pointerCount == 1 && atDocumentEnd && onPullForPage != null) {
                val along = if (document.layoutMode == PageLayoutMode.HORIZONTAL) focus[0] - lastFocusX
                    else focus[1] - lastFocusY
                pullPastEnd = (pullPastEnd - along).coerceAtLeast(0f)
                val armed = pullPastEnd > PULL_FOR_PAGE_PX * resources.displayMetrics.density
                if (armed != pullArmed) { pullArmed = armed; onPullForPage?.invoke(armed) }
            } else if (!atDocumentEnd) pullPastEnd = 0f
            val pans = panAllowed && (!scaleDetector.isInProgress || event.pointerCount > 1)
            val multiplier = if (event.pointerCount == 1) {
                viewportPanMultiplier.coerceIn(0.5f, 3f)
            } else {
                1f
            }
            // Scale about where the fingers were and carry that point to
            // where they are, together; without a pan the zoom stays
            // about the old centroid, as it did before.
            val toX = if (pans) lastFocusX + (focus[0] - lastFocusX) * multiplier else lastFocusX
            val toY = if (pans) lastFocusY + (focus[1] - lastFocusY) * multiplier else lastFocusY
            if (pinch != 1f || toX != lastFocusX || toY != lastFocusY) {
                documentToScreen.getValues(matrixValues)
                viewportState[0] = matrixValues[Matrix.MSCALE_X]
                viewportState[1] = matrixValues[Matrix.MTRANS_X]
                viewportState[2] = matrixValues[Matrix.MTRANS_Y]
                pinchStep(viewportState, pinch, lastFocusX, lastFocusY, toX, toY)
                matrixValues[Matrix.MSCALE_X] = viewportState[0]
                matrixValues[Matrix.MSCALE_Y] = viewportState[0]
                matrixValues[Matrix.MTRANS_X] = viewportState[1]
                matrixValues[Matrix.MTRANS_Y] = viewportState[2]
                documentToScreen.setValues(matrixValues)
                holdMoving()
                onTransformChanged()
            }
            lastFocusX = focus[0]
            lastFocusY = focus[1]
            return true
        }

        MotionEvent.ACTION_UP -> {
            removeCallbacks(fingerLongPress)
            endNoteTurn()
            if (pullArmed) {
                pullArmed = false
                pullPastEnd = 0f
                // The hand is off: without this the page stayed "held"
                // after a pull for a new page, and PDF detail with it.
                viewportInteracting = false
                zooming = false
                releaseVelocity()
                releaseMoving()
                suppressScaleUntilGestureEnd = false
                resumeViewportDetail()
                onViewportInteractionChanged?.invoke(false)
                onPullForPage?.invoke(false)
                addPage(document.pages.lastIndex)
                scrollToPage(document.pages.lastIndex)
                return true
            }
            pullPastEnd = 0f
            val endedZoom = zooming
            val openedLink = !longPressFired && (unfoldTap(event) || attachmentTap(event) || objectLinkTap(event) ||
                maybeOpenPdfLink(event.x, event.y))
            // Three fingers never move the page, so they never fling it: the
            // last finger off after moving the reference panel flung the
            // page inside it, which read as the panel jumping on release.
            if (!openedLink && flingsOnLift(gestureMaxPointers, gestureStartScale, currentScale())) startFling()
            viewportInteracting = false
            viewportSpeedPxPerSecond = 0f
            viewportWasFast = false
            releaseVelocity()
            // A fling keeps the page moving; it lets go when it ends.
            if (!flinging) releaseMoving()
            if (!openedLink && !longPressFired) maybeHandleTap()
            endZoom()
            if (!endedZoom && !flinging) resumeViewportDetail()
            // A real fling keeps moving the page after the hand lifts, so
            // keep the expensive live glass recording paused until it ends.
            if (!flinging) onViewportInteractionChanged?.invoke(false)
            suppressScaleUntilGestureEnd = false
            return true
        }

        MotionEvent.ACTION_CANCEL -> {
            removeCallbacks(fingerLongPress)
            endNoteTurn()
            val endedZoom = zooming
            viewportInteracting = false
            viewportSpeedPxPerSecond = 0f
            viewportWasFast = false
            releaseVelocity()
            releaseMoving()
            endZoom()
            if (!endedZoom) resumeViewportDetail()
            onViewportInteractionChanged?.invoke(false)
            suppressScaleUntilGestureEnd = false
            return true
        }
    }
    return true
}


/** The finger gesture ends where a pen takes over: the page is no longer held or moving. */
internal fun InkCanvasView.endFingerGestureForPen() {
    removeCallbacks(fingerLongPress)
    pendingPinch = 1f
    viewportInteracting = false
    viewportSpeedPxPerSecond = 0f
    viewportWasFast = false
    releaseMoving()
    suppressScaleUntilGestureEnd = false
    onViewportInteractionChanged?.invoke(false)
}


internal fun InkCanvasView.objectLinkTap(event: MotionEvent): Boolean {
    val duration = System.currentTimeMillis() - gestureStartTime
    if (gestureMaxPointers != 1 || duration >= TAP_MAX_MS || gestureMoved >= TAP_SLOP_PX) return false
    return followObjectLink(event.x, event.y)
}


internal fun InkCanvasView.unfoldTap(event: MotionEvent): Boolean {
    val duration = System.currentTimeMillis() - gestureStartTime
    if (gestureMaxPointers != 1 || duration >= TAP_MAX_MS || gestureMoved >= TAP_SLOP_PX) return false
    return unfoldAt(event.x, event.y)
}


/** A short one-finger tap follows a portable, pre-indexed PDF link. */
internal fun InkCanvasView.maybeOpenPdfLink(screenX: Float, screenY: Float): Boolean {
    val duration = System.currentTimeMillis() - gestureStartTime
    if (gestureMaxPointers != 1 || duration >= TAP_MAX_MS || gestureMoved >= TAP_SLOP_PX) {
        return false
    }
    scratch[0] = screenX
    scratch[1] = screenY
    screenToDocument.mapPoints(scratch)
    val pageIndex = document.pageAt(scratch[0], scratch[1])
    val page = document.pages.getOrNull(pageIndex) ?: return false
    val source = pdf ?: return false
    if (page.background != PageBackground.PDF || page.pdfPageIndex !in 0 until source.pageCount) {
        return false
    }
    pageLocalInto(screenX, screenY, pageIndex, pageProbe)
    val link = source.indexedLinkAt(
        page.pdfPageIndex,
        pageProbe[0],
        pageProbe[1],
        touchSlop / currentScale().coerceAtLeast(0.001f),
    ) ?: return false
    if (link is PdfLink.Web) {
        val open = onLinkUrl ?: return false
        open(link.url)
        performClick()
        return true
    }
    val targetPdfPage = (link as PdfLink.Page).pdfPageIndex
    val targetDocumentPage = document.pages.indexOfFirst {
        it.background == PageBackground.PDF && it.pdfPageIndex == targetPdfPage
    }
    if (targetDocumentPage < 0) return false
    jumpToPage(targetDocumentPage)
    performClick()
    return true
}


/**
 * The hand has lifted: bring the page up to the size it is now drawn at.
 *
 * One repaint, which is what asks the PDF for the width and the tiles it
 * now needs, and one refine, which rebuilds the stroke meshes at the
 * fidelity the new zoom deserves. Everything that was skipped for the
 * length of the pinch happens here, once.
 */
internal fun InkCanvasView.endZoom() {
    if (!zooming) return
    zooming = false
    // Run the work suppressed during the gesture once, from its final
    // viewport and scale, and publish the exact final toolbar value. A
    // fling remains interactive until its last animation frame.
    reportZoom(force = true)
    if (!flinging) resumeViewportDetail()
}


internal fun InkCanvasView.resumeViewportDetail() {
    if (disposed) return
    dry.postInvalidateOnAnimation()
    scheduleStoppedPrefetch()
    scheduleRefine()
}


/**
 * Undo and redo: two or three fingers, tapped twice quickly in about the
 * same place. Judged once the last finger lifts, against how many fingers
 * were down at the gesture's widest - not how many are left by then.
 */
internal fun InkCanvasView.maybeHandleTap() {
    val duration = System.currentTimeMillis() - gestureStartTime
    if (gestureMaxPointers !in 1..3 || duration >= TAP_MAX_MS || gestureMoved >= TAP_SLOP_PX || turnedThisGesture) {
        return
    }
    if (gestureMaxPointers == 1 && edgeTap(lastFocusX)) return
    if (gestureMaxPointers == 1 && oneFingerDoubleTap == EDGE_NOTHING) return
    val now = System.currentTimeMillis()
    val sameSpot = hypot(lastFocusX - lastTapX, lastFocusY - lastTapY) < DOUBLE_TAP_SLOP_PX
    if (lastTapFingers == gestureMaxPointers && now - lastTapTime < DOUBLE_TAP_MS && sameSpot) {
        when (gestureMaxPointers) {
            1 -> if (oneFingerDoubleTap != DOUBLE_TAP_ZOOM) {
                onEdgeAction?.invoke(oneFingerDoubleTap)
            } else if (!zoomLocked) {
                if (fitScale > 0f && currentScale() > fitScale * 1.2f) fitWidth()
                else zoomBy(DOUBLE_TAP_ZOOM_FACTOR, lastFocusX, lastFocusY)
            }
            2 -> runTapAction(twoFingerTap)
            3 -> if (threeFingerGestures) runTapAction(threeFingerTap)
        }
        lastTapFingers = 0
    } else {
        lastTapFingers = gestureMaxPointers
        lastTapTime = now
        lastTapX = lastFocusX
        lastTapY = lastFocusY
    }
}


/**
 * One finger tapped at [x]: on the right edge of the page, it is counted
 * towards a run of up to three. The run ends at its last tap that does
 * something - at once, when no longer run would - or once the fingers
 * have stayed off for [EDGE_TAP_GAP_MS]. True when the tap was the edge's.
 */
internal fun InkCanvasView.edgeTap(x: Float): Boolean {
    if (onEdgeAction == null || edgeTapActions.all { it == EDGE_NOTHING }) return false
    if (x < width - EDGE_TAP_ZONE_DP * resources.displayMetrics.density) return false
    val now = SystemClock.uptimeMillis()
    if (now - edgeTapTime > EDGE_TAP_GAP_MS) edgeTaps = 0
    edgeTaps++
    edgeTapTime = now
    removeCallbacks(edgeTapsDone)
    val longest = edgeTapActions.indexOfLast { it != EDGE_NOTHING } + 1
    if (edgeTaps >= longest) fireEdgeTaps() else postDelayed(edgeTapsDone, EDGE_TAP_GAP_MS)
    return true
}


internal fun InkCanvasView.fireEdgeTaps() {
    removeCallbacks(edgeTapsDone)
    val count = edgeTaps
    edgeTaps = 0
    val action = edgeTapActions.getOrElse(count - 1) { EDGE_NOTHING }
    if (action != EDGE_NOTHING) onEdgeAction?.invoke(action)
}


internal fun InkCanvasView.runTapAction(action: Int) {
    when (action) {
        TAP_UNDO -> onUndo?.invoke()
        TAP_REDO -> onRedo?.invoke()
    }
}


/** Every pair of fingers' distance, averaged - one number for how spread the hand is. */
internal fun InkCanvasView.averageSpread(event: MotionEvent): Float {
    val n = event.pointerCount
    if (n < 2) return 0f
    var total = 0f
    var pairs = 0
    for (i in 0 until n) {
        for (j in i + 1 until n) {
            total += hypot(event.getX(i) - event.getX(j), event.getY(i) - event.getY(j))
            pairs++
        }
    }
    return if (pairs > 0) total / pairs else 0f
}



internal fun shouldProcessEraserMove(
    dx: Float,
    dy: Float,
    eraserWidth: Float,
    force: Boolean,
): Boolean {
    if (force) return true
    val minimumDistance = eraserWidth * ERASER_SAMPLE_DISTANCE_FRACTION
    return dx * dx + dy * dy >= minimumDistance * minimumDistance
}

/**
 * Samsung's S Pen actions for a touch made with the side button held:
 * 211 down, 212 up, 213 move, 214 cancel. Returns the standard action, or null
 * for any other action.
 */
internal fun samsungSidePenAction(actionMasked: Int): Int? = when (actionMasked) {
    SAMSUNG_ACTION_PEN_DOWN -> MotionEvent.ACTION_DOWN
    SAMSUNG_ACTION_PEN_UP -> MotionEvent.ACTION_UP
    SAMSUNG_ACTION_PEN_MOVE -> MotionEvent.ACTION_MOVE
    SAMSUNG_ACTION_PEN_CANCEL -> MotionEvent.ACTION_CANCEL
    else -> null
}

/**
 * Whether the touch gesture in progress came in as Samsung's side-button
 * actions, which the activity turns into standard ones before Compose sees
 * them; see MainActivity.dispatchTouchEvent. Main thread only.
 */
internal object SamsungSidePen {
    var gesture = false
}

internal const val SAMSUNG_ACTION_PEN_DOWN = 211
internal const val SAMSUNG_ACTION_PEN_UP = 212
internal const val SAMSUNG_ACTION_PEN_MOVE = 213
internal const val SAMSUNG_ACTION_PEN_CANCEL = 214

/** True while the barrel button is held, or the pen is flipped to its eraser end. */
internal fun MotionEvent.isEraserGesture(): Boolean =
    getToolType(actionIndex) == MotionEvent.TOOL_TYPE_ERASER ||
        buttonState and
        (MotionEvent.BUTTON_STYLUS_PRIMARY or MotionEvent.BUTTON_SECONDARY) != 0

