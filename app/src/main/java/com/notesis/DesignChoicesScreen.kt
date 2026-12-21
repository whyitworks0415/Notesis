package com.notesis

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

/**
 * Appearance → Layouts: each part of the app that has drawn candidates, and
 * a choice of them, applied at once so it can be tried where it is used.
 */
@Composable
internal fun DesignChoicesGroup() {
    val context = LocalContext.current
    SettingsNote("Try the drawn layouts where they are used. Each part keeps its choice; \u2013 is the layout as it was.")
    DesignArea.entries.forEach { area ->
        val chosen = DesignChoices.of(area)
        Column(verticalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
            Text(area.title, style = MaterialTheme.typography.titleSmall)
            Text(area.nameOf(chosen), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                DesignVariant.entries.forEach { variant ->
                    SettingsChoiceChip(selected = chosen == variant, onClick = { DesignChoices.set(context, area, variant) },
                        label = variant.letter)
                }
            }
        }
    }
}
