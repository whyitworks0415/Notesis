package com.notesis

import android.content.Context
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The accents the iOS look offers: iOS system colours, each the shade that
 * still reads as text on white in the light and the plain dark system colour
 * in the dark. The values, the greys below and the continuous corner were
 * taken from Mornye's theme (see OpenSourceLicenses.kt). [APP] follows the
 * app's own accent.
 */
enum class IosAccent(val label: String, val light: Int, val dark: Int) {
    RED("Red", 0xFFCC2E33.toInt(), 0xFFFF453A.toInt()),
    ORANGE("Orange", 0xFFC93400.toInt(), 0xFFFF9F0A.toInt()),
    GREEN("Green", 0xFF24863D.toInt(), 0xFF30D158.toInt()),
    TEAL("Teal", 0xFF008299.toInt(), 0xFF40C8E0.toInt()),
    BLUE("Blue", 0xFF0071E3.toInt(), 0xFF0A84FF.toInt()),
    PURPLE("Purple", 0xFF8944AB.toInt(), 0xFFBF5AF2.toInt()),
    PINK("Pink", 0xFFD30F45.toInt(), 0xFFFF375F.toInt()),
    APP("App accent", 0, 0),
    ;

    /** The colour in the light or dark, or [appAccent] for [APP]. */
    fun argb(dark: Boolean, appAccent: Int): Int = when (this) {
        APP -> appAccent
        else -> if (dark) this.dark else light
    }

    companion object {
        fun fromName(name: String?): IosAccent = entries.firstOrNull { it.name == name } ?: BLUE
    }
}

/** Whether the iOS look's corners ease out of the edge rather than turn on a circle. */
internal val SkinSettings.smoothCorners: Boolean get() = ios.smoothCorners

/** iOS grouped colours. */
private val GROUPED_LIGHT = Color(0xFFF2F2F7)
private val GROUPED_DARK = Color(0xFF1C1C1E)
private val ELEVATED_DARK = Color(0xFF2C2C2E)
private val SECONDARY_DARK = Color(0xFF98989F)

/**
 * The iOS look's theme: its accent as the primary, and iOS's grouped
 * colours for the surfaces - white and #F2F2F7 in the light, black, #1C1C1E
 * and #2C2C2E in the dark - over [base], which carries the rest.
 */
internal fun iosGroupedScheme(base: ColorScheme, accentArgb: Int, dark: Boolean): ColorScheme {
    val accent = Color(accentArgb).copy(alpha = 1f)
    val foreground = if (dark) Color.White else Color.Black
    val surface = if (dark) Color.Black else Color.White
    val grouped = if (dark) GROUPED_DARK else GROUPED_LIGHT
    val secondary = if (dark) SECONDARY_DARK else Color(0xFF6C6C70)
    return base.copy(
        primary = accent,
        onPrimary = if (accent.luminance() < 0.179f) Color.White else Color.Black,
        primaryContainer = grouped,
        onPrimaryContainer = accent,
        secondary = accent,
        onSecondary = Color.White,
        secondaryContainer = grouped,
        onSecondaryContainer = foreground,
        background = grouped,
        onBackground = foreground,
        surface = surface,
        onSurface = foreground,
        surfaceContainerLowest = surface,
        surfaceContainerLow = grouped,
        surfaceContainer = grouped,
        surfaceContainerHigh = if (dark) ELEVATED_DARK else grouped,
        surfaceContainerHighest = if (dark) Color(0xFF3A3A3C) else Color(0xFFE5E5EA),
        onSurfaceVariant = secondary,
        outline = secondary,
        outlineVariant = if (dark) Color(0xFF38383A) else Color(0xFFC6C6C8),
        surfaceTint = Color.Transparent,
    )
}


/**
 * The colours a look is drawn in, before [skinColors] inks and glazes them:
 * a sheet's own; for iOS its greys with the accent chosen for it; for the rest the wallpaper's or the app accent's.
 */
internal fun lookScheme(context: Context?, skin: Skin, look: SkinSettings): ColorScheme {
    val dark = look.themeMode == AppThemeMode.DARK
    skin.sheet?.let { return it.schemeFor(dark, look.highContrast) }
    if (skin != Skin.LIQUID_GLASS) return lookScheme(context, look)
    val accent = look.ios.accent.argb(dark, look.accent)
    val scheme = iosChromeScheme(iosGroupedScheme(schemeFrom(accent, look.highContrast, dark), accent, dark), dark)
    return if (look.amoled && dark) amoledScheme(scheme) else scheme
}

