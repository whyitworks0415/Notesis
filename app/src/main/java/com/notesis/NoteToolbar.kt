package com.notesis

import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.imeAnimationSource
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.produceState
import androidx.compose.material3.Checkbox
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.abs


/**
 * A pen in the tray. Round for a pen, rounded-square for a highlighter, so the
 * two are told apart by shape and not only by how see-through the colour is.
 */
@Composable
internal fun PenChip(
    pen: PenPreset,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = if (pen.tool == Tool.HIGHLIGHTER) Ui.Shape.badge else CircleShape
    Box(
        Modifier
            .padding(horizontal = 3.dp)
            .size(if (selected) 28.dp else 24.dp)
            .clip(shape)
            // White underneath, so a translucent pen shows how see-through it is.
            .background(Color.White)
            .background(Color(pen.colorArgb))
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.outlineVariant
                },
                shape = shape,
            )
            .clickable(onClick = onClick),
    )
}

/**
 * One tool in the row, wearing its own colour so the row shows at a glance what
 * each will draw with. Tapping the one already in hand opens its settings.
 */
@Composable
internal fun ToolChip(
    icon: ImageVector,
    label: String,
    tool: EditMode,
    mode: EditMode,
    pen: PenPreset,
    onMode: (EditMode) -> Unit,
) {
    val selected = mode == tool
    ToolButton(
        icon = icon,
        label = label,
        selected = selected,
        // Only the tool in hand knows its colour here; the rest wear the
        // ordinary icon tint rather than a colour this composable cannot see.
        tint = if (selected && tool.tints) Color(pen.colorArgb.or(0xFF000000.toInt())) else null,
    ) { onMode(tool) }
}

internal fun toolLabel(mode: EditMode): String = when (mode) {
    EditMode.PEN -> "Pen"
    EditMode.PENCIL -> "Pencil"
    EditMode.HIGHLIGHTER -> "Highlighter"
    EditMode.MASK -> "Masking tape"
    EditMode.SHAPE -> "Shape"
    EditMode.ERASE -> "Eraser"
    else -> "Tool"
}

/** Saturation across, brightness down, at the given [hue]. */
@Composable
internal fun SaturationValueField(
    hue: Float,
    saturation: Float,
    value: Float,
    modifier: Modifier = Modifier.fillMaxWidth().height(150.dp),
    shape: Shape = Ui.Shape.chip,
    onChange: (Float, Float) -> Unit,
) {
    val currentOnChange by rememberUpdatedState(onChange)
    val inset = with(LocalDensity.current) { PICKER_THUMB_RADIUS.toPx() }
    Canvas(
        modifier
            .clip(shape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    fun take(at: Offset) = currentOnChange(
                        trackFraction(at.x, size.width.toFloat(), inset),
                        1f - trackFraction(at.y, size.height.toFloat(), inset),
                    )
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    take(down.position)
                    drag(down.id) { change ->
                        change.consume()
                        take(change.position)
                    }
                }
            },
    ) {
        drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        drawPickerThumb(Offset(
            trackPosition(saturation, size.width, inset),
            trackPosition(1f - value, size.height, inset),
        ), inset)
    }
}

/** A horizontal ramp with a handle: used for hue, and again for alpha. */
@Composable
internal fun GradientStrip(
    colors: List<Color>,
    position: Float,
    modifier: Modifier = Modifier.fillMaxWidth().height(26.dp),
    shape: Shape = Ui.Shape.pill,
    onChange: (Float) -> Unit,
) {
    val currentOnChange by rememberUpdatedState(onChange)
    val inset = with(LocalDensity.current) { PICKER_THUMB_RADIUS.toPx() }
    Canvas(
        modifier
            .clip(shape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    currentOnChange(trackFraction(down.position.x, size.width.toFloat(), inset))
                    drag(down.id) { change ->
                        change.consume()
                        currentOnChange(trackFraction(change.position.x, size.width.toFloat(), inset))
                    }
                }
            },
    ) {
        // White underneath, so the clear end of the alpha ramp reads as clear
        // rather than as whatever happens to be behind the dialog.
        drawRect(Color.White)
        drawRect(Brush.horizontalGradient(colors))
        drawPickerThumb(Offset(trackPosition(position, size.width, inset), size.height / 2f), inset)
    }
}

