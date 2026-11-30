package com.notesis

import org.junit.Assert.assertEquals
import org.junit.Test

class SkinSettingsRoleTest {
    @Test
    fun `each chrome role stores independent blur frost clarity color and darken`() {
        val base = SkinSettings()
        val tuned = base
            .withRole(ChromeRole.TOOLBAR, clarity = 0.9f, blurOverride = 4f, frostOverride = 0.2f)
            .withRole(ChromeRole.SIDEBAR, clarity = 0.7f, blurOverride = 18f, frostOverride = 0.6f)
            .withRole(ChromeRole.POPUP, clarity = 0.6f, blurOverride = 28f, frostOverride = 0.85f)
            .withRole(ChromeRole.BUTTON, clarity = 0.95f, blurOverride = 8f, frostOverride = 0.35f)

        val roundTripped = SkinSettings.fromJson(tuned.toJson())

        assertEquals(4f, roundTripped.blurOf(ChromeRole.TOOLBAR), 0.01f)
        assertEquals(18f, roundTripped.blurOf(ChromeRole.SIDEBAR), 0.01f)
        assertEquals(28f, roundTripped.blurOf(ChromeRole.POPUP), 0.01f)
        assertEquals(8f, roundTripped.blurOf(ChromeRole.BUTTON), 0.01f)

        assertEquals(0.2f, roundTripped.frostOf(ChromeRole.TOOLBAR), 0.01f)
        assertEquals(0.6f, roundTripped.frostOf(ChromeRole.SIDEBAR), 0.01f)
        assertEquals(0.85f, roundTripped.frostOf(ChromeRole.POPUP), 0.01f)
        assertEquals(0.35f, roundTripped.frostOf(ChromeRole.BUTTON), 0.01f)

        assertEquals(0.95f, roundTripped.clarityOf(ChromeRole.BUTTON), 0.01f)
        assertEquals(28f, roundTripped.forRole(ChromeRole.POPUP).blur, 0.01f)
        assertEquals(8f, roundTripped.forRole(ChromeRole.BUTTON).blur, 0.01f)
    }
}
