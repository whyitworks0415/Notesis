package com.notesis

import android.os.Build
import android.graphics.RenderEffect
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.BackdropEffectScope
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * A lens drawn the way QWEA0/Liquid-Glass-Android's GlassLensRenderer draws
 * it, in one AGSL pass over the page Backdrop has already blurred: a rounded
 * rectangle's signed distance gives the bevel and its normal; the page is
 * pulled in along the normal by a profile across the bevel (inverse power,
 * or a square slope), each colour channel by a little more or less for the
 * dispersion; then the saturation curve, the tint, the dimming layer, the
 * body colour and two lobes of light along the rim.
 *
 * Shader adapted from QWEA0/Liquid-Glass-Android (MIT, Copyright (c) 2025-2026
 * pandadog): the merge with a second shape and the touch bulge are left out;
 * edge absorption, body shade and an overall opacity are added so the same
 * pass draws liquid_glass_widgets' iOS material too (see [LiquidStyle.IOS]).
 */
private const val LIQUID_LENS_AGSL = """
uniform shader content;
uniform float  margin;
uniform float2 viewSize;
uniform float4 radii;
uniform float  rimSoft;
uniform float  bevel;
uniform float  refractPx;
uniform float  falloff;
uniform float  refractDir;
uniform float2 sampleLo;
uniform float2 sampleHi;
uniform float  dispersion;
uniform float2 lightDir;
uniform float  specStrength;
uniform float  rimBandMax;
uniform float4 tintColor;
uniform float  adaptiveTint;
uniform float4 glassTint;
uniform float  dimAmount;
uniform float  satFactor;
uniform float  edgeAbsorb;
uniform float  bodyShade;
uniform float  outAlpha;
uniform float  rimEven;

float sdRoundedBox4(float2 p, float2 b, float4 r) {
    float rx = (p.x > 0.0) ? ((p.y > 0.0) ? r.z : r.y) : ((p.y > 0.0) ? r.w : r.x);
    float2 q = abs(p) - b + rx;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - rx;
}

float lensSDF(float2 p) {
    return sdRoundedBox4(p - viewSize * 0.5, viewSize * 0.5, radii);
}

half4 main(float2 coord) {
    float2 p = coord - float2(margin, margin);
    if (p.x < 0.0 || p.y < 0.0 || p.x > viewSize.x || p.y > viewSize.y) {
        return half4(0.0);
    }
    float d = lensSDF(p);
    float cov = clamp(0.5 - d / 1.5, 0.0, 1.0);
    if (cov <= 0.004) {
        return half4(0.0);
    }
    // Deeper than both the bevel and the rim's light reaches, the page is not
    // bent and no light is added: one sample and no normal give the same colour.
    float bandW = clamp(bevel * 0.3, 2.0, rimBandMax);
    bool inner = -d > max(max(bevel, 1.0), 3.0 + bandW);
    float2 n = float2(0.0, -1.0);
    if (!inner) {
        n = float2(
            lensSDF(p + float2(1.0, 0.0)) - lensSDF(p - float2(1.0, 0.0)),
            lensSDF(p + float2(0.0, 1.0)) - lensSDF(p - float2(0.0, 1.0))
        );
        float nLen = length(n);
        n = nLen > 0.0001 ? n / nLen : float2(0.0, -1.0);
    }

    float t = clamp(-d / max(bevel, 1.0), 0.0, 1.0);
    float edge = 1.0 - t;
    float slope;
    if (falloff > 0.001) {
        float gB = pow(5.0, -falloff);
        slope = (pow(1.0 + 4.0 * t, -falloff) - gB) / (1.0 - gB);
    } else {
        slope = edge * edge;
    }
    float2 offset = n * (refractDir * slope * refractPx);

    float2 cR = clamp(coord + offset * (1.0 - dispersion * slope), sampleLo, sampleHi);
    float2 cG = clamp(coord + offset, sampleLo, sampleHi);
    float2 cB = clamp(coord + offset * (1.0 + dispersion * slope), sampleLo, sampleHi);
    float3 col;
    if (inner) {
        col = content.eval(cG).rgb;
    } else if (rimSoft > 0.01 && slope > 0.001) {
        float2 sm = n * (rimSoft * slope);
        col = float3(
            (content.eval(cR).r + content.eval(clamp(cR - sm, sampleLo, sampleHi)).r + content.eval(clamp(cR + sm, sampleLo, sampleHi)).r) / 3.0,
            (content.eval(cG).g + content.eval(clamp(cG - sm, sampleLo, sampleHi)).g + content.eval(clamp(cG + sm, sampleLo, sampleHi)).g) / 3.0,
            (content.eval(cB).b + content.eval(clamp(cB - sm, sampleLo, sampleHi)).b + content.eval(clamp(cB + sm, sampleLo, sampleHi)).b) / 3.0
        );
    } else if (dispersion <= 0.0001) {
        // No colour fringing: the three channels read one place, so read it once.
        col = content.eval(cG).rgb;
    } else {
        col = float3(content.eval(cR).r, content.eval(cG).g, content.eval(cB).b);
    }

    float lum = dot(col, float3(0.2126, 0.7152, 0.0722));
    if (satFactor <= 1.0) {
        col = mix(float3(lum), col, satFactor);
    } else {
        float satNow = max(col.r, max(col.g, col.b)) - min(col.r, min(col.g, col.b));
        float room = 1.0 - smoothstep(0.2, 0.85, satNow);
        float hl = 1.0 - smoothstep(0.75, 0.98, lum);
        float amount = 1.0 + (satFactor - 1.0) * mix(0.3, 1.0, room * hl);
        col = clamp(mix(float3(lum), col, amount), float3(0.0), float3(1.0));
    }

    if (adaptiveTint > 0.5) {
        float lumT = dot(col, float3(0.2126, 0.7152, 0.0722));
        float e = smoothstep(0.35, 0.75, lumT);
        col = mix(col, float3(1.0 - e), 0.14 + 0.08 * e);
    } else {
        col = mix(col, tintColor.rgb, tintColor.a);
    }
    col = col * (1.0 - dimAmount) * (1.0 - bodyShade);
    col = col * (1.0 - edgeAbsorb * slope);

    if (glassTint.a > 0.002) {
        float lumTint = dot(col, float3(0.2126, 0.7152, 0.0722));
        float3 absorbed = col * mix(float3(1.0), glassTint.rgb, 0.85);
        float3 scattered = glassTint.rgb * (0.38 * (1.0 - lumTint));
        col = mix(col, clamp(absorbed + scattered, float3(0.0), float3(1.0)), glassTint.a);
    }

    float facing = dot(n, -lightDir);
    float lobeF = pow(max(facing, 0.0), lobePow);
    float lobeB = pow(max(-facing, 0.0), lobePow);
    float glowIn = clamp((-d - 1.0) / 2.0, 0.0, 1.0);
    float glow = glowIn * pow(clamp(1.0 - (-d - 3.0) / bandW, 0.0, 1.0), 1.5) * cov;
    float hair = clamp(1.0 - abs(d + 1.0) / 2.0, 0.0, 1.0) * cov;
    // rimEven 1 lights the whole rim alike instead of the two ends the light faces.
    float lobes = mix(lobeF + lobeB, 1.0, rimEven);
    float spec = (hair * 0.70 * lobes + glow * 0.10 * mix(lobeF, 0.5, rimEven)) * specStrength;

    col = clamp(col, float3(0.0), float3(1.0));
    // The page through the glass at [outAlpha]; the light on the rim added over it in full.
    return half4(half3(col * cov * outAlpha + float3(spec)), half(cov * outAlpha));
}
"""