/**
 * [shape] with continuous corners, where it is a rounded rectangle;
 * anything else - a circle drawn as a path, a custom outline - as it is.
 */
internal fun continuousCorners(shape: Shape): Shape =
    if (shape is CornerBasedShape && shape !is ContinuousCornerShape) ContinuousCornerShape(shape.topStart) else shape

/**
 * A squircle, the outline the glass and lens share: each corner an
 * L^n superellipse that reaches 1.528 times the radius along the edges and
 * passes through the same 45° point a circle of that radius would, so the
 * curve leaves the edge with no step in its curvature. As liquid_glass_easy
 * 5.1.0 (MIT) draws it with full smoothing.
 *
 * A [CornerBasedShape], so the lens, which reads the corners of one, bends
 * along the corner rather than treating the pane as square. One radius for
 * all four corners, [corner]'s; a capsule's 50% stays a capsule.
 */
internal class ContinuousCornerShape(corner: CornerSize) : CornerBasedShape(corner, corner, corner, corner) {
    override fun createOutline(
        size: Size,
        topStart: Float,
        topEnd: Float,
        bottomEnd: Float,
        bottomStart: Float,
        layoutDirection: LayoutDirection,
    ): Outline {
        // One draw of a pane asks for its outline several times - its clip,
        // its backdrop, its rim, its shadow - and every call worked out up to
        // 320 points with a power each. The last one is kept for its size.
        val cached = last
        if (cached != null && lastW == size.width && lastH == size.height && lastR == topStart) return cached
        return buildOutline(size, topStart).also { last = it; lastW = size.width; lastH = size.height; lastR = topStart }
    }

    private var last: Outline? = null
    private var lastW = Float.NaN
    private var lastH = Float.NaN
    private var lastR = Float.NaN

    private fun buildOutline(size: Size, topStart: Float): Outline {
        val w = size.width
        val h = size.height
        val maxCorner = minOf(w, h) / 2f
        val rr = minOf(topStart, maxCorner)
        if (!(rr >= 0.5f) || !(w > 0f) || !(h > 0f)) {
            return Outline.Rectangle(androidx.compose.ui.geometry.Rect(0f, 0f, w, h))
        }
        // When the corner reaches half the short side (circles, pills, toolbars),
        // zone == rr and the L^n exponent is 2.0: an exact rounded rectangle that
        // Skia renders natively on the GPU without polygon tessellation.
        val zone = squircleReach(rr, w, h)
        if (squircleUsesRoundedOutline(rr, w, h)) {
            return Outline.Rounded(
                androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, androidx.compose.ui.geometry.CornerRadius(rr, rr)),
            )
        }
        // Two cubic Beziers per corner (8 cubics total instead of 100-324 line segments),
        // matching the L^n superellipse at 0, 22.5, 45, 67.5 and 90 degrees with exact tangents.
        val inv = 2.0 / squircleExponent(rr, zone)
        val m = 0.5.pow(inv / 2.0).toFloat()
        val uq = cos(PI / 8.0).pow(inv).toFloat()
        val vq = sin(PI / 8.0).pow(inv).toFloat()
        val k2 = (8f * uq - 4f - 4f * m) / 3f
        val k1 = (8f * vq - 4f * m + 3f * k2) / 3f
        val z = zone
        val path = Path()
        // Top-left corner: (0, z) -> (z*(1-m), z*(1-m)) -> (z, 0)
        path.moveTo(0f, z)
        path.cubicTo(0f, z * (1f - k1), z * (1f - (m + k2)), z * (1f - (m - k2)), z * (1f - m), z * (1f - m))
        path.cubicTo(z * (1f - (m - k2)), z * (1f - (m + k2)), z * (1f - k1), 0f, z, 0f)
        // Top edge + top-right corner
        path.lineTo(w - z, 0f)
        path.cubicTo(w - z * (1f - k1), 0f, w - z * (1f - (m - k2)), z * (1f - (m + k2)), w - z * (1f - m), z * (1f - m))
        path.cubicTo(w - z * (1f - (m + k2)), z * (1f - (m - k2)), w, z * (1f - k1), w, z)
        // Right edge + bottom-right corner
        path.lineTo(w, h - z)
        path.cubicTo(w, h - z * (1f - k1), w - z * (1f - (m + k2)), h - z * (1f - (m - k2)), w - z * (1f - m), h - z * (1f - m))
        path.cubicTo(w - z * (1f - (m - k2)), h - z * (1f - (m + k2)), w - z * (1f - k1), h, w - z, h)
        // Bottom edge + bottom-left corner
        path.lineTo(z, h)
        path.cubicTo(z * (1f - k1), h, z * (1f - (m - k2)), h - z * (1f - (m + k2)), z * (1f - m), h - z * (1f - m))
        path.cubicTo(z * (1f - (m + k2)), h - z * (1f - (m - k2)), 0f, h - z * (1f - k1), 0f, h - z)
        path.close()
        return Outline.Generic(path)
    }

    override fun copy(topStart: CornerSize, topEnd: CornerSize, bottomEnd: CornerSize, bottomStart: CornerSize): CornerBasedShape =
        ContinuousCornerShape(topStart)

    override fun equals(other: Any?): Boolean = other is ContinuousCornerShape && other.topStart == topStart
    override fun hashCode(): Int = topStart.hashCode() * 31 + 7
}

