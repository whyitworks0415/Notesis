package com.notesis

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Which of the drawn layout candidates each part of the app is shown in, so
 * the owner can try them on the tablet and keep the one that reads best.
 * [CURRENT] is the layout as it was; A to D are the candidates of the design
 * canvas, in its order. Nothing here moves a feature: every variant reaches
 * the same actions, only grouped and placed differently.
 */
internal enum class DesignVariant(val letter: String) { CURRENT("–"), A("A"), B("B"), C("C"), D("D"),
    /** The app's present design, where a part has been drawn anew; see [DesignArea.fresh]. */
    FRESH("★"),
}

/** The parts that have candidates, with each candidate's short name. */
internal enum class DesignArea(val title: String, val names: List<String>, val fresh: Boolean = false) {
    FUNCTIONS("Functions menu", listOf("Grouped by what it does", "Big four and a list", "Two panes", "Find and recent"), fresh = true),
    SETTINGS("Settings sidebar", listOf("Four groups", "Find and cards", "Icon rail", "This note and whole app")),
    PEN_POPUP("Pen settings", listOf("Stroke first, colour folded", "Saved pens first", "Three tabs", "Exact numbers")),
    HOME("Library", listOf("Continue-writing shelf", "Wide cards", "By date", "Large covers"), fresh = true),
    SELECTION_BAR("Selection bar", listOf("Dark capsule", "Short bar with Done", "Size and colour on the bar", "Small sheet")),
    ;

    /** The candidate's name, or what [DesignVariant.CURRENT] means. */
    fun nameOf(variant: DesignVariant): String =
        when (variant) {
            DesignVariant.CURRENT -> "As it was"
            DesignVariant.FRESH -> "New design"
            else -> names[variant.ordinal - 1]
        }

    /** What this part looks like until a layout is chosen. */
    val default: DesignVariant get() = if (fresh) DesignVariant.FRESH else DesignVariant.CURRENT

    /** The layouts offered for it, the default first. */
    val offered: List<DesignVariant> get() =
        listOf(default) + DesignVariant.entries.filter { it != default && (it != DesignVariant.FRESH || fresh) }
}

/** What an action in the functions menu is, so a layout can place it wherever it puts that kind of thing. */
internal object Fn {
    const val UNDO = "undo"
    const val REDO = "redo"
    const val PICTURE = "picture"
    const val TOOLS = "tools"
    const val LAYERS = "layers"
    const val MIC = "mic"
    const val CAPTURE = "capture"
    const val TEXT = "text"
    const val PAGES = "pages"
    const val SPLIT = "split"
    const val STUDIO = "studio"
    const val PIN = "pin"
    const val TUTORIAL = "tutorial"
    const val SETTINGS = "settings"

    /** The settings sidebar's quick actions that act on the screen in front of you. */
    const val DOCK = "dock"
    const val ROTATE = "rotate"
    const val SCREEN = "screen"
    const val ZOOM = "zoom"
}

/** One labelled group of a functions layout: its title and the actions in it, in order. */
internal data class FnGroup(val title: String, val ids: List<String>)

/**
 * The groups of the "grouped" layouts: what puts something on the page, what
 * changes what you see, the helpers, and the bar itself. Undo and redo sit
 * in the menu's header in every candidate, and settings, the tutorial and
 * the pin are at the foot, so they are not listed in a group.
 */
internal val FUNCTION_GROUPS = listOf(
    FnGroup("Insert", listOf(Fn.PICTURE, Fn.TEXT, Fn.CAPTURE, Fn.MIC)),
    FnGroup("View", listOf(Fn.PAGES, Fn.SPLIT, Fn.LAYERS)),
    FnGroup("Helpers", listOf(Fn.TOOLS, Fn.STUDIO)),
)

/** What candidate B shows as its four big tiles. */
internal val FUNCTION_BIG_FOUR = listOf(Fn.PAGES, Fn.PICTURE, Fn.TEXT, Fn.TOOLS)

/** At the menu's foot in every candidate. */
internal val FUNCTION_FOOT = listOf(Fn.PIN, Fn.TUTORIAL, Fn.SETTINGS)

/** In the menu's header in every candidate. */
internal val FUNCTION_HEADER = listOf(Fn.UNDO, Fn.REDO)

/**
 * Every action that a candidate's layout does not place by name, in the
 * order it was given: a function added later still shows up somewhere rather
 * than going missing from the menu.
 */
internal fun unplacedFunctions(given: List<String>, placed: Collection<String>): List<String> =
    given.filter { it.isNotEmpty() && it !in placed }

/** The recently used functions, newest first, at most [max], [id] moved to the front. */
internal fun pushRecent(recent: List<String>, id: String, max: Int = 4): List<String> =
    (listOf(id) + recent.filter { it != id }).take(max)

