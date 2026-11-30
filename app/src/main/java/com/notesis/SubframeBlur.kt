package com.notesis

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/** What the pen's in-between samples are shown as, ahead of the tip. */
internal const val SUBFRAME_OFF = 0
internal const val SUBFRAME_BLUR = 1
internal const val SUBFRAME_GHOST = 2

/**
 * The S Pen reports four or so positions for every frame a 120 Hz panel shows,
 * so the tip of the ink jumps a frame's travel at a time. From the newest few
 * samples - the last [WINDOW_MS] of them - this is how far the pen moves in
 * [leadMs], in screen pixels: what the panel will not show until the next frame.
 */
internal class SubframeTrack(private val capacity: Int = 16) {
    private val xs = FloatArray(capacity)
    private val ys = FloatArray(capacity)
    private val ts = LongArray(capacity)
    private var count = 0
    private var head = 0

    /** The answer of [lead], reused: it is asked for on every pen sample. */
    private val out = FloatArray(2)

    fun reset() { count = 0; head = 0 }

    fun add(x: Float, y: Float, time: Long) {
        xs[head] = x; ys[head] = y; ts[head] = time
        head = (head + 1) % capacity
        if (count < capacity) count++
    }

    /** (dx, dy) the pen covers in the next [leadMs] at its current velocity, or null when it is not moving. */
    fun lead(leadMs: Float): FloatArray? {
        if (count < 2) return null
        val newest = (head - 1 + capacity) % capacity
        var oldest = newest
        for (k in 1 until count) {
            val i = (newest - k + capacity) % capacity
            val age = ts[newest] - ts[i]
            // The window, but always the sample before the newest unless the pen paused.
            if ((age > WINDOW_MS && k > 1) || age > PAUSE_MS) break
            oldest = i
        }
        val dt = (ts[newest] - ts[oldest]).toFloat()
        if (oldest == newest || dt <= 0f) return null
        val vx = (xs[newest] - xs[oldest]) / dt
        val vy = (ys[newest] - ys[oldest]) / dt
        out[0] = vx * leadMs
        out[1] = vy * leadMs
        return out
    }

    companion object {
        /** About three 480 Hz samples: recent enough to turn with the pen, long enough not to jitter. */
        const val WINDOW_MS = 7L
        const val PAUSE_MS = 24L
    }
}

/**
 * The pixel box, [left, top, right, bottom] into [out], that a mark from
 * (x0, y0) to (x1, y1) drawn [pad] thick on every side covers, kept inside a
 * parent of [maxWidth] x [maxHeight]. False when none of it is inside.
 */
internal fun overlayBounds(
    x0: Float, y0: Float, x1: Float, y1: Float, pad: Float,
    maxWidth: Int, maxHeight: Int, out: IntArray,
): Boolean {
    if (!x0.isFinite() || !y0.isFinite() || !x1.isFinite() || !y1.isFinite() || !pad.isFinite()) return false
    val reach = pad.coerceAtLeast(0f)
    val left = floor(minOf(x0, x1) - reach).toInt().coerceAtLeast(0)
    val top = floor(minOf(y0, y1) - reach).toInt().coerceAtLeast(0)
    val right = ceil(maxOf(x0, x1) + reach).toInt().coerceAtMost(maxWidth)
    val bottom = ceil(maxOf(y0, y1) + reach).toInt().coerceAtMost(maxHeight)
    if (right <= left || bottom <= top) return false
    out[0] = left; out[1] = top; out[2] = right; out[3] = bottom
    return true
}

/**
 * Moves an overlay onto the box round what it is about to draw, as a small
 * square shifted there rather than a full-screen view.
 *
 * A View's damage is its whole bounds, so a mark moved about a full-screen
 * overlay on every pen frame redrew - and recomposited - the entire window,
 * page, toolbar and glass included. Kept to the mark, a frame touches only the
 * square where it was and where it is now: the platform damages both when a
 * view's translation changes, which is also what wipes the mark's last
 * position. The square moves by translation alone; changing a view's bounds
 * would make the parent record itself again, and damage all of it. So the size
 * changes only when the mark outgrows it, or when the parent's layout has put
 * the view back to full size. The view draws from its own position, so it is
 * right in either case; [overlayOrigin] is where its drawing starts.
 */