/** How far a corner reaches along its edges for radius [r]: 1.528 r, held to half the short side. */
internal fun squircleReach(r: Float, width: Float, height: Float): Float =
    minOf(r * (1f + 0.528f), minOf(width, height) / 2f)

/** True when a squircle corner collapses to an exact circular arc (capsules, circles), eligible for GPU RRect. */
internal fun squircleUsesRoundedOutline(r: Float, width: Float, height: Float): Boolean {
    val rr = minOf(r, minOf(width, height) / 2f)
    return rr >= 0.5f && width > 0f && height > 0f && squircleReach(rr, width, height) <= rr + 0.5f
}

/** The superellipse's exponent for radius [r] reaching [zone]: it passes through the circle's 45° point. */
internal fun squircleExponent(r: Float, zone: Float): Float {
    val base = (1.0 - 0.29289322 * (r / zone)).coerceIn(0.5, 0.999999)
    return (-1.0 / (ln(base) / ln(2.0))).toFloat()
}

/**
 * The outline of a [width] by [height] squircle of radius [r], as x, y pairs
 * round it from the top-left corner, clockwise. Each corner takes as many
 * points as keep it within a twentieth of a pixel of the true curve.
 * Below half a pixel of radius it is the rectangle's four corners.
 */
internal fun squirclePoints(width: Float, height: Float, r: Float): FloatArray {
    val maxCorner = minOf(width, height) / 2f
    val rr = minOf(r, maxCorner)
    if (!(rr >= 0.5f) || !(width > 0f) || !(height > 0f)) {
        return floatArrayOf(0f, 0f, width, 0f, width, height, 0f, height)
    }
    val zone = squircleReach(rr, width, height)
    val inv = 2.0 / squircleExponent(rr, zone)
    val steps = squircleSegments(zone) * 2
    val out = FloatArray(4 * (steps + 1) * 2)
    var k = 0
    fun corner(cx: Float, cy: Float, sx: Float, sy: Float, reversed: Boolean) {
        for (j in 0..steps) {
            val i = if (reversed) steps - j else j
            val t = (PI / 2) * i / steps
            val ox = zone * cos(t).coerceIn(0.0, 1.0).pow(inv).toFloat()
            val oy = zone * sin(t).coerceIn(0.0, 1.0).pow(inv).toFloat()
            out[k++] = cx + sx * ox
            out[k++] = cy + sy * oy
        }
    }
    corner(zone, zone, -1f, -1f, reversed = false)
    corner(width - zone, zone, 1f, -1f, reversed = true)
    corner(width - zone, height - zone, 1f, 1f, reversed = false)
    corner(zone, height - zone, -1f, 1f, reversed = true)
    return out
}

/**
 * Straight segments for a corner of [reach] pixels: the fewest that keep the
 * chords within 0.05 px of the curve (their sag is about 0.103 reach / n²),
 * between 3 and 40.
 */
internal fun squircleSegments(reach: Float): Int {
    if (!reach.isFinite() || reach <= 0f) return 3
    return kotlin.math.ceil(sqrt(0.103 * reach / 0.05)).toInt().coerceIn(3, 40)
}
