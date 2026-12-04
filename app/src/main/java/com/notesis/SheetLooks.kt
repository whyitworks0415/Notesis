package com.notesis

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * The solid looks beside Material: chrome made of sheets that draw nothing
 * from the page behind, so they cost no more than Material while the pen
 * writes. Each has its own colours, corners, edge, shadow and type, chosen to
 * read easily and to stay quiet over a page of notes:
 *
 * - Paper: warm sheets, a pen-drawn outline, a hard shadow, serif titles.
 * - Folio: white paper, hairline rules and no shadow at all, fine serif titles.
 * - Slate: cool blue-grey sheets lit along their top edge, a low shadow, brass.
 * - Linen: warm greige cloth, no outline, a wide soft shadow, round corners, sage.
 * - Noir: charcoal chrome whatever the theme (the page stays paper), amber,
 *   narrow bold titles - the look of a tool.
 */

internal enum class SheetShadow { NONE, HARD, SOFT }

/** One solid look: how its sheets are drawn and the theme it brings. */
internal class SheetLook(
    /** The most a sheet's corner rounds, in dp, whatever the corner setting says. */
    val corner: Float,
    /** The outline round every sheet; 0 for none. */
    val line: Dp,
    /** The outline's colour, from the scheme and whether it is dark. */
    val lineColor: (ColorScheme, Boolean) -> Color,
    val shadow: SheetShadow,
    /** How far the hard shadow stands off, or how high the soft one is. */
    val shadowSize: Dp,
    /** A lighter line along the top edge, as light catching a sheet's lip. */
    val topLight: Boolean,
    /** Drawn dark whatever the theme: the chrome is charcoal over the page. */
    val alwaysDark: Boolean,
    val scheme: (dark: Boolean, highContrast: Boolean) -> ColorScheme,
    val type: (Typography) -> Typography,
) {
    val shapes: Shapes = Shapes(
        extraSmall = RoundedCornerShape(minOf(corner, 4f).dp),
        small = RoundedCornerShape(minOf(corner, 6f).dp),
        medium = RoundedCornerShape(corner.dp),
        large = RoundedCornerShape((corner * 1.25f).dp),
        extraLarge = RoundedCornerShape((corner * 1.5f).dp),
    )
}

/** This look's sheets, or null for Material and the glass looks. */
internal val Skin.sheet: SheetLook?
    get() = when (this) {
        Skin.PAPER -> PAPER_SHEET
        Skin.FOLIO -> FOLIO_SHEET
        Skin.SLATE -> SLATE_SHEET
        Skin.LINEN -> LINEN_SHEET
        Skin.NOIR -> NOIR_SHEET
        else -> null
    }

/** The scheme this look is drawn in: its own where it has one, dark where it always is. */
internal fun SheetLook.schemeFor(dark: Boolean, highContrast: Boolean): ColorScheme = scheme(dark || alwaysDark, highContrast)

/** A scheme from [accent] with this look's own surfaces laid over it. */
private fun surfaces(
    accent: Int, dark: Boolean, highContrast: Boolean,
    background: Long, surface: Long, containers: LongArray, ink: Long, quiet: Long, outlineVariant: Long,
    primary: Long, onPrimary: Long, primaryContainer: Long, onPrimaryContainer: Long,
): ColorScheme = schemeFrom(accent, highContrast, dark).copy(
    primary = Color(primary), onPrimary = Color(onPrimary),
    primaryContainer = Color(primaryContainer), onPrimaryContainer = Color(onPrimaryContainer),
    background = Color(background), onBackground = Color(ink),
    surface = Color(surface), onSurface = Color(ink),
    surfaceVariant = Color(containers[3]), onSurfaceVariant = if (highContrast) Color(ink) else Color(quiet),
    surfaceContainerLowest = Color(containers[0]), surfaceContainerLow = Color(containers[1]),
    surfaceContainer = Color(containers[2]), surfaceContainerHigh = Color(containers[3]),
    surfaceContainerHighest = Color(containers[4]),
    outline = Color(quiet), outlineVariant = Color(outlineVariant),
)

private fun serifTitles(base: Typography, weight: FontWeight, tracking: Float = 0f): Typography {
    val serif = FontFamily.Serif
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = serif, fontWeight = weight),
        displayMedium = base.displayMedium.copy(fontFamily = serif, fontWeight = weight),
        displaySmall = base.displaySmall.copy(fontFamily = serif, fontWeight = weight),
        headlineLarge = base.headlineLarge.copy(fontFamily = serif, fontWeight = weight, letterSpacing = tracking.sp),
        headlineMedium = base.headlineMedium.copy(fontFamily = serif, fontWeight = weight),
        headlineSmall = base.headlineSmall.copy(fontFamily = serif, fontWeight = weight),
        titleLarge = base.titleLarge.copy(fontFamily = serif, fontWeight = weight),
        titleMedium = base.titleMedium.copy(fontFamily = serif, fontWeight = weight),
    )
}

