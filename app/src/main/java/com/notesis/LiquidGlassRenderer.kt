package com.notesis

import android.content.Context
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorFilter
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Ported continuous outline; the path and the upstream shader share a curve. */
internal fun liquidGlassPath(size: Size, radius: Float): Path {
    if (size.width <= 0f || size.height <= 0f) return Path()
    val w = size.width; val h = size.height
    val r = radius.coerceIn(0f, minOf(w, h) / 2)
    if (r < 0.5f) return Path().apply { addRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size)) }
    fun shoulder(half: Float): Double {
        val t = ((half - r) / r).coerceIn(0f, 1f).toDouble()
        return minOf(0.2893 * t.pow(0.6), t)
    }
    val sx = shoulder(w / 2); val sy = shoulder(h / 2)
    val rx = r * (1 + sx); val ry = r * (1 + sy)
    val nx = 2 / (2 + 0.7198 * sx / 0.2893)
    val ny = 2 / (2 + 0.7198 * sy / 0.2893)
    val steps = ceil(sqrt(0.103 * maxOf(rx, ry) / 0.05)).toInt().coerceIn(3, 40) * 2
    return Path().apply {
        var first = true
        listOf(Triple(-1, -1, true), Triple(1, -1, false), Triple(1, 1, true), Triple(-1, 1, false))
            .forEach { (xSign, ySign, forward) ->
                for (i in 0..steps) {
                    val t = i.toDouble() / steps
                    val angle = (if (forward) t else 1 - t) * PI / 2
                    val x = (w / 2 + xSign * (w / 2 - rx + rx * cos(angle).coerceIn(0.0, 1.0).pow(nx))).toFloat()
                    val y = (h / 2 + ySign * (h / 2 - ry + ry * sin(angle).coerceIn(0.0, 1.0).pow(ny))).toFloat()
                    if (first) { moveTo(x, y); first = false } else lineTo(x, y)
                }
            }
        close()
    }
}

/** A plain round rectangle as a path, the outline [LiquidGlassLensFrame.continuous] = false draws. */
internal fun roundRectPath(size: Size, radius: Float): Path {
    if (size.width <= 0f || size.height <= 0f) return Path()
    val r = radius.coerceIn(0f, minOf(size.width, size.height) / 2)
    return Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height,
            androidx.compose.ui.geometry.CornerRadius(r)))
    }
}

internal class LiquidGlassShape(internal val radius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val r = with(density) { radius.toPx() }.coerceIn(0f, minOf(size.width, size.height) / 2f)
        if (squircleUsesRoundedOutline(r, size.width, size.height)) {
            return Outline.Rounded(
                androidx.compose.ui.geometry.RoundRect(
                    0f, 0f, size.width, size.height,
                    androidx.compose.ui.geometry.CornerRadius(r, r),
                ),
            )
        }
        return Outline.Generic(liquidGlassPath(size, r))
    }
}

internal data class LiquidGlassLensFrame(
    val center: Offset,
    val size: Size,
    val radius: Float,
    val scale: Offset = Offset(1f, 1f),
    val progress: Float = 1f,
    val presence: Float = 1f,
    val fill: Color = Color.Transparent,
    val distortion: Float = 0.04f,
    val band: Float = 12f,
    val dispersion: Float = 0.002f,
    val borderWidth: Float = 0.5f,
    /**
     * The continuous curve the upstream lens was drawn with, or false for a
     * plain round corner. The toolbar and its popups are round rectangles in
     * every skin - Backdrop's lens takes no other outline - so a lens over
     * them takes the same corner, or it would land as a different shape from
     * the pill it grows out of.
     */
    val continuous: Boolean = true,
)

/** Shared on the UI thread. Each bar still owns the effect with its own uniforms. */
private var selectionProgram: Any? = null
private var selectionProgramAttempted = false

internal fun prewarmSelectionLens(context: Context) {
    if (Build.VERSION.SDK_INT >= 33) selectionLensProgram(context)
}

@RequiresApi(33)
private fun selectionLensProgram(context: Context): RuntimeShader? {
    if (!selectionProgramAttempted) {
        selectionProgramAttempted = true
        selectionProgram = runCatching {
            val source = context.assets.open("liquidglass/liquid_glass.agsl").bufferedReader().use { it.readText() }
            RuntimeShader(source).apply {
                setFloatUniform("u_diagonalFlip", 0f)
                setFloatUniform("u_borderSoftness", 0f)
                setFloatUniform("u_borderColor", 0f, 0f, 0f, 0f)
                setFloatUniform("u_borderAlpha", 1f)
                setFloatUniform("u_lightIntensity", 1f)
                setFloatUniform("u_lightColor", 1f, 1f, 1f, 178f / 255)
                setFloatUniform("u_shadowColor", 0f, 0f, 0f, 0f)
                setFloatUniform("u_lightDirection", 0f)
                setFloatUniform("u_packB", 0f, 0f, 1f, 1f)
                setFloatUniform("u_packC", 0f, 1f, 0f, 1f)
                setFloatUniform("u_lightSpread", 0.5f)
                setFloatUniform("u_imageOffset", 0f, 0f)
                setFloatUniform("u_honorBackdropAlpha", 1f)
                setFloatUniform("u_xformRow", 1f, 0f, 0f, 1f)
                setFloatUniform("u_xformOff", 0f, 0f)
            }
        }.getOrNull()
    }
    return selectionProgram as? RuntimeShader
}