/**
 * Every colour picker's handle: small, solid white, with a faint rim so it
 * still shows on white. Drawn whole even at either end of its track - the
 * track maps its range between one handle's radius in from each edge, see
 * [trackFraction] - so it is never cut in half against the edge.
 */
internal val PICKER_THUMB_RADIUS = 7.dp

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPickerThumb(at: Offset, radius: Float) {
    drawCircle(Color.Black.copy(alpha = 0.22f), radius + 1.5.dp.toPx(), at)
    drawCircle(Color.White, radius, at)
}

/** A touch at [position] along [length], as 0..1 between one [inset] in from each end. */
internal fun trackFraction(position: Float, length: Float, inset: Float): Float =
    ((position - inset) / (length - 2f * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)

/** Where a handle at [fraction] sits along [length], kept [inset] in from each end. */
internal fun trackPosition(fraction: Float, length: Float, inset: Float): Float =
    inset + fraction.coerceIn(0f, 1f) * (length - 2f * inset).coerceAtLeast(0f)


/** The shape in hand; tapping it opens the shape picker. */
@Composable
internal fun ShapeButton(
    selected: Boolean,
    kind: ShapeKind,
    onOptions: () -> Unit,
) {
    ToolButton(shapeIcon(kind), "Shape: ${shapeLabel(kind).substringBefore(" (")}", selected, onClick = onOptions)
}

internal fun shapeIcon(kind: ShapeKind): ImageVector = when (kind) {
    ShapeKind.LINE -> Reicons.Remove
    ShapeKind.CHECKBOX -> Reicons.CheckBox
    ShapeKind.ARROW, ShapeKind.DOUBLE_ARROW -> Reicons.TrendingUp
    ShapeKind.RECT, ShapeKind.CUBE -> Reicons.CropSquare
    ShapeKind.OVAL, ShapeKind.CYLINDER -> Reicons.Circle
    else -> Reicons.Category
}

internal fun shapeLabel(kind: ShapeKind): String = when (kind) {
    ShapeKind.LINE -> "Line"
    ShapeKind.ARROW -> "Arrow"
    ShapeKind.DOUBLE_ARROW -> "Double arrow"
    ShapeKind.RECT -> "Rectangle"
    ShapeKind.OVAL -> "Circle"
    ShapeKind.TRIANGLE -> "Triangle"
    ShapeKind.RIGHT_TRIANGLE -> "Right triangle"
    ShapeKind.DIAMOND -> "Diamond"
    ShapeKind.PARALLELOGRAM -> "Parallelogram"
    ShapeKind.TRAPEZOID -> "Trapezoid"
    ShapeKind.PENTAGON -> "Pentagon"
    ShapeKind.HEXAGON -> "Hexagon"
    ShapeKind.STAR -> "Star"
    ShapeKind.HEART -> "Heart"
    ShapeKind.ARC -> "Arc"
    ShapeKind.SECTOR -> "Sector"
    ShapeKind.SINE -> "Sine curve"
    ShapeKind.AXES -> "Axes"
    ShapeKind.BRACE -> "Brace"
    ShapeKind.BUBBLE -> "Speech bubble"
    ShapeKind.CUBE -> "Cube"
    ShapeKind.CYLINDER -> "Cylinder"
    ShapeKind.CURVE -> "Curve"
    ShapeKind.POLYGON -> "Polygon · polyline"
    ShapeKind.CHECKBOX -> "Checkbox (tap to add · tap again to tick)"
}

/** Opens one of the AI sites in the side panel. */
@Composable
internal fun AiButton(onWeb: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Reicons.AutoAwesome, contentDescription = "AI")
        }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            for ((name, url) in aiSites()) {
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        open = false
                        onWeb(url)
                    },
                )
            }
        }
    }
}

