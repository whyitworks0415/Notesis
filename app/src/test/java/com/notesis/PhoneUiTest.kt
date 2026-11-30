package com.notesis

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneUiTest {

    @Test
    fun `phone layout detection triggers on portrait and landscape phones but not tablets`() {
        assertTrue(isPhoneLayout(360, 800))
        assertTrue(isPhoneLayout(412, 915))
        assertTrue(isPhoneLayout(800, 360))
        assertFalse(isPhoneLayout(800, 1280)) // Galaxy Tab S6 Lite portrait
        assertFalse(isPhoneLayout(1280, 800)) // Galaxy Tab S6 Lite landscape
    }

    @Test
    fun `phone bottom dock fits every standard phone width with comfortable touch targets`() {
        for (width in listOf(320, 360, 390, 412, 480, 560)) {
            val metrics = computePhoneDockMetrics(width, slotCount = 6)
            assertTrue("Button too small at $width dp: ${metrics.buttonSizeDp}", metrics.buttonSizeDp >= 40f)
            assertTrue("Dock overflows $width dp: ${metrics.totalWidthDp()}", metrics.totalWidthDp() <= width.toFloat())
        }
    }
}