// Made when Noir's type is first asked for, not when this file is loaded: the JVM tests that only ask
// for a look's colours have no Android typefaces to make it from.
private val CONDENSED by lazy { FontFamily(Typeface.create("sans-serif-condensed", Typeface.BOLD)) }

internal val PAPER_SHEET = SheetLook(
    corner = 6f, line = 1.5.dp,
    lineColor = { s, dark -> if (dark) s.onSurface.copy(alpha = 0.75f) else s.onSurface },
    shadow = SheetShadow.HARD, shadowSize = 3.dp, topLight = false, alwaysDark = false,
    scheme = { dark, hc ->
        if (!dark) surfaces(0xFFC24E2C.toInt(), false, hc, 0xFFEFE9DD, 0xFFFBF8F1,
            longArrayOf(0xFFFFFDF8, 0xFFF8F4EA, 0xFFF5F0E4, 0xFFF1EBDD, 0xFFEBE3D2), 0xFF1D1A16, 0xFF4C463C, 0xFFBDB29C,
            0xFFC24E2C, 0xFFFFFFFF, 0xFFF6D9CC, 0xFF3A1206)
        else surfaces(0xFFF08A62.toInt(), true, hc, 0xFF191714, 0xFF22201C,
            longArrayOf(0xFF151310, 0xFF1F1D19, 0xFF25221E, 0xFF2B2823, 0xFF322E28), 0xFFEDE6D8, 0xFFC9C0AE, 0xFF5A5246,
            0xFFF08A62, 0xFF2A0E04, 0xFF6B2A15, 0xFFFFDBCD)
    },
    type = { base -> serifTitles(base, FontWeight.Bold).let { t ->
        t.copy(titleSmall = t.titleSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
            labelLarge = t.labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp))
    } },
)

internal val FOLIO_SHEET = SheetLook(
    corner = 4f, line = 0.75.dp,
    lineColor = { s, _ -> s.outlineVariant },
    shadow = SheetShadow.NONE, shadowSize = 0.dp, topLight = false, alwaysDark = false,
    scheme = { dark, hc ->
        if (!dark) surfaces(0xFF2B4C7E.toInt(), false, hc, 0xFFF6F5F2, 0xFFFFFFFF,
            longArrayOf(0xFFFFFFFF, 0xFFFBFAF8, 0xFFF7F6F3, 0xFFF2F1EE, 0xFFECEAE6), 0xFF16181D, 0xFF5C6068, 0xFFD9D7D2,
            0xFF2B4C7E, 0xFFFFFFFF, 0xFFDDE5F2, 0xFF0D1B33)
        else surfaces(0xFF9DB7E6.toInt(), true, hc, 0xFF121315, 0xFF1A1B1E,
            longArrayOf(0xFF151618, 0xFF1E1F22, 0xFF222326, 0xFF27282B, 0xFF2D2E31), 0xFFECEBE7, 0xFFA8A9AD, 0xFF36383C,
            0xFF9DB7E6, 0xFF0D1B33, 0xFF2A3D5E, 0xFFDDE5F2)
    },
    type = { base -> serifTitles(base, FontWeight.Medium, -0.2f).let { t ->
        t.copy(labelLarge = t.labelLarge.copy(letterSpacing = 0.6.sp), titleSmall = t.titleSmall.copy(letterSpacing = 0.6.sp))
    } },
)

internal val SLATE_SHEET = SheetLook(
    corner = 10f, line = 1.dp,
    lineColor = { s, _ -> s.outlineVariant },
    shadow = SheetShadow.SOFT, shadowSize = 5.dp, topLight = true, alwaysDark = false,
    scheme = { dark, hc ->
        if (!dark) surfaces(0xFF9A7339.toInt(), false, hc, 0xFFE9ECEF, 0xFFF7F8FA,
            longArrayOf(0xFFFBFCFD, 0xFFF3F5F7, 0xFFEEF1F4, 0xFFE8ECEF, 0xFFE2E6EA), 0xFF1B2128, 0xFF56606B, 0xFFC9D0D7,
            0xFF8C6830, 0xFFFFFFFF, 0xFFF0E2C8, 0xFF2C1E06)
        else surfaces(0xFFD9B57A.toInt(), true, hc, 0xFF14181C, 0xFF1C2127,
            longArrayOf(0xFF171B20, 0xFF1F252B, 0xFF232930, 0xFF283038, 0xFF2E3640), 0xFFE6EAEE, 0xFF9AA5B1, 0xFF36404A,
            0xFFD9B57A, 0xFF2C1E06, 0xFF4E3B1A, 0xFFF0E2C8)
    },
    type = { base -> base.copy(
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.3.sp),
    ) },
)

