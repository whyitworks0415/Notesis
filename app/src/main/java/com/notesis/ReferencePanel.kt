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
 * The three-finger reference panel: a second, live [InkCanvasView] floating
 * over the one being written on, pointed at any note and any page - not a
 * snapshot of one. Writable, with whatever tool is in hand on the toolbar,
 * because a reference worth keeping open is usually a reference worth adding
 * to. Its top bar moves it and its four corners size it; three fingers
 * down, on the panel or the page under it, put it away.
 */
@Composable
internal fun ReferencePanel(
    store: NoteStore,
    sharedDocument: Document?,
    onSharedOpen: () -> Unit,
    onSharedChanged: () -> Unit,
    /** This note first, then every other one - what the picker offers. */
    notes: List<NoteMeta>,
    noteId: String,
    page: Int,
    mode: EditMode,
    tool: Tool,
    pen: PenPreset,
    shapeKind: ShapeKind,
    straightLine: Boolean,
    eraserWidth: Float,
    deferDetail: Boolean,
    stabilizer: Int,
    highlighterAboveInk: Boolean,
    meshInk: Boolean,
    compatWetInk: Boolean,
    partialEraser: Boolean,
    gestures: CanvasGestures,
    autoShapes: Boolean,
    axisSnap: Boolean,
    dottedPattern: Int,
    // Read where they are used - placement, the layer, the draw - and not in
    // composition: a drag moves them every frame, and passed as values each
    // frame recomposed the whole panel around a page that had not changed.
    offset: () -> Offset,
    size: Size,
    /** Where a corner is being dragged to, drawn as an outline; null when none is held. */
    draft: () -> PanelBounds? = { null },
    /** A corner or an edge moved by this much (pixels, each axis free); which one it is, first. */
    onResize: (horizontal: FrameHandle, vertical: FrameHandle, dx: Float, dy: Float) -> Unit = { _, _, _, _ -> },
    /** The corner was let go: take the [draft] place and size, given this panel's view. */
    onResizeEnd: (InkCanvasView?) -> Unit = {},
    /** The top bar was dragged by this much. */
    onMove: (Float, Float) -> Unit = { _, _ -> },
    /**
     * Whether the page is fitted to the panel's width - on opening a note, on
     * changing page, and after a resize. Off, it keeps whatever zoom it was put
     * at, and a resize scales it by exactly what the frame grew by.
     */
    fit: Boolean,
    onFit: (Boolean) -> Unit,
    onNoteChange: (String) -> Unit,
    onPageChange: (Int) -> Unit,
    onClose: () -> Unit,
    /**
     * A pane of a split screen rather than a floating panel: it is where
     * the split puts it, with its bar along the bottom, clear of the note's
     * own bar floating over the top of the screen, and no handles.
     */
    pinned: Boolean = false,
    /** For a pane: splits it in two, side by side (true) or one above the other. */
    onSplitPane: ((Boolean) -> Unit)? = null,
    /** For a pane: the desk its page lies on, the same as the note's own part. */
    ground: Color = Color.Unspecified,
    /** Its canvas, once there is one, and null when it goes. */
    onView: (InkCanvasView?) -> Unit = {},
    /** Writing began in it. */
    onActive: () -> Unit = {},
    /** What is on its pages changed. */
    onEdited: () -> Unit = {},
    /** For a pane: how many views share the PDF budget, the parts of the split. */
    pdfShare: Int = 2,
    /** For a pane: its turn, and three fingers turning it by so much, then letting go. */
    rotation: Float = 0f,
    onRotate: (Float) -> Unit = {},
    onRotateEnd: () -> Unit = {},
    /** For a pane: a region dragged out with the capture tool, rendered. */
    onCaptured: ((Bitmap) -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = context as? LifecycleOwner
    val density = LocalDensity.current
    var opened by remember { mutableStateOf<Pair<Document, PdfSource?>?>(null) }
    var view by remember { mutableStateOf<InkCanvasView?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var loadAttempt by remember { mutableIntStateOf(0) }
    val latestMove by rememberUpdatedState(onMove)
    val latestResize by rememberUpdatedState(onResize)
    val latestResizeEnd by rememberUpdatedState(onResizeEnd)
    val latestClose by rememberUpdatedState(onClose)
    val latestView by rememberUpdatedState(onView)
    val latestActive by rememberUpdatedState(onActive)
    val paneFocus = androidx.compose.ui.platform.LocalFocusManager.current
    val latestEdited by rememberUpdatedState(onEdited)
    val latestRotate by rememberUpdatedState(onRotate)
    val latestRotateEnd by rememberUpdatedState(onRotateEnd)
    val latestCaptured by rememberUpdatedState(onCaptured)
    DisposableEffect(view) {
        latestView(view)
        onDispose { latestView(null) }
    }
    fun closePanel() {
        val ready: () -> Unit = {
            view?.currentPageIndex()?.let(onPageChange)
            latestClose()
        }
        view?.requestSafeClose(ready) ?: ready()
    }
    val latestSharedChanged by rememberUpdatedState(onSharedChanged)
    DisposableEffect(sharedDocument) {
        if (sharedDocument != null) onSharedOpen()
        onDispose { if (sharedDocument != null) latestSharedChanged() }
    }
    // Each note has its own lifetime; a late decode from a switched note
    // cannot populate the new panel or notify its canvas.
    val imagePreviews = remember(noteId, pinned, store) {
        CanvasImagePreviews((if (pinned) 8 else 16) * 1024 * 1024,
            file = { key ->
                if (key.startsWith("t:")) store.templateFile(key.substring(2))
                else store.imageFile(noteId, key.substring(2))
            },
            onReady = { view?.imagePreviewReady() })
    }
    DisposableEffect(imagePreviews) { onDispose { imagePreviews.close() } }
    var popupEdits by remember { mutableIntStateOf(0) }
    var popupLassoCount by remember { mutableIntStateOf(0) }
    var noteMenu by remember { mutableStateOf(false) }
    var pageMenu by remember { mutableStateOf(false) }
    val title = notes.find { it.id == noteId }?.title ?: noteId
    // What has been typed into the picker's search box. Cleared with the menu,
    // so opening it again offers everything rather than the last hunt.
    var noteQuery by remember { mutableStateOf("") }

    // A different note is a different document and a different PDF, decoded
    // the same way opening one from the list is - off the main thread, since
    // parsing a PDF header there is a visible freeze.
    LaunchedEffect(noteId, sharedDocument, loadAttempt) {
        opened = null
        loadFailed = false
        var pendingPdf: PdfSource? = null
        try {
            opened = withContext(Dispatchers.IO) {
                val document = sharedDocument ?: store.load(noteId)
                // A second view of a PDF beside the note: half the budget, so the
                // two together do not hold twice what one may.
                pendingPdf = PdfHold.take(store.pdfFile(noteId), PdfSource.cacheBytesFor(context, share = if (pinned) 1 else 2))
                document to pendingPdf
            }
            pendingPdf = null
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            loadFailed = true
        } finally {
            pendingPdf?.close()
        }
    }
    // The panel owns both its PDF source and its pending edits. Flush on app
    // background as well as close; the generation guard makes both events safe.
    DisposableEffect(noteId, lifecycleOwner) {
        fun flushLatest() {
            view?.let { store.flushSave(noteId, title, it.document) }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) flushLatest()
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose {
            lifecycleOwner?.lifecycle?.removeObserver(observer)
            flushLatest()
            if (view == null) opened?.second?.close()
        }
    }
    // A note or a page change refits the page to the panel, when that is asked
    // for. Not a resize: a resize now scales the page along with its frame, and
    // refitting after one would undo exactly that.
    LaunchedEffect(view, noteId, opened, fit) {
        val v = view ?: return@LaunchedEffect
        if (fit) v.fitWidth()
        v.scrollToPage(page)
    }
    // A pane's PDF takes its share of one budget with the other parts; see PdfSource.shareBudget.
    LaunchedEffect(opened, pdfShare) { if (pinned) opened?.second?.shareBudget(pdfShare) }
    LaunchedEffect(mode, view) {
        if (mode != EditMode.LASSO) {
            view?.clearLassoSelection()
            popupLassoCount = 0
        }
    }

    // The main note's save timing. Closing or backgrounding bypasses it through
    // flushSave above, so waiting for a pause does not risk data loss. Watched
    // from a coroutine rather than keyed on popupEdits, so a stroke in the
    // panel does not recompose the panel.
    val latestTitle by rememberUpdatedState(title)
    // While a change from an agent or the terminal is made under this pane, nothing it holds is written.
    val heldForChange = remember(noteId) { booleanArrayOf(false) }
    LaunchedEffect(noteId) {
        autosaveLoop(edits = { popupEdits }) {
            if (heldForChange[0]) return@autosaveLoop
            val v = view ?: return@autosaveLoop
            val started = System.nanoTime()
            store.saveLater(noteId, latestTitle, v.document)
            v.latency.record(PerformanceMetric.SAVE_SNAPSHOT, System.nanoTime() - started)
        }
    }
    // A part of a split or the pop-up panel takes changes made under it as the note's own screen does
    // (LiveNotes). Not when it shows the note open beside it: that one's screen holds the document for both.
    val paneScope = rememberCoroutineScope()
    DisposableEffect(noteId, sharedDocument) {
        if (sharedDocument != null) return@DisposableEffect onDispose {}
        val screen = object : LiveNoteScreen {
            override fun hold(): Boolean {
                val v = view ?: return false
                if (InteractionGovernor.state == Interaction.WRITING) return false
                heldForChange[0] = true
                store.flushSave(noteId, latestTitle, v.document, closing = false)
                return true
            }

            override fun flush() {
                if (!heldForChange[0]) view?.let { store.flushSave(noteId, latestTitle, it.document, closing = false) }
            }

            override fun letGo(changed: Boolean, done: () -> Unit) = letGo(changed, null, done)

            override fun letGo(changed: Boolean, inkPages: Set<String>?, done: () -> Unit) {
                if (!changed) { heldForChange[0] = false; done(); return }
                paneScope.launch {
                    try {
                        val fresh = runCatching { withContext(Dispatchers.IO) { store.load(noteId) } }.getOrNull()
                        val v = view
                        if (fresh != null && v != null) {
                            fresh.layoutMode = v.document.layoutMode
                            if (!v.refreshInPlace(fresh, inkPages)) v.reload(fresh)
                        }
                    } finally {
                        heldForChange[0] = false
                        done()
                    }
                }
            }
        }
        LiveNotes.register(noteId, screen)
        onDispose { LiveNotes.unregister(noteId, screen) }
    }

    val pageCount = opened?.first?.pages?.size ?: 0
    val panelShape = Ui.Shape.card
    val rimLight = if (isDarkTheme()) 0.35f else 1f
    val panelBorder = Brush.linearGradient(
        listOf(
            Color.White.copy(alpha = 0.94f * rimLight),
            MaterialTheme.colorScheme.outline.copy(alpha = 0.76f),
            MaterialTheme.colorScheme.primary.copy(alpha = 0.34f),
            Color.White.copy(alpha = 0.78f * rimLight),
        ),
    )

    Box(
        Modifier
            .offset { offset().let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
            .size(with(density) { size.width.toDp() }, with(density) { size.height.toDp() })
            .drawWithContent {
                drawContent()
                // A corner being dragged: where the panel will be, outlined.
                val outline = draft() ?: return@drawWithContent
                val at = offset()
                drawRect(
                    color = Color(0xFF3B7DDD),
                    topLeft = Offset(outline.left - at.x, outline.top - at.y),
                    size = Size(outline.width, outline.height),
                    style = Stroke(width = 2.dp.toPx()),
                )
            },
    ) {
    // A pane of a split is a part of the screen, drawn as the note's own part
    // is: its page on the desk, edge to edge, with no frame, rim or bar of its
    // own. A floating panel keeps its card.
    PaneFrame(pinned = pinned, ground = ground, border = panelBorder, shape = panelShape) {
        Column(Modifier.fillMaxSize()) {
            // The top bar is the panel's handle: drag anywhere on it, its
            // buttons included, and the panel follows. A tap is still a tap.
            // A pane of a split stays where the split puts it, so its bar is
            // only its buttons.
            val grabColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            var paneMenu by remember { mutableStateOf(false) }
            val header: @Composable () -> Unit = {
            Row(
                Modifier
                    .fillMaxWidth()
                    .then(if (pinned) Modifier.padding(horizontal = 4.dp, vertical = 2.dp) else Modifier
                    .pointerInput(Unit) {
                        detectDragGestures { change, amount ->
                            change.consume()
                            latestMove(amount.x, amount.y)
                        }
                    }
                    .drawBehind {
                        val width = REFERENCE_GRAB_WIDTH.toPx()
                        val thick = REFERENCE_GRAB_THICKNESS.toPx()
                        drawRoundRect(
                            grabColor,
                            topLeft = Offset((size.width - width) / 2f, REFERENCE_GRAB_TOP.toPx()),
                            size = Size(width, thick),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(thick / 2f),
                        )
                    }
                    .semantics { contentDescription = "Drag to move" }
                    // Clear of the corner handles at either end.
                    .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 2.dp)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    TextButton(onClick = { noteMenu = true }) {
                        Text(
                            title,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 120.dp),
                        )
                        Icon(Reicons.ArrowDropDown, contentDescription = "Other notes")
                    }
                    DropdownMenu(
                        noteMenu,
                        onDismissRequest = {
                            noteMenu = false
                            noteQuery = ""
                        },
                    ) {
                        // A picker that only scrolls is a picker you give up on
                        // once the library is more than a screenful.
                        OutlinedTextField(
                            value = noteQuery,
                            onValueChange = { noteQuery = it },
                            singleLine = true,
                            placeholder = { Text("Find a note") },
                            leadingIcon = { Icon(Reicons.Search, contentDescription = null) },
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .width(220.dp),
                        )
                        val matches = notes.filter {
                            it.title.contains(noteQuery.trim(), ignoreCase = true)
                        }
                        if (matches.isEmpty()) {
                            DropdownMenuItem(
                                text = { Text("No results") },
                                enabled = false,
                                onClick = {},
                            )
                        }
                        for (candidate in matches) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        candidate.title,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                trailingIcon = {
                                    if (candidate.id == noteId) {
                                        Icon(Reicons.Check, contentDescription = null)
                                    }
                                },
                                onClick = {
                                    noteMenu = false
                                    noteQuery = ""
                                    if (candidate.id != noteId) onNoteChange(candidate.id)
                                },
                            )
                        }
                    }
                }
                // Page picking, where the note is picked. Two arrows along the
                // bottom edge cost a whole row of a panel that is already small,
                // and stepping one page at a time is not how anybody reaches
                // page forty.
                if (pageCount > 1) {
                    Box {
                        TextButton(onClick = { pageMenu = true }) {
                            Text(
                                "${page + 1}/$pageCount",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        DropdownMenu(pageMenu, onDismissRequest = { pageMenu = false }) {
                            for (index in 0 until pageCount) {
                                DropdownMenuItem(
                                    text = { Text("Page ${index + 1}") },
                                    trailingIcon = {
                                        if (index == page) {
                                            Icon(Reicons.Check, contentDescription = null)
                                        }
                                    },
                                    onClick = {
                                        pageMenu = false
                                        view?.scrollToPage(index)
                                        onPageChange(index)
                                    },
                                )
                            }
                        }
                    }
                }
                IconButton(onClick = { onFit(!fit) }) {
                    Icon(
                        Reicons.FitScreen,
                        contentDescription = "Fit to width",
                        tint = if (fit) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                    )
                }
                if (onSplitPane != null) Box {
                    IconButton(onClick = { paneMenu = true }) {
                        Icon(AppIcons.split, contentDescription = "Split this side")
                    }
                    DropdownMenu(paneMenu, onDismissRequest = { paneMenu = false }) {
                        DropdownMenuItem(text = { Text("Split side by side") }, onClick = {
                            paneMenu = false
                            onSplitPane(true)
                        })
                        DropdownMenuItem(text = { Text("Split top and bottom") }, onClick = {
                            paneMenu = false
                            onSplitPane(false)
                        })
                        DropdownMenuItem(text = { Text("Close this side") }, onClick = {
                            paneMenu = false
                            closePanel()
                        })
                    }
                }
                IconButton(
                    modifier = Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false,
                                pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                            down.consume()
                            closePanel()
                        }
                    },
                    onClick = ::closePanel,
                ) {
                    Icon(Reicons.Close, contentDescription = if (pinned) "Close this side" else "Close reference")
                }
            }
            }
            if (!pinned) header()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val ready = opened
                if (ready == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (loadFailed) TextButton(onClick = { loadAttempt++ }) { Text("Couldn't open the note · Retry") }
                        else CircularProgressIndicator()
                    }
                } else {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { viewContext ->
                            InkCanvasView(viewContext).apply {
                                // Let go into PdfHold, so leaving and coming straight back is quick.
                                releasePdf = { PdfHold.release(it) }
                                // 팝업 안에서는 페이지 폭이 패널 폭보다 작아지는
                                // 축소를 허용하지 않습니다. 확대와 필기는 그대로입니다.
                                // A part of a split zooms and moves as the note's own does.
                                minimumScaleIsFitWidth = !pinned
                                // A popup always shares the screen with the note
                                // under it; see InkCanvasView.softPredictionHead.
                                softPredictionHead = false
                                // The page moves exactly with the finger; a faster page
                                // felt like it was slipping away under it.
                                viewportPanMultiplier = 1f
                                // And it cannot be slid off sideways past its edges.
                                keepPageAcross = !pinned
                                pageLoader = { p, epsilon -> store.loadPage(noteId, p, epsilon) }
                                maskLoader = { p, epsilon -> store.loadMasks(noteId, p, epsilon) }
                                imageLoader = imagePreviews::originalImage
                                imagePreviewLoader = imagePreviews::image
                                templateLoader = imagePreviews::originalTemplate
                                templatePreviewLoader = imagePreviews::template
                                open(ready.first, ready.second, initialPage = page)
                                onStrokesChanged = {
                                    popupEdits++
                                    latestEdited()
                                    if (sharedDocument != null) latestSharedChanged()
                                }
                                onTouchDown = { paneFocus.clearFocus() }
                                onWritingStarted = { latestActive() }
                                onRotateNote = { latestRotate(it) }
                                onRotateNoteEnd = { latestRotateEnd() }
                                // The view's own, not the parameter of the same name.
                                this.onCaptured = { bitmap -> post { latestCaptured?.invoke(bitmap) } }
                                onLassoSelected = { popupLassoCount = it }
                                onCurrentPageChanged = { onPageChange(it) }
                                // Already open by definition: three fingers down
                                // on this view put it away, and never open a
                                // reference panel of its own.
                                referenceOpen = true
                                onCloseReference = { closePanel() }
                                onUndo = { undo(); popupEdits++; latestEdited() }
                                onRedo = { redo(); popupEdits++; latestEdited() }
                                view = this
                            }
                        },
                        update = { v ->
                            v.tool = tool
                            v.flatPressure = mode == EditMode.PEN && !pen.pressure
                            v.viewRotation = rotation
                            // A part of a split and the pop-up panel capture as the note's own part does.
                            v.captureMode = onCaptured != null && mode == EditMode.CAPTURE
                            v.readMode = mode == EditMode.READ
                            v.maskMode = mode == EditMode.MASK
                            v.lassoMode = mode == EditMode.LASSO
                            v.imageMode = mode == EditMode.IMAGE || mode == EditMode.TEXT
                            v.shapeKind = when {
                                mode == EditMode.SHAPE -> shapeKind
                                straightLine && mode in STRAIGHT_LINE_MODES -> ShapeKind.LINE
                                else -> null
                            }
                            v.colorArgb = if (tool == Tool.MASK) {
                                pen.colorArgb or 0xFF000000.toInt()
                            } else {
                                pen.colorArgb
                            }
                            v.strokeWidth = pen.width
                            v.prepareBrush()
                            v.eraserWidth = eraserWidth
                            v.deferDetail = deferDetail
                            v.stabilizer = stabilizer
                            v.highlighterAboveInk = highlighterAboveInk
                            v.meshInk = meshInk
                            v.compatWetInk = compatWetInk
                            v.partialEraser = partialEraser
                            v.applyGestures(gestures)
                            v.autoShapeRecognitionEnabled = autoShapes
                            v.axisSnapEnabled = axisSnap
                            v.dottedPattern = dottedPattern
                            v.nibAngle = pen.nibAngle
                            v.pencilDensity = pen.density
                        },
                    )
                    if (popupLassoCount > 0) {
                        LassoActions(
                            count = popupLassoCount,
                            onDelete = { view?.deleteLassoSelection() },
                            onTransform = { factor, degrees ->
                                view?.transformLassoSelection(factor, degrees)
                            },
                            onRecolor = { view?.recolorLassoSelection(pen.colorArgb) },
                            onDuplicate = { view?.duplicateLassoSelection() },
                            onDone = { view?.clearLassoSelection() },
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                    if (noteId in LiveNotes.holding) AgentChangeVeil()
                }
            }
        }

    }
    // A handle in each corner and on the side and bottom edges: what is held
    // follows the hand, what is opposite stays where it is. The top edge is
    // the bar that moves the panel, so it is sized from its corners. A pane
    // is sized by the seams between panes instead.
    if (!pinned) {
        val resizeEnd: () -> Unit = { latestResizeEnd(view) }
        FrameGrips(onResize = { h, v, dx, dy -> latestResize(h, v, dx, dy) }, onEnd = resizeEnd)
    }
    }
}

