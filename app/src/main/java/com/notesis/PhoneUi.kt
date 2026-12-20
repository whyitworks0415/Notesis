package com.notesis

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
    /** Content width. Very narrow split windows scroll instead of shrinking the targets. */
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

/** The title gives way first. In a narrow pane the page count becomes a button. */
@Composable
internal fun PhoneNoteTopBar(
    title: String,
    pageLabel: String,
    canUndo: Boolean,
    canRedo: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPages: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SkinSurface(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(ChromeInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        corner = 28.dp,
        role = ChromeRole.TOOLBAR,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            val useIcon = maxWidth < 312.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .then(if (maxWidth < 240.dp) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                    AppIcon(AppIcons.back, "Back", Modifier.size(20.dp))
                }
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                )
                IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.size(48.dp)) {
                    AppIcon(AppIcons.undo, "Undo", Modifier.size(20.dp))
                }
                IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.size(48.dp)) {
                    AppIcon(AppIcons.redo, "Redo", Modifier.size(20.dp))
                }
                if (useIcon) {
                    IconButton(onClick = onPages, modifier = Modifier.size(48.dp)) {
                        AppIcon(AppIcons.note, "Pages", Modifier.size(20.dp))
                    }
                } else Box(
                    Modifier
                        .widthIn(min = 48.dp, max = 96.dp)
                        .heightIn(min = 48.dp)
                        .clickable(onClickLabel = "Pages", onClick = onPages)
                        .padding(vertical = 8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(pageLabel, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = onSettings, modifier = Modifier.size(48.dp)) {
                    AppIcon(AppIcons.settings, "Settings", Modifier.size(20.dp))
                }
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
    onAddPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPenTray by remember { mutableStateOf(false) }
    var showMoreTray by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = showMoreTray || showPenTray) {
        showMoreTray = false
        showPenTray = false
    }

    BoxWithConstraints(modifier.fillMaxWidth()
        .windowInsetsPadding(ChromeInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
        val metrics = remember(maxWidth) { computePhoneDockMetrics(maxWidth.value.toInt()) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (showPenTray && mode in PenStore.DEFAULTS) {
                SkinSurface(
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth().padding(bottom = 8.dp),
                    corner = Ui.Corner.sheet,
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // The settings button stays in reach while the palette scrolls.
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            if (mode != EditMode.ERASE) {
                                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                                    val swatches = remember { intArrayOf(
                                        0xFF0F172A.toInt(), 0xFFDC2626.toInt(), 0xFF2563EB.toInt(),
                                        0xFF16A34A.toInt(), 0xFFD97706.toInt(), 0xFF9333EA.toInt(),
                                    ) }
                                    for (c in swatches) {
                                        val active = (pen.colorArgb and 0xFFFFFF) == (c and 0xFFFFFF)
                                        Box(
                                            Modifier.size(48.dp)
                                                .semantics {
                                                    contentDescription = "Color #%06X".format(c and 0xFFFFFF)
                                                    selected = active
                                                }
                                                .clickable { onQuickColor(c) }
                                                .padding(10.dp)
                                                .clip(CircleShape)
                                                .background(Color(c))
                                                .border(if (active) 2.5.dp else 1.dp,
                                                    if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                    CircleShape),
                                        )
                                    }
                                }
                            } else {
                                Text("Eraser", style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { showPenTray = false; onFullPenSettings() }) {
                                AppIcon(AppIcons.editTools, "More")
                            }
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
                    modifier = Modifier.weight(1f, fill = false).fillMaxWidth().padding(bottom = 8.dp),
                    corner = Ui.Corner.sheet,
                ) {
                    Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SettingsChoiceChip(selected = mode == EditMode.READ, onClick = { showMoreTray = false; onMode(EditMode.READ) }, label = "Read")
                            SettingsChoiceChip(selected = mode == EditMode.PENCIL, onClick = {
                                showMoreTray = false
                                onMode(EditMode.PENCIL)
                                showPenTray = true
                            }, label = "Pencil")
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
                        }
                    }
                }
            }

            SkinSurface(corner = 28.dp, role = ChromeRole.TOOLBAR) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = metrics.horizontalPaddingDp.dp, vertical = 6.dp),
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
                    ) { AppIcon(GlassToolbarTool.ERASE.icon(), "Eraser", Modifier.size(21.dp)) }

                    PhoneDockButton(
                        selected = mode == EditMode.LASSO,
                        size = btnSize,
                        label = "Lasso",
                        onClick = { showPenTray = false; showMoreTray = false; onMode(EditMode.LASSO) },
                    ) { AppIcon(GlassToolbarTool.LASSO.icon(), "Lasso", Modifier.size(21.dp)) }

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
                    ) { AppIcon(AppIcons.functions, "Tools", Modifier.size(21.dp)) }
                }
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
            .semantics { this.selected = selected }
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

/** The Scaffold owns insets and margins. Import and quick creation share one row. */
@Composable
internal fun PhoneHomeBottomBar(
    onNewNote: () -> Unit,
    onTemplates: () -> Unit,
    onSettings: () -> Unit,
    onSearch: () -> Unit,
    menuOpen: Boolean,
    onMenu: () -> Unit,
) {
    SkinSurface(
        modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
        corner = 28.dp,
        role = ChromeRole.TOOLBAR,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(6.dp)) {
            Row(
                Modifier.fillMaxWidth().then(if (maxWidth < 240.dp) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onTemplates) { AppIcon(AppIcons.note, "Templates") }
                IconButton(onClick = onSettings) { AppIcon(AppIcons.appearance, "Appearance") }
                IconButton(onClick = onSearch) { AppIcon(AppIcons.search, "Search") }
                IconButton(onClick = onNewNote, modifier = Modifier.size(48.dp).background(MaterialTheme.colorScheme.primary, CircleShape)) {
                    AppIcon(Reicons.Add, "New note", tint = MaterialTheme.colorScheme.onPrimary)
                }
                IconButton(onClick = onMenu) {
                    AppIcon(if (menuOpen) AppIcons.close else AppIcons.noteMenu, if (menuOpen) "Close" else "New note · Import")
                }
            }
        }
    }
}