/**
 * The bar's own swatches: tap one to write in it, tap the one in use for the
 * full settings, + keeps the colour in hand, hold one to move or drop it.
 */
@Composable
internal fun QuickColors(current: Int, onPick: (Int) -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val store = remember { PenStore(context) }
    var colors by remember { mutableStateOf(store.quickColors) }
    var menuFor by remember { mutableStateOf<Int?>(null) }
    val currentRgb = current and 0xFFFFFF
    fun save(next: List<Int>) { colors = next; store.quickColors = next }
    Row(verticalAlignment = Alignment.CenterVertically) {
        colors.forEachIndexed { index, rgb ->
            val chosen = rgb and 0xFFFFFF == currentRgb
            Box {
                Box(
                    Modifier
                        .padding(horizontal = 2.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color(rgb or 0xFF000000.toInt()))
                        .border(if (chosen) 3.dp else 1.dp,
                            if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            CircleShape)
                        .semantics { contentDescription = "Quick color #%06X".format(rgb and 0xFFFFFF) }
                        .combinedClickable(
                            onClick = { if (chosen) onSettings() else onPick(rgb) },
                            onLongClick = { menuFor = index },
                        ),
                )
                DropdownMenu(menuFor == index, onDismissRequest = { menuFor = null }) {
                    DropdownMenuItem(text = { Text("Move left") }, enabled = index > 0, onClick = {
                        save(colors.toMutableList().apply { add(index - 1, removeAt(index)) }); menuFor = null
                    })
                    DropdownMenuItem(text = { Text("Move right") }, enabled = index < colors.lastIndex, onClick = {
                        save(colors.toMutableList().apply { add(index + 1, removeAt(index)) }); menuFor = null
                    })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = {
                        save(colors.filterIndexed { i, _ -> i != index }); menuFor = null
                    })
                }
            }
        }
        if (colors.none { it and 0xFFFFFF == currentRgb } && colors.size < PenStore.MAX_QUICK_COLORS) {
            TextButton(onClick = { save(colors + (currentRgb or 0xFF000000.toInt())) },
                contentPadding = PaddingValues(horizontal = 4.dp)) { Text("+") }
        }
    }
}

/**
 * Ready-made colour sets. Picking one recolours the pen in hand and leaves its
 * alpha alone, so a highlighter stays a highlighter and a pen stays opaque.
 */
@Composable
internal fun PaletteDialog(onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val context = LocalContext.current
    val store = remember { PenStore(context) }
    var custom by remember { mutableStateOf(store.colorTemplates()) }
    var adding by remember { mutableStateOf(false) }
    if (adding) TemplateEditor(onDismiss = { adding = false }, onSave = { name, colors ->
        custom = custom + (name to colors)
        store.saveColorTemplates(custom)
        adding = false
    })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Color templates") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                for ((name, colors) in COLOR_TEMPLATES + custom) {
                    Text(name, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(Ui.Space.s))
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(Ui.Space.s),
                    ) {
                        for (rgb in colors) {
                            Box(
                                Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(rgb))
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                    .semantics { contentDescription = "Color #%06X".format(rgb and 0xFFFFFF) }
                                    .clickable { onPick(rgb) },
                            )
                        }
                    }
                    if ((name to colors) in custom) TextButton(onClick = {
                        custom = custom - (name to colors)
                        store.saveColorTemplates(custom)
                    }) { Text("Delete template") }
                    Spacer(Modifier.height(Ui.Space.l))
                }
            }
        },
        dismissButton = { TextButton(onClick = { adding = true }) { Text("+ Add template") } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}


