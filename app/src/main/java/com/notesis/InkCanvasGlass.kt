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
/** Which of three page nodes to record the page into; see PageNodeHoldTest. */
internal fun pageNodeToRecord(live: Int, held0: Int, held1: Int, follow: Boolean): Int {
    if (follow) return if (held0 >= 0) held0 else live
    if (live != held0 && live != held1) return live
    var target = 0
    while (target == held0 || target == held1) target++
    return target
}



/**
 * Encapsulates the three-RenderNode backdrop ring, thermal frame pacing,
 * pen-overlap culling and held-node bookkeeping used by live glass chrome.
 */
internal class GlassBackdropHost(
    private val view: android.view.View,
    private val isActive: () -> Boolean,
    private val holdBackdrop: () -> Boolean,
    private val pageTone: () -> Int,
    private val pageTonePaint: () -> Paint,
    private val viewRotation: () -> Float,
    private val contentSignature: () -> Long,
) {
    private val pageNodes = Array(3) { android.graphics.RenderNode("notesis-page-$it") }
    private var liveNode = 0
    private val heldNodes = intArrayOf(-1, -1)
    private val glassPacer = GlassUpdatePacer()
    private var lastPenUpNanos = 0L
    private var lastPenScreenX = Float.NaN
    private var lastPenScreenY = Float.NaN
    private val winOffset = IntArray(2)
    private val pageVersion = androidx.compose.runtime.mutableIntStateOf(0)

    private var refreshPending = false
    private val deferredGlassRefresh = Runnable {
        refreshPending = false
        if (isActive()) {
            androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { pageVersion.intValue++ }
        }
    }

    val glassWatching: Boolean get() = heldNodes[0] >= 0

    fun notePenPoint(screenX: Float, screenY: Float) {
        lastPenScreenX = screenX
        lastPenScreenY = screenY
    }

    fun notePenUp(nowNanos: Long) {
        lastPenUpNanos = nowNanos
        lastPenScreenX = Float.NaN
        lastPenScreenY = Float.NaN
        if (isActive() && glassWatching) {
            cancelGlassRefresh()
            refreshPending = view.postDelayed(deferredGlassRefresh, 24L)
        }
    }

    // removeCallbacks walks the UI queue. Almost every writing frame has nothing to cancel.
    fun cancelGlassRefresh() {
        if (!refreshPending) return
        view.removeCallbacks(deferredGlassRefresh)
        refreshPending = false
    }

    fun clearGlassHold() {
        cancelGlassRefresh()
        glassPacer.reset()
        heldNodes[0] = -1
        heldNodes[1] = -1
    }

    fun holdForBackdrop(): android.graphics.RenderNode? {
        pageVersion.intValue
        val node = pageNodes[liveNode]
        if (!node.hasDisplayList()) return null
        if (heldNodes[0] != liveNode) {
            heldNodes[1] = heldNodes[0]
            heldNodes[0] = liveNode
        }
        return node
    }

    private fun penOverlapsGlassChrome(): Boolean {
        if (!lastPenScreenX.isFinite() || !lastPenScreenY.isFinite()) return true
        view.getLocationInWindow(winOffset)
        return GlassChromeRegistry.intersectsPoint(
            winOffset[0] + lastPenScreenX,
            winOffset[1] + lastPenScreenY,
        )
    }

    fun drawThroughBackdrop(canvas: Canvas, drawSuper: (Canvas) -> Unit) {
        if (!canvas.isHardwareAccelerated) {
            drawSuper(canvas)
            return
        }
        if (!isActive() && heldNodes[0] < 0) {
            if (pageTone() == PAGE_TONE_NORMAL) {
                drawSuper(canvas)
            } else {
                val saved = canvas.saveLayer(0f, 0f, view.width.toFloat(), view.height.toFloat(), pageTonePaint())
                try {
                    drawSuper(canvas)
                } finally {
                    canvas.restoreToCount(saved)
                }
            }
            return
        }
        val hold = heldNodes[0] >= 0 && androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { holdBackdrop() }
        val state = InteractionGovernor.state
        if (state == Interaction.WRITING) cancelGlassRefresh()
        val follow = glassFollowsPage(state, LabPerformance.glassFollowsScroll, LabPerformance.glassInk, hold)
        val target = pageNodeToRecord(liveNode, heldNodes[0], heldNodes[1], follow)
        liveNode = target
        val pageNode = pageNodes[target]
        pageNode.setPosition(0, 0, view.width, view.height)
        pageNode.setClipToBounds(viewRotation() == 0f)
        pageNode.setUseCompositingLayer(pageTone() != PAGE_TONE_NORMAL, pageTonePaint())
        val recording = pageNode.beginRecording(view.width, view.height)
        try {
            drawSuper(recording)
        } finally {
            pageNode.endRecording()
        }
        canvas.drawRenderNode(pageNode)
        if (follow || state == Interaction.IDLE || state == Interaction.SETTLING) {
            val nowMs = android.os.SystemClock.uptimeMillis()
            val decision = glassPacer.decide(
                nowMs = nowMs,
                state = state,
                thermalStatus = InteractionGovernor.thermalStatus,
                powerSave = InteractionGovernor.powerSave,
                refreshHz = InteractionGovernor.refreshHz,
                contentSignature = contentSignature(),
                overlapsChrome = if (state == Interaction.WRITING) penOverlapsGlassChrome() else true,
                forceSync = state == Interaction.IDLE && heldNodes[0] < 0,
            )
            when (decision) {
                is GlassPublishDecision.PublishNow -> {
                    cancelGlassRefresh()
                    androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation { pageVersion.intValue++ }
                }
                is GlassPublishDecision.Defer -> {
                    cancelGlassRefresh()
                    refreshPending = view.postDelayed(deferredGlassRefresh, decision.delayMs)
                }
                is GlassPublishDecision.Skip -> Unit
            }
        }
    }
}