/** Uniform packing follows packLiquidGlassUniforms, with pixel-space sampling. */
@RequiresApi(33)
private class LiquidGlassShader(private val shader: RuntimeShader) {
    // Android RenderEffect snapshots the RuntimeShader's uniforms. Reusing an
    // effect after mutating the shader silently keeps the previous optics.
    lateinit var effect: androidx.compose.ui.graphics.RenderEffect; private set
    private var previousFrame: LiquidGlassLensFrame? = null
    private var previousResolution = Size.Zero
    private var previousDensity = 0f
    fun update(resolution: Size, frame: LiquidGlassLensFrame, density: Float) {
        if (frame == previousFrame && resolution == previousResolution && density == previousDensity) return
        val p = frame.progress.coerceIn(0f, 1f)
        val presence = frame.presence.coerceIn(0f, 1f)
        val rim = ((presence - 0.45f) / 0.55f).coerceIn(0f, 1f)
        shader.setFloatUniform("u_resolution", resolution.width, resolution.height)
        shader.setFloatUniform("u_touch", frame.center.x - frame.size.width / 2, frame.center.y - frame.size.height / 2)
        shader.setFloatUniform("u_lensGeom", frame.size.width, frame.size.height, frame.radius,
            if (frame.continuous) 2f else 0f)
        shader.setFloatUniform("u_warp", 1f, frame.distortion * p, frame.band * density * p * presence / frame.scale.x, 0f)
        shader.setFloatUniform("u_borderWidth", frame.borderWidth * 2 * density * p * rim)
        shader.setFloatUniform("u_lensColor", frame.fill.red, frame.fill.green, frame.fill.blue, frame.fill.alpha * (1 - p))
        shader.setFloatUniform("u_packA", 0f, frame.dispersion * p, 1f, 0f)
        shader.setFloatUniform("u_imageSize", resolution.width, resolution.height)
        shader.setFloatUniform("u_shapeAaPx", density)
        shader.setFloatUniform("u_shapeScale", frame.scale.x, frame.scale.y)
        effect = RenderEffect.createRuntimeShaderEffect(shader, "u_texture_input").asComposeRenderEffect()
        previousFrame = frame
        previousResolution = resolution
        previousDensity = density
    }
}

@Composable
internal fun Modifier.liquidGlassLens(enabled: Boolean, active: () -> Boolean = { true },
    frame: (Size, Float) -> LiquidGlassLensFrame): Modifier {
    if (Build.VERSION.SDK_INT < 33) return this
    val context = LocalContext.current
    // A settled bar draws no capture/effect, but retains its compiled program
    // for the next gesture. Reduced effects never initialize this lazy value.
    val compiled = remember(context) { lazy { selectionLensProgram(context)?.let(::LiquidGlassShader) } }
    if (!enabled) return this
    val capture = rememberGraphicsLayer()
    return drawWithContent {
        if (size.width <= 0f || size.height <= 0f || !active()) { drawContent(); return@drawWithContent }
        val shader = compiled.value ?: run { drawContent(); return@drawWithContent }
        shader.update(size, frame(size, density), density)
        capture.renderEffect = shader.effect
        capture.record { this@drawWithContent.drawContent() }
        drawLayer(capture)
    }
}

