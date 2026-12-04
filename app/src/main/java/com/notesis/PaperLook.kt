package com.notesis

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Paper: a look of another kind from the other three. Where they are soft
 * surfaces (tonal, frosted or bent), this is ink on paper: flat warm sheets
 * with a pen-drawn outline and a hard shadow set off to the lower right, small
 * corners, a serif voice for titles and a terracotta accent. Solid, like
 * Material, so it costs nothing while the pen writes.
 */

/** The corners of a sheet: small, as a card cut from paper. */
internal const val PAPER_CORNER = 6f

/** How far a sheet's hard shadow stands off, down and to the right. */
internal val PAPER_SHADOW: Dp = 3.dp

/** The outline drawn round every sheet, as with a pen. */
internal val PAPER_LINE: Dp = 1.5.dp

private const val PAPER_ACCENT = 0xFFC24E2C.toInt()
private const val PAPER_ACCENT_DARK = 0xFFF08A62.toInt()

/** Paper's colours: warm sheets, ink for text and lines, terracotta where something is chosen. */
internal fun paperScheme(dark: Boolean, highContrast: Boolean): ColorScheme {
    val base = schemeFrom(if (dark) PAPER_ACCENT_DARK else PAPER_ACCENT, highContrast, dark)
    return if (!dark) base.copy(
        primary = Color(PAPER_ACCENT), onPrimary = Color.White,
        primaryContainer = Color(0xFFF6D9CC), onPrimaryContainer = Color(0xFF3A1206),
        secondary = Color(0xFF3F5A4C), onSecondary = Color.White,
        secondaryContainer = Color(0xFFDCE7DD), onSecondaryContainer = Color(0xFF102018),
        background = Color(0xFFEFE9DD), onBackground = Color(0xFF1D1A16),
        surface = Color(0xFFFBF8F1), onSurface = Color(0xFF1D1A16),
        surfaceVariant = Color(0xFFEDE5D6), onSurfaceVariant = if (highContrast) Color(0xFF1D1A16) else Color(0xFF4C463C),
        surfaceContainerLowest = Color(0xFFFFFDF8), surfaceContainerLow = Color(0xFFF8F4EA),
        surfaceContainer = Color(0xFFF5F0E4), surfaceContainerHigh = Color(0xFFF1EBDD),
        surfaceContainerHighest = Color(0xFFEBE3D2),
        outline = Color(0xFF1D1A16), outlineVariant = Color(0xFFBDB29C),
    ) else base.copy(
        primary = Color(PAPER_ACCENT_DARK), onPrimary = Color(0xFF2A0E04),
        primaryContainer = Color(0xFF6B2A15), onPrimaryContainer = Color(0xFFFFDBCD),
        secondary = Color(0xFFA9C8B5), onSecondary = Color(0xFF102018),
        background = Color(0xFF191714), onBackground = Color(0xFFEDE6D8),
        surface = Color(0xFF22201C), onSurface = Color(0xFFEDE6D8),
        surfaceVariant = Color(0xFF2E2B25), onSurfaceVariant = if (highContrast) Color(0xFFEDE6D8) else Color(0xFFC9C0AE),
        surfaceContainerLowest = Color(0xFF151310), surfaceContainerLow = Color(0xFF1F1D19),
        surfaceContainer = Color(0xFF25221E), surfaceContainerHigh = Color(0xFF2B2823),
        surfaceContainerHighest = Color(0xFF322E28),
        outline = Color(0xFFEDE6D8), outlineVariant = Color(0xFF5A5246),
    )
}

/** Titles in a serif, as a printed page's headings; the rest stays the plain face, for small labels. */
internal fun paperTypography(base: Typography): Typography {
    val serif = FontFamily.Serif
    return base.copy(
        displayLarge = base.displayLarge.copy(fontFamily = serif),
        displayMedium = base.displayMedium.copy(fontFamily = serif),
        displaySmall = base.displaySmall.copy(fontFamily = serif),
        headlineLarge = base.headlineLarge.copy(fontFamily = serif, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
        headlineMedium = base.headlineMedium.copy(fontFamily = serif, fontWeight = FontWeight.Bold),
        headlineSmall = base.headlineSmall.copy(fontFamily = serif, fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.copy(fontFamily = serif, fontWeight = FontWeight.Bold),
        titleMedium = base.titleMedium.copy(fontFamily = serif, fontWeight = FontWeight.Bold),
        titleSmall = base.titleSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
        labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
    )
}

/** Paper's corners for Material's own components: dialogs, menus and cards cut square-ish. */
internal val PAPER_SHAPES = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(PAPER_CORNER.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(10.dp),
)

/**
 * A sheet of paper on [shape]: the hard shadow (when shadows are on), the
 * [fill], then the ink outline. The shadow is drawn behind and outside the
 * sheet, so nothing under it is lost and no blur is worked out for it.
 */
@Composable
internal fun Modifier.paperSheet(shape: Shape, fill: Color, shadow: Boolean = true): Modifier {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val line = if (dark) scheme.onSurface.copy(alpha = 0.75f) else scheme.onSurface
    val shade = if (dark) Color.Black.copy(alpha = 0.7f) else scheme.onSurface.copy(alpha = 0.9f)
    val withShadow = shadow && LocalSkinSettings.current.shadows
    return this
        .then(if (withShadow) Modifier.drawBehind {
            val off = PAPER_SHADOW.toPx()
            val outline = shape.createOutline(size, layoutDirection, this)
            translate(off, off) { drawOutline(outline, shade) }
        } else Modifier)
        .clip(shape)
        .background(fill)
        .border(PAPER_LINE, line, shape)
}

/** Only the outline, for a surface that paints itself (a dialog). */
@Composable
internal fun paperEdge(shape: Shape): Modifier {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    return Modifier.border(PAPER_LINE, if (dark) scheme.onSurface.copy(alpha = 0.75f) else scheme.onSurface, shape)
}