/**
 * One frame's worth of the lens, in pixels. [adaptiveScale] is
 * LiquidGlassView's adaptiveLensScale: on a pane under 110 dp the bevel is
 * held to 0.3 of its short side and the bending to 0.7 of it, less again the
 * smaller it is. Without it the bending is still held to half the short side,
 * as liquid_glass_widgets holds it, so no sample comes from past the far edge.
 */
internal class LiquidLensParams(
    val cornerRadius: Float,
    val bevel: Float,
    val refract: Float,
    val falloff: Float = 0f,
    val outward: Boolean = false,
    val noFold: Boolean = false,
    val adaptiveScale: Boolean = false,
    val rimSoft: Float = 0f,
    val dispersion: Float = 0f,
    val lightX: Float = 0.866f,
    val lightY: Float = 0.5f,
    val spec: Float = 0f,
    /** 1 lights the rim evenly all the way round; 0 only where it faces the light. */
    val rimEven: Float = 0f,
    val tint: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Transparent,
    val adaptiveTint: Boolean = false,
    val glassTint: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Transparent,
    val dim: Float = 0f,
    val saturation: Float = 1f,
    val edgeAbsorb: Float = 0f,
    val bodyShade: Float = 0f,
    val opacity: Float = 1f,
)

/**
 * The lens's one program for the whole app. Backdrop keeps a shader per pane
 * and drops it when the pane goes, so every popup that opened built (compiled)
 * the program again on the main thread - twice a pane for iOS, which draws two
 * layers. An effect takes a copy of the uniforms when it is made, so one
 * shader can serve every pane; all of them are made on the main thread.
 */