internal fun View.placeOver(box: IntArray) {
    val side = overlaySide(box[2] - box[0], box[3] - box[1])
    if (left != 0 || top != 0 || width < side || height < side || width > side * 2 || height > side * 2) {
        setLeftTopRightBottom(0, 0, side, side)
    }
    val x = box[0].toFloat()
    val y = box[1].toFloat()
    if (translationX != x) translationX = x
    if (translationY != y) translationY = y
}

/** Moves [canvas] so an overlay placed by [placeOver] draws in its parent's coordinates. */
internal fun View.overlayOrigin(canvas: Canvas) {
    canvas.translate(-(left + translationX), -(top + translationY))
}

/**
 * The side of the square an overlay takes for a mark [w] x [h] pixels:
 * rounded up a step, so a mark that grows by a pixel does not resize it.
 */
internal fun overlaySide(w: Int, h: Int): Int =
    (maxOf(w, h, 1) + OVERLAY_STEP_PX - 1) / OVERLAY_STEP_PX * OVERLAY_STEP_PX

private const val OVERLAY_STEP_PX = 64

/**
 * Draws the pen's sub-frame travel just ahead of the wet ink: a streak that
 * fades out along the way (motion blur), or the nib repeated at each sample
 * step and fading (afterimage). Never saved, never part of the stroke.
 */
internal class SubframeBlurView(context: Context) : View(context) {
    var mode: Int = SUBFRAME_OFF
        set(value) { field = value; if (value == SUBFRAME_OFF) clear() }

    /**
     * The streak shown even with [mode] off: motion blur's Writing part, at
     * [blurStrength]. A pen's own choice of Motion blur or Trail comes first.
     */
    var autoBlur = false
        set(value) { field = value; if (!value && mode == SUBFRAME_OFF) clear() }
    var blurStrength = 0.5f

    /** What is drawn: the pen's own choice, or motion blur's streak, or nothing. */
    val active: Int get() = if (mode != SUBFRAME_OFF) mode else if (autoBlur) SUBFRAME_BLUR else SUBFRAME_OFF

    private val streak = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var x = 0f
    private var y = 0f
    private var dx = 0f
    private var dy = 0f
    private var color = Color.BLACK
    private var width = 1f
    private var shown = false
    private var gradient: LinearGradient? = null
    private var gradientColor = 0
    private var gradientStrength = -1f
    private val gradientMatrix = android.graphics.Matrix()
    private val hide = Runnable { clear() }
    private val box = IntArray(4)

    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(tipX: Float, tipY: Float, leadX: Float, leadY: Float, colorArgb: Int, widthPx: Float) {
        if (active == SUBFRAME_OFF) return
        val length = hypot(leadX, leadY)
        if (!length.isFinite() || length < MIN_LENGTH_PX) { clear(); return }
        // A long streak is a guess, not the pen; keep it to a few nib widths.
        val density = resources.displayMetrics.density
        val cap = maxOf(widthPx * 3f, density * MIN_CAP_DP).coerceAtMost(density * MAX_CAP_DP)
        val scale = if (length > cap) cap / length else 1f
        x = tipX; y = tipY; dx = leadX * scale; dy = leadY * scale
        color = colorArgb
        width = maxOf(1f, widthPx)
        val host = parent as? View
        if (host != null && host.width > 0) {
            // Antialiasing reaches a pixel or two past the nib.
            if (!overlayBounds(x, y, x + dx, y + dy, width / 2f + EDGE_PX, host.width, host.height, box)) {
                clear(); return
            }
            placeOver(box)
        }
        shown = true
        removeCallbacks(hide)
        postDelayed(hide, LIFETIME_MS)
        postInvalidateOnAnimation()
    }

