package com.notesis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class LiquidMotionTest {
    private val ios = SkinSettings()

    @Test fun `switched-off motion keeps the app's own`() {
        val off = ios.copy(ios = ios.ios.copy(motion = ProjectMotion(press = false, slide = false, open = false)))
        assertNull(off.slideProfile())
        assertNull(off.pressRecipe())
        assertNull(off.openProfile())
        // Each switch on its own.
        val slideOnly = ios.copy(ios = ios.ios.copy(motion = ProjectMotion(press = false, slide = true, open = false)))
        assertNotNull(slideOnly.slideProfile())
        assertNull(slideOnly.pressRecipe())
    }

    @Test fun `the iOS press grows a button by about 17 points, as widgets measured`() {
        val press = ios.pressRecipe()!!
        // A 56 pt circle about 1.3x, a 132 pt pill about 1.13x, at 1x density.
        assertEquals(1.30f, press.scale(56f, 56f, 1f), 0.01f)
        assertEquals(1.13f, press.scale(132f, 56f, 1f), 0.01f)
        // The same in points at 3x.
        assertEquals(1.30f, press.scale(168f, 168f, 3f), 0.01f)
    }

    @Test fun `the slide springs are the projects'`() {
        val i = ios.slideProfile()!!
        // GlassSpring.interactive(150 ms, 0.14) and snappy(350 ms): 4 pi^2 / t^2, ratio 1 - bounce.
        assertEquals(4 * Math.PI * Math.PI / (0.15 * 0.15), i.follow!!.first, 0.01)
        assertEquals(4 * Math.PI * Math.PI / (0.35 * 0.35), i.travel.first, 0.01)
        assertEquals(2 * 0.85 * Math.sqrt(i.travel.first), i.travel.second, 0.001)
    }

    @Test fun `glass and Material use the rounded window transition`() {
        assertEquals(PourOpen, ios.openProfile())
        assertTrue(PourOpen.reveal)
        assertTrue(MaterialOpen.reveal)
    }

    @Test fun `the glass pours as Mornye's menu does`() {
        // From the drop to full, then past full by only 0.35 of the overshoot.
        assertEquals(0.12f, pourScale(0f, 0.12f), 0f)
        assertEquals(0.56f, pourScale(0.5f, 0.12f), 0.0001f)
        assertEquals(1f, pourScale(1f, 0.12f), 0f)
        assertEquals(1f + 0.08f * 0.35f, pourScale(1.08f, 0.12f), 0.0001f)
        // The height first, the width 50 ms behind, and a start that is seen at once.
        assertEquals(50, PourOpen.widthDelayMs)
        assertTrue(PourOpen.openVelocity > 0f)
        // Material's kick stays under its spring's rate, so it never overshoots.
        assertTrue(MaterialOpen.openVelocity in 0.1f..14f)
        // Back in, the width folds first.
        assertTrue(PourOpen.closeWidth != null)
        // Mornye's spring: 15 rad/s at 0.62, which overshoots by about 8%.
        assertEquals(225f, POUR_STIFFNESS, 0f)
        val zeta = POUR_DAMPING_RATIO.toDouble()
        assertEquals(0.084, Math.exp(-zeta * Math.PI / Math.sqrt(1 - zeta * zeta)), 0.002)
    }


}