// Typed loosely so nothing below Android 13 names the class.
private var sharedLensShader: Any? = null
private var sharedLensFailed = false

@androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun lensShader(): android.graphics.RuntimeShader? {
    (sharedLensShader as? android.graphics.RuntimeShader)?.let { return it }
    if (sharedLensFailed) return null
    // A shader that fails to build on some GPU leaves the page unbent rather than the app closed.
    return runCatching { android.graphics.RuntimeShader(LIQUID_LENS_AGSL) }.getOrNull()
        .also { if (it == null) sharedLensFailed = true else sharedLensShader = it }
}

/**
 * Single-pass iOS glass shader: combines the clear layer, optional inline
 * Gaussian frost blur (for small frost radii so zero offscreen blur/blend
 * targets are needed), paraxial bevel refraction, saturation, edge absorption,
 * body shade, body colour, rim shade hairline and rim specular light in one
 * GPU pass over the backdrop.
 */
private const val LIQUID_IOS_AGSL = """
uniform shader content;
uniform float  margin;
uniform float2 viewSize;
uniform float  radius;
uniform float  bevel;
uniform float  refractPx;
uniform float2 sampleLo;
uniform float2 sampleHi;
uniform float  dispersion;
uniform float2 lightDir;
uniform float  specStrength;
uniform float  rimBandMax;
uniform float  rimEven;
uniform float  rimShadeAlpha;
uniform float  rimShadeWidth;
uniform float  satFactor;
uniform float  edgeAbsorb;
uniform float  bodyShade;
uniform float4 bodyColor;
uniform float  useClear;
uniform float  frostOpacity;
uniform float  frostSigma;

float3 applyTone(float3 col, float slope) {
    float lum = dot(col, float3(0.2126, 0.7152, 0.0722));
    if (satFactor <= 1.0) {
        col = mix(float3(lum), col, satFactor);
    } else {
        float satNow = max(col.r, max(col.g, col.b)) - min(col.r, min(col.g, col.b));
        float room = 1.0 - smoothstep(0.2, 0.85, satNow);
        float hl = 1.0 - smoothstep(0.75, 0.98, lum);
        float amount = 1.0 + (satFactor - 1.0) * mix(0.3, 1.0, room * hl);
        col = clamp(mix(float3(lum), col, amount), float3(0.0), float3(1.0));
    }
    col = col * (1.0 - bodyShade) * (1.0 - edgeAbsorb * slope);
    return clamp(col, float3(0.0), float3(1.0));
}

half4 main(float2 coord) {
    float2 p = coord - float2(margin, margin);
    if (p.x < 0.0 || p.y < 0.0 || p.x > viewSize.x || p.y > viewSize.y) {
        return half4(0.0);
    }
    float2 halfSize = viewSize * 0.5;
    float2 q0 = p - halfSize;
    float2 a0 = abs(q0) - halfSize + radius;
    float2 ext = max(a0, float2(0.0));
    float extLen = length(ext);
    float d = extLen + min(max(a0.x, a0.y), 0.0) - radius;
    float cov = clamp(0.5 - d / 1.5, 0.0, 1.0);
    if (cov <= 0.004) {
        return half4(0.0);
    }

    float bandW = clamp(bevel * 0.3, 2.0, rimBandMax);
    float edgeReach = max(max(bevel, 1.0), max(3.0 + bandW, rimShadeWidth + 1.5));
    bool inner = -d > edgeReach;
    float2 n = float2(0.0, -1.0);
    float slope = 0.0;
    if (!inner) {
        // Exact analytical gradient of the rounded-box SDF (avoids 4 finite-difference calls).
        float2 sgn = float2(q0.x < 0.0 ? -1.0 : 1.0, q0.y < 0.0 ? -1.0 : 1.0);
        if (extLen > 0.0001) {
            n = sgn * (ext / extLen);
        } else {
            n = a0.x > a0.y ? float2(sgn.x, 0.0) : float2(0.0, sgn.y);
        }
        float t = clamp(-d / max(bevel, 1.0), 0.0, 1.0);
        float edge = 1.0 - t;
        slope = edge * edge;
    }

    float2 offset = n * (-slope * refractPx);
    float2 cG = clamp(coord + offset, sampleLo, sampleHi);
    float3 centerSample = content.eval(cG).rgb;

    float3 clearCol = centerSample;
    if (useClear > 0.5 && !inner && dispersion > 0.0001) {
        float2 cR = clamp(coord + offset * (1.0 - dispersion * slope), sampleLo, sampleHi);
        float2 cB = clamp(coord + offset * (1.0 + dispersion * slope), sampleLo, sampleHi);
        clearCol = float3(content.eval(cR).r, centerSample.g, content.eval(cB).b);
    }

    float3 glassPremul = float3(0.0);
    float  glassA = 0.0;
    if (frostOpacity > 0.001) {
        float3 frostCol = centerSample;
        if (frostSigma > 0.01) {
            // 9-tap isotropic bilinear Gaussian disk (center + 4 inner diagonals + 4 outer axial).
            float a = frostSigma * 0.68;
            float b = frostSigma * 1.68;
            float3 innerSum =
                content.eval(clamp(cG + float2( a,  a), sampleLo, sampleHi)).rgb +
                content.eval(clamp(cG + float2(-a,  a), sampleLo, sampleHi)).rgb +
                content.eval(clamp(cG + float2( a, -a), sampleLo, sampleHi)).rgb +
                content.eval(clamp(cG + float2(-a, -a), sampleLo, sampleHi)).rgb;
            float3 outerSum =
                content.eval(clamp(cG + float2( b, 0.0), sampleLo, sampleHi)).rgb +
                content.eval(clamp(cG + float2(-b, 0.0), sampleLo, sampleHi)).rgb +
                content.eval(clamp(cG + float2(0.0,  b), sampleLo, sampleHi)).rgb +
                content.eval(clamp(cG + float2(0.0, -b), sampleLo, sampleHi)).rgb;
            frostCol = centerSample * 0.20 + innerSum * 0.115 + outerSum * 0.085;
        }
        if (useClear > 0.5) {
            glassPremul = applyTone(mix(clearCol, frostCol, frostOpacity), slope);
            glassA = 1.0;
        } else {
            glassPremul = applyTone(frostCol, slope) * frostOpacity;
            glassA = frostOpacity;
        }
    } else if (useClear > 0.5) {
        glassPremul = applyTone(clearCol, slope);
        glassA = 1.0;
    }

    // SRC_OVER body tint over the glass layers.
    float3 premul = bodyColor.rgb * bodyColor.a + glassPremul * (1.0 - bodyColor.a);
    float  alpha  = bodyColor.a + glassA * (1.0 - bodyColor.a);

    if (!inner) {
        // SRC_OVER dark hairline just inside the outline (matches rimShade).
        if (rimShadeAlpha > 0.001 && rimShadeWidth > 0.01) {
            float halfW = max(rimShadeWidth * 0.5, 0.5);
            float shadeBand = clamp(1.0 - abs(d + halfW) / halfW, 0.0, 1.0);
            float sa = rimShadeAlpha * shadeBand;
            premul *= (1.0 - sa);
            alpha = sa + alpha * (1.0 - sa);
        }
        // SRC_OVER Apple-style specular rim light + soft top-bevel liquid sheen.
        if (specStrength > 0.001) {
            float facing = dot(n, -lightDir);
            float lobeF = pow(max(facing, 0.0), 4.5);
            float lobeB = pow(max(-facing, 0.0), 4.5);
            float glowIn = clamp((-d - 1.0) / 2.0, 0.0, 1.0);
            float glow = glowIn * pow(clamp(1.0 - (-d - 3.0) / bandW, 0.0, 1.0), 1.5);
            float hair = clamp(1.0 - abs(d + 1.0) / 2.0, 0.0, 1.0);
            float lobes = mix(lobeF + lobeB, 1.0, rimEven);
            float bevelSheen = glow * 0.055 * smoothstep(0.0, 0.85, facing) * (1.0 - rimEven * 0.5);
            float spec = clamp((hair * 0.72 * lobes + glow * 0.11 * mix(lobeF, 0.5, rimEven) + bevelSheen) * specStrength, 0.0, 1.0);
            premul = float3(spec) + premul * (1.0 - spec);
            alpha = spec + alpha * (1.0 - spec);
        }
    }

    return half4(half3(premul * cov), half(alpha * cov));
}
"""

