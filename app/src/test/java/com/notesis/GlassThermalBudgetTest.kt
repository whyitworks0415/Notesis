package com.notesis

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassThermalBudgetTest {
    @Test fun `thermal profile steps down cadence and resolution from cool to light, moderate and severe`() {
        val coolMove = glassThermalProfile(Interaction.MOVING, thermalStatus = 0, powerSave = false, sustainedActiveMs = 0L, refreshHz = 120f)
        val lightMove = glassThermalProfile(Interaction.MOVING, thermalStatus = THERMAL_LIGHT, powerSave = false, sustainedActiveMs = 0L, refreshHz = 120f)
        val modMove = glassThermalProfile(Interaction.MOVING, thermalStatus = THERMAL_MODERATE, powerSave = false, sustainedActiveMs = 0L, refreshHz = 120f)
        val severeMove = glassThermalProfile(Interaction.MOVING, thermalStatus = THERMAL_SEVERE, powerSave = false, sustainedActiveMs = 0L, refreshHz = 120f)

        assertTrue(coolMove.minIntervalMs in 20L..34L)
        assertTrue(lightMove.minIntervalMs > coolMove.minIntervalMs)
        assertTrue(modMove.minIntervalMs > lightMove.minIntervalMs)
        assertTrue(severeMove.minIntervalMs > modMove.minIntervalMs)
        assertEquals(0.5f, coolMove.backdropScale, 0.001f)
        assertTrue(lightMove.skipDispersion)
        assertTrue(lightMove.efficientPass)
        assertTrue(severeMove.backdropScale < modMove.backdropScale)

        val idleCool = glassThermalProfile(Interaction.IDLE, thermalStatus = 0, powerSave = false, sustainedActiveMs = 0L, refreshHz = 120f)
        assertEquals(0L, idleCool.minIntervalMs)
        assertEquals(1f, idleCool.backdropScale, 0.001f)
    }

    @Test fun `pacer skips duplicate content signatures and paces high-rate live scroll updates`() {
        val pacer = GlassUpdatePacer()
        assertEquals(
            GlassPublishDecision.PublishNow,
            pacer.decide(1000L, Interaction.MOVING, 0, false, 120f, contentSignature = 1L, overlapsChrome = true),
        )
        // Same signature at idle or moving produces zero redraws.
        assertEquals(
            GlassPublishDecision.Skip,
            pacer.decide(1050L, Interaction.MOVING, 0, false, 120f, contentSignature = 1L, overlapsChrome = true),
        )
        // 8 ms later (next 120 Hz frame) is deferred rather than burning GPU at 120 Hz.
        val next = pacer.decide(1008L, Interaction.MOVING, 0, false, 120f, contentSignature = 2L, overlapsChrome = true)
        assertTrue("Expected Defer, got $next", next is GlassPublishDecision.Defer)
        // Once the pacing window elapses, live update publishes immediately.
        assertEquals(
            GlassPublishDecision.PublishNow,
            pacer.decide(1026L, Interaction.MOVING, 0, false, 120f, contentSignature = 3L, overlapsChrome = true),
        )
    }

    @Test fun `writing outside glass chrome skips live blur until pen lifts or enters chrome`() {
        val pacer = GlassUpdatePacer()
        // Initial publish.
        assertEquals(
            GlassPublishDecision.PublishNow,
            pacer.decide(1000L, Interaction.IDLE, 0, false, 120f, contentSignature = 1L, overlapsChrome = true),
        )
        // Writing in the center of the page (no chrome overlap) skips live blur.
        assertEquals(
            GlassPublishDecision.Skip,
            pacer.decide(1040L, Interaction.WRITING, 0, false, 120f, contentSignature = 2L, overlapsChrome = false),
        )
        // Writing under a glass toolbar updates live immediately once interval passed.
        assertEquals(
            GlassPublishDecision.PublishNow,
            pacer.decide(1080L, Interaction.WRITING, 0, false, 120f, contentSignature = 3L, overlapsChrome = true),
        )
    }

    @Test fun `sustained continuous live activity steps down smoothly to prevent skin heating`() {
        val pacer = GlassUpdatePacer()
        var t = 0L
        var sig = 1L
        // Simulate 10 seconds of continuous scrolling.
        while (t <= 10_000L) {
            pacer.decide(t, Interaction.MOVING, 0, false, 120f, contentSignature = sig++, overlapsChrome = true)
            t += 500L
        }
        val profile = pacer.currentProfile(t, Interaction.MOVING, 0, false, 120f)
        assertTrue("Sustained interval should step up (>= 33 ms)", profile.minIntervalMs >= 33L)
        assertTrue(profile.skipDispersion)
    }

    @Test fun `chrome bounds registry detects overlap accurately`() {
        GlassChromeRegistry.clear()
        // Conservative true when empty.
        assertTrue(GlassChromeRegistry.intersectsPoint(500f, 500f))
        val bar = Any()
        GlassChromeRegistry.update(bar, Rect(0f, 0f, 1200f, 96f))
        assertTrue(GlassChromeRegistry.intersectsPoint(400f, 60f))
        assertFalse(GlassChromeRegistry.intersectsPoint(400f, 600f))
        assertTrue(GlassChromeRegistry.intersects(Rect(100f, 80f, 200f, 300f)))
        assertFalse(GlassChromeRegistry.intersects(Rect(100f, 300f, 200f, 500f)))
        GlassChromeRegistry.remove(bar)
        GlassChromeRegistry.clear()
    }
}
