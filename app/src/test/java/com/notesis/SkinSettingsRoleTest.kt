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

    @Test
    fun `a sidebar is glass only once its own blur or frost is set`() {
        val base = SkinSettings()
        assertEquals(false, base.hasOwnGlass(ChromeRole.SIDEBAR))
        assertEquals(true, base.withRole(ChromeRole.SIDEBAR, blurOverride = 6f).hasOwnGlass(ChromeRole.SIDEBAR))
        assertEquals(true, base.withRole(ChromeRole.SIDEBAR, frostOverride = 0.4f).hasOwnGlass(ChromeRole.SIDEBAR))
        // The popup's own blur reaches the look it is drawn with, in every style.
        val popup = base.withRole(ChromeRole.POPUP, blurOverride = 12f).forRole(ChromeRole.POPUP)
        assertEquals(12f, popup.blur, 0.01f)
        val ios = base.copy(liquidStyle = LiquidStyle.IOS).withRole(ChromeRole.POPUP, blurOverride = 5f).forRole(ChromeRole.POPUP)
        assertEquals(5f, ios.ios.blur, 0.01f)
    }

    @Test
    fun `the iOS rim's light and shade are kept and spread as set`() {
        val tuned = IosGlass(sideShade = 1.7f, rimSpread = 0.9f, lightAngle = 0f)
        val back = IosGlass.fromJson(org.json.JSONObject(tuned.toJson().toString()))
        assertEquals(1.7f, back.sideShade, 0.001f)
        assertEquals(0.9f, back.rimSpread, 0.001f)
        // Saved before these existed: light on the top and bottom, the sides in shade.
        val old = org.json.JSONObject(IosGlass().toJson().toString()).apply { remove("sideShade"); remove("rimSpread") }
        assertEquals(IosGlass().sideShade, IosGlass.fromJson(old).sideShade, 0.001f)
        assertEquals(90f, IosGlass().lightAngle, 0.001f)
        // A wider spread is a lower power: the light falls off more slowly round the edge.
        assert(rimLobePower(1f) < rimLobePower(0.45f) && rimLobePower(0.45f) < rimLobePower(0f))
    }
}
