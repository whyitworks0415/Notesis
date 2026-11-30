package com.notesis

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/** PowerManager.THERMAL_STATUS_LIGHT, kept pure so JVM tests need no Android framework. */
internal const val THERMAL_LIGHT = 1

/**
 * Thermal and GPU budget for live-updating glass chrome.
 *
 * Keeps glass genuinely real-time while preventing 120 Hz full-screen backdrop
 * re-recording and redundant full-resolution blur passes from heating the tablet:
 * - Paces glass backdrop refreshes to a smooth cadence (~30-40 Hz cool, stepping
 *   down gently under sustained activity or light/moderate/severe thermal states)
 *   while the page canvas itself continues at full display refresh rate.
 * - Drops backdrop resolution during active motion/writing or warm states so GPU
 *   bandwidth and shader fill-rate fall by 50-75% without visibly softening frost.
 * - Skips live glass refreshes during writing when the ink does not intersect
 *   any visible glass chrome rect, then performs one exact final sync on pen lift.
 */
internal data class GlassThermalProfile(
    /** Minimum interval between live glass backdrop updates, in ms (0 = immediate on idle). */
    val minIntervalMs: Long,
    /** Resolution scale for the glass backdrop recording (0.35..1.0). */
    val backdropScale: Float,
    /** When true, skip multi-channel chromatic aberration lookups. */
    val skipDispersion: Boolean,
    /** When true, prefer single-pass efficient frost over multi-pass blur chains. */
    val efficientPass: Boolean,
)

internal fun glassThermalProfile(
    state: Interaction,
    thermalStatus: Int,
    powerSave: Boolean,
    sustainedActiveMs: Long,
    refreshHz: Float = 60f,
): GlassThermalProfile {
    val active = state == Interaction.WRITING || state == Interaction.MOVING
    val sustained = sustainedActiveMs >= SUSTAINED_ACTIVITY_MS
    val highHz = refreshHz > 75f
    return when {
        thermalStatus >= THERMAL_SEVERE -> GlassThermalProfile(
            minIntervalMs = when (state) {
                Interaction.WRITING -> 140L
                Interaction.MOVING -> 100L
                Interaction.SETTLING -> 100L
                Interaction.IDLE -> 0L
            },
            backdropScale = 0.35f,
            skipDispersion = true,
            efficientPass = true,
        )
        thermalStatus >= THERMAL_MODERATE || powerSave -> GlassThermalProfile(
            minIntervalMs = when (state) {
                Interaction.WRITING -> 80L
                Interaction.MOVING -> 50L
                Interaction.SETTLING -> 60L
                Interaction.IDLE -> 0L
            },
            backdropScale = 0.5f,
            skipDispersion = true,
            efficientPass = true,
        )
        thermalStatus >= THERMAL_LIGHT || sustained -> GlassThermalProfile(
            minIntervalMs = when (state) {
                Interaction.WRITING -> 50L
                Interaction.MOVING -> 33L
                Interaction.SETTLING -> 45L
                Interaction.IDLE -> 0L
            },
            backdropScale = if (active) 0.5f else 0.75f,
            skipDispersion = true,
            efficientPass = thermalStatus >= THERMAL_LIGHT,
        )
        else -> GlassThermalProfile(
            minIntervalMs = when (state) {
                Interaction.WRITING -> if (highHz) 32L else 33L
                Interaction.MOVING -> if (highHz) 24L else 28L
                Interaction.SETTLING -> 32L
                Interaction.IDLE -> 0L
            },
            // Half-res backdrop while actively scrolling/writing cuts GPU fill-rate by 75%
            // and restores full crispness once the page comes to rest.
            backdropScale = if (active) 0.5f else 1f,
            skipDispersion = active,
            efficientPass = false,
        )
    }
}

internal const val SUSTAINED_ACTIVITY_MS = 8_000L
private const val ACTIVITY_COOL_RESET_MS = 2_500L

internal sealed class GlassPublishDecision {
    /** Publish a fresh glass backdrop immediately. */
    data object PublishNow : GlassPublishDecision()
    /** Skip publishing: nothing changed or ink is outside chrome bounds. */
    data object Skip : GlassPublishDecision()
    /** Schedule one coalesced refresh after [delayMs] ms. */
    data class Defer(val delayMs: Long) : GlassPublishDecision()
}

/**
 * Pure frame pacer for live glass backdrop updates.
 * Guarantees zero idle churn, smooth real-time cadence during motion/writing,
 * thermal step-down under sustained load, and an exact final settle frame.
 */
internal class GlassUpdatePacer {
    private var lastPublishMs = Long.MIN_VALUE / 2
    private var lastSignature = Long.MIN_VALUE
    private var activityStartMs = -1L
    private var lastActiveMs = Long.MIN_VALUE / 2

    fun reset() {
        lastPublishMs = Long.MIN_VALUE / 2
        lastSignature = Long.MIN_VALUE
        activityStartMs = -1L
        lastActiveMs = Long.MIN_VALUE / 2
    }