internal val LINEN_SHEET = SheetLook(
    corner = 18f, line = 0.dp,
    lineColor = { s, _ -> s.outlineVariant },
    shadow = SheetShadow.SOFT, shadowSize = 12.dp, topLight = false, alwaysDark = false,
    scheme = { dark, hc ->
        if (!dark) surfaces(0xFF5E7A63.toInt(), false, hc, 0xFFEDE8E1, 0xFFF8F5F0,
            longArrayOf(0xFFFCFAF7, 0xFFF5F1EB, 0xFFF1ECE5, 0xFFECE6DE, 0xFFE6DFD5), 0xFF2A2724, 0xFF6B655D, 0xFFD6CEC2,
            0xFF56715B, 0xFFFFFFFF, 0xFFDCE6DA, 0xFF14231A)
        else surfaces(0xFFA9C2AC.toInt(), true, hc, 0xFF1B1A18, 0xFF24221F,
            longArrayOf(0xFF1E1D1B, 0xFF262421, 0xFF2A2825, 0xFF302D29, 0xFF36332E), 0xFFEAE5DD, 0xFFB3AC9F, 0xFF46423B,
            0xFFA9C2AC, 0xFF14231A, 0xFF34483A, 0xFFDCE6DA)
    },
    type = { base -> base.copy(
        headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Medium),
        headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Medium),
        titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Medium),
        titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium),
    ) },
)

internal val NOIR_SHEET = SheetLook(
    corner = 14f, line = 0.75.dp,
    lineColor = { s, _ -> s.outlineVariant },
    shadow = SheetShadow.SOFT, shadowSize = 8.dp, topLight = true, alwaysDark = true,
    scheme = { _, hc ->
        surfaces(0xFFE0A84A.toInt(), true, hc, 0xFF0F0F10, 0xFF19191B,
            longArrayOf(0xFF141416, 0xFF1C1C1E, 0xFF202022, 0xFF252527, 0xFF2C2C2F), 0xFFF2F0EC, 0xFFA3A19C, 0xFF333336,
            0xFFE0A84A, 0xFF1A1204, 0xFF4A3612, 0xFFFBE3B8)
    },
    type = { base -> base.copy(
        headlineLarge = base.headlineLarge.copy(fontFamily = CONDENSED, fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp),
        headlineMedium = base.headlineMedium.copy(fontFamily = CONDENSED, fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp),
        headlineSmall = base.headlineSmall.copy(fontFamily = CONDENSED, fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.copy(fontFamily = CONDENSED, fontWeight = FontWeight.Bold, letterSpacing = 0.2.sp),
        titleMedium = base.titleMedium.copy(fontFamily = CONDENSED, fontWeight = FontWeight.Bold),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp),
    ) },
)

/** The shadow a sheet of [look] casts on [shape], on its own: hard and set off, soft and low, or none. */
@Composable
internal fun Modifier.sheetShadow(look: SheetLook, shape: Shape): Modifier {
    if (!LocalSkinSettings.current.shadows) return this
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    return when (look.shadow) {
        SheetShadow.NONE -> this
        SheetShadow.HARD -> {
            val shade = if (dark) Color.Black.copy(alpha = 0.7f) else scheme.onSurface.copy(alpha = 0.9f)
            this.drawBehind {
                val off = look.shadowSize.toPx()
                val outline = shape.createOutline(size, layoutDirection, this)
                translate(off, off) { drawOutline(outline, shade) }
            }
        }
        // Low and wide, never a dark smudge: a sheet resting on the desk.
        SheetShadow.SOFT -> this.shadow(look.shadowSize, shape, clip = false,
            ambientColor = Color.Black.copy(alpha = if (dark) 0.5f else 0.10f),
            spotColor = Color.Black.copy(alpha = if (dark) 0.6f else 0.16f))
    }
}

/** A sheet of [look] on [shape]: its shadow (when [shadow]), the [fill], its top light and its outline. */
@Composable
internal fun Modifier.sheet(look: SheetLook, shape: Shape, fill: Color, shadow: Boolean = true): Modifier {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val line = look.lineColor(scheme, dark)
    val lip = Color.White.copy(alpha = if (dark) 0.09f else 0.75f)
    return this
        .then(if (shadow) Modifier.sheetShadow(look, shape) else Modifier)
        .clip(shape)
        .background(fill)
        .then(if (look.topLight) Modifier.drawWithContent {
            drawContent()
            // The upper half of the outline, lighter: light along the lip of the sheet.
            val outline = shape.createOutline(size, layoutDirection, this)
            clipRect(bottom = size.height * 0.5f) {
                translate(0f, 1.dp.toPx()) { drawOutline(outline, lip, style = Stroke(1.dp.toPx())) }
            }
        } else Modifier)
        .then(if (look.line > 0.dp) Modifier.border(look.line, line, shape) else Modifier)
}

/** Only the outline (or nothing, for a look without one), for a surface that paints itself: a dialog. */
@Composable
internal fun sheetEdge(look: SheetLook, shape: Shape): Modifier {
    if (look.line <= 0.dp) return Modifier
    val scheme = MaterialTheme.colorScheme
    return Modifier.border(look.line, look.lineColor(scheme, scheme.surface.luminance() < 0.5f), shape)
}

/** A sheet's colours drawn small for the look picker: shadow, body, top light and outline as the look has them. */
internal fun sheetPreviewColors(look: SheetLook): Triple<Color, Color, Color> {
    val s = look.schemeFor(false, false)
    return Triple(s.surface, look.lineColor(s, look.alwaysDark), s.primary)
}
