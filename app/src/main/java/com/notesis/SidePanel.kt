package com.notesis

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow

/**
 * What the one panel along the end edge can show, in the order of its tabs.
 * They are parts of a single panel, not panels of their own: the same tabs
 * head each of them, they share one width, and going from one to another
 * changes what the panel holds without the panel leaving.
 */
internal enum class SideSheetSlot(val title: String) {
    PAGES("Pages"), LAYERS("Layers"), AGENT("Agent"), WEB("Web"), SETTINGS("Settings"),
}

private fun SideSheetSlot.icon(): ImageVector = when (this) {
    SideSheetSlot.PAGES -> AppIcons.note
    SideSheetSlot.LAYERS -> AppIcons.layers
    SideSheetSlot.AGENT -> AppIcons.ai
    SideSheetSlot.WEB -> AppIcons.web
    SideSheetSlot.SETTINGS -> AppIcons.settings
}

/**
 * Which part stays when [opened] are open and [shown] was the one there: the
 * one just opened, which is any but [shown]; or [shown] if it is the only one
 * left; or none.
 */
internal fun nextSideSheet(shown: SideSheetSlot?, opened: List<SideSheetSlot>): SideSheetSlot? =
    opened.firstOrNull { it != shown } ?: opened.firstOrNull()

/**
 * The side panel of the screen that has one: which part it shows, and how to
 * change it. The parts are opened from many places (the bar, a gesture, a link
 * in the note), each by its own state, so this reads those states back through
 * [opened] rather than owning them.
 */
internal class SidePanelHost(
    private val opened: () -> List<SideSheetSlot>,
    private val close: (SideSheetSlot) -> Unit,
    /** A tab tapped: opens that part, whatever it takes to. */
    val pick: (SideSheetSlot) -> Unit,
) {
    var shown: SideSheetSlot? = null
        private set

    /** Whether the last change was from one part to another, so the panel itself was there throughout. */
    var swapped = false
        private set

    /**
     * Leaves one part open. Called by whichever part notices a change first;
     * calling it again changes nothing.
     */
    fun settle() {
        val now = opened()
        val keep = nextSideSheet(shown, now)
        if (keep != shown) {
            swapped = keep != null && shown != null
            shown = keep
        }
        now.forEach { if (it != keep) close(it) }
    }
}

internal object SidePanel {
    /** The open note's; null elsewhere, where the agent is the only part and there is nothing to change to. */
    var host by mutableStateOf<SidePanelHost?>(null)

    private var kept by mutableStateOf<Float?>(null)

    /** The tab the row of tabs last stood at, for the next part's row to slide from; not state, nothing redraws for it. */
    var tabAt: Float? = null

    /** How wide the panel was left, in dp, whichever part it was showing. */
    fun width(store: PenStore): Float = kept ?: store.settingsSidebarWidth

    fun keepWidth(store: PenStore, dp: Float) {
        kept = dp
        store.settingsSidebarWidth = dp
    }

    /** Settles the panel, and says whether the part now coming or going does so in place, without a slide. */
    fun changesInPlace(): Boolean {
        val here = host ?: return false
        here.settle()
        return here.swapped
    }
}

/**
 * How wide the web part is for a [requested] width in a window [screen] wide,
 * both in dp: as the other parts, but a site may be given more room.
 */
internal fun webPanelWidth(requested: Float, screen: Float): Float {
    if (screen < SETTINGS_SIDEBAR_FULL_BELOW_DP) return screen
    val ceiling = minOf(WEB_PANEL_MAX.value, screen - 48f).coerceAtLeast(SETTINGS_SIDEBAR_MIN_DP)
    val wanted = if (requested.isFinite()) requested else SETTINGS_SIDEBAR_DEFAULT_DP
    return wanted.coerceIn(SETTINGS_SIDEBAR_MIN_DP, ceiling)
}