@Composable
internal fun Toolbar(
    note: NoteMeta,
    otherNotes: List<NoteMeta>,
    pen: PenPreset,
    toolPens: Map<EditMode, PenPreset>,
    toolbarTargetWidth: Dp,
    /** Down the side because the window is too narrow for the tools in one row. */
    autoVertical: Boolean = false,
    mode: EditMode,
    shapeKind: ShapeKind,
    straightLine: Boolean,
    onToggleStraightLine: () -> Unit,
    docked: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    pageLabel: String,
    onEditPen: () -> Unit,
    onMode: (EditMode) -> Unit,
    onShape: (ShapeKind) -> Unit,
    onShapeOptions: () -> Unit = {},
    onPickImage: () -> Unit,
    onText: () -> Unit,
    onAddText: () -> Unit,
    onWeb: (String) -> Unit,
    onWidth: (Float) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    /** Opens the zoom presets. */
    onZoomLabel: () -> Unit,
    /** The zoom as a percentage of fit-to-width. */
    zoomLabel: String,
    recording: Boolean,
    onVoice: () -> Unit,
    noteRotation: Int,
    onRotate: () -> Unit,
    onTogglePages: () -> Unit,
    sizeLevel: Int,
    onSizeLevel: (Int) -> Unit,
    onOpenNote: (NoteMeta) -> Unit,
    onBack: () -> Unit,
    onPalette: () -> Unit,
    /** Opens the settings sidebar at the given screen. */
    onSettings: (SettingsPage) -> Unit,
    onDragBar: (Offset) -> Unit,
    modifier: Modifier = Modifier,
    /** Whether the bar is pinned along the top rather than floating, and the switch between the two. */
    pinned: Boolean = false,
    onTogglePin: () -> Unit = {},
    onAddPage: () -> Unit = {},
    onQuickColor: (Int) -> Unit = {},
    onLayers: () -> Unit = {},
    /** Opens the split panel; [split] says whether the screen is split now. */
    onSplit: () -> Unit = {},
    split: Boolean = false,
    /** Opens the collaboration, agent, domain & presentation workspace studio. */
    onWorkspace: () -> Unit = {},
    /** The layer new ink goes to, shown beside the pen options (and in the top row if placed there). */
    layerChip: @Composable () -> Unit = {},
    /** Drawn as a picture of the bar in a settings preview: it reports no position for the pen panel. */
    preview: Boolean = false,
) {
    val config = currentToolbarConfig()
    val undoReason = if (canUndo) null else "Nothing to undo"
    val redoReason = if (canRedo) null else "Nothing to redo"
    val topRow: @Composable () -> Unit = {
        // ---- top row: the note, and what is done to the whole of it, in
        // the order the toolbar editor left it.
        Row(
            // Docked the bar is the window and everything fits. Floating it
            // is capped, and narrower still with the browser panel open -
            // and a Row that cannot scroll does not shrink, it just stops
            // drawing: the last buttons in this row, from full screen to
            // the other notes, were being cut off the end of the bar with
            // no way to reach them. Only the bottom row scrolled.
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (item in config.topRow) {
                when (item) {
                    TopRowItem.BACK -> AppIconButton(onClick = onBack, icon = AppIcons.back, contentDescription = "Back to notes")
                    TopRowItem.PAGES -> AppIconButton(onClick = onTogglePages, icon = AppIcons.search, contentDescription = "Pages & search")
                    TopRowItem.TITLE -> Text(
                        note.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        // Docked the bar is the window's width and the title takes
                        // the slack, so the two clusters stay pinned to their ends.
                        // Floating, the bar is only as wide as it needs to be, and a
                        // title that takes the slack has no end to stop at - which
                        // is how a landscape tablet ended up with a 2960px bar and
                        // the tools huddled in the first third of it.
                        modifier = Modifier.weight(1f)
                            .padding(horizontal = 16.dp),
                    )
                    TopRowItem.UNDO -> AppIconButton(onClick = onUndo, icon = AppIcons.undo, contentDescription = "Undo",
                        enabled = canUndo, modifier = Modifier.disabledReason(undoReason))
                    TopRowItem.REDO -> AppIconButton(onClick = onRedo, icon = AppIcons.redo, contentDescription = "Redo",
                        enabled = canRedo, modifier = Modifier.disabledReason(redoReason))
                    TopRowItem.MIC -> AppIconButton(
                        onClick = onVoice,
                        icon = AppIcons.mic,
                        contentDescription = if (recording) "Recording · open recordings" else "Open recordings",
                        tint = if (recording) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                    TopRowItem.ROTATE -> AppIconButton(onClick = onRotate, icon = AppIcons.rotate,
                        contentDescription = "Rotate note, now $noteRotation°")
                    // 확대 아이콘과 수치는 분리해 둘을 감싸는 강조 칸은 만들지 않고,
                    // 숫자는 행의 정중앙에 놓습니다.
                    // The reading is the button: tapping it offers the zoom steps.
                    TopRowItem.ZOOM -> Text(
                        zoomLabel,
                        // Tabular figures: 97% and 100% take the same width, so the
                        // buttons beside the reading do not shuffle as the zoom changes.
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .clip(Ui.Shape.chip)
                            .clickable(onClickLabel = "Zoom presets", onClick = onZoomLabel)
                            .widthIn(min = 52.dp)
                            .padding(horizontal = 6.dp, vertical = 10.dp),
                    )
                    // The clock, the calculator, the to-do list and the calendar.
                    TopRowItem.PLANNER -> ToolsMenuButton()
                    TopRowItem.GESTURES -> AppIconButton(onClick = { onSettings(SettingsPage.TOUCH) }, icon = AppIcons.touch,
                        contentDescription = "Touch & gestures")
                    TopRowItem.ADD_PAGE -> AppIconButton(onClick = onAddPage, icon = AppIcons.addPage, contentDescription = "Add page")
                    TopRowItem.NOTE_MENU -> AppIconButton(onClick = { onSettings(SettingsPage.NOTE_VIEW) }, icon = AppIcons.noteMenu,
                        contentDescription = "Note & view")
                    TopRowItem.OTHER_NOTES -> OtherNotesButton(otherNotes, onOpenNote)
                    TopRowItem.LAYER -> layerChip()
                    TopRowItem.SETTINGS -> AppIconButton(onClick = { onSettings(SettingsPage.ROOT) }, icon = AppIcons.settings,
                        contentDescription = "Settings")
                }
            }
        }
    }
    FloatingToolbar(sizeLevel, onSizeLevel, mode,
            // A preview of the bar is not where the tour should point.
            coachTargets = if (preview) null else NoteCoachTargets,
            // A preview of the tools shows them across, as they are arranged.
            allowVertical = !preview,
            autoVertical = autoVertical,
            toolColors = toolPens.filterKeys { it.tints }.mapValues { Color(it.value.colorArgb.or(0xFF000000.toInt())) },
            targetWidth = toolbarTargetWidth,
            docked = docked,
            // Where the pen panel grows from: the middle of the bar's lower edge.
            modifier = if (preview) modifier else modifier.onGloballyPositioned {
                val at = it.positionOnScreen()
                PenPopupAnchor.screen = Offset(at.x + it.size.width / 2f, at.y + it.size.height)
            },
            onDrag = onDragBar,
            onTool = { tool -> when (tool.mode) {
                // The shape tool takes up the shape in hand and opens the
                // picker at once: which shape, its colour and corners are what
                // the tool is chosen for, and a second tap to reach them was
                // easy to miss.
                EditMode.SHAPE -> { if (mode != EditMode.SHAPE) onShape(shapeKind); onShapeOptions() }
                EditMode.TEXT -> onText()
                null -> Unit
                else -> onMode(tool.mode)
            } },
            // Exactly these, in these groups; everything else is in Settings.
            functions = listOf(
                // No reason under a greyed one: both buttons keep one height.
                listOf(
                    GlassToolbarAction("Undo", AppIcons.undo, enabled = canUndo, id = Fn.UNDO, onClick = onUndo),
                    GlassToolbarAction("Redo", AppIcons.redo, enabled = canRedo, id = Fn.REDO, onClick = onRedo),
                ),
                listOf(
                    GlassToolbarAction("Picture", AppIcons.picture, id = Fn.PICTURE, onClick = onPickImage),
                    // The calculator, the clock, the calendar and the to-do list, one panel.
                    GlassToolbarAction("Tools", AppIcons.tools, id = Fn.TOOLS, onClick = { Planner.show(Planner.lastPanel) }),
                    GlassToolbarAction("Layers", AppIcons.layers, id = Fn.LAYERS, onClick = onLayers),
                    GlassToolbarAction("Microphone", AppIcons.mic, selected = recording, id = Fn.MIC, onClick = onVoice),
                    GlassToolbarAction("Capture", AppIcons.capture, selected = mode == EditMode.CAPTURE, id = Fn.CAPTURE,
                        onClick = { onMode(EditMode.CAPTURE) }),
                    GlassToolbarAction("Text", AppIcons.text, selected = mode == EditMode.TEXT, id = Fn.TEXT, onClick = onText),
                ),
                listOf(
                    // The pages, contents, tape and other notes, with one search over them;
                    // a new page and a new note are added there.
                    GlassToolbarAction("Pages & notes", AppIcons.search, id = Fn.PAGES, onClick = onTogglePages),
                    GlassToolbarAction("Split notes", AppIcons.split, selected = split, id = Fn.SPLIT, onClick = onSplit),
                    GlassToolbarAction("Studio", AppIcons.ai, id = Fn.STUDIO, onClick = onWorkspace),
                ),
                listOf(
                    GlassToolbarAction(if (pinned) "Unpin bar" else "Pin to top", if (pinned) AppIcons.undock else AppIcons.dock,
                        selected = pinned, id = Fn.PIN, onClick = onTogglePin),
                    GlassToolbarAction("Tutorial", AppIcons.tutorial, id = Fn.TUTORIAL, onClick = { Onboarding.tutorialOpen = true }),
                    GlassToolbarAction("Settings", AppIcons.settings, id = Fn.SETTINGS, onClick = { onSettings(SettingsPage.ROOT) }),
                ),
            ),
            notes = otherNotes.map { other -> GlassToolbarAction(other.title, AppIcons.note) { onOpenNote(other) } },
            ai = aiSites().map { (name, url) -> GlassToolbarAction(name, AppIcons.ai) { onWeb(url) } },
            topRow = topRow,
            penOptions = { _ ->
              // What the editor put in this row, in its order. The slider takes
              // the slack; without it a spacer does, so the page number keeps
              // to the end either way.
              val stretches = PenRowItem.WIDTH in config.penRow && mode in PenStore.DEFAULTS
              Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                for (item in config.penRow) {
                    when (item) {
                        PenRowItem.TOOL -> {
                            if (mode == EditMode.SHAPE) ShapeButton(true, shapeKind, onShapeOptions)
                            if (mode == EditMode.TEXT) TextButton(onClick = onAddText) { Text("+ Text") }
                            if (mode in PenStore.DEFAULTS) PenChip(pen, true, onEditPen)
                        }
                        PenRowItem.QUICK_COLORS -> if (mode.tints) QuickColors(pen.colorArgb, onQuickColor, onEditPen)
                        PenRowItem.PALETTE -> if (mode.tints) {
                            IconButton(onClick = onPalette, modifier = Modifier.size(32.dp)) {
                                AppIcon(AppIcons.palette, "Color templates", Modifier.size(20.dp))
                            }
                        }
                        PenRowItem.STRAIGHT_LINE -> if (mode in STRAIGHT_LINE_MODES) {
                            ToolButton(Reicons.Remove, "Straight line", straightLine, onClick = onToggleStraightLine)
                        }
                        PenRowItem.LAYER -> layerChip()
                        PenRowItem.WIDTH -> if (mode in PenStore.DEFAULTS) {
                            val range = PenStore.widthRange(mode, pen)
                            FavoriteWidthButton(mode, pen.width, onWidth)
                            SkinSlider(pen.width.coerceIn(range), onWidth, range, Modifier.weight(1f).widthIn(min = 64.dp), step = WIDTH_SLIDER_STEP)
                        }
                        PenRowItem.PAGE_LABEL -> {
                            if (!stretches) Spacer(Modifier.weight(1f))
                            TextButton(onClick = onTogglePages) { Text(pageLabel) }
                        }
                    }
                }
                if (!stretches && PenRowItem.PAGE_LABEL !in config.penRow) Spacer(Modifier.weight(1f))
              }
            })
}