    fun clear() {
        removeCallbacks(hide)
        if (!shown) return
        shown = false
        postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        if (!shown) return
        // The marks are kept in the parent's coordinates; see [placeOver].
        overlayOrigin(canvas)
        val alpha = Color.alpha(color)
        val rgb = color and 0xFFFFFF
        if (active == SUBFRAME_BLUR) {
            streak.strokeWidth = width
            // Chosen for this pen, as it always was; from motion blur, as strong as that is set.
            val strength = if (mode == SUBFRAME_BLUR) 1f else streakStrength(blurStrength)
            // One gradient per ink colour, laid along a unit line and moved onto
            // the streak by its matrix: a new shader on every frame of writing
            // was garbage for nothing.
            if (gradient == null || gradientColor != color || gradientStrength != strength) {
                gradient = LinearGradient(0f, 0f, 1f, 0f,
                    (alpha * BLUR_ALPHA * strength).toInt().coerceIn(0, 255) shl 24 or rgb, rgb, Shader.TileMode.CLAMP)
                gradientColor = color
                gradientStrength = strength
            }
            gradientMatrix.setScale(hypot(dx, dy).coerceAtLeast(1e-3f), 1f)
            gradientMatrix.postRotate(Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()).toFloat())
            gradientMatrix.postTranslate(x, y)
            gradient!!.setLocalMatrix(gradientMatrix)
            streak.shader = gradient
            canvas.drawLine(x, y, x + dx, y + dy, streak)
        } else {
            for (step in 1..GHOSTS) {
                val f = step / GHOSTS.toFloat()
                dot.color = (alpha * GHOST_ALPHA * (1f - f + 1f / GHOSTS)).toInt().coerceIn(0, 255) shl 24 or rgb
                canvas.drawCircle(x + dx * f, y + dy * f, width / 2f, dot)
            }
        }
    }

    private companion object {
        const val MIN_LENGTH_PX = 1.5f
        const val EDGE_PX = 2f
        const val MIN_CAP_DP = 6f
        const val MAX_CAP_DP = 18f
        const val LIFETIME_MS = 30L
        const val BLUR_ALPHA = 0.55f
        const val GHOST_ALPHA = 0.42f
        /** One per 480 Hz sample in a 120 Hz frame. */
        const val GHOSTS = 4
    }
}

/**
 * Whether motion blur's Writing part draws its streak on a screen of
 * [displayHz]. Only on a 60 Hz screen, where motion blur is meant to hide the
 * steps: at 120 Hz a frame's travel is half as long and the streak barely
 * shows, yet moving it made the whole window draw again on every pen frame -
 * on the tablet, a Compose frame and the system's frame-rate bookkeeping each
 * time, while the front buffer alone would have drawn the ink. A pen's own
 * Motion blur or Trail is its owner's choice and still drawn.
 */
internal fun autoInkStreak(blurOn: Boolean, displayHz: Float): Boolean =
    blurOn && displayHz <= AUTO_STREAK_MAX_HZ

/**
 * Whether the translucent View-based prediction tip cap should draw on a screen
 * of [displayHz]. At 60 Hz the longer frame step benefits from the soft cap;
 * on 90/120 Hz screens front-buffered wet ink already draws the predicted tip
 * natively, while invalidating a regular View per pen move wakes the entire
 * HWUI/Compose window and competes with the ink render thread.
 */
internal fun softPredictionHeadAllowed(displayHz: Float): Boolean =
    displayHz <= AUTO_STREAK_MAX_HZ

private const val AUTO_STREAK_MAX_HZ = 75f

/**
 * How strong the pen's streak is at motion blur [strength] 0-1: the old
 * streak at half, fainter below and up to a third stronger above.
 */
internal fun streakStrength(strength: Float): Float =
    if (!strength.isFinite()) 1f else (strength.coerceIn(0f, 1f) / 0.5f).coerceIn(0f, 1.33f)

/**
 * Whether the window should draw a frame of its own on every vsync while a
 * stroke goes into the front buffer: on the front-buffer path ([compatWetInk]
 * false), unless something else already draws one each pen frame (a streak,
 * [streakActive]). The front buffer alone left the window drawing nothing
 * while the pen moved, and a screen that sees no new frames slows its own
 * refresh: on a 120 Hz tablet the ink then reached the panel in visible steps.
 */