/** The tabs at the head of every part of the side panel, [current] filled in. Nothing where there is one part only. */
@Composable
internal fun SidePanelTabs(
    current: SideSheetSlot,
    modifier: Modifier = Modifier,
    /** The web part's head takes the page's colours, and its tabs the ink that reads on them. */
    ink: Color? = null,
) {
    val host = SidePanel.host ?: return
    val scheme = MaterialTheme.colorScheme
    val on = ink ?: scheme.onSurface
    val off = ink?.copy(alpha = 0.75f) ?: scheme.onSurfaceVariant
    // Of the ink itself, so it shows as much on any look's panel and on any page's colour.
    val fill = on.copy(alpha = 0.12f)
    val moves = rememberMotionAllowed() && !LocalSkinSettings.current.highContrast
    // Each part heads itself with these tabs, so a change of part is a new row
    // of them: it starts from where the last one's pill stood.
    val slide = remember { Animatable(if (moves) SidePanel.tabAt ?: current.ordinal.toFloat() else current.ordinal.toFloat()) }
    LaunchedEffect(current, moves) {
        SidePanel.tabAt = current.ordinal.toFloat()
        if (moves) slide.animateTo(current.ordinal.toFloat(), MaterialMotion.tab()) else slide.snapTo(current.ordinal.toFloat())
    }
    SideTabRow(
        count = SideSheetSlot.entries.size,
        at = { slide.value },
        fill = fill,
        modifier = modifier.fillMaxWidth().selectableGroup().padding(start = Ui.Space.s, end = Ui.Space.s, top = Ui.Space.s),
    ) {
        SideSheetSlot.entries.forEach { slot ->
            val chosen = slot == current
            val contact = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .heightIn(min = Ui.Size.touch)
                    .contactMotion(contact)
                    .clip(Ui.Shape.control)
                    .clickable(contact, LocalIndication.current, role = Role.Tab) { if (!chosen) host.pick(slot) }
                    .semantics(mergeDescendants = true) { selected = chosen }
                    .padding(vertical = Ui.Space.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                AppIcon(slot.icon(), null, Modifier.size(Ui.Icon.small), tint = if (chosen) on else off)
                Text(slot.title, style = MaterialTheme.typography.labelSmall, color = if (chosen) on else off,
                    fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** How much wider than the others the tab in hand stands. */
private const val TAB_WIDER = 0.45f

/**
 * Where [count] tabs begin, across a row [width] wide with [gap] between
 * them, and in the last place where the row ends: the one the pill is at
 * ([at], a place between tabs while it slides) is wider, and its neighbours
 * give up the room.
 */
internal fun sideTabEdges(count: Int, at: Float, width: Float, gap: Float): FloatArray {
    val weights = FloatArray(count) { 1f + TAB_WIDER * (1f - kotlin.math.abs(it - at)).coerceIn(0f, 1f) }
    val unit = (width - gap * (count - 1)).coerceAtLeast(0f) / weights.sum().coerceAtLeast(1f)
    val edges = FloatArray(count + 1)
    for (i in 0 until count) edges[i + 1] = edges[i] + weights[i] * unit + gap
    return edges
}

/** The tabs side by side with one pill under them, all placed from [at], so a slide measures the row and composes nothing. */
@Composable
private fun SideTabRow(count: Int, at: () -> Float, fill: Color, modifier: Modifier, tabs: @Composable () -> Unit) {
    val corner = Ui.Corner.control
    Layout(tabs, modifier.drawBehind {
        val gap = Ui.Space.xs.toPx()
        val here = at().coerceIn(0f, count - 1f)
        val edges = sideTabEdges(count, here, size.width, gap)
        val from = here.toInt().coerceAtMost(count - 1)
        val to = (from + 1).coerceAtMost(count - 1)
        val part = here - from
        val left = edges[from] + (edges[to] - edges[from]) * part
        val right = edges[from + 1] + (edges[to + 1] - edges[from + 1]) * part - gap
        drawRoundRect(fill, androidx.compose.ui.geometry.Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - right else left, 0f),
            androidx.compose.ui.geometry.Size(right - left, size.height), CornerRadius(corner.toPx()))
    }) { measurables, constraints ->
        val gap = Ui.Space.xs.toPx()
        val edges = sideTabEdges(count, at().coerceIn(0f, count - 1f), constraints.maxWidth.toFloat(), gap)
        val placed = measurables.mapIndexed { i, m ->
            m.measure(Constraints.fixedWidth((edges[i + 1] - edges[i] - gap).toInt().coerceAtLeast(0)))
        }
        layout(constraints.maxWidth, placed.maxOfOrNull { it.height } ?: 0) {
            placed.forEachIndexed { i, p -> p.placeRelative(edges[i].toInt(), 0) }
        }
    }
}