/** Android RenderEffect.createBlurEffect's radius-to-sigma conversion (SkBlurMask::ConvertRadiusToSigma). */
internal fun androidBlurSigma(radiusPx: Float): Float =
    if (radiusPx > 0f) 0.57735f * radiusPx + 0.5f else 0f

/** Small iOS frost blurs (with no clear-layer blur) run inline in one shader pass without extra FBOs. */
internal fun canInlineIosFrost(blurDp: Float, frostDp: Float): Boolean =
    blurDp <= 0.01f && frostDp <= 6f

private var sharedIosLensShader: Any? = null
private var sharedIosLensFailed = false

@androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun iosLensShader(): android.graphics.RuntimeShader? {
    (sharedIosLensShader as? android.graphics.RuntimeShader)?.let { return it }
    if (sharedIosLensFailed) return null
    return runCatching { android.graphics.RuntimeShader(LIQUID_IOS_AGSL) }.getOrNull()
        .also { if (it == null) sharedIosLensFailed = true else sharedIosLensShader = it }
}

internal data class IosSinglePassParams(
    val cornerRadius: Float,
    val bevel: Float,
    val refract: Float,
    val dispersion: Float,
    val lightX: Float,
    val lightY: Float,
    val spec: Float,
    val rimEven: Float,
    val rimShadeAlpha: Float,
    val rimShadeWidth: Float,
    val saturation: Float,
    val edgeAbsorb: Float,
    val bodyShade: Float,
    val bodyColor: androidx.compose.ui.graphics.Color,
    val useClear: Boolean,
    val frostOpacity: Float,
    val frostSigma: Float,
)