internal fun penHeartbeatWanted(compatWetInk: Boolean, streakActive: Boolean): Boolean =
    !compatWetInk && !streakActive

/**
 * Keeps the screen at its full rate while a stroke is written, without the
 * window drawing at all: a one-pixel surface of its own in a corner, all but
 * transparent, posted a new frame on every vsync by a thread of its own, and
 * asking the system for the panel's fastest rate (Android 11 and up).
 *
 * The front buffer draws the ink but posts no frames, and a screen that sees
 * none slows down, so the ink reached the panel in steps. Drawing a pixel in
 * the window instead kept the rate but made the whole window - Compose and the
 * system's frame-rate bookkeeping - draw on every vsync, on the same UI thread
 * the pen's events come in on. This surface touches neither.
 */
internal class PenPulseSurface(context: android.content.Context) : android.view.SurfaceView(context),
    android.view.SurfaceHolder.Callback {
    private val lock = Any()
    private var ready = false
    @Volatile private var running = false
    @Volatile private var rateHz = 0f
    private var tick = false
    private var thread: android.os.HandlerThread? = null
    private var handler: android.os.Handler? = null
    /** Asked on the pulse's own thread before each frame; false once the stroke is over. */
    @Volatile var writing: () -> Boolean = { false }

    init {
        setZOrderOnTop(true)
        holder.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
        holder.addCallback(this)
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private var frameRateVoted = false

    private fun clearFrameRateVoteLocked() {
        if (frameRateVoted && ready && android.os.Build.VERSION.SDK_INT >= 30) {
            runCatching { holder.surface.setFrameRate(0f, android.view.Surface.FRAME_RATE_COMPATIBILITY_DEFAULT) }
            frameRateVoted = false
        }
    }

    private fun ensureThread(): android.os.Handler? {
        handler?.let { return it }
        synchronized(lock) {
            if (!ready) return null
            handler?.let { return it }
            val t = android.os.HandlerThread("pen-pulse", android.os.Process.THREAD_PRIORITY_DISPLAY).also { it.start() }
            thread = t
            return android.os.Handler(t.looper).also { handler = it }
        }
    }

    private val frame = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running || !writing()) {
                running = false
                synchronized(lock) { clearFrameRateVoteLocked() }
                return
            }
            synchronized(lock) {
                if (!ready) { running = false; return }
                val canvas = runCatching { holder.surface.lockHardwareCanvas() }.getOrNull()
                if (canvas != null) {
                    tick = !tick
                    canvas.drawColor(android.graphics.Color.argb(if (tick) 2 else 1, 0, 0, 0), android.graphics.PorterDuff.Mode.SRC)
                    runCatching { holder.surface.unlockCanvasAndPost(canvas) }
                }
            }
            android.view.Choreographer.getInstance().postFrameCallback(this)
        }
    }

    /** From the stroke's first point, at the screen's [hz]; stops by itself once [writing] says the stroke is over. */
    fun start(hz: Float) {
        rateHz = hz
        if (running) return
        val h = ensureThread() ?: return
        running = true
        h.post {
            synchronized(lock) {
                if (ready && android.os.Build.VERSION.SDK_INT >= 30 && rateHz >= 1f) {
                    runCatching { holder.surface.setFrameRate(rateHz, android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE) }
                    frameRateVoted = true
                }
            }
            android.view.Choreographer.getInstance().postFrameCallback(frame)
        }
    }

    override fun surfaceCreated(holder: android.view.SurfaceHolder) {
        synchronized(lock) { ready = true }
    }

    override fun surfaceChanged(holder: android.view.SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: android.view.SurfaceHolder) {
        running = false
        // Held while a frame is drawn, so the surface is never let go in the middle of one.
        synchronized(lock) {
            clearFrameRateVoteLocked()
            ready = false
        }
        handler = null
        thread?.quitSafely()
        thread = null
    }
}
