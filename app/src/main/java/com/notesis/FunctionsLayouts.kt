package com.notesis

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The functions menu in one of the drawn candidates (see [DesignChoices]).
 * Every candidate reaches every action the menu was given: those it places
 * by name go where it puts them, and anything else falls into a last group,
 * so nothing goes missing. Undo and redo are in the menu's header; the bar's
 * size and side fold under one button, as they are set once and left.
 */
@Composable
internal fun FunctionsCandidate(
    variant: DesignVariant,
    sizeLevel: Int,
    mode: EditMode,
    config: ToolbarConfig,
    functions: List<List<GlassToolbarAction>>,
    onOpenNotes: () -> Unit,
    onClose: () -> Unit,
    onSizeLevel: (Int) -> Unit,
    onPick: (GlassToolbarTool) -> Unit,
) {
    val all = functions.flatten()
    val byId = all.filter { it.id.isNotEmpty() }.associateBy { it.id }
    fun act(action: GlassToolbarAction) {
        DesignChoices.used(action.id)
        if (action.opensNotes) onOpenNotes() else { onClose(); action.onClick() }
    }
    // The button-only bar has no tools of its own, so its menu carries the compact size's.
    val quick = if (sizeLevel == ToolbarConfig.BUTTON_ONLY_STAGE) config.tools(2) else emptyList()
    if (quick.isNotEmpty()) {
        GlassMenuGrid(quick.map { tool ->
            GlassToolbarAction(tool.label, tool.icon(), selected = tool.mode == mode) { onPick(tool) }
        }, columns = 4)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
    val named = FUNCTION_GROUPS.flatMap { it.ids } + FUNCTION_HEADER + FUNCTION_FOOT
    val extra = all.filter { it.id !in named }
    val groups = FUNCTION_GROUPS.map { g -> g.title to g.ids.mapNotNull { byId[it] } }
        .plus("More" to extra).filter { it.second.isNotEmpty() }
    val foot = FUNCTION_FOOT.mapNotNull { byId[it] }
    when (variant) {
        DesignVariant.A, DesignVariant.CURRENT -> {
            groups.forEach { (title, actions) ->
                GroupLabel(title)
                GlassMenuGrid(actions, columns = if (actions.size >= 4) 4 else 3, onAction = ::act)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            BarFoot(sizeLevel, onSizeLevel, onClose, foot, iconsOnly = true, onAction = ::act)
        }
        // The four used most as tiles, the rest by what they do, small: size says how often.
        DesignVariant.FRESH -> {
            val big = FUNCTION_BIG_FOUR.mapNotNull { byId[it] }
            ActionGrid(big, columns = 2, gap = Ui.Space.s) { action, slot -> FreshTile(action, slot) { act(action) } }
            groups.map { (title, actions) -> title to actions.filter { it !in big } }.filter { it.second.isNotEmpty() }
                .forEach { (title, actions) ->
                    GroupLabel(title)
                    Column { actions.forEach { FnRow(it) { act(it) } } }
                }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            BarFoot(sizeLevel, onSizeLevel, onClose, foot, iconsOnly = true, onAction = ::act)
        }
        DesignVariant.B -> {
            val big = FUNCTION_BIG_FOUR.mapNotNull { byId[it] }
            ActionGrid(big, columns = 2, gap = Ui.Space.s) { action, slot -> BigTile(action, slot, first = action == big.first()) { act(action) } }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column {
                groups.flatMap { it.second }.filter { it !in big }.forEach { FnRow(it) { act(it) } }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            BarFoot(sizeLevel, onSizeLevel, onClose, foot, iconsOnly = false, onAction = ::act)
        }
        DesignVariant.C -> {
            val tabs = groups.map { it.first } + "Bar"
            var tab by rememberSaveable { mutableStateOf(tabs.first()) }
            val scheme = MaterialTheme.colorScheme
            Row(Modifier.fillMaxWidth().heightIn(min = 300.dp)) {
                Column(
                    Modifier.width(92.dp).clip(Ui.Shape.control).background(scheme.surfaceContainerHigh).padding(Ui.Space.xs),
                    verticalArrangement = Arrangement.spacedBy(Ui.Space.xs),
                ) {
                    tabs.forEach { name ->
                        val on = name == tab
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(Ui.Shape.chip)
                                .background(if (on) scheme.surface else scheme.surfaceContainerHigh)
                                .clickable(role = Role.Tab) { tab = name }
                                .semantics { selected = on }
                                .padding(horizontal = Ui.Space.s),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(name, style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (on) scheme.onSurface else scheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Column(Modifier.weight(1f).padding(start = Ui.Space.xs)) {
                    if (tab == "Bar") {
                        BarControls(sizeLevel, onSizeLevel, onClose)
                        foot.forEach { FnRow(it) { act(it) } }
                    } else {
                        groups.firstOrNull { it.first == tab }?.second?.forEach { FnRow(it) { act(it) } }
                    }
                }
            }
        }
        DesignVariant.D -> {
            var query by rememberSaveable { mutableStateOf("") }
            OutlinedTextField(query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Find a function") },
                leadingIcon = { AppIcon(AppIcons.search, null, Modifier.size(Ui.Icon.small)) })
            val everything = groups.flatMap { it.second } + foot
            if (query.isBlank()) {
                val recent = DesignChoices.recentFunctions.mapNotNull { byId[it] }
                if (recent.isNotEmpty()) {
                    GroupLabel("Recent")
                    GlassMenuGrid(recent, columns = 4, onAction = ::act)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                Column { everything.filter { it !in recent }.forEach { FnRow(it) { act(it) } } }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                BarFoot(sizeLevel, onSizeLevel, onClose, emptyList(), iconsOnly = false, onAction = ::act)
            } else {
                val found = everything.filter { matchesQuery(query, it.label, L10n.tr(it.label)) }
                if (found.isEmpty()) Text("Nothing by that name", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(Ui.Space.s))
                Column { found.forEach { FnRow(it) { act(it) } } }
            }
        }
    }
}

/** Undo and redo for the menu's header, in every candidate. */
@Composable
internal fun FunctionsHeaderActions(functions: List<List<GlassToolbarAction>>) {
    val byId = functions.flatten().filter { it.id.isNotEmpty() }.associateBy { it.id }
    FUNCTION_HEADER.mapNotNull { byId[it] }.forEach { action ->
        IconButton(onClick = action.onClick, enabled = action.enabled, modifier = Modifier.size(Ui.Size.touchCompact)) {
            AppIcon(action.icon, action.label, Modifier.size(Ui.Icon.small))
        }
    }
}

@Composable
private fun GroupLabel(title: String) {
    Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Ui.Space.xs))
}

/** One function as a line: its icon, its name, and "On" while it is on. */
@Composable
private fun FnRow(action: GlassToolbarAction, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val tint = if (action.enabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.38f)
    val contact = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 46.dp).contactMotion(contact, action.enabled).clip(Ui.Shape.chip)
            .clickable(contact, LocalIndication.current, enabled = action.enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { if (action.selected) selected = true }
            .padding(horizontal = Ui.Space.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(action.icon, null, Modifier.size(Ui.Icon.small).contactMotion(contact, action.enabled, reach = ContactMotion.ICON),
            tint = if (action.selected) scheme.primary else tint)
        Spacer(Modifier.width(Ui.Space.m))
        Column(Modifier.weight(1f)) {
            Text(action.label, style = MaterialTheme.typography.bodyMedium, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!action.enabled && action.disabledReason != null) Text(action.disabledReason,
                style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (action.selected) Text("On", style = MaterialTheme.typography.labelMedium, color = scheme.primary)
    }
}

/**
 * One of the new menu's four tiles: its icon on a round spot at the start, its
 * name beside it. The spot fills with the accent while the function is on,
 * and stands up by itself under the pen.
 */
@Composable
private fun FreshTile(action: GlassToolbarAction, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val contact = remember { MutableInteractionSource() }
    val ink = if (action.enabled) scheme.onSurface else scheme.onSurface.copy(alpha = 0.38f)
    Row(
        modifier.heightIn(min = 60.dp).contactMotion(contact, action.enabled)
            .clip(RoundedCornerShape(nestedCorner(Ui.Corner.card))).background(scheme.onSurface.copy(alpha = 0.06f))
            .clickable(contact, LocalIndication.current, enabled = action.enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { if (action.selected) selected = true }
            .padding(Ui.Space.s),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Ui.Space.s),
    ) {
        Box(Modifier.size(36.dp).contactMotion(contact, action.enabled, reach = ContactMotion.ICON)
            .clip(CircleShape).background(if (action.selected) scheme.primary else scheme.onSurface.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center) {
            AppIcon(action.icon, null, Modifier.size(Ui.Icon.small), tint = if (action.selected) scheme.onPrimary else ink)
        }
        Text(action.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = ink,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
    }
}

/** One of candidate B's four big tiles; the first is drawn in ink, the rest on paper. */
@Composable
private fun BigTile(action: GlassToolbarAction, modifier: Modifier, first: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val fill = if (first) scheme.onSurface else scheme.surfaceContainerHigh
    val ink = if (first) scheme.surface else scheme.onSurface
    val contact = remember { MutableInteractionSource() }
    Column(
        modifier.height(84.dp).contactMotion(contact, action.enabled).clip(Ui.Shape.control).background(fill)
            .clickable(contact, LocalIndication.current, enabled = action.enabled, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { if (action.selected) selected = true }
            .padding(Ui.Space.m),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        AppIcon(action.icon, null, Modifier.size(Ui.Icon.regular), tint = ink)
        Text(action.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = ink,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The bar's size and side, folded under one button until it is wanted. */
@Composable
private fun BarFoot(
    sizeLevel: Int, onSizeLevel: (Int) -> Unit, onClose: () -> Unit,
    foot: List<GlassToolbarAction>, iconsOnly: Boolean, onAction: (GlassToolbarAction) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
        GlassActionButton("Bar size & place", AppIcons.editTools, Modifier.weight(1f), selected = open) { open = !open }
        if (iconsOnly) foot.forEach { action ->
            IconButton(onClick = { onAction(action) }, modifier = Modifier.size(Ui.Size.touchCompact)) {
                AppIcon(action.icon, action.label, Modifier.size(Ui.Icon.small),
                    tint = if (action.selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        } else foot.forEach { action ->
            GlassActionButton(action.label, action.icon, Modifier.weight(1f), selected = action.selected) { onAction(action) }
        }
    }
    if (open) BarControls(sizeLevel, onSizeLevel, onClose)
}

@Composable
private fun BarControls(sizeLevel: Int, onSizeLevel: (Int) -> Unit, onClose: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Ui.Space.s), modifier = Modifier.padding(vertical = Ui.Space.xs)) {
        Text("Toolbar size", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ToolbarStageSelector(sizeLevel, onSelect = { onClose(); onSizeLevel(it) })
        ToolbarOrientationChoice(sizeLevel, inMenu = true)
    }
}
