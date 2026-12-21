package com.notesis

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The library's looks: one flat colour each, with words that can be read on it. */
class HomeLookTest {
    @Test
    fun `words are dark on a light ground and light on a dark one`() {
        assertTrue(lookOn(Color(0xFFF2F2F2)).ink.luminance() < 0.2f)
        assertTrue(lookOn(Color(0xFF101010)).ink.luminance() > 0.6f)
    }

    @Test
    fun `every look is one flat colour, its top the ground itself`() {
        for (look in HomeLook.entries) for (dark in listOf(false, true)) {
            val colors = look.colors(dark) ?: continue
            assertEquals(colors.ground, colors.top)
            assertTrue("${look.name} words", kotlin.math.abs(colors.ink.luminance() - colors.ground.luminance()) > 0.45f)
        }
    }
}
