package com.notesis

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * How the app's chrome is dressed. The note itself never changes - paper is
 * paper - so this only reaches the bars, panels and dialogs floating over it.
 *
 * All three share one toolbar, one set of shapes and one layout; what differs
 * is the material. Material is solid, Glassmorphism is frosted glass, and
 * Liquid glass is a refractive lens, drawn by one of its recipes - its own,
 * iOS's or Mornye's (see [LiquidStyle]). Every one of them moves: popups grow
 * out of their button, buttons answer a press, and selection follows the hand.
 *
 * Saved by [name], so a constant is never renamed: Liquid glass is still
 * LIQUID_GLASS on disk, from when it was called the glass bar.
 */
enum class Skin(val label: String, val blurb: String) {
    MATERIAL("Material", "Layered tonal surfaces, crisp typography and responsive Material controls."),
    GLASSMORPHISM("Glassmorphism", "Frosted glass. Blurs what is behind it, evenly translucent."),
    LIQUID_GLASS(
        "Liquid glass",
        "A lens that bends the page. The selection glides after your fingertip.",
    ),
    PAPER(
        "Paper",
        "Ink on paper: flat warm sheets with a pen-drawn outline and a hard shadow, small corners and serif titles.",
    ),
    FOLIO("Folio", "White paper and hairline rules, no shadow at all: a fine notebook, its titles in a light serif."),
    SLATE("Slate", "Cool blue-grey sheets lit along their top edge, resting low, with a brass accent."),
    LINEN("Linen", "Warm cloth with no outline and a wide, soft shadow; round corners and a sage accent."),
    NOIR("Noir", "Charcoal tools over the page whatever the theme, with an amber accent and narrow bold titles."),
    ;

    companion object {
        /**
         * The skin saved as [name], from preferences or a settings backup.
         * Liquid glass was saved as "SPOTIGLASS" before its code took the
         * name it is shown by, and an older lens skin as "LIQUID_GLASS",
         * which is this one's name now; both come back as Liquid glass.
         * Anything else unknown is Material.
         */
        fun fromName(name: String?): Skin = when (name) {
            SAVED_BEFORE_RENAME -> LIQUID_GLASS
            else -> entries.firstOrNull { it.name == name } ?: MATERIAL
        }

        /** The name Liquid glass was saved under until 0.90. */
        private const val SAVED_BEFORE_RENAME = "SPOTIGLASS"
    }
}

/** A look whose chrome is solid sheets, drawing nothing from the page behind: Material and Paper. */
val Skin.isSolid: Boolean
    get() = this == Skin.MATERIAL || sheet != null

/** The skin that bends the page behind it rather than only blurring it. */
val Skin.isRefractive: Boolean
    get() = this == Skin.LIQUID_GLASS

/**
 * The look chosen, read once at the top of the app (so a change repaints every
 * bar at once) and set from the settings' look picker wherever it is open.
 */
internal object AppSkin {
    var current by androidx.compose.runtime.mutableStateOf(Skin.MATERIAL)
        private set

    fun load(context: android.content.Context) { current = PenStore(context).skin }

    fun choose(context: android.content.Context, skin: Skin) {
        current = skin
        PenStore(context).skin = skin
    }
}