private const val HANGUL_BASE = 0xAC00
private const val HANGUL_LAST = 0xD7A3
private val INITIALS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"

/** The first consonant of each Hangul syllable in [text]; anything else as it is. */
internal fun initialConsonants(text: String): String = buildString {
    for (c in text) {
        val code = c.code
        if (code in HANGUL_BASE..HANGUL_LAST) append(INITIALS[(code - HANGUL_BASE) / 588]) else append(c)
    }
}

/**
 * Whether [query] finds a function or a setting named [english] (shown as
 * [shown], its translation): any part of either name, case aside, or the
 * first consonants of the Korean name - "ㄱㅅ" finds 글상자.
 */
internal fun matchesQuery(query: String, english: String, shown: String): Boolean {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return true
    if (english.lowercase().contains(q) || shown.lowercase().contains(q)) return true
    val compact = q.replace(" ", "")
    return compact.all { it in INITIALS } && initialConsonants(shown.replace(" ", "")).contains(compact)
}

/** The settings sections in the four groups of candidates A and C. */
internal val SETTINGS_GROUPS: List<Pair<String, List<SettingsPage>>> = listOf(
    "Writing" to listOf(SettingsPage.PEN, SettingsPage.TOUCH),
    "Screen" to listOf(SettingsPage.APPEARANCE, SettingsPage.TOOLBAR, SettingsPage.NOTE_VIEW),
    "Connections" to listOf(SettingsPage.WEB),
    "Keeping" to listOf(SettingsPage.SAVE_RESET, SettingsPage.DIAGNOSTICS),
)

/** The quick actions a settings candidate keeps: only those that act on the screen in front of you. */
internal val SETTINGS_QUICK = listOf(Fn.SCREEN, Fn.ROTATE, Fn.ZOOM, Fn.DOCK)

/**
 * The layout [area] was left in: [now] as saved since some parts were drawn
 * anew, else [before]. A lettered candidate from before is still wanted; "as it
 * was" from before was only the default of its day, so the new design is shown.
 */
internal fun savedVariant(area: DesignArea, now: String?, before: String?): DesignVariant {
    fun read(name: String?) = area.offered.firstOrNull { it.name == name }
    return read(now) ?: read(before)?.takeIf { it != DesignVariant.CURRENT } ?: area.default
}

/** The choices, kept on this tablet. */
internal object DesignChoices {
    private val chosen = mutableStateMapOf<DesignArea, DesignVariant>()
    var recentFunctions by mutableStateOf(emptyList<String>())
        private set
    private var store: android.content.SharedPreferences? = null

    fun of(area: DesignArea): DesignVariant = chosen[area] ?: area.default

    fun load(context: Context) {
        val prefs = context.getSharedPreferences("pens", Context.MODE_PRIVATE)
        store = prefs
        for (area in DesignArea.entries) {
            chosen[area] = savedVariant(area, prefs.getString(KEY_NOW + area.name, null), prefs.getString(KEY + area.name, null))
        }
        recentFunctions = prefs.getString(RECENT_KEY, null).orEmpty().split(',').filter { it.isNotEmpty() }
    }

    fun set(context: Context, area: DesignArea, variant: DesignVariant) {
        chosen[area] = variant
        context.getSharedPreferences("pens", Context.MODE_PRIVATE).edit().putString(KEY_NOW + area.name, variant.name).apply()
    }

    /** Remembers a function as just used, for candidate D's recent row. */
    fun used(id: String) {
        if (id.isEmpty()) return
        recentFunctions = pushRecent(recentFunctions, id)
        store?.edit()?.putString(RECENT_KEY, recentFunctions.joinToString(","))?.apply()
    }

    /** Kept under before any part was drawn anew. */
    private const val KEY = "design."
    private const val KEY_NOW = "design.v2."
    private const val RECENT_KEY = "design.recentFunctions"
}

/** How many notes candidate A's continue-writing shelf holds. */
internal const val HOME_SHELF = 4

/** The headings of candidate C's library, by [timeBucket]. */
internal val TIME_BUCKETS = listOf("Today", "Yesterday", "This week", "This month", "Earlier")

/**
 * Which of [TIME_BUCKETS] a note last changed at [modified] falls under, seen
 * at [now]: by whole days in the tablet's time zone, so a note from late last
 * night is yesterday's even an hour later.
 */
internal fun timeBucket(modified: Long, now: Long, zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Int {
    fun day(t: Long) = Math.floorDiv(t + zone.getOffset(t), 86_400_000L)
    val days = day(now) - day(modified)
    return when {
        days <= 0 -> 0
        days == 1L -> 1
        days < 7 -> 2
        days < 31 -> 3
        else -> 4
    }
}