/** Jumps straight to another note without going back through the list. */
@Composable
internal fun OtherNotesButton(notes: List<NoteMeta>, onOpenNote: (NoteMeta) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        AppIconButton(onClick = { open = true }, icon = AppIcons.otherNotes, contentDescription = "Other notes")
        DropdownMenu(open, onDismissRequest = { open = false }) {
            if (notes.isEmpty()) {
                DropdownMenuItem(
                    text = { Text("No other notes") },
                    enabled = false,
                    onClick = {},
                )
            }
            for (other in notes) {
                DropdownMenuItem(
                    text = { Text(other.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        open = false
                        onOpenNote(other)
                    },
                )
            }
        }
    }
}

/**
 * What is left of the toolbar once it is folded away: a handle that can be
 * dragged anywhere and puts the bar back where it was dropped.
 */
@Composable
internal fun CollapsedToolbar(onExpand: () -> Unit, onDrag: (Offset) -> Unit) {
    SkinSurface(
        modifier = Modifier.pointerInput(Unit) {
            detectDragGestures { change, delta ->
                change.consume()
                onDrag(delta)
            }
        },
    ) {
        IconButton(onClick = onExpand) {
            Icon(Reicons.Menu, contentDescription = "Show tools")
        }
    }
}

@Composable
internal fun ToolButton(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    /** Overrides the selected tint, so a tool can wear the colour it draws in. */
    tint: Color? = null,
    onClick: () -> Unit,
) {
    val shape = CircleShape
    val contentColor = when {
        selected && tint != null -> readableChrome(tint, MaterialTheme.colorScheme.surfaceContainerHighest)
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .clip(shape)
            .then(
                if (selected) {
                    Modifier
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                } else {
                    Modifier
                },
            ),
        colors = IconButtonDefaults.iconButtonColors(
            // 선택한 도구만 기존처럼 조용한 배경과 색으로 구분합니다.
            contentColor = contentColor,
        ),
    ) { Icon(icon, contentDescription = label) }
}

