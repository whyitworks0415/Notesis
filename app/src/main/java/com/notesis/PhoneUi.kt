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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/*
 * Dedicated Phone UI (compact screens with shortest edge < 600dp):
 * Replaces the oversized tablet floating toolbar with a slim, single-row top
 * bar and an ergonomic thumb-zone bottom tool dock + expandable pen/tool tray,
 * plus a one-thumb bottom action bar on the Library screen.
 */

internal const val PHONE_SHORT_EDGE_DP = 600

/** True on phones (portrait or landscape) where the tablet toolbar is too wide/tall. */
internal fun isPhoneLayout(screenWidthDp: Int, screenHeightDp: Int): Boolean =
    minOf(screenWidthDp, screenHeightDp) < PHONE_SHORT_EDGE_DP

internal data class PhoneDockMetrics(
    val buttonSizeDp: Float,
    val spacingDp: Float,
    val horizontalPaddingDp: Float,
    val slotCount: Int,
) {
    /** Total width needed by the dock; guaranteed to stay within [screenWidthDp]. */
    fun totalWidthDp(): Float =
        horizontalPaddingDp * 2f + slotCount * buttonSizeDp + (slotCount - 1).coerceAtLeast(0) * spacingDp
}

/**
 * Computes comfortable, non-overlapping touch-target dimensions for the phone
 * bottom dock on any phone width (320dp..599dp).
 */
internal fun computePhoneDockMetrics(screenWidthDp: Int, slotCount: Int = 6): PhoneDockMetrics {
    val safeSlots = slotCount.coerceAtLeast(1)
    val avail = (screenWidthDp - 16).coerceAtLeast(280).toFloat()
    val hPad = if (screenWidthDp < 360) 6f else 10f
    val spacing = if (screenWidthDp < 360) 2f else 6f
    val rawBtn = (avail - hPad * 2f - spacing * (safeSlots - 1)) / safeSlots
    val btn = rawBtn.coerceIn(40f, 48f)
    return PhoneDockMetrics(btn, spacing, hPad, safeSlots)
}

/** Slim single-row top bar for Phone Note screen: Back, Title, Undo, Redo, Page pill, Sync, Menu. */
@Composable
internal fun PhoneNoteTopBar(
    title: String,
    pageLabel: String,
    canUndo: Boolean,
    canRedo: Boolean,
    syncOnline: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPages: () -> Unit,
    onDeviceSync: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SkinSurface(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        corner = 28.dp,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                Icon(Reicons.ArrowBack, contentDescription = "Back")
            }
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
            )
            IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(38.dp)) {
                AppIcon(AppIcons.undo, "Undo", Modifier.size(20.dp))
            }
            IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(38.dp)) {
                AppIcon(AppIcons.redo, "Redo", Modifier.size(20.dp))
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable(onClick = onPages)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(pageLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
            Spacer(Modifier.width(4.dp))
            Box(Modifier.size(38.dp).clip(CircleShape).clickable(onClick = onDeviceSync), contentAlignment = Alignment.Center) {
                Icon(Reicons.Category, contentDescription = "Device sync", modifier = Modifier.size(20.dp))
                if (syncOnline) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF16A34A)),
                    )
                }
            }
            IconButton(onClick = onSettings, modifier = Modifier.size(38.dp)) {
                AppIcon(AppIcons.settings, "Settings", Modifier.size(20.dp))
            }
        }
    }
}

/**
 * Ergonomic thumb-zone bottom dock for phones with 6 clear tools + expandable
 * quick pen controls (colors & width) and compact extra tools tray.
 */