private data class IosSinglePassKey(val w: Int, val h: Int, val pad: Int, val p: IosSinglePassParams)

private val iosEffectCache = object : LinkedHashMap<IosSinglePassKey, RenderEffect>(24, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<IosSinglePassKey, RenderEffect>?) = size > 24
}

/** Single-pass iOS lens effect over [input] (raw backdrop if null); null below API 33 or invalid size. */
internal fun BackdropEffectScope.iosSinglePassEffect(p: IosSinglePassParams, input: RenderEffect?): RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    val w = size.width
    val h = size.height
    if (!(w > 1f) || !(h > 1f)) return null
    val cacheKey = if (input == null) IosSinglePassKey(w.toInt(), h.toInt(), padding.toInt(), p) else null
    if (cacheKey != null) {
        synchronized(iosEffectCache) { iosEffectCache[cacheKey] }?.let { return it }
    }
    val short = min(w, h)
    val refract = min(p.refract, 0.5f * short)
    val r = p.cornerRadius.coerceIn(0f, short / 2f)
    val lightLen = sqrt(p.lightX * p.lightX + p.lightY * p.lightY).takeIf { it > 1e-4f } ?: 1f
    val shader = iosLensShader()?.apply {
        setFloatUniform("margin", padding)
        setFloatUniform("viewSize", w, h)
        setFloatUniform("radius", r)
        setFloatUniform("bevel", p.bevel)
        setFloatUniform("refractPx", refract)
        setFloatUniform("sampleLo", 0f, 0f)
        setFloatUniform("sampleHi", w + 2f * padding - 1f, h + 2f * padding - 1f)
        setFloatUniform("dispersion", p.dispersion.coerceIn(0f, 0.9f))
        setFloatUniform("lightDir", p.lightX / lightLen, p.lightY / lightLen)
        setFloatUniform("specStrength", p.spec)
        setFloatUniform("rimBandMax", 6f)
        setFloatUniform("rimEven", p.rimEven.coerceIn(0f, 1f))
        setFloatUniform("rimShadeAlpha", p.rimShadeAlpha.coerceIn(0f, 1f))
        setFloatUniform("rimShadeWidth", p.rimShadeWidth.coerceAtLeast(0f))
        setFloatUniform("satFactor", p.saturation)
        setFloatUniform("edgeAbsorb", p.edgeAbsorb)
        setFloatUniform("bodyShade", p.bodyShade)
        setFloatUniform("bodyColor", p.bodyColor.red, p.bodyColor.green, p.bodyColor.blue, p.bodyColor.alpha)
        setFloatUniform("useClear", if (p.useClear) 1f else 0f)
        setFloatUniform("frostOpacity", p.frostOpacity.coerceIn(0f, 1f))
        setFloatUniform("frostSigma", p.frostSigma.coerceAtLeast(0f))
    } ?: return null
    val lens = RenderEffect.createRuntimeShaderEffect(shader, "content")
    if (cacheKey != null) {
        synchronized(iosEffectCache) { iosEffectCache[cacheKey] = lens }
    }
    return if (input != null) RenderEffect.createChainEffect(lens, input) else lens
}

/** Builds the lens's program ahead of its first pane; nothing below Android 13. */
internal fun prewarmLiquidLens() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    rimShader()
    val iosShader = iosLensShader()
    val shader = lensShader()
    if (iosShader != null) runCatching { warmSingleShaderOnGpu(iosShader) }
    if (shader != null) runCatching { warmLensOnGpu(shader) }
}

@androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun warmSingleShaderOnGpu(shader: android.graphics.RuntimeShader) {
    val side = 8
    val reader = android.media.ImageReader.newInstance(side, side, android.graphics.PixelFormat.RGBA_8888, 1,
        android.hardware.HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or android.hardware.HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
    val renderer = android.graphics.HardwareRenderer()
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    var finished = false
    fun finish() {
        if (finished) return
        finished = true
        runCatching { renderer.destroy() }
        runCatching { reader.close() }
    }
    try {
        shader.setFloatUniform("viewSize", side.toFloat(), side.toFloat())
        shader.setFloatUniform("sampleHi", (side - 1).toFloat(), (side - 1).toFloat())
        shader.setFloatUniform("lightDir", 0f, 1f)
        shader.setFloatUniform("rimBandMax", 6f)
        shader.setFloatUniform("satFactor", 1f)
        shader.setFloatUniform("useClear", 1f)
        shader.setFloatUniform("frostOpacity", 0.58f)
        shader.setFloatUniform("frostSigma", 4f)
        val glass = android.graphics.RenderNode("notesis-ios-lens-warm").apply {
            setPosition(0, 0, side, side)
            setRenderEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"))
            val canvas = beginRecording()
            canvas.drawColor(android.graphics.Color.WHITE)
            endRecording()
        }
        val root = android.graphics.RenderNode("notesis-ios-lens-warm-root").apply {
            setPosition(0, 0, side, side)
            val canvas = beginRecording()
            canvas.drawRenderNode(glass)
            endRecording()
        }
        reader.setOnImageAvailableListener({ r ->
            runCatching { r.acquireLatestImage()?.close() }
            finish()
        }, main)
        renderer.setContentRoot(root)
        renderer.setSurface(reader.surface)
        renderer.createRenderRequest().syncAndDraw()
        main.postDelayed({ finish() }, 3_000L)
    } catch (_: Throwable) {
        finish()
    }
}

/**
 * Draws the lens once, off screen and eight pixels square, the way iOS's
 * glass draws it - the clear layer, and the frost over a blur - so the GPU's
 * programs for it are built (or loaded from the system's cache of them) now
 * rather than in the frame the first popup opens.
 */
@androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun warmLensOnGpu(shader: android.graphics.RuntimeShader) {
    val side = 8
    val reader = android.media.ImageReader.newInstance(side, side, android.graphics.PixelFormat.RGBA_8888, 1,
        android.hardware.HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or android.hardware.HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
    val renderer = android.graphics.HardwareRenderer()
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    var finished = false
    fun finish() {
        if (finished) return
        finished = true
        runCatching { renderer.destroy() }
        runCatching { reader.close() }
    }
    try {
        val glass = android.graphics.RenderNode("notesis-lens-warm").apply {
            setPosition(0, 0, side, side)
            val lens = RenderEffect.createRuntimeShaderEffect(shader, "content")
            val frost = RenderEffect.createChainEffect(lens,
                RenderEffect.createBlurEffect(4f, 4f, android.graphics.Shader.TileMode.CLAMP))
            setRenderEffect(RenderEffect.createBlendModeEffect(lens, frost, android.graphics.BlendMode.SRC_OVER))
            val canvas = beginRecording()
            canvas.drawColor(android.graphics.Color.WHITE)
            endRecording()
        }
        val root = android.graphics.RenderNode("notesis-lens-warm-root").apply {
            setPosition(0, 0, side, side)
            val canvas = beginRecording()
            canvas.drawRenderNode(glass)
            endRecording()
        }
        reader.setOnImageAvailableListener({ r ->
            runCatching { r.acquireLatestImage()?.close() }
            finish()
        }, main)
        renderer.setContentRoot(root)
        renderer.setSurface(reader.surface)
        renderer.createRenderRequest().syncAndDraw()
        // Never left holding the renderer if the frame does not come.
        main.postDelayed({ finish() }, 3_000L)
    } catch (t: Throwable) {
        finish()
    }
}

/** The lens of [p] over what Backdrop has drawn so far; nothing below Android 13. */
internal fun BackdropEffectScope.liquidLens(p: LiquidLensParams) {
    lensEffect(p, renderEffect)?.let { renderEffect = it }
}

/**
 * The lens of [p] as an effect over [input] (the page as it comes, if null),
 * or null where it cannot run. It may widen [BackdropEffectScope.padding]
 * for a lens that bends outwards, as [liquidLens] always has.
 */
internal fun BackdropEffectScope.lensEffect(p: LiquidLensParams, input: RenderEffect?): RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    val w = size.width
    val h = size.height
    if (!(w > 1f) || !(h > 1f)) return null
    // Bent outwards, the lens reads past its own edge: keep that much of the page.
    val reach = min(p.refract, 0.5f * min(w, h))
    if (p.outward && padding < reach) padding = reach
    return lensEffectSized(p, w, h, padding, 110.dp.toPx(), input)
}

/**
 * [lensEffect] for a layer of [w] by [h] pixels with [margin] of page round
 * it, outside Backdrop's own drawing: the glass drawn at a lower resolution
 * than the screen uses it (see [lowResGlass]). [adaptiveRef] is 110 dp in
 * this layer's pixels, for [LiquidLensParams.adaptiveScale].
 */
internal fun lensEffectSized(p: LiquidLensParams, w: Float, h: Float, margin: Float, adaptiveRef: Float,
    input: RenderEffect?): RenderEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    if (!(w > 1f) || !(h > 1f)) return null
    val short = min(w, h)
    var bevel = p.bevel
    var refract = p.refract
    var band = 6f
    if (p.adaptiveScale) {
        val ref = adaptiveRef
        bevel = min(bevel, short * 0.3f).coerceAtLeast(2f)
        refract = min(refract, 0.7f * short * min(1f, short / ref))
        band = min(6f, short * 0.05f).coerceAtLeast(2f)
    }
    refract = min(refract, 0.5f * short)
    if (p.noFold) {
        // The largest bending that keeps the samples in order across the bevel.
        val cap = if (p.falloff > 0.001f) {
            val gB = 5f.pow(-p.falloff)
            bevel * (1f - gB) / (4f * p.falloff)
        } else bevel * 0.5f
        refract = min(refract, cap)
    }
    val r = p.cornerRadius.coerceIn(0f, short / 2f)
    val lightLen = sqrt(p.lightX * p.lightX + p.lightY * p.lightY).takeIf { it > 1e-4f } ?: 1f
    val shader = lensShader()?.apply {
        setFloatUniform("margin", margin)
        setFloatUniform("viewSize", w, h)
        setFloatUniform("radii", r, r, r, r)
        setFloatUniform("rimSoft", p.rimSoft)
        setFloatUniform("bevel", bevel)
        setFloatUniform("refractPx", refract)
        setFloatUniform("falloff", p.falloff)
        setFloatUniform("refractDir", if (p.outward) 1f else -1f)
        setFloatUniform("sampleLo", 0f, 0f)
        setFloatUniform("sampleHi", w + 2f * margin - 1f, h + 2f * margin - 1f)
        setFloatUniform("dispersion", p.dispersion.coerceIn(0f, 0.9f))
        setFloatUniform("lightDir", p.lightX / lightLen, p.lightY / lightLen)
        setFloatUniform("specStrength", p.spec)
        setFloatUniform("rimBandMax", band)
        setFloatUniform("tintColor", p.tint.red, p.tint.green, p.tint.blue, p.tint.alpha)
        setFloatUniform("adaptiveTint", if (p.adaptiveTint) 1f else 0f)
        setFloatUniform("glassTint", p.glassTint.red, p.glassTint.green, p.glassTint.blue, p.glassTint.alpha)
        setFloatUniform("dimAmount", p.dim)
        setFloatUniform("satFactor", p.saturation)
        setFloatUniform("edgeAbsorb", p.edgeAbsorb)
        setFloatUniform("bodyShade", p.bodyShade)
        setFloatUniform("outAlpha", p.opacity.coerceIn(0f, 1f))
        setFloatUniform("rimEven", p.rimEven.coerceIn(0f, 1f))
    } ?: return null
    val lens = RenderEffect.createRuntimeShaderEffect(shader, "content")
    return if (input != null) RenderEffect.createChainEffect(lens, input) else lens
}

