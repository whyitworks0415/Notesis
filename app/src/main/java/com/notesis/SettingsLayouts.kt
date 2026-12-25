package com.notesis

import androidx.compose.runtime.remember
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The settings sidebar's first screen in one of the drawn candidates (see
 * [DesignChoices]). The sidebar holds settings only: of its quick actions it
 * keeps the four that act on the screen in front of you - the screen lock,
 * turning the page, zoom and the bar's dock - and the pages, the tools, the
 * agent, the terminal and split notes are left to the functions menu, which
 * already has them.
 */
@Composable
internal fun SettingsRootCandidate(
    variant: DesignVariant,
    quickActions: List<GlassToolbarAction>,
    sections: List<SettingsPage>,
    onOpen: (SettingsPage) -> Unit,
) {
    val byId = quickActions.filter { it.id.isNotEmpty() }.associateBy { it.id }
    val quick = SETTINGS_QUICK.mapNotNull { byId[it] }
    val groups = SETTINGS_GROUPS.map { (title, pages) -> title to pages.filter { it in sections } }
        .plus("More" to sections.filter { page -> SETTINGS_GROUPS.none { page in it.second } })
        .filter { it.second.isNotEmpty() }
    when (variant) {
        DesignVariant.A, DesignVariant.C, DesignVariant.CURRENT, DesignVariant.FRESH -> {
            QuickSwitches(quick)
            groups.forEach { (title, pages) ->
                SettingsSectionHeader(title)
                Column { pages.forEach { SettingsDetailRow(it) { onOpen(it) } } }
            }
        }
        DesignVariant.B -> {
            var query by rememberSaveable { mutableStateOf("") }
            OutlinedTextField(query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Find a setting") },
                leadingIcon = { AppIcon(AppIcons.search, null, Modifier.size(Ui.Icon.small)) })
            if (query.isBlank()) {
                QuickSwitches(quick)
                ActionGridOf(sections, columns = 2) { page, slot -> SettingsCard(page, slot) { onOpen(page) } }
            } else {
                val found = sections.filter {
                    matchesQuery(query, it.title, L10n.tr(it.title)) || matchesQuery(query, it.subtitle, L10n.tr(it.subtitle))
                }
                if (found.isEmpty()) SettingsNote("Nothing by that name")
                Column { found.forEach { SettingsDetailRow(it) { onOpen(it) } } }
            }
        }
        DesignVariant.D -> {
            var whole by rememberSaveable { mutableStateOf(false) }
            TwoTabs("This note", "Whole app", whole) { whole = it }
            if (!whole) {
                Column { quick.forEach { QuickLine(it) } }
                if (SettingsPage.NOTE_VIEW in sections) SettingsDetailRow(SettingsPage.NOTE_VIEW) { onOpen(SettingsPage.NOTE_VIEW) }
                SettingsNote("Pen, touch, appearance, the toolbar, web and AI, saving and diagnostics are under Whole app.")
            } else {
                groups.forEach { (title, pages) ->
                    val rest = pages.filter { it != SettingsPage.NOTE_VIEW }
                    if (rest.isNotEmpty()) {
                        SettingsSectionHeader(title)
                        Column { rest.forEach { SettingsDetailRow(it) { onOpen(it) } } }
                    }
                }
            }
        }
    }
}

/**
 * Candidate C's rail: every section as an icon down the side, the one open
 * filled in, so moving between sections takes one tap and no Back.
 */
@Composable
internal fun SettingsRail(sections: List<SettingsPage>, current: SettingsPage, onOpen: (SettingsPage) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.width(60.dp).fillMaxHeight().background(scheme.surfaceContainerHigh).padding(vertical = Ui.Space.s),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Ui.Space.xs),
    ) {
        (listOf(SettingsPage.ROOT) + sections).forEach { page ->
            val on = page == current
            val contact = remember { MutableInteractionSource() }
            Box(
                Modifier.size(Ui.Size.touchCompact).contactMotion(contact).clip(Ui.Shape.control)
                    .background(if (on) scheme.onSurface else scheme.surfaceContainerHigh)
                    .clickable(contact, LocalIndication.current, role = Role.Tab) { onOpen(page) }
                    .semantics { contentDescription = L10n.tr(page.title); selected = on },
                contentAlignment = Alignment.Center,
            ) {
                AppIcon(page.icon(), null, Modifier.size(Ui.Icon.small), tint = if (on) scheme.surface else scheme.onSurfaceVariant)
            }
        }
    }
}

