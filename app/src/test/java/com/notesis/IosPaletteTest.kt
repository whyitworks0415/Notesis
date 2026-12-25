package com.notesis

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IosPaletteTest {
    @Test fun `the accents are iOS's, blue by default, and one follows the app`() {
        assertEquals(IosAccent.BLUE, IosGlass().accent)
        assertEquals(0xFFCC2E33.toInt(), IosAccent.RED.argb(dark = false, appAccent = 0))
        assertEquals(0xFFFF453A.toInt(), IosAccent.RED.argb(dark = true, appAccent = 0))
        assertEquals(0xFF0071E3.toInt(), IosAccent.BLUE.argb(dark = false, appAccent = 0))
        assertEquals(0xFF123456.toInt(), IosAccent.APP.argb(dark = true, appAccent = 0xFF123456.toInt()))
        assertEquals(IosAccent.BLUE, IosAccent.fromName("nothing"))
        assertEquals(IosAccent.PINK, IosAccent.fromName("PINK"))
    }

    @Test fun `the grouped scheme takes its accent and iOS's greys`() {
        val accent = IosAccent.TEAL.light
        val light = iosGroupedScheme(schemeFrom(accent), accent, dark = false)
        assertEquals(accent, light.primary.toArgb())
        assertEquals(Color(0xFFF2F2F7), light.surfaceContainer)
        assertEquals(Color.White, light.surface)
        val dark = iosGroupedScheme(schemeFrom(accent, dark = true), accent, dark = true)
        assertEquals(Color.Black, dark.surface)
        assertEquals(Color(0xFF2C2C2E), dark.surfaceContainerHigh)
    }

    @Test fun `AMOLED is black with near-black panels`() {
        val scheme = amoledScheme(schemeFrom(SkinSettings.DEFAULT_ACCENT, dark = true))
        assertEquals(Color.Black, scheme.surface)
        assertEquals(Color(0xFF111111), scheme.surfaceContainerLow)
        assertEquals(Color(0xFF2A2A2A), scheme.surfaceContainerHighest)
    }

    @Test fun `every Reicons name has a Material Symbol`() {
        assertEquals(StaticIconSet.MATERIAL, StaticIconSet.fromName(null))
        assertEquals(MaterialSymbols.Add, Reicons.Add)
        assertEquals(MaterialSymbols.Eraser, Reicons.Eraser)
    }

    @Test fun `the squircle reaches 1_528 r and meets the circle at 45 degrees`() {
        val r = 10f
        val zone = squircleReach(r, 100f, 100f)
        assertEquals(15.28f, zone, 0.001f)
        // Held to half the short side.
        assertEquals(20f, squircleReach(30f, 40f, 100f), 0f)
        val n = squircleExponent(r, zone)
        val along = zone * Math.pow(Math.cos(Math.PI / 4), 2.0 / n).toFloat()
        // The diagonal point sits where a circle of radius r puts it: r (1 - 1/sqrt 2) in from each edge.
        assertEquals(r * (1f - 0.70710678f), zone - along, 0.01f)
    }

    @Test fun `the squircle outline runs clockwise inside its box`() {
        val w = 300f
        val h = 120f
        val points = squirclePoints(w, h, 32f)
        val zone = squircleReach(32f, w, h)
        val steps = squircleSegments(zone) * 2
        assertEquals(4 * (steps + 1) * 2, points.size)
        // From the left edge at the top-left corner's reach, to the top edge.
        assertEquals(0f, points[0], 0.001f)
        assertEquals(zone, points[1], 0.001f)
        assertEquals(zone, points[2 * steps], 0.001f)
        assertEquals(0f, points[2 * steps + 1], 0.001f)
        for (i in points.indices step 2) {
            assertTrue(points[i] in -0.001f..w + 0.001f)
            assertTrue(points[i + 1] in -0.001f..h + 0.001f)
        }
        // A radius under half a pixel is the rectangle.
        assertEquals(8, squirclePoints(w, h, 0.2f).size)
        assertEquals(3, squircleSegments(0f))
        assertEquals(40, squircleSegments(1e6f))
    }

    @Test fun `the corners are smooth until switched off`() {
        assertEquals(true, SkinSettings().smoothCorners)
        val off = IosGlass(smoothCorners = false)
        assertEquals(off, IosGlass.fromJson(off.toJson()))
    }

    @Test fun `capsules and circles resolve to native rounded outlines without polygon tessellation`() {
        val density = androidx.compose.ui.unit.Density(2f)
        val dir = androidx.compose.ui.unit.LayoutDirection.Ltr
        // 96x96 circle button or 956x96 pill toolbar with 29dp (58px) corner -> exact rounded rect.
        val pill = ContinuousCornerShape(androidx.compose.foundation.shape.CornerSize(29.dp))
        val pillOutline = pill.createOutline(androidx.compose.ui.geometry.Size(956f, 96f), dir, density)
        assertTrue(pillOutline is androidx.compose.ui.graphics.Outline.Rounded)
        val circleOutline = pill.createOutline(androidx.compose.ui.geometry.Size(96f, 96f), dir, density)
        assertTrue(circleOutline is androidx.compose.ui.graphics.Outline.Rounded)
        assertTrue(squircleUsesRoundedOutline(58f, 956f, 96f))
        assertTrue(squircleUsesRoundedOutline(58f, 96f, 96f))
        // Larger panel (600x400 with 29dp=58px corner) keeps a continuous squircle path.
        assertTrue(!squircleUsesRoundedOutline(58f, 600f, 400f))
    }

    @Test fun `iOS has its own blue until another is chosen`() {
        val ios = SkinSettings()
        assertEquals(IosAccent.BLUE, ios.ios.accent)
        val scheme = lookScheme(null, Skin.LIQUID_GLASS, ios)
        assertTrue(chromeContrast(scheme.primary, scheme.surfaceContainerHighest) >= 5.49f)
        assertTrue(scheme.primary.blue > scheme.primary.red)
        assertEquals(Color(0xFFF2F2F7), scheme.surfaceContainer)
        assertEquals(true, ios.smoothCorners)
        val green = ios.copy(ios = ios.ios.copy(accent = IosAccent.GREEN))
        val greenScheme = lookScheme(null, Skin.LIQUID_GLASS, green)
        assertTrue(chromeContrast(greenScheme.primary, greenScheme.surfaceContainerHighest) >= 5.49f)
        assertTrue(greenScheme.primary.green > greenScheme.primary.red)
        assertEquals(green.ios, IosGlass.fromJson(green.ios.toJson()))
    }

    @Test fun `the iOS accent reaches its scheme, and the other looks keep the app's colours`() {
        for (dark in listOf(false, true)) {
            val base = SkinSettings(themeMode = if (dark) AppThemeMode.DARK else AppThemeMode.LIGHT)
            val primaries = listOf(IosAccent.RED, IosAccent.GREEN, IosAccent.PURPLE).map { accent ->
                lookScheme(null, Skin.LIQUID_GLASS, base.copy(ios = base.ios.copy(accent = accent))).primary
            }
            assertEquals(3, primaries.toSet().size)
            val app = lookScheme(null, base)
            for (skin in listOf(Skin.MATERIAL, Skin.GLASSMORPHISM)) {
                assertEquals(app.primary, lookScheme(null, skin, base).primary)
                assertEquals(app.surface, lookScheme(null, skin, base).surface)
            }
            assertEquals(Skin.NOIR.sheet!!.schemeFor(dark, false).primary, lookScheme(null, Skin.NOIR, base).primary)
        }
        val amoled = SkinSettings(themeMode = AppThemeMode.DARK, amoled = true)
        assertEquals(Color.Black, lookScheme(null, Skin.LIQUID_GLASS, amoled).background)
    }
}