    fun sustainedMs(nowMs: Long): Long {
        if (activityStartMs < 0L) return 0L
        if (nowMs - lastActiveMs > ACTIVITY_COOL_RESET_MS) {
            activityStartMs = -1L
            return 0L
        }
        return (nowMs - activityStartMs).coerceAtLeast(0L)
    }

    fun decide(
        nowMs: Long,
        state: Interaction,
        thermalStatus: Int,
        powerSave: Boolean,
        refreshHz: Float,
        contentSignature: Long,
        overlapsChrome: Boolean,
        forceSync: Boolean = false,
    ): GlassPublishDecision {
        val active = state == Interaction.WRITING || state == Interaction.MOVING
        if (active) {
            if (activityStartMs < 0L || nowMs - lastActiveMs > ACTIVITY_COOL_RESET_MS) {
                activityStartMs = nowMs
            }
            lastActiveMs = nowMs
        } else if (nowMs - lastActiveMs > ACTIVITY_COOL_RESET_MS) {
            activityStartMs = -1L
        }

        if (!forceSync && contentSignature == lastSignature) {
            return GlassPublishDecision.Skip
        }

        // While actively writing outside any glass chrome rect, skip intermediate
        // live glass blurs; pen-up settle will still sync once cleanly.
        if (state == Interaction.WRITING && !overlapsChrome && !forceSync) {
            return GlassPublishDecision.Skip
        }

        val profile = glassThermalProfile(state, thermalStatus, powerSave, sustainedMs(nowMs), refreshHz)
        val elapsed = nowMs - lastPublishMs
        if (forceSync || profile.minIntervalMs <= 0L || elapsed >= profile.minIntervalMs) {
            lastPublishMs = nowMs
            lastSignature = contentSignature
            return GlassPublishDecision.PublishNow
        }
        return GlassPublishDecision.Defer((profile.minIntervalMs - elapsed).coerceAtLeast(8L))
    }

    fun currentProfile(
        nowMs: Long,
        state: Interaction,
        thermalStatus: Int,
        powerSave: Boolean,
        refreshHz: Float,
    ): GlassThermalProfile = glassThermalProfile(state, thermalStatus, powerSave, sustainedMs(nowMs), refreshHz)
}

/**
 * Lightweight registry of visible glass chrome rectangles in window coordinates.
 * Allows the canvas to avoid re-blurring glass bars when live handwriting occurs
 * in the open middle of the page far from any glass surface.
 */
internal object GlassChromeRegistry {
    private val rects = ConcurrentHashMap<Any, Rect>()

    fun update(key: Any, rect: Rect) {
        if (rect.width > 0f && rect.height > 0f) rects[key] = rect else rects.remove(key)
    }

    fun remove(key: Any) {
        rects.remove(key)
    }

    fun clear() {
        rects.clear()
    }

    /**
     * True when [rect] intersects any registered glass chrome pane (expanded by [marginPx]
     * for lens refraction reach). Returns true conservatively when no bounds are registered.
     */
    fun intersects(rect: Rect, marginPx: Float = 24f): Boolean {
        if (rects.isEmpty()) return true
        for (pane in rects.values) {
            if (rect.right + marginPx >= pane.left &&
                rect.left - marginPx <= pane.right &&
                rect.bottom + marginPx >= pane.top &&
                rect.top - marginPx <= pane.bottom
            ) {
                return true
            }
        }
        return false
    }

    fun intersectsPoint(x: Float, y: Float, marginPx: Float = 48f): Boolean {
        if (rects.isEmpty()) return true
        for (pane in rects.values) {
            if (x + marginPx >= pane.left && x - marginPx <= pane.right &&
                y + marginPx >= pane.top && y - marginPx <= pane.bottom
            ) {
                return true
            }
        }
        return false
    }
}

/** Registers this glass surface's window rectangle for live-ink overlap culling. */
@Composable
internal fun Modifier.trackGlassChromeBounds(): Modifier {
    val key = remember { Any() }
    DisposableEffect(key) {
        onDispose { GlassChromeRegistry.remove(key) }
    }
    return this.onGloballyPositioned { coords ->
        if (coords.isAttached) GlassChromeRegistry.update(key, coords.boundsInWindow())
        else GlassChromeRegistry.remove(key)
    }
}

/**
 * Tracks the recording scale (<= 1f) used when a [GraphicsLayer] was recorded by
 * [captureLiquidGlassBackdrop], so [drawBackdropAligned] scales it back up cleanly.
 */
internal object BackdropLayerScale {
    private val scales = Collections.synchronizedMap(WeakHashMap<GraphicsLayer, Float>())

    fun set(layer: GraphicsLayer, scale: Float) {
        scales[layer] = scale.coerceIn(0.25f, 1f)
    }

    fun of(layer: GraphicsLayer): Float = scales[layer] ?: 1f
}