/** The four screen switches as one row of equal buttons, the ones that are on filled in. */
@Composable
private fun QuickSwitches(quick: List<GlassToolbarAction>) {
    if (quick.isEmpty()) return
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
        quick.forEach { action ->
            val on = action.selected
            val contact = remember { MutableInteractionSource() }
            Column(
                Modifier.weight(1f).heightIn(min = 60.dp).contactMotion(contact, action.enabled).clip(Ui.Shape.control)
                    .background(if (on) scheme.onSurface else scheme.surfaceContainerHigh)
                    .clickable(contact, LocalIndication.current, enabled = action.enabled, role = Role.Button) { action.onClick() }
                    .semantics(mergeDescendants = true) { if (on) selected = true }
                    .padding(Ui.Space.xs),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Ui.Space.xs, Alignment.CenterVertically),
            ) {
                AppIcon(action.icon, null, Modifier.size(Ui.Icon.small), tint = if (on) scheme.surface else scheme.onSurface)
                Text(action.label, style = MaterialTheme.typography.labelSmall, color = if (on) scheme.surface else scheme.onSurface,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

/** A screen switch as a line, for the "this note" tab. */
@Composable
private fun QuickLine(action: GlassToolbarAction) {
    val scheme = MaterialTheme.colorScheme
    val contact = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().height(52.dp).contactMotion(contact, action.enabled).clickable(contact, LocalIndication.current, enabled = action.enabled, role = Role.Button) { action.onClick() }
            .semantics(mergeDescendants = true) { if (action.selected) selected = true }
            .padding(horizontal = Ui.Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(action.icon, null, Modifier.size(Ui.Icon.regular), tint = if (action.selected) scheme.primary else scheme.onSurface)
        Spacer(Modifier.width(Ui.Space.l))
        Text(action.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (action.selected) Text("On", style = MaterialTheme.typography.labelMedium, color = scheme.primary)
    }
}

/** A section with what is in it underneath its name. */
@Composable
private fun SettingsDetailRow(page: SettingsPage, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val contact = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).contactMotion(contact).clickable(contact, LocalIndication.current, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = L10n.tr(page.title) }
            .padding(horizontal = Ui.Space.xs, vertical = Ui.Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(Ui.Shape.chip).background(scheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            AppIcon(page.icon(), null, Modifier.size(Ui.Icon.small), tint = scheme.onSurface)
        }
        Spacer(Modifier.width(Ui.Space.m))
        Column(Modifier.weight(1f)) {
            Text(page.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (page.subtitle.isNotEmpty()) Text(page.subtitle, style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        AppIcon(Reicons.ChevronRight, null, Modifier.size(Ui.Icon.small), tint = scheme.outline)
    }
}

/** A section as a card of candidate B's grid. */
@Composable
private fun SettingsCard(page: SettingsPage, modifier: Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val contact = remember { MutableInteractionSource() }
    Column(
        modifier.height(84.dp).contactMotion(contact).clip(Ui.Shape.control).background(scheme.surfaceContainerLow)
            .clickable(contact, LocalIndication.current, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = L10n.tr(page.title) }
            .padding(Ui.Space.m),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        AppIcon(page.icon(), null, Modifier.size(Ui.Icon.regular), tint = scheme.onSurface)
        Text(page.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Two tabs as one segmented control. */
@Composable
private fun TwoTabs(left: String, right: String, rightChosen: Boolean, onChoose: (Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(Ui.Shape.control).background(scheme.surfaceContainerHigh).padding(3.dp)) {
        listOf(false to left, true to right).forEach { (isRight, label) ->
            val on = isRight == rightChosen
            Box(
                Modifier.weight(1f).height(38.dp).clip(Ui.Shape.chip).background(if (on) scheme.surface else scheme.surfaceContainerHigh)
                    .clickable(role = Role.Tab) { onChoose(isRight) }.semantics { selected = on },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) scheme.onSurface else scheme.onSurfaceVariant)
            }
        }
    }
}

/** [ActionGrid]'s rows for anything, not only actions. */
@Composable
private fun <T> ActionGridOf(items: List<T>, columns: Int, item: @Composable (T, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
        for (start in items.indices step columns) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                repeat(columns) { i ->
                    val it = items.getOrNull(start + i)
                    if (it == null) Spacer(Modifier.weight(1f)) else item(it, Modifier.weight(1f))
                }
            }
        }
    }
}