/** MornyeGlassSurface + MornyeGlassRim from SpotiFLAC, with its tint/blur rules. */
@Composable
internal fun Modifier.liquidGlassSurface(
    paneShape: Shape,
    settings: SkinSettings,
    navigation: Boolean = false,
    elevation: Dp = 3.dp,
    rim: Boolean = true,
    fullResolution: Boolean = false,
): Modifier {
    // Mornye's continuous corners whether or not the lens can run, so its
    // panes keep one outline when the effects are off.
    val shape = if (settings.smoothCorners && LocalSkin.current == Skin.LIQUID_GLASS) mornyeSquircle(paneShape) else paneShape
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val backdrop = LocalLiquidGlassBackdrop.current
    val clarity = settings.liquidGlassClarity.coerceIn(0f, 1f)
    val lensAllowed = rememberLiquidGlassEffectsAllowed() && !settings.highContrast && backdrop != null
    // Another recipe draws the whole pane its own way, rim and shadow included.
    if (lensAllowed && settings.liquidStyle != LiquidStyle.NOTESIS) {
        return styledLiquidGlass(settings.liquidStyle, settings, shape, backdrop!!, panel = !navigation, dark = dark,
            shadows = settings.shadows && elevation > 0.dp, rim = rim, fullResolution = fullResolution)
    }
    val useBlur = lensAllowed && clarity > 0
    val sigma = when {
        clarity <= 0.25f -> 4f
        clarity <= 0.50f -> 8f
        clarity <= 0.75f -> 12f
        else -> 18f
    } * (settings.blur / 20f)
    val baseOpacity = if (navigation) { if (dark) 0.44f else 0.54f } else { if (dark) 0.60f else 0.70f }
    // Clearer than the first three quarters, the body itself thins too - down
    // to under half at full clarity - so the page shows through as it does
    // through real glass, not just through a lighter wash over a solid one.
    val thinning = if (useBlur) 1f - ((clarity - 0.75f) / 0.25f).coerceIn(0f, 1f) * 0.55f else 1f
    val baseTint = scheme.surfaceContainerHigh.copy(alpha = baseOpacity * thinning * if (dark) 0.82f else 0.88f)
    val tint = if (useBlur) scheme.surfaceContainerHigh.copy(alpha = 1 - clarity).compositeOver(baseTint)
        else scheme.surfaceContainerHigh
    val dimFilter = remember {
        ColorMatrixColorFilter(floatArrayOf(
            0.92559f, -0.25032f, -0.02527f, 0f, 0f,
            -0.07441f, 0.74968f, -0.02527f, 0f, 0f,
            -0.07441f, -0.25032f, 0.97473f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        ))
    }
    // The rim and sheen, measured against the edge as it was first drawn.
    val reflectionLevel = settings.reflection.coerceIn(0f, 1f)
    val shine = reflectionLevel / SkinSettings.LEGACY_REFLECTION
    // Round the glass, never under it (see [glassShadow]), and only where shadows are on.
    var result = if (useBlur) this.trackGlassChromeBounds() else this
    if (settings.shadows) result = result.glassShadow(shape, elevation, dark)
    result = if (useBlur) result.drawBackdrop(backdrop!!, shape = { shape }, effects = {
        blur(labBlurDp(sigma, LabPerformance.efficientNow) * density)
        if (dark) colorFilter(dimFilter)
    }, highlight = null, shadow = null, onDrawSurface = { drawRect(tint) })
    else result.background(tint, shape)
    if (rim) result = result.drawWithCache {
        val contactInset = 0.25f * density
        val contactStroke = Stroke(0.5f * density)
        val contactOutline = if (size.width > contactInset * 2 && size.height > contactInset * 2) {
            shape.createOutline(Size(size.width - contactInset * 2, size.height - contactInset * 2), layoutDirection, this)
        } else null
        val contactBrush = androidx.compose.ui.graphics.SolidColor(Color.Black.copy(alpha = if (useBlur) 0.10f else 0.22f))
        val litInset = 0.8f * density
        val litStroke = Stroke((0.6f + 0.6f * reflectionLevel) * density)
        val litOutline = if (useBlur && shine > 0f && size.width > litInset * 2 && size.height > litInset * 2) {
            shape.createOutline(Size(size.width - litInset * 2, size.height - litInset * 2), layoutDirection, this)
        } else null
        val litBrush = if (litOutline != null) glassRimBrush((0.40f * shine).coerceIn(0f, 1f), dark = dark) else null
        val sheenOutline = if (useBlur && shine > 0f && reflectionLevel > LEGACY_SHEEN_FROM) {
            shape.createOutline(size, layoutDirection, this)
        } else null
        val sheenBrush = if (sheenOutline != null) {
            val whiteTop = Color.White.copy(alpha = (0.05f * shine).coerceAtMost(0.7f))
            Brush.verticalGradient(0f to whiteTop, 0.35f to Color.Transparent, 1f to Color.Transparent)
        } else null
        onDrawWithContent {
            drawContent()
            if (contactOutline != null) {
                withTransform({ translate(contactInset, contactInset) }) {
                    when (contactOutline) {
                        is Outline.Generic -> drawPath(contactOutline.path, contactBrush, style = contactStroke)
                        is Outline.Rounded -> drawRoundRect(contactBrush,
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(contactOutline.roundRect.topLeftCornerRadius.x),
                            style = contactStroke)
                        is Outline.Rectangle -> drawRect(contactBrush, style = contactStroke)
                    }
                }
            }
            if (litOutline != null && litBrush != null) {
                withTransform({ translate(litInset, litInset) }) {
                    when (litOutline) {
                        is Outline.Generic -> drawPath(litOutline.path, litBrush, style = litStroke)
                        is Outline.Rounded -> drawRoundRect(litBrush,
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(litOutline.roundRect.topLeftCornerRadius.x),
                            style = litStroke)
                        is Outline.Rectangle -> drawRect(litBrush, style = litStroke)
                    }
                }
            }
            if (sheenOutline != null && sheenBrush != null) {
                when (sheenOutline) {
                    is Outline.Generic -> drawPath(sheenOutline.path, sheenBrush)
                    is Outline.Rounded -> drawRoundRect(sheenBrush,
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(sheenOutline.roundRect.topLeftCornerRadius.x))
                    is Outline.Rectangle -> drawRect(sheenBrush)
                }
            }
        }
    }
    return result
}

/** Past the edge it was first drawn with, the glass also takes a sheen across its top. */
private const val LEGACY_SHEEN_FROM = 0.4f
