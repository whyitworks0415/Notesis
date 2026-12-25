package com.notesis

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Contrast after compositing, rather than the RGB of a translucent label. */
internal fun chromeContrast(foreground: Color, background: Color): Float {
    val ground = background.copy(alpha = 1f)
    val ink = foreground.compositeOver(ground).luminance()
    val paper = ground.luminance()
    return (maxOf(ink, paper) + 0.05f) / (minOf(ink, paper) + 0.05f)
}

/** Keep the chosen hue and move only as far towards black/white as reading requires. */
internal fun readableChrome(foreground: Color, background: Color, minimum: Float = 4.5f): Color {
    val ink = foreground.compositeOver(background.copy(alpha = 1f)).copy(alpha = 1f)
    if (chromeContrast(ink, background) >= minimum) return ink
    val end = if (chromeContrast(Color.White, background) > chromeContrast(Color.Black, background)) Color.White else Color.Black
    var low = 0f
    var high = 1f
    repeat(16) {
        val t = (low + high) / 2f
        if (chromeContrast(lerp(ink, end, t), background) >= minimum) high = t else low = t
    }
    return lerp(ink, end, high)
}

/** The ink a chosen tool wears: as it writes, but lightened on dark chrome, where black ink would be lost. */
internal fun inkOnChrome(ink: Color, scheme: ColorScheme): Color =
    if (scheme.surface.luminance() < 0.5f) readableChrome(ink, scheme.surfaceContainerHighest) else ink

/** Quiet mineral surfaces; wallpaper colours remain in the accent roles. No live effects. */
internal fun materialStudioScheme(base: ColorScheme, dark: Boolean): ColorScheme {
    // Warm paper and warm charcoal rather than blue-grey: the chrome reads
    // as the desk the page lies on, soft and never louder than the ink.
    val surfaces = if (dark) base.copy(
        background = Color(0xFF151412), surface = Color(0xFF1A1917),
        surfaceDim = Color(0xFF151412), surfaceBright = Color(0xFF3A3733),
        surfaceContainerLowest = Color(0xFF100F0E), surfaceContainerLow = Color(0xFF201F1C),
        surfaceContainer = Color(0xFF262421), surfaceContainerHigh = Color(0xFF2E2C28),
        surfaceContainerHighest = Color(0xFF3A3733),
        onSurface = Color(0xFFF1EEE8), onBackground = Color(0xFFF1EEE8),
        onSurfaceVariant = Color(0xFFC4BEB3), surfaceVariant = Color(0xFF2E2C28),
        outline = Color(0xFF948D82), outlineVariant = Color(0xFF4A4640),
    ) else base.copy(
        background = Color(0xFFF3F1EC), surface = Color(0xFFFBFAF7),
        surfaceDim = Color(0xFFE0DCD3), surfaceBright = Color.White,
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5F3EE),
        surfaceContainer = Color(0xFFEFECE6), surfaceContainerHigh = Color(0xFFE9E5DE),
        surfaceContainerHighest = Color(0xFFE2DED5),
        onSurface = Color(0xFF22201C), onBackground = Color(0xFF22201C),
        onSurfaceVariant = Color(0xFF5E5950), surfaceVariant = Color(0xFFE9E5DE),
        outline = Color(0xFF7A7469), outlineVariant = Color(0xFFD3CEC4),
    )
    return readableScheme(surfaces)
}

/** All action pairs and ordinary text must also work on the highest raised surface. */
internal fun readableScheme(base: ColorScheme): ColorScheme {
    val raised = base.surfaceContainerHighest.copy(alpha = 1f)
    // A little headroom for state layers and the translucent popup window.
    val primary = readableChrome(base.primary, raised, 5.5f)
    val secondary = readableChrome(base.secondary, raised, 5.5f)
    val tertiary = readableChrome(base.tertiary, raised, 5.5f)
    val error = readableChrome(base.error, raised, 5.5f)
    return base.copy(
        primary = primary, onPrimary = readableChrome(base.onPrimary, primary),
        secondary = secondary, onSecondary = readableChrome(base.onSecondary, secondary),
        tertiary = tertiary, onTertiary = readableChrome(base.onTertiary, tertiary),
        error = error, onError = readableChrome(base.onError, error),
        onPrimaryContainer = readableChrome(base.onPrimaryContainer, base.primaryContainer),
        onSecondaryContainer = readableChrome(base.onSecondaryContainer, base.secondaryContainer),
        onTertiaryContainer = readableChrome(base.onTertiaryContainer, base.tertiaryContainer),
        onErrorContainer = readableChrome(base.onErrorContainer, base.errorContainer),
        onSurface = readableChrome(base.onSurface, raised),
        onBackground = readableChrome(base.onBackground, base.background),
        onSurfaceVariant = readableChrome(base.onSurfaceVariant, raised),
    )
}


/** Separate black, grouped charcoal and raised graphite, with opaque secondary ink: the iOS look in the dark. */
internal fun iosChromeScheme(base: ColorScheme, dark: Boolean): ColorScheme = readableScheme(
    if (!dark) base else base.copy(
        background = Color(0xFF101114), surface = Color(0xFF101114),
        surfaceDim = Color(0xFF101114), surfaceBright = Color(0xFF33353D),
        surfaceContainerLowest = Color(0xFF090A0D), surfaceContainerLow = Color(0xFF191A20),
        surfaceContainer = Color(0xFF1E1F26), surfaceContainerHigh = Color(0xFF272930),
        surfaceContainerHighest = Color(0xFF33353D), surfaceVariant = Color(0xFF272930),
        onSurface = Color(0xFFF5F5F7), onBackground = Color(0xFFF5F5F7),
        onSurfaceVariant = Color(0xFFB9BAC4), outline = Color(0xFF92949F),
        outlineVariant = Color(0xFF454751),
    ),
)

/** A dark reading floor, including over white paper; rim and refraction stay independent. */
internal fun iosDarkReadingMaterial(panel: Boolean, amount: Float = 1f, bodyOpacity: Float = 0f): Color {
    val floor = if (panel) 0.92f else 0.84f
    return Color(0xFF15161B).copy(alpha =
        (floor + (1f - floor) * bodyOpacity.coerceIn(0f, 1f)) * amount.coerceIn(0f, 1f))
}

/**
 * [body], a dark theme's glass, with as much of [ground] laid over it as [ink]
 * needs to read when white paper is behind the pane - and no more, so the page
 * still shows through. A note's paper stays white in a dark theme, so glass
 * that is nearly clear puts light words on it. A body that already reads, or
 * is more solid than that by choice, is kept as it is.
 */
internal fun darkGlassBody(body: Color, ground: Color, ink: Color, minimum: Float = DARK_GLASS_CONTRAST): Color {
    val solid = ground.copy(alpha = 1f)
    fun coated(coat: Float) = if (coat <= 0f) body else solid.copy(alpha = coat).compositeOver(body)
    fun reads(coat: Float) = chromeContrast(ink, coated(coat).compositeOver(Color.White)) >= minimum
    if (reads(0f)) return body
    var low = 0f
    var high = 1f
    repeat(12) {
        val middle = (low + high) / 2f
        if (reads(middle)) high = middle else low = middle
    }
    return coated(high)
}

/** A little over the 4.5 that reading takes, for the light the glass catches on top. */
private const val DARK_GLASS_CONTRAST = 5f

internal fun chromeTypography(): Typography = Typography().let { base -> base.copy(
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
) }
