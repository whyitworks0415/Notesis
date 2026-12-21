package com.notesis

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The colours the library is laid out in: one flat ground, the cards on it,
 * and the quiet words and lines between them. The accent stays the user's.
 * There are no gradients any more - at the owner's request the library sits
 * on one quiet colour, so the notes are what has colour on it.
 */
internal data class HomeLookColors(
    val ground: Color,
    /** A card's body, and a page's paper inside it. */
    val card: Color,
    val paper: Color,
    /** Words, quieter words, and the faint lines between things. */
    val ink: Color,
    val quiet: Color,
    val line: Color,
) {
    /** The colour along the top edge, for what fades into the ground there. */
    val top: Color get() = ground

    /** Paints the ground over the whole of [scope]. */
    fun drawGround(scope: androidx.compose.ui.graphics.drawscope.DrawScope) = scope.drawRect(ground)
}

/**
 * Cards, paper, words and lines that sit on [ground]: a light ground gets
 * near-white cards and dark words, a dark one the other way round, each
 * tinted with the ground so they belong to it.
 */
internal fun lookOn(ground: Color): HomeLookColors =
    if (ground.luminance() >= 0.32f) HomeLookColors(
        ground,
        card = lerp(ground, Color.White, 0.84f),
        paper = lerp(ground, Color.White, 0.95f),
        ink = lerp(ground, Color(0xFF101010), 0.9f),
        quiet = lerp(ground, Color(0xFF1A1A1A), 0.62f),
        line = lerp(ground, Color(0xFF000000), 0.1f),
    ) else HomeLookColors(
        ground,
        card = lerp(ground, Color.White, 0.1f),
        paper = lerp(ground, Color.White, 0.16f),
        ink = lerp(ground, Color.White, 0.92f),
        quiet = lerp(ground, Color.White, 0.62f),
        line = lerp(ground, Color.White, 0.18f),
    )

/**
 * The library's ready-made looks, each one flat colour of a desk, light and
 * dark, chosen to sit under a page without arguing with it. [DEFAULT] is the
 * theme's own surface. A look saved before 0.99.48 that is gone (the
 * gradients and the user's own) reads back as [DEFAULT].
 */
internal enum class HomeLook(val label: String, private val light: HomeLookColors?, private val dark: HomeLookColors?) {
    DEFAULT("Default", null, null),
    PAPER(
        "Warm paper",
        HomeLookColors(Color(0xFFF2EEE6), Color(0xFFFFFDF8), Color(0xFFFFFEFA),
            Color(0xFF2B2722), Color(0xFF6E665A), Color(0xFFE3DCCD)),
        HomeLookColors(Color(0xFF1B1915), Color(0xFF2A2621), Color(0xFF332E28),
            Color(0xFFEDE6DA), Color(0xFFB3A99A), Color(0xFF3D372F)),
    ),
    MIST(
        "Mist",
        HomeLookColors(Color(0xFFEBEEF4), Color(0xFFFFFFFF), Color(0xFFFFFFFF),
            Color(0xFF1F2430), Color(0xFF5F6779), Color(0xFFDADFEA)),
        HomeLookColors(Color(0xFF12161E), Color(0xFF1D2330), Color(0xFF252C3A),
            Color(0xFFE4E8F1), Color(0xFFA3ABBD), Color(0xFF323A4A)),
    ),
    SAGE(
        "Sage",
        HomeLookColors(Color(0xFFEBEFE8), Color(0xFFFBFDF9), Color(0xFFFFFFFC),
            Color(0xFF1F261E), Color(0xFF5C6758), Color(0xFFD6DFD2)),
        HomeLookColors(Color(0xFF121612), Color(0xFF1E251E), Color(0xFF263026),
            Color(0xFFE2EADF), Color(0xFFA3B09E), Color(0xFF323C31)),
    ),
    DUSK(
        "Dusk",
        HomeLookColors(Color(0xFFF3ECEC), Color(0xFFFFFBFA), Color(0xFFFFFDFC),
            Color(0xFF2A2124), Color(0xFF6F6064), Color(0xFFEADDDA)),
        HomeLookColors(Color(0xFF1B151A), Color(0xFF2A2126), Color(0xFF33292F),
            Color(0xFFF0E4E8), Color(0xFFB8A6AD), Color(0xFF3E3237)),
    ),
    LAVENDER("Lavender", lookOn(Color(0xFFEDE8F7)), lookOn(Color(0xFF181422))),
    PEACH("Peach", lookOn(Color(0xFFFAEDE4)), lookOn(Color(0xFF211814))),
    MINT("Mint", lookOn(Color(0xFFE6F4EF)), lookOn(Color(0xFF0E1A17))),
    GRAPHITE("Graphite", lookOn(Color(0xFFE8E8EA)), lookOn(Color(0xFF161719))),
    SAND("Sand", lookOn(Color(0xFFEFE7D8)), lookOn(Color(0xFF1D1912))),
    ;