/**
 * The light along iOS's rim on its own, as the lens drew it: a rounded
 * rectangle's edge, its normal, and two lobes of light where that normal
 * faces the way the light travels and the way it comes from - a hairline
 * just inside the edge and a faint glow inside that - so the edge is bright
 * where it faces the light and faint along the sides between.
 */
private const val IOS_RIM_AGSL = """
uniform float2 size;
uniform float  radius;
uniform float2 lightDir;
uniform float  strength;
uniform float  bandW;
uniform float  rimEven;
uniform float  sideShade;
uniform float  lobePow;

float sdBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 coord) {
    float2 c = size * 0.5;
    float2 p = coord - c;
    float d = sdBox(p, c, radius);
    float cov = clamp(0.5 - d / 1.5, 0.0, 1.0);
    if (cov <= 0.004 || -d > 3.0 + bandW) {
        return half4(0.0);
    }
    float2 n = float2(
        sdBox(p + float2(1.0, 0.0), c, radius) - sdBox(p - float2(1.0, 0.0), c, radius),
        sdBox(p + float2(0.0, 1.0), c, radius) - sdBox(p - float2(0.0, 1.0), c, radius)
    );
    float nLen = length(n);
    n = nLen > 0.0001 ? n / nLen : float2(0.0, -1.0);
    float facing = dot(n, -lightDir);
    float lobeF = pow(max(facing, 0.0), lobePow);
    float lobeB = pow(max(-facing, 0.0), lobePow);
    float glowIn = clamp((-d - 1.0) / 2.0, 0.0, 1.0);
    float glow = glowIn * pow(clamp(1.0 - (-d - 3.0) / bandW, 0.0, 1.0), 1.5) * cov;
    float hair = clamp(1.0 - abs(d + 1.0) / 2.0, 0.0, 1.0) * cov;
    float lobes = mix(lobeF + lobeB, 1.0, rimEven);
    float spec = clamp((hair * 0.70 * lobes + glow * 0.10 * mix(lobeF, 0.5, rimEven)) * strength, 0.0, 1.0);
    // The edges the light runs along rather than meets are in shadow: dark
    // where the normal is square to the light, none where it faces it.
    float side = pow(clamp(1.0 - abs(facing), 0.0, 1.0), max(lobePow * 0.45, 0.8)) * (1.0 - rimEven);
    float dark = clamp((hair * 0.55 + glow * 0.22) * side * sideShade, 0.0, 1.0);
    // Premultiplied: white light over a black shade.
    return half4(half3(spec), half(spec + dark * (1.0 - spec)));
}
"""