@Composable
internal fun ToolbarDivider() {
    Spacer(
        Modifier
            .padding(horizontal = Ui.Space.s)
            .width(1.dp)
            .height(24.dp)
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

/**
 * Saves a note's pending edits for as long as the screen is up: in a pause
 * after them, at the latest [UiScheduling.AUTOSAVE_MAX_DELAY_MS] after the
 * first unsaved one, and not in the middle of a stroke while that can be
 * helped - see [UiScheduling.autosaveWaitMs]. [edits] is a change counter read
 * as snapshot state; [save] takes the snapshot on the UI thread. Closing and
 * backgrounding still flush on their own, without waiting for any of this.
 */
internal suspend fun autosaveLoop(edits: () -> Int, save: () -> Unit) {
    var seen = edits()
    var pending = false
    var firstAt = 0L
    var lastAt = 0L
    // The interaction state is watched as well, so a save held back by a
    // stroke is taken in the gap the moment that stroke lifts.
    snapshotFlow { edits() to InteractionGovernor.observed }.collectLatest { (count, _) ->
        val now = android.os.SystemClock.uptimeMillis()
        if (count != seen) {
            seen = count
            lastAt = now
            if (!pending) {
                pending = true
                firstAt = now
            }
        }
        if (!pending) return@collectLatest
        while (true) {
            val at = android.os.SystemClock.uptimeMillis()
            val wait = UiScheduling.autosaveWaitMs(
                at - firstAt, at - lastAt, InteractionGovernor.state, InteractionGovernor.quietForMs())
            if (wait <= 0L) break
            delay(wait)
        }
        // Nothing suspends from here on, so a newer emission cannot cut in
        // between clearing the flag and taking the snapshot.
        pending = false
        save()
    }
}

