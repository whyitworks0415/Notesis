package com.notesis

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.json.JSONObject

/** 앱 전체에 명시적으로 적용할 화면 밝기 모드입니다. */
enum class AppThemeMode(val label: String) {
    LIGHT("Light mode"),
    DARK("Dark mode"),
}

/** Liquid Glass가 페이지 위로 솟아 보일지, 아래로 눌려 보일지 정합니다. */
enum class RefractionDirection(val label: String) {
    RAISED("Raised"),
    INSET("Pressed in"),
}

/**
 * Every number the glass is made of, in one place, so the look can be tuned
 * from inside the app rather than from a rebuild. The defaults are what a
 * fresh install starts from: frost 12%, transparency 100%, reflection 100%,
 * depth 10 dp, a 32 dp corner, raised, full interaction strength.
 */
data class SkinSettings(
    /** 시스템 설정과 무관하게 앱에서 선택한 라이트/다크 모드입니다. */
    val themeMode: AppThemeMode = AppThemeMode.LIGHT,
    /** How far the backdrop is scattered behind a panel. This is the frost: 12% of [BLUR_RANGE]. */
    val blur: Float = 7.2f,
    /** Saturation lift on the blurred backdrop; glass makes colour, not mud. Goes with the frost (see [withFrost]). */
    val vibrancy: Float = 0.296f,
    /** 굴절이 가장자리에서 안쪽으로 파고드는 깊이(dp). A deeper band, as Apple's glass bends the page. */
    val depth: Float = 14f,
    /** 렌즈가 배경 픽셀을 휘게 하는 거리(dp). Twice the depth (see [withDepth]). */
    val refraction: Float = 28f,
    /** 가장자리의 배경 픽셀을 바깥/안쪽 어느 방향으로 굴절할지 정합니다. */
    val refractionDirection: RefractionDirection = RefractionDirection.RAISED,
    /** RGB 파장이 갈라지는 색수차의 체감 강도(0~1). */
    val dispersion: Float = LiquidGlassTokens.dispersion,
    /** The body of the glass. Alpha is the point of this one. */
    val tint: Int = DEFAULT_TINT,
    /** The lit edge. */
    val border: Int = DEFAULT_BORDER,
    /** Text and icons: what the theme's onSurface and outlines are made from. */
    val content: Int = DEFAULT_CONTENT,
    /** Drives the theme's primary, so it reaches Material too. */
    val accent: Int = DEFAULT_ACCENT,
    /**
     * Glassmorphism's own corner, from before every skin shared one. No
     * longer read - the chrome takes [corner] in every skin - but
     * kept so older settings and backups still parse as they were.
     */
    val frostCorner: Float = 26f,
    /** LiquidGlass의 투명도. 0은 불투명, 1은 가장 맑은 유리입니다. */
    val liquidGlassClarity: Float = 1f,
    /** 도구바 배경의 불투명도. 렌즈 굴절과 아이콘에는 적용하지 않습니다. Follows the clarity (see [withTransparency]). */
    val liquidGlassToolbarOpacity: Float = 0f,
    /** 누름/슬라이드에 따른 렌즈의 늘어남과 들림 강도입니다. */
    val liquidGlassResponse: Float = 1f,
    /** The corner of every skin's chrome; the name is from when only iOS had one. */
    val corner: Float = 32f,
    /**
     * How strongly the glass catches the light along its edge - the bright
     * rim and the sheen down from the top. 0 is a plain edge.
     */
    val reflection: Float = 1f,
    /**
     * Everything legible before everything pretty. Darkens the accent, makes
     * the glass solid, thickens every edge and gives the outlines their weight
     * back - the same app with the contrast turned up rather than a mode of
     * its own with its own set of surprises.
     */
    val highContrast: Boolean = false,
    /** Whether bars, panels, buttons and dialogs cast shadows at all. */
    val shadows: Boolean = true,
    /** The iOS look's own settings. */
    val ios: IosGlass = IosGlass(),
    /**
     * Material takes its colours from the wallpaper (Android 12 and up);
     * off, from [accent]. A setting saved before
     * there was a choice keeps the accent its owner picked.
     */
    val dynamicColor: Boolean = true,
    /** Material's dark mode on a black page, with near-black panels. */
    val amoled: Boolean = false,
    /**
     * Each kind of chrome's own transparency over the glass the style draws:
     * 1 is the glass as it is, 0 solid. The toolbar and its buttons, the
     * popups (menus and tool panels) and the sidebars (settings, pages and
     * layers) each take theirs; see [ChromeRole].
     */
    val toolbarClarity: Float = 1f,
    val popupClarity: Float = 1f,
    val sidebarClarity: Float = 1f,
    val buttonClarity: Float = 1f,
    /** How far the page is dimmed behind a tool panel. */
    val popupDim: Float = DEFAULT_POPUP_DIM,
    /**
     * Each kind's own background colour, what shows as its transparency goes
     * below full (0: the theme's surface), and how much darker it is drawn,
     * 0 to [DARKEN_RANGE]'s top, whatever the transparency.
     */
    val toolbarColor: Int = 0,
    val popupColor: Int = 0,
    val sidebarColor: Int = 0,
    val buttonColor: Int = 0,
    val toolbarDarken: Float = 0f,
    val popupDarken: Float = 0f,
    val sidebarDarken: Float = 0f,
    val buttonDarken: Float = 0f,
    /** Per-surface blur (dp; negative means follow the global blur). */
    val toolbarBlur: Float = -1f,
    val popupBlur: Float = -1f,
    val sidebarBlur: Float = -1f,
    val buttonBlur: Float = -1f,
    /** Per-surface frost (0..1; negative means follow the global frost). */
    val toolbarFrost: Float = -1f,
    val popupFrost: Float = -1f,
    val sidebarFrost: Float = -1f,
    val buttonFrost: Float = -1f,
) {
    /** These settings as JSON, written over [kept] so that keys this version does not read stay as they were. */
    fun toJson(kept: String? = null): String = (runCatching { JSONObject(kept.orEmpty()) }.getOrNull() ?: JSONObject())
        .put("themeMode", themeMode.name)
        .put("blur", blur.toDouble())
        .put("vibrancy", vibrancy.toDouble())
        .put("depth", depth.toDouble())
        .put("refraction", refraction.toDouble())
        .put("refractionDirection", refractionDirection.name)
        .put("dispersion", dispersion.toDouble())
        .put("tint", tint)
        .put("border", border)
        .put("content", content)
        .put("accent", accent)
        .put("corner", frostCorner.toDouble())
        // The keys keep the names they were first saved under, so saved looks still load.
        .put("spotiglassClarity", liquidGlassClarity.toDouble())
        .put("spotiglassToolbarOpacity", liquidGlassToolbarOpacity.toDouble())
        .put("spotiglassResponse", liquidGlassResponse.toDouble())
        .put("spotiglassCorner", corner.toDouble())
        .put("reflection", reflection.toDouble())
        .put("opticsVersion", OPTICS_VERSION)
        .put("highContrast", highContrast)
        .put("shadows", shadows)
        // Says the lens settings above are not the removed glass's own (see [fromJson]).
        .put("liquidStyle", IOS_STYLE)
        .put("ios", ios.toJson())
        .put("dynamicColor", dynamicColor)
        .put("amoled", amoled)
        .put("toolbarClarity", toolbarClarity.toDouble())
        .put("popupClarity", popupClarity.toDouble())
        .put("sidebarClarity", sidebarClarity.toDouble())
        .put("buttonClarity", buttonClarity.toDouble())
        .put("popupDim", popupDim.toDouble())
        .put("toolbarColor", toolbarColor).put("popupColor", popupColor)
        .put("sidebarColor", sidebarColor).put("buttonColor", buttonColor)
        .put("toolbarDarken", toolbarDarken.toDouble()).put("popupDarken", popupDarken.toDouble())
        .put("sidebarDarken", sidebarDarken.toDouble()).put("buttonDarken", buttonDarken.toDouble())
        .put("toolbarBlur", toolbarBlur.toDouble()).put("popupBlur", popupBlur.toDouble())
        .put("sidebarBlur", sidebarBlur.toDouble()).put("buttonBlur", buttonBlur.toDouble())
        .put("toolbarFrost", toolbarFrost.toDouble()).put("popupFrost", popupFrost.toDouble())
        .put("sidebarFrost", sidebarFrost.toDouble()).put("buttonFrost", buttonFrost.toDouble())
        .toString()

    /** [role]'s own background colour, 0 for the theme's surface. */
    fun colorOf(role: ChromeRole): Int = when (role) {
        ChromeRole.TOOLBAR -> toolbarColor
        ChromeRole.POPUP -> popupColor
        ChromeRole.SIDEBAR -> sidebarColor
        ChromeRole.BUTTON -> buttonColor
    }

    /** How much darker [role] is drawn. */
    fun darkenOf(role: ChromeRole): Float = when (role) {
        ChromeRole.TOOLBAR -> toolbarDarken
        ChromeRole.POPUP -> popupDarken
        ChromeRole.SIDEBAR -> sidebarDarken
        ChromeRole.BUTTON -> buttonDarken
    }

    /** [role]'s own blur in dp (falls back to global blur when unset). */
    fun blurOverrideOf(role: ChromeRole): Float = when (role) {
        ChromeRole.TOOLBAR -> toolbarBlur
        ChromeRole.POPUP -> popupBlur
        ChromeRole.SIDEBAR -> sidebarBlur
        ChromeRole.BUTTON -> buttonBlur
    }

    /** The blur [role] is drawn with: its own, or the look's, which for the iOS look is its glass's. */
    fun blurOf(role: ChromeRole, iosLook: Boolean = false): Float {
        val ov = blurOverrideOf(role)
        if (ov >= 0f) return ov
        return if (iosLook) ios.blur else blur
    }

    /** [role]'s own frost in 0..1 (falls back to global frost when unset). */
    fun frostOverrideOf(role: ChromeRole): Float = when (role) {
        ChromeRole.TOOLBAR -> toolbarFrost
        ChromeRole.POPUP -> popupFrost
        ChromeRole.SIDEBAR -> sidebarFrost
        ChromeRole.BUTTON -> buttonFrost
    }

    fun frostOf(role: ChromeRole, iosLook: Boolean = false): Float {
        val ov = frostOverrideOf(role)
        if (ov >= 0f) return ov
        return if (iosLook) (ios.frost / IosGlass.FROST_RANGE.endInclusive).coerceIn(0f, 1f) else frost
    }

    /** Whether [role] has a blur or frost of its own, rather than the look's. */
    fun hasOwnGlass(role: ChromeRole): Boolean = blurOverrideOf(role) >= 0f || frostOverrideOf(role) >= 0f

    /** Returns a copy of these settings with [role]'s blur and frost applied for rendering. */
    fun forRole(role: ChromeRole?): SkinSettings {
        if (role == null) return this
        val bOv = blurOverrideOf(role)
        val fOv = frostOverrideOf(role)
        if (bOv < 0f && fOv < 0f) return this
        val effBlur = if (bOv >= 0f) bOv.coerceIn(BLUR_RANGE) else blur
        val effFrost = if (fOv >= 0f) fOv.coerceIn(0f, 1f) else frost
        val effVibrancy = if (fOv >= 0f) 0.2f + 0.8f * effFrost else vibrancy
        val effIos = ios.copy(
            blur = if (bOv >= 0f) bOv.coerceIn(IosGlass.BLUR_RANGE) else ios.blur,
            frost = if (fOv >= 0f) (effFrost * IosGlass.FROST_RANGE.endInclusive).coerceIn(IosGlass.FROST_RANGE) else ios.frost,
            frostOpacity = if (fOv >= 0f) (0.25f + 0.70f * effFrost).coerceIn(0f, 1f) else ios.frostOpacity,
        )
        return copy(
            blur = if (bOv >= 0f) effBlur else BLUR_RANGE.endInclusive * effFrost,
            vibrancy = effVibrancy,
            ios = effIos,
        )
    }

    /** [role] given its own transparency, colour, darkening, blur and frost. */
    fun withRole(
        role: ChromeRole,
        clarity: Float = clarityOf(role),
        color: Int = colorOf(role),
        darken: Float = darkenOf(role),
        blurOverride: Float = blurOverrideOf(role),
        frostOverride: Float = frostOverrideOf(role),
    ): SkinSettings {
        val c = clarity.coerceIn(0f, 1f)
        val d = darken.coerceIn(DARKEN_RANGE)
        val b = if (blurOverride < 0f) -1f else blurOverride.coerceIn(BLUR_RANGE)
        val f = if (frostOverride < 0f) -1f else frostOverride.coerceIn(0f, 1f)
        return when (role) {
            ChromeRole.TOOLBAR -> copy(toolbarClarity = c, toolbarColor = color, toolbarDarken = d, toolbarBlur = b, toolbarFrost = f)
            ChromeRole.POPUP -> copy(popupClarity = c, popupColor = color, popupDarken = d, popupBlur = b, popupFrost = f)
            ChromeRole.SIDEBAR -> copy(sidebarClarity = c, sidebarColor = color, sidebarDarken = d, sidebarBlur = b, sidebarFrost = f)
            ChromeRole.BUTTON -> copy(buttonClarity = c, buttonColor = color, buttonDarken = d, buttonBlur = b, buttonFrost = f)
        }
    }

    /** [role]'s own transparency; see [toolbarClarity]. */
    fun clarityOf(role: ChromeRole): Float = when (role) {
        ChromeRole.TOOLBAR -> toolbarClarity
        ChromeRole.POPUP -> popupClarity
        ChromeRole.SIDEBAR -> sidebarClarity
        ChromeRole.BUTTON -> buttonClarity
    }

    /** Whether the optics are still the ones a fresh install had before [OPTICS_VERSION] 2. */
    internal fun hasOriginalOptics(): Boolean {
        val o = ORIGINAL
        fun same(a: Float, b: Float) = kotlin.math.abs(a - b) < 0.001f
        return same(blur, o.blur) && same(vibrancy, o.vibrancy) && same(depth, o.depth) &&
            same(refraction, o.refraction) && same(liquidGlassClarity, o.liquidGlassClarity) &&
            same(liquidGlassToolbarOpacity, o.liquidGlassToolbarOpacity)
    }

    /**
     * These settings with [ORIGINAL]'s optics: what sliders, switches and
     * segmented controls are drawn with, so tuning the panels never changes
     * how a control looks or feels. Colours, theme and contrast still follow.
     */
    fun controlOptics(): SkinSettings = ORIGINAL.copy(
        themeMode = themeMode, tint = tint, border = border, content = content, accent = accent,
        highContrast = highContrast, shadows = shadows,
    )

    /** The frost, 0 to 1: blur and the colour lift that goes with it, set as one. */
    val frost: Float get() = (blur / BLUR_RANGE.endInclusive).coerceIn(0f, 1f)
    fun withFrost(f: Float): SkinSettings {
        val x = f.coerceIn(0f, 1f)
        return copy(blur = BLUR_RANGE.endInclusive * x, vibrancy = 0.2f + 0.8f * x)
    }

    /** How clear the glass is, 0 to 1: the panels' clarity and the bar's own opacity, set as one. */
    val transparency: Float get() = liquidGlassClarity
    fun withTransparency(t: Float): SkinSettings {
        val x = t.coerceIn(0f, 1f)
        return copy(liquidGlassClarity = x, liquidGlassToolbarOpacity = 0.8f * (1f - x))
    }

    /** The lens's depth in dp: how far in the bending reaches, and how far it bends with it. */
    fun withDepth(dp: Float): SkinSettings {
        val d = dp.coerceIn(DEPTH_RANGE)
        return copy(depth = d, refraction = (2f * d).coerceIn(REFRACTION_RANGE))
    }

    companion object {
        val DEFAULT_TINT = Color(0xFFFFFFFF).copy(alpha = 0.30f).toArgb()
        val DEFAULT_BORDER = Color.White.copy(alpha = 0.92f).toArgb()
        val DEFAULT_CONTENT = 0xFF1D1B20.toInt()
        /**
         * A quiet slate teal: soft enough to sit beside any ink without
         * shouting, dark enough for white lettering. Until 0.99.47 the default
         * was Material's purple; an accent saved as that reads back as this.
         */
        val DEFAULT_ACCENT = 0xFF3F6B78.toInt()
        internal val OLD_DEFAULT_ACCENT = 0xFF6750A4.toInt()

        fun fromJson(raw: String?): SkinSettings {
            val json = runCatching { JSONObject(raw.orEmpty()) }.getOrNull() ?: return SkinSettings()
            val d = SkinSettings()
            val read = SkinSettings(
                themeMode = runCatching {
                    AppThemeMode.valueOf(json.optString("themeMode", d.themeMode.name))
                }.getOrDefault(d.themeMode),
                blur = json.optDouble("blur", d.blur.toDouble()).toFloat(),
                vibrancy = json.optDouble("vibrancy", d.vibrancy.toDouble()).toFloat(),
                depth = json.optDouble("depth", d.depth.toDouble()).toFloat(),
                refraction = json.optDouble("refraction", d.refraction.toDouble()).toFloat(),
                refractionDirection = runCatching {
                    RefractionDirection.valueOf(
                        json.optString("refractionDirection", d.refractionDirection.name),
                    )
                }.getOrDefault(d.refractionDirection),
                dispersion = json.optDouble("dispersion", d.dispersion.toDouble()).toFloat(),
                tint = json.optInt("tint", d.tint),
                border = json.optInt("border", d.border),
                content = json.optInt("content", d.content),
                accent = json.optInt("accent", d.accent).let { if (it == OLD_DEFAULT_ACCENT) d.accent else it },
                frostCorner = json.optDouble("corner", d.frostCorner.toDouble()).toFloat(),
                liquidGlassClarity = json.optDouble("spotiglassClarity", d.liquidGlassClarity.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: d.liquidGlassClarity,
                liquidGlassToolbarOpacity = json.optDouble("spotiglassToolbarOpacity", d.liquidGlassToolbarOpacity.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: d.liquidGlassToolbarOpacity,
                liquidGlassResponse = json.optDouble("spotiglassResponse", d.liquidGlassResponse.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: d.liquidGlassResponse,
                corner = json.optDouble("spotiglassCorner", d.corner.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(CORNER_RANGE) ?: d.corner,
                reflection = json.optDouble("reflection", LEGACY_REFLECTION.toDouble())
                    .toFloat().takeIf { it.isFinite() }?.coerceIn(REFLECTION_RANGE) ?: LEGACY_REFLECTION,
                highContrast = json.optBoolean("highContrast", d.highContrast),
                shadows = json.optBoolean("shadows", d.shadows),
                ios = IosGlass.fromJson(json.optJSONObject("ios")),
                // Saved before the switch: on only if the accent was never changed.
                dynamicColor = json.optBoolean("dynamicColor", json.optInt("accent", d.accent).let { it == d.accent || it == OLD_DEFAULT_ACCENT }),
                amoled = json.optBoolean("amoled", d.amoled),
                toolbarClarity = json.unit("toolbarClarity", d.toolbarClarity),
                popupClarity = json.unit("popupClarity", d.popupClarity),
                sidebarClarity = json.unit("sidebarClarity", d.sidebarClarity),
                buttonClarity = json.unit("buttonClarity", d.buttonClarity),
                popupDim = json.optDouble("popupDim", d.popupDim.toDouble()).toFloat()
                    .takeIf { it.isFinite() }?.coerceIn(POPUP_DIM_RANGE) ?: d.popupDim,
                toolbarColor = json.optInt("toolbarColor", 0),
                popupColor = json.optInt("popupColor", 0),
                sidebarColor = json.optInt("sidebarColor", 0),
                buttonColor = json.optInt("buttonColor", 0),
                toolbarDarken = json.unit("toolbarDarken", 0f).coerceIn(DARKEN_RANGE),
                popupDarken = json.unit("popupDarken", 0f).coerceIn(DARKEN_RANGE),
                sidebarDarken = json.unit("sidebarDarken", 0f).coerceIn(DARKEN_RANGE),
                buttonDarken = json.unit("buttonDarken", 0f).coerceIn(DARKEN_RANGE),
                toolbarBlur = json.optOverride("toolbarBlur", BLUR_RANGE),
                popupBlur = json.optOverride("popupBlur", BLUR_RANGE),
                sidebarBlur = json.optOverride("sidebarBlur", BLUR_RANGE),
                buttonBlur = json.optOverride("buttonBlur", BLUR_RANGE),
                toolbarFrost = json.optOverride("toolbarFrost", 0f..1f),
                popupFrost = json.optOverride("popupFrost", 0f..1f),
                sidebarFrost = json.optOverride("sidebarFrost", 0f..1f),
                buttonFrost = json.optOverride("buttonFrost", 0f..1f),
            )
            // Saved under one of the two glasses that are gone: how clear and how
            // lively that one was set would still weaken iOS's lens, with no
            // control left to put it right, so both start afresh.
            val style = json.optString("liquidStyle", IOS_STYLE)
            if (style != IOS_STYLE) return fromJson(
                JSONObject(json.toString()).put("liquidStyle", IOS_STYLE)
                    .put("spotiglassClarity", d.liquidGlassClarity.toDouble())
                    .put("spotiglassToolbarOpacity", d.liquidGlassToolbarOpacity.toDouble())
                    .put("spotiglassResponse", d.liquidGlassResponse.toDouble()).toString())
            // Saved before the glass took its present look: optics never moved
            // from the old defaults take the new ones; any the reader set are kept,
            // with the edge they were seen with.
            val version = json.optInt("opticsVersion", 1)
            if (version < OPTICS_VERSION && read.hasOriginalOptics()) {
                return read.copy(blur = d.blur, vibrancy = d.vibrancy, depth = d.depth, refraction = d.refraction,
                    liquidGlassClarity = d.liquidGlassClarity, liquidGlassToolbarOpacity = d.liquidGlassToolbarOpacity,
                    reflection = d.reflection)
            }
            // Version 2's lens, never moved, takes version 3's deeper one.
            fun same(a: Float, b: Float) = kotlin.math.abs(a - b) < 0.001f
            if (version < 3 && same(read.depth, V2_DEPTH) && same(read.refraction, V2_REFRACTION)) {
                return read.copy(depth = d.depth, refraction = d.refraction)
            }
            return read
        }

        /** What "liquidStyle" says since iOS became the only glass of its kind; it was one of three. */
        private const val IOS_STYLE = "IOS"

        /** The look's version; 2 is the glass after the reference photo, 3 the deeper lens of Apple's. */
        const val OPTICS_VERSION = 3

        /** Version 2's lens, which a fresh install had until version 3. */
        private const val V2_DEPTH = 10f
        private const val V2_REFRACTION = 20f

        /** The edge as it was drawn before [reflection] could be set. */
        const val LEGACY_REFLECTION = 0.35f

        /**
         * The glass as it was before it took the reference photo's look: the
         * optics sliders and switches keep, whatever the panels are set to.
         */
        val ORIGINAL = SkinSettings(
            blur = 20f, vibrancy = 0.42f,
            depth = LiquidGlassTokens.refractionDepth.value, refraction = LiquidGlassTokens.refractionAmount.value,
            refractionDirection = RefractionDirection.RAISED, dispersion = LiquidGlassTokens.dispersion,
            liquidGlassClarity = 0.75f, liquidGlassToolbarOpacity = 0.205f, liquidGlassResponse = 1f,
            corner = 32f, reflection = LEGACY_REFLECTION,
        )

        /** What each control may be set to, so the screen and the shader agree. */
        val BLUR_RANGE = 0f..60f
        val VIBRANCY_RANGE = 0f..1f
        val DEPTH_RANGE = 0f..28f
        val REFRACTION_RANGE = 0f..52f
        val DISPERSION_RANGE = 0f..1f
        val CORNER_RANGE = 0f..48f
        val REFLECTION_RANGE = 0f..1f
        /** The dim tool panels always had: enough to set the panel off, the page still readable. */
        const val DEFAULT_POPUP_DIM = 0.12f
        val POPUP_DIM_RANGE = 0f..0.6f
        /** Darker, not black: past this the labels on it stop reading. */
        val DARKEN_RANGE = 0f..0.6f
    }
}

/** A 0-to-1 value saved under [key], or [default] if it is missing or unreadable. */
private fun JSONObject.unit(key: String, default: Float): Float =
    optDouble(key, default.toDouble()).toFloat().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: default

/** An optional per-surface override saved under [key]; negative means follow global. */
private fun JSONObject.optOverride(key: String, range: ClosedFloatingPointRange<Float>): Float {
    val v = optDouble(key, -1.0).toFloat()
    return if (!v.isFinite() || v < 0f) -1f else v.coerceIn(range)
}


/** Kept beside the pens, because both are how the person likes their tools. */
class SkinSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("pens", Context.MODE_PRIVATE)

    fun load(): SkinSettings = SkinSettings.fromJson(prefs.getString(KEY, null))

    fun save(settings: SkinSettings) {
        prefs.edit().putString(KEY, settings.toJson()).apply()
    }

    private companion object {
        const val KEY = "skinSettings"
    }
}