private var sharedRimShader: Any? = null
private var sharedRimFailed = false

@androidx.annotation.RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun rimShader(): android.graphics.RuntimeShader? {
    (sharedRimShader as? android.graphics.RuntimeShader)?.let { return it }
    if (sharedRimFailed) return null
    return runCatching { android.graphics.RuntimeShader(IOS_RIM_AGSL) }.getOrNull()
        .also { if (it == null) sharedRimFailed = true else sharedRimShader = it }
}

/**
 * Draws [iosRimLight]'s light over a pane of [shape]: light travelling
 * ([lightX], [lightY]), [strength] as the rim light setting gives it,
 * [rimEven] 1 for light all the way round, and a bevel of [bevelDp] that the
 * glow inside the hairline is measured from. Only the band along the edge is
 * drawn, so it costs a few pixels' width of the outline. One program for every
 * pane: the paint takes a copy of the shader's uniforms when the stroke is drawn.
 */
internal fun androidx.compose.ui.Modifier.iosRimLight(
    shape: androidx.compose.ui.graphics.Shape,
    lightX: Float,
    lightY: Float,
    strength: Float,
    rimEven: Float,
    bevelDp: Float,
    /** How dark the edges square to the light are; 0 for none. */
    sideShade: Float = 0f,
    /** How tightly the light and the shade gather where they fall: a higher power, a narrower patch. */
    lobePow: Float = 4.5f,
): androidx.compose.ui.Modifier = this.then(androidx.compose.ui.Modifier.drawWithCache {
    val w = size.width
    val h = size.height
    val corner = cornerOf(shape, size, layoutDirection, this).coerceIn(0f, min(w, h) / 2f)
    val band = (bevelDp.dp.toPx() * 0.3f).coerceIn(2f, 6f)
    val path = android.graphics.Path().apply {
        when (val outline = shape.createOutline(size, layoutDirection, this@drawWithCache)) {
            is androidx.compose.ui.graphics.Outline.Generic -> set(outline.path.asAndroidPath())
            else -> addRoundRect(0f, 0f, w, h, corner, corner, android.graphics.Path.Direction.CW)
        }
    }
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = (3f + band) * 2f + 2f
    }
    val len = sqrt(lightX * lightX + lightY * lightY).takeIf { it > 1e-4f } ?: 1f
    onDrawWithContent {
        drawContent()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !(w > 1f) || !(h > 1f) || (strength <= 0f && sideShade <= 0f)) {
            return@onDrawWithContent
        }
        val shader = rimShader() ?: return@onDrawWithContent
        shader.setFloatUniform("size", w, h)
        shader.setFloatUniform("radius", corner)
        shader.setFloatUniform("lightDir", lightX / len, lightY / len)
        shader.setFloatUniform("strength", strength)
        shader.setFloatUniform("bandW", band)
        shader.setFloatUniform("rimEven", rimEven.coerceIn(0f, 1f))
        shader.setFloatUniform("sideShade", sideShade.coerceIn(0f, 4f))
        shader.setFloatUniform("lobePow", lobePow.coerceIn(0.5f, 12f))
        paint.shader = shader
        drawIntoCanvas { c ->
            val canvas = c.nativeCanvas
            canvas.save()
            canvas.clipPath(path)
            canvas.drawPath(path, paint)
            canvas.restore()
        }
        // Not left holding the shared shader once the stroke is recorded.
        paint.shader = null
    }
})