    fun colors(dark: Boolean): HomeLookColors? = if (dark) this.dark else light
}

/** The look chosen, kept on this tablet. */
internal object HomeLooks {
    var look by mutableStateOf(HomeLook.DEFAULT)
        private set

    fun load(context: Context) {
        val saved = prefs(context).getString(KEY, null)
        look = HomeLook.entries.firstOrNull { it.name == saved } ?: HomeLook.DEFAULT
    }

    fun set(context: Context, value: HomeLook) {
        look = value
        prefs(context).edit().putString(KEY, value.name).remove(OLD_CUSTOM_KEY).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences("pens", Context.MODE_PRIVATE)
    private const val KEY = "homeLook"
    /** The ground of the user's own, kept until 0.99.47; dropped when a look is next chosen. */
    private const val OLD_CUSTOM_KEY = "homeGround"
}

/**
 * The library in its look: its surfaces, words and lines taken from the
 * look, everything else - the accent above all - left as the theme has it.
 */
@Composable
internal fun HomeLookTheme(content: @Composable () -> Unit) {
    val colors = HomeLooks.look.colors(isDarkTheme())
    val base = MaterialTheme.colorScheme
    val indication = androidx.compose.foundation.LocalIndication.current
    // Always inside the one MaterialTheme, the default look too: wrapping the
    // library only for some looks put it in a different place in the tree for
    // the others, and changing look rebuilt it - closing what was open on it.
    MaterialTheme(
        colorScheme = if (colors == null) base else base.copy(
            background = colors.top,
            onBackground = colors.ink,
            surface = colors.card,
            onSurface = colors.ink,
            onSurfaceVariant = colors.quiet,
            outlineVariant = colors.line,
            surfaceContainerLowest = colors.paper,
            surfaceContainerLow = colors.card,
            surfaceContainer = colors.card,
        ),
        shapes = MaterialTheme.shapes,
        typography = MaterialTheme.typography,
    ) {
        // A theme hands out its own press indication; the skin's is carried in.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.foundation.LocalIndication provides indication, content = content)
    }
}

/** The look in use, or null for the theme's own plain surface. */
@Composable
internal fun homeLookColors(): HomeLookColors? = HomeLooks.look.colors(isDarkTheme())

/** The colour of the look's ground, for what fades into it; null for the theme's surface. */
@Composable
internal fun homeLookTop(): Color? = HomeLooks.look.colors(isDarkTheme())?.top

/** A small desk with two cards on it, in [colors]; the theme's surface for none. */
@Composable
private fun LookSwatch(colors: HomeLookColors?, chosen: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val card = colors?.card ?: scheme.surfaceContainerLowest
    Box(
        modifier
            .clip(Ui.Shape.chip)
            .background(scheme.surface)
            .drawBehind { colors?.drawGround(this) }
            .border(if (chosen) 2.5.dp else 1.dp, if (chosen) scheme.primary else scheme.outlineVariant, Ui.Shape.chip)
            .padding(Ui.Space.s),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
            repeat(2) { Box(Modifier.width(22.dp).height(32.dp).clip(Ui.Shape.badge).background(card)) }
        }
    }
}

/** Each look as a little desk, the one in use ringed. */
@Composable
internal fun HomeLookPicker(onPicked: (HomeLook) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val dark = isDarkTheme()
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
        HomeLook.entries.forEach { look ->
            val chosen = HomeLooks.look == look
            Column(
                Modifier
                    .clip(Ui.Shape.control)
                    .clickable(role = Role.RadioButton) { HomeLooks.set(context, look); onPicked(look) }
                    .semantics { contentDescription = look.label; selected = chosen }
                    .padding(Ui.Space.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                LookSwatch(look.colors(dark), chosen, Modifier.size(72.dp, 54.dp))
                Text(look.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Ui.Space.xs))
            }
        }
    }
}
