package com.notesis

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** One thing the selection bar can do, for the layouts to place. */
internal data class SelectionAct(val label: String, val icon: ImageVector, val danger: Boolean = false, val onClick: () -> Unit)

/**
 * What the lasso caught and what can be done with it, in one of the drawn
 * candidates (see [DesignChoices]). Every candidate has every action the
 * plain bar has; they differ in what comes first and what folds away.
 */
@Composable
internal fun LassoActionsCandidate(
    variant: DesignVariant,
    count: Int,
    acts: List<SelectionAct>,
    onTransform: ((scale: Float, degrees: Float) -> Unit)?,
    recolorChoices: List<Int>,
    onRecolorTo: ((Int) -> Unit)?,
    onDone: () -> Unit,
    modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val title = countNoun(count, "item")
    val delete = acts.filter { it.danger }
    val rest = acts.filter { !it.danger }
    when (variant) {
        // A: a dark capsule of icons with their names under them.
        DesignVariant.A, DesignVariant.CURRENT, DesignVariant.FRESH -> Surface(modifier, shape = Ui.Shape.sheet, color = scheme.inverseSurface,
            contentColor = scheme.inverseOnSurface, shadowElevation = 6.dp) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Ui.Space.s, vertical = Ui.Space.xs),
                verticalAlignment = Alignment.CenterVertically) {
                if (onTransform != null) {
                    PillButton("Smaller", Reicons.Remove, scheme.inverseOnSurface) { onTransform(0.8f, 0f) }
                    PillButton("Larger", Reicons.Add, scheme.inverseOnSurface) { onTransform(1.25f, 0f) }
                    PillButton("Turn", Reicons.Refresh, scheme.inverseOnSurface) { onTransform(1f, 15f) }
                }
                if (onRecolorTo != null && recolorChoices.isNotEmpty()) RecolorButton(recolorChoices, onRecolorTo, scheme.inverseOnSurface)
                rest.forEach { PillButton(it.label, it.icon, scheme.inverseOnSurface, it.onClick) }
                // A soft coral on the dark capsule: readable, and plainly not one of the others.
                delete.forEach { PillButton(it.label, it.icon, Color(0xFFF0A48A), it.onClick) }
                PillButton("Done", Reicons.Check, scheme.inverseOnSurface, onDone)
            }
        }
        // B: what was chosen, a few of the likeliest actions and one plain Done.
        DesignVariant.B -> SkinSurface(modifier = modifier) {
            Row(Modifier.padding(horizontal = Ui.Space.m, vertical = Ui.Space.s), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                Column(Modifier.widthIn(min = 88.dp).padding(end = Ui.Space.s)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text("Drag to move", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                }
                rest.take(3).forEach { TextButton(onClick = it.onClick) { Text(it.label) } }
                var more by remember { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { more = true }) { Text("More") }
                    DropdownMenu(more, onDismissRequest = { more = false }) {
                        if (onTransform != null) {
                            DropdownMenuItem(text = { Text("Smaller") }, onClick = { onTransform(0.8f, 0f) })
                            DropdownMenuItem(text = { Text("Larger") }, onClick = { onTransform(1.25f, 0f) })
                            DropdownMenuItem(text = { Text("Turn 15°") }, onClick = { onTransform(1f, 15f) })
                        }
                        if (onRecolorTo != null) recolorChoices.distinct().take(1).forEach { argb ->
                            DropdownMenuItem(text = { Text("Pen colour") }, onClick = { more = false; onRecolorTo(argb) })
                        }
                        rest.drop(3).forEach { act -> DropdownMenuItem(text = { Text(act.label) }, onClick = { more = false; act.onClick() }) }
                        delete.forEach { act -> DropdownMenuItem(text = { Text(act.label, color = scheme.error) }, onClick = { more = false; act.onClick() }) }
                    }
                }
                Button(onClick = onDone) { Text("Done") }
            }
        }
        // C: the selection's look changed right on the bar - size and colour - and the rest beneath.
        DesignVariant.C -> SkinSurface(modifier = modifier) {
            Column(Modifier.padding(Ui.Space.s), verticalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                    Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = Ui.Space.xs))
                    if (onTransform != null) Row(Modifier.clip(Ui.Shape.chip).border(1.dp, scheme.outlineVariant, Ui.Shape.chip)) {
                        StepIcon(Reicons.Remove, "Smaller") { onTransform(0.8f, 0f) }
                        StepIcon(Reicons.Add, "Larger") { onTransform(1.25f, 0f) }
                        StepIcon(Reicons.Refresh, "Turn 15°") { onTransform(1f, 15f) }
                    }
                    if (onRecolorTo != null) recolorChoices.distinct().take(5).forEach { argb ->
                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(argb or 0xFF000000.toInt()))
                            .border(1.dp, scheme.outlineVariant, CircleShape).clickable(role = Role.Button) { onRecolorTo(argb) })
                    }
                    Spacer(Modifier.width(Ui.Space.xs))
                    Button(onClick = onDone) { Text("Done") }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    rest.forEach { TextButton(onClick = it.onClick) { Text(it.label) } }
                    delete.forEach { TextButton(onClick = it.onClick) { Text(it.label, color = scheme.error) } }
                }
            }
        }
        // D: a small sheet - what was chosen, big buttons, and that a delete can be undone.
        DesignVariant.D -> SkinSurface(modifier = modifier.widthIn(max = 460.dp)) {
            Column(Modifier.padding(Ui.Space.m), verticalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDone) { Text("Done") }
                }
                val tiles = buildList {
                    if (onTransform != null) {
                        add(SelectionAct("Smaller", Reicons.Remove) { onTransform(0.8f, 0f) })
                        add(SelectionAct("Larger", Reicons.Add) { onTransform(1.25f, 0f) })
                    }
                    if (onRecolorTo != null && recolorChoices.isNotEmpty()) add(SelectionAct("Pen colour", Reicons.Palette) { onRecolorTo(recolorChoices.first()) })
                    addAll(rest)
                    addAll(delete)
                }
                for (start in tiles.indices step 4) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                        repeat(4) { i ->
                            val t = tiles.getOrNull(start + i)
                            if (t == null) Spacer(Modifier.weight(1f)) else Column(
                                Modifier.weight(1f).heightIn(min = 60.dp).clip(Ui.Shape.control)
                                    .background(if (t.danger) scheme.errorContainer else scheme.surfaceContainerHigh)
                                    .clickable(role = Role.Button, onClick = t.onClick).padding(Ui.Space.xs),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(Ui.Space.xs, Alignment.CenterVertically),
                            ) {
                                val tint = if (t.danger) scheme.onErrorContainer else scheme.onSurface
                                Icon(t.icon, contentDescription = null, modifier = Modifier.size(Ui.Icon.small), tint = tint)
                                Text(t.label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                Text("Drag to move. A delete can be undone.", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PillButton(label: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    Column(
        Modifier.widthIn(min = 52.dp).clip(Ui.Shape.chip).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Ui.Space.xs, vertical = Ui.Space.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(Ui.Icon.small), tint = tint)
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
    }
}

@Composable
private fun RecolorButton(choices: List<Int>, onRecolorTo: (Int) -> Unit, tint: Color) {
    var picking by remember { mutableStateOf(false) }
    Box {
        PillButton("Colour", Reicons.Palette, tint) { picking = true }
        DropdownMenu(picking, onDismissRequest = { picking = false }) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                choices.distinct().forEach { argb ->
                    Box(Modifier.padding(4.dp).size(30.dp).clip(CircleShape).background(Color(argb or 0xFF000000.toInt()))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        .clickable { picking = false; onRecolorTo(argb) })
                }
            }
        }
    }
}

@Composable
private fun StepIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(36.dp).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(Ui.Icon.small))
    }
}