@Composable
internal fun PhoneNoteBottomDock(
    screenWidthDp: Int,
    mode: EditMode,
    pen: PenPreset,
    onMode: (EditMode) -> Unit,
    onQuickColor: (Int) -> Unit,
    onWidth: (Float) -> Unit,
    onFullPenSettings: () -> Unit,
    onPickImage: () -> Unit,
    onAddText: () -> Unit,
    onLayers: () -> Unit,
    onVoice: () -> Unit,
    onStudio: () -> Unit,
    onDeviceSync: () -> Unit,
    onAddPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val metrics = remember(screenWidthDp) { computePhoneDockMetrics(screenWidthDp, slotCount = 6) }
    var showPenTray by remember { mutableStateOf(false) }
    var showMoreTray by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showPenTray && mode in PenStore.DEFAULTS) {
            SkinSurface(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                corner = Ui.Corner.sheet,
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val swatches = listOf(
                            0xFF0F172A.toInt(), 0xFFDC2626.toInt(), 0xFF2563EB.toInt(),
                            0xFF16A34A.toInt(), 0xFFD97706.toInt(), 0xFF9333EA.toInt(),
                        )
                        for (c in swatches) {
                            val active = (pen.colorArgb and 0xFFFFFF) == (c and 0xFFFFFF)
                            Box(
                                Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(c))
                                    .border(if (active) 2.5.dp else 1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                    .clickable { onQuickColor(c) },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { showPenTray = false; onFullPenSettings() }) { Text("More") }
                    }
                    val range = PenStore.widthRange(mode, pen)
                    SkinSlider(
                        value = pen.width.coerceIn(range),
                        onValueChange = onWidth,
                        valueRange = range,
                        modifier = Modifier.fillMaxWidth(),
                        step = WIDTH_SLIDER_STEP,
                    )
                }
            }
        }

        if (showMoreTray) {
            SkinSurface(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                corner = Ui.Corner.sheet,
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsChoiceChip(selected = mode == EditMode.READ, onClick = { showMoreTray = false; onMode(EditMode.READ) }, label = "Read")
                        SettingsChoiceChip(selected = mode == EditMode.SHAPE, onClick = { showMoreTray = false; onMode(EditMode.SHAPE) }, label = "Shape")
                        if (AppExperience.isExpert) {
                            SettingsChoiceChip(selected = mode == EditMode.MASK, onClick = { showMoreTray = false; onMode(EditMode.MASK) }, label = "Mask")
                        }
                        SettingsChoiceChip(selected = false, onClick = { showMoreTray = false; onPickImage() }, label = "Picture")
                        SettingsChoiceChip(selected = false, onClick = { showMoreTray = false; onAddText() }, label = "+ Text")
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsChoiceChip(selected = false, onClick = { showMoreTray = false; onAddPage() }, label = "Add page")
                        if (AppExperience.isExpert) {
                            SettingsChoiceChip(selected = false, onClick = { showMoreTray = false; onLayers() }, label = "Layers")
                        }
                        SettingsChoiceChip(selected = false, onClick = { showMoreTray = false; onVoice() }, label = "Voice")
                        if (AppExperience.isExpert) {
                            SettingsChoiceChip(selected = false, onClick = { showMoreTray = false; onStudio() }, label = "Studio")
                        }
                        SettingsChoiceChip(selected = false, onClick = { showMoreTray = false; onDeviceSync() }, label = "Device sync")
                    }
                }
            }
        }

        SkinSurface(corner = 28.dp) {
            Row(
                Modifier.padding(horizontal = metrics.horizontalPaddingDp.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(metrics.spacingDp.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val btnSize = metrics.buttonSizeDp.dp
                PhoneDockButton(
                    selected = mode == EditMode.PEN,
                    size = btnSize,
                    label = "Pen",
                    accentColor = Color(pen.colorArgb or 0xFF000000.toInt()),
                    onClick = {
                        showMoreTray = false
                        if (mode == EditMode.PEN) showPenTray = !showPenTray
                        else { onMode(EditMode.PEN); showPenTray = false }
                    },
                ) { AppIcon(AppIcons.penTool, "Pen", Modifier.size(21.dp)) }

                PhoneDockButton(
                    selected = mode == EditMode.HIGHLIGHTER,
                    size = btnSize,
                    label = "Highlighter",
                    onClick = {
                        showMoreTray = false
                        if (mode == EditMode.HIGHLIGHTER) showPenTray = !showPenTray
                        else { onMode(EditMode.HIGHLIGHTER); showPenTray = false }
                    },
                ) { AppIcon(AppIcons.highlighterTool, "Highlighter", Modifier.size(21.dp)) }

                PhoneDockButton(
                    selected = mode == EditMode.ERASE,
                    size = btnSize,
                    label = "Eraser",
                    onClick = {
                        showMoreTray = false
                        if (mode == EditMode.ERASE) showPenTray = !showPenTray
                        else { onMode(EditMode.ERASE); showPenTray = false }
                    },
                ) { Icon(Reicons.Delete, contentDescription = "Eraser", modifier = Modifier.size(21.dp)) }

                PhoneDockButton(
                    selected = mode == EditMode.LASSO,
                    size = btnSize,
                    label = "Lasso",
                    onClick = { showPenTray = false; showMoreTray = false; onMode(EditMode.LASSO) },
                ) { AppIcon(AppIcons.capture, "Lasso", Modifier.size(21.dp)) }

                PhoneDockButton(
                    selected = mode == EditMode.TEXT,
                    size = btnSize,
                    label = "Text",
                    onClick = { showPenTray = false; showMoreTray = false; onMode(EditMode.TEXT) },
                ) { AppIcon(AppIcons.text, "Text", Modifier.size(21.dp)) }

                PhoneDockButton(
                    selected = showMoreTray,
                    size = btnSize,
                    label = "Tools",
                    onClick = { showPenTray = false; showMoreTray = !showMoreTray },
                ) { AppIcon(AppIcons.tools, "Tools", Modifier.size(21.dp)) }
            }
        }
    }
}

@Composable
private fun PhoneDockButton(
    selected: Boolean,
    size: androidx.compose.ui.unit.Dp,
    label: String,
    accentColor: Color? = null,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .then(
                if (selected && accentColor != null) Modifier.border(2.dp, accentColor, CircleShape)
                else Modifier,
            )
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

/** One-thumb bottom navigation bar for the Library screen on phones. */
@Composable
internal fun PhoneHomeBottomBar(
    syncOnline: Boolean,
    onNewNote: () -> Unit,
    onSharedTodo: () -> Unit,
    onDeviceSync: () -> Unit,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SkinSurface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        corner = 28.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onSharedTodo) { Text("Shared Todo", maxLines = 1) }
            TextButton(onClick = onDeviceSync) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (syncOnline) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF16A34A)))
                        Spacer(Modifier.width(5.dp))
                    }
                    Text("Devices", maxLines = 1)
                }
            }
            IconButton(onClick = onSearch) { AppIcon(AppIcons.search, "Search", Modifier.size(20.dp)) }
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(onClick = onNewNote)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text("+ New", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}
