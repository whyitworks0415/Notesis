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
 * What the pen does when it lands. One thing at a time, by construction, and
 * each one remembers its own colour and thickness rather than sharing a tray.
 */
enum class EditMode { PEN, HIGHLIGHTER, MASK, LASSO, SHAPE, IMAGE, ERASE, READ, CAPTURE, TEXT, PENCIL }

/** Whether this mode puts something on the page in the tool's own colour. */
internal val EditMode.tints: Boolean
    get() = this == EditMode.PEN || this == EditMode.PENCIL || this == EditMode.HIGHLIGHTER ||
        this == EditMode.MASK || this == EditMode.SHAPE

/**
 * A recomposition scope of its own. Box, Column and the like are inline, so
 * state read inside them recomposes the whole function they sit in - for the
 * note screen, the page host, the toolbar and every panel at once. State read
 * in [content] recomposes [content] only.
 */
@Composable
internal fun Isolated(content: @Composable () -> Unit) = content()

/**
 * The overlay's text. The numbers are collected all along by the canvas; this
 * only reads them, at most a couple of times a second and half that while a
 * pen writes, so the readout itself is not part of what it measures. Composed
 * only while shown, so a hidden overlay builds nothing.
 */
@Composable
internal fun LatencyHud(report: () -> String, modifier: Modifier = Modifier) {
    val latestReport by rememberUpdatedState(report)
    var text by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        var last = Long.MIN_VALUE / 2
        while (true) {
            val now = android.os.SystemClock.uptimeMillis()
            if (UiScheduling.hudRefreshDue(now - last, InteractionGovernor.writing)) {
                last = now
                text = latestReport()
            }
            delay(UiScheduling.HUD_REFRESH_MS)
        }
    }
    Text(text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/** A boundary for the compiler: what is inside is compiled as a function of its own. */
@Composable
internal fun NoteScreenBody(backdrop: Backdrop,
    popupBackdrop: com.kyant.backdrop.Backdrop?, content: @Composable () -> Unit) {
    val skin = LocalSkin.current
    CompositionLocalProvider(
        LocalBackdrop provides backdrop,
        LocalLiquidGlassBackdrop provides if (skin.isRefractive) popupBackdrop else null,
        LocalGlassPopupBackdrop provides if (skin == Skin.LIQUID_GLASS) popupBackdrop else null,
        content = content,
    )
}

@Composable
internal fun NoteScreen(
    store: NoteStore,
    note: NoteMeta,
    onOpenNote: (NoteMeta) -> Unit,
    onLookChange: (SkinSettings) -> Unit,
    onBack: () -> Unit,
    /** The note as it is on disk after a change made under this screen (a new title, say). */
    onNoteChanged: (NoteMeta) -> Unit = {},
) {
    val context = LocalContext.current
    // Cleared when the page is touched; see InkCanvasView.onTouchDown.
    val noteFocus = androidx.compose.ui.platform.LocalFocusManager.current
    // Remembered for a smart folder of the notes opened lately.
    LaunchedEffect(note.id) { RecentlyOpened.note(context, note.id) }
    val lifecycleOwner = context as? LifecycleOwner
    val scope = rememberCoroutineScope()
    var showVoice by remember { mutableStateOf(false) }
    var pullingForPage by remember { mutableStateOf(false) }
    var dictating by remember { mutableStateOf(false) }
    var shapeCorner by remember { mutableFloatStateOf(PenStore(context).shapeCornerRadius) }
    /** The last tool that was not the eraser, for going back to after an erase. */
    var beforeEraser by remember { mutableStateOf(EditMode.PEN) }
    var showLibrary by remember { mutableStateOf(false) }
    var showLayers by remember { mutableStateOf(false) }
    var exportingPages by remember { mutableStateOf<List<Page>?>(null) }
    /** The layers' opacity when the pages were taken, for compositing them in the PDF. */
    var exportingLook by remember { mutableStateOf<LayerLook?>(null) }
    /** Pages picked to go to another note, and whether they leave this one. */
    var sendingPages by remember { mutableStateOf<Pair<List<Int>, Boolean>?>(null) }
    val savePagesPdf = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri: Uri? ->
        val pages = exportingPages
        exportingPages = null
        if (uri == null || pages == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    writeVectorPdf(context, store.pdfFile(note.id),
                        pages.map { VectorPdfPage(it, it.strokes, it.masks.map { m -> m.stroke }, exportingLook) },
                        { imageId -> store.imageFile(note.id, imageId) }, out)
                } ?: false
            }
            KToast.makeText(context, if (ok) "PDF saved" else "Couldn't export", Toast.LENGTH_SHORT).show()
        }
    }
    // The PDF's own contents, read once off the main thread when the note opens.
    val pdfOutline by produceState(emptyList<NoteStore.PdfOutlineEntry>(), note.id) {
        value = withContext(Dispatchers.IO) { store.pdfOutline(note.id) }
    }
    var linking by remember { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    // Counts every time a way back is offered, to start its time over.
    var backTick by remember { mutableIntStateOf(0) }
    /** The page the way back returns to, for its label. */
    var backPage by remember { mutableStateOf<Int?>(null) }
    /** Where a finger was held on the page, in screen pixels, while its menu is up. */
    var pressMenu by remember { mutableStateOf<Offset?>(null) }
    var playNextRecording by remember { mutableStateOf<String?>(null) }
    var voiceRevision by remember { mutableIntStateOf(0) }
    var recorder by remember { mutableStateOf<android.media.MediaRecorder?>(null) }
    var recordingFile by remember { mutableStateOf<java.io.File?>(null) }
    var voicePlayer by remember { mutableStateOf<android.media.MediaPlayer?>(null) }
    var playingFile by remember { mutableStateOf<String?>(null) }
    // When each stroke landed while recording, saved beside the audio.
    var recordingStartedAt by remember { mutableStateOf(0L) }
    val recordingEvents = remember { mutableListOf<RecordingTimeline.Event>() }
    var playingTimeline by remember { mutableStateOf<List<RecordingTimeline.Event>>(emptyList()) }
    fun stopRecording() {
        val active = recorder ?: return
        val valid = runCatching { active.stop() }.isSuccess
        active.release()
        recorder = null
        RecordingService.stop(context)
        if (!valid) recordingFile?.delete()
        else recordingFile?.let { RecordingTimeline.save(it, recordingEvents.toList()) }
        recordingEvents.clear()
        recordingFile = null
        voiceRevision++
    }
    fun startRecording() {
        if (recorder != null) return
        val file = store.newRecordingFile(note.id)
        val active = if (android.os.Build.VERSION.SDK_INT >= 31) {
            android.media.MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            android.media.MediaRecorder()
        }
        val started = runCatching {
            active.setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
            active.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
            active.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
            active.setOutputFile(file.absolutePath)
            active.prepare()
            active.start()
        }.isSuccess
        if (started) {
            RecordingService.start(context)
            recordingFile = file
            recorder = active
            recordingEvents.clear()
            recordingStartedAt = android.os.SystemClock.elapsedRealtime()
        } else {
            active.release()
            file.delete()
            KToast.makeText(context, "Couldn't start recording", Toast.LENGTH_SHORT).show()
        }
    }
    val requestAudioPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> if (granted) startRecording() }
    DisposableEffect(note.id) {
        onDispose {
            runCatching { recorder?.stop() }
            recorder?.release()
            if (recorder != null) RecordingService.stop(context)
            voicePlayer?.release()
        }
    }
    val penStore = remember { PenStore(context) }
    var playbackSpeed by remember { mutableFloatStateOf(penStore.playbackSpeed) }
    var playMode by remember { mutableIntStateOf(penStore.playMode) }
    var settings by remember { mutableStateOf(penStore.load()) }
    // One mode at a time, and every mode carries its own colour and thickness,
    // so putting the eraser down gives back the pen exactly as it was left.
    var mode by remember { mutableStateOf(EditMode.PEN) }
    var shapeKind by remember { mutableStateOf(ShapeKind.LINE) }
    // A straight line in the highlighter's or the mask's own ink, without
    // leaving the tool to reach the separate shape pen. Scoped to those two
    // modes only - the shape button already covers the ordinary pen.
    /** True while the colour and thickness of the tool in hand is being set. */
    var editingPen by remember { mutableStateOf(false) }
    var lassoCount by remember { mutableIntStateOf(0) }
    /** Bumped whenever the selection's box moves on screen, so its action bar follows it. */
    var lassoMoves by remember { mutableIntStateOf(0) }
    val pen = settings[mode] ?: PenStore.DEFAULTS.getValue(EditMode.PEN)
    val eraserWidth = (settings[EditMode.ERASE] ?: PenStore.DEFAULTS.getValue(EditMode.ERASE)).width
    val tool = if (mode == EditMode.ERASE) Tool.ERASER else pen.drawingTool()

    // Dragging the width slider changes the tool on every frame; settings are
    // written once the dragging stops rather than once per frame.
    LaunchedEffect(settings) {
        delay(PEN_SAVE_DELAY_MS)
        withContext(Dispatchers.IO) { penStore.save(settings) }
    }
    var imageSelected by remember { mutableStateOf(false) }
    var showTextBox by remember { mutableStateOf(false) }
    /** 1 cropping the selected picture, 2 styling it, 0 neither. */
    var editingPicture by remember { mutableIntStateOf(0) }
    var replacingText by remember { mutableStateOf<PageImage?>(null) }
    var textPosition by remember { mutableStateOf<Triple<Int, Float, Float>?>(null) }
    // Text typed on the page where it was tapped; see InlineTextEditor.
    var inlineText by remember { mutableStateOf<InlineTextTarget?>(null) }
    var inlineDraft by remember { mutableStateOf("") }
    var inlineSize by remember { mutableFloatStateOf(32f) }
    var textDialogInitial by remember { mutableStateOf<TextBoxContent?>(null) }
    var textToolPanel by remember { mutableStateOf(false) }
    // What a link the pen rests over leads to, and where (window pixels).
    var linkPreview by remember { mutableStateOf<Triple<String, Float, Float>?>(null) }
    var textMarkdown by remember { mutableStateOf(penStore.textMarkdown) }
    var captured by remember { mutableStateOf<Bitmap?>(null) }
    // The canvas a capture was taken on - the note's own, a part of a split or the pop-up panel - and its
    // note: the dialog renders the capture again from that canvas, not from this note's.
    var captureView by remember { mutableStateOf<InkCanvasView?>(null) }
    var captureNoteId by remember { mutableStateOf<String?>(null) }
    var referenceView by remember { mutableStateOf<InkCanvasView?>(null) }
    // How captures come out, kept between them: picking 4x once is picking it.
    val captureOptionPrefs = remember { context.getSharedPreferences("capture", android.content.Context.MODE_PRIVATE) }
    var captureOptions by remember { mutableStateOf(CaptureOptions.decode(captureOptionPrefs.getString("options", null))) }
    var captureBusy by remember { mutableStateOf(false) }
    /** The site the side panel is showing, or null while it is closed. */
    var webUrl by remember { mutableStateOf<String?>(null) }
    // One WebView for the whole note. Closing the panel used to destroy it, so
    // reopening paid the cold start and the login handshake all over again.
    val browser = remember { mutableStateOf<android.webkit.WebView?>(null) }
    var browserGeneration by remember { mutableIntStateOf(0) }
    /** The site to come back to when the side panel returns to its web tab. */
    var lastWebUrl by remember { mutableStateOf<String?>(null) }
    val draftWebWidth = remember { mutableStateOf<Dp?>(null) }
    // Where the finger has taken the panel's edge, unclamped: past the narrowest, letting go closes it.
    val webReach = remember { mutableStateOf<Dp?>(null) }
    var webPopup by remember { mutableStateOf(false) }
    // Where the floating web window is, once it has been moved or sized.
    var webWindow by remember { mutableStateOf<PanelBounds?>(null) }
    // Every AI site refuses to sign in to something that looks like a
    // WebView, so the panel can claim to be desktop Chrome instead.
    var webDesktop by remember { mutableStateOf(false) }
    // What the page says went wrong. The panel renders a shell and then
    // nothing, and without this there is no way to see why from here.
    val webLog = remember { mutableStateListOf<String>() }
    var showWebLog by remember { mutableStateOf(false) }
    // A capture waiting to be handed to the next upload button a site shows.
    val pendingAttachment = remember { mutableStateOf<Uri?>(null) }
    /** Files made for the chat that it has not taken yet: handed over at its next "+ › Files". */
    val pendingChatFiles = remember { mutableStateOf<List<Uri>>(emptyList()) }
    /** The sheet that sends pages of the note to the chat (see ChatAttach.kt). */
    var attachingToChat by remember { mutableStateOf(false) }
    val webChooser = remember { mutableStateOf<android.webkit.ValueCallback<Array<Uri>>?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            browser.value?.let {
                // Timers are paused for every WebView in the process, and the
                // document viewer has one of its own; leave them running.
                it.resumeTimers()
                // Kept for the next note, so its panel opens on the chat as it was.
                KeptBrowser.keep(it)
            }
            browser.value = null
        }
    }
    // For someone who uses the AI panel, the browser engine is started once the
    // note has settled and the pen has been still a while, rather than in the
    // tap that opens the panel - that start was most of the wait and the freeze.
    LaunchedEffect(Unit) {
        if (lastAiSite(context) == null || KeptBrowser.holding) return@LaunchedEffect
        delay(WEB_WARM_AFTER_MS)
        while (InteractionGovernor.state != Interaction.IDLE || InteractionGovernor.quietForMs() < WEB_WARM_QUIET_MS) {
            delay(WEB_WARM_QUIET_MS)
        }
        if (browser.value == null && webUrl == null) KeptBrowser.warm(context)
    }
    val browserVisible by rememberUpdatedState(webUrl != null)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                // onPause leaves a page's scripts and timers running; out of
                // sight, an AI chat page kept the CPU busy all the same.
                Lifecycle.Event.ON_STOP -> browser.value?.let { it.onPause(); it.pauseTimers() }
                // A hidden panel stays paused; showing it starts it (WebPanel).
                Lifecycle.Event.ON_START -> browser.value?.takeIf { browserVisible }?.let {
                    it.resumeTimers()
                    it.onResume()
                }
                else -> Unit
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }
    // Folded away, the bar becomes a handle that can be dragged; unfolding puts
    // it back wherever that handle was left, which is the point of moving it.
    var toolbarSize by remember { mutableIntStateOf(penStore.toolbarSize) }
    val collapsed = false
    fun setToolbarSize(size: Int) { toolbarSize = size; penStore.toolbarSize = size }
    // Flush against the top edge, or floating over the page. Kept in
    // preferences: where the toolbar sits is a habit, not a per-note choice.
    var docked by remember { mutableStateOf(penStore.docked) }
    // The screen split into parts, a note in each; null while it is not.
    // Pane 0 is this note; the others' notes and pages are kept by pane.
    // A split this screen inherits: see SplitCarry.
    val carried = remember(note.id) { SplitCarry.take(note.id) }
    var split by remember(note.id) { mutableStateOf<SplitNode?>(carried?.tree) }
    val paneNotes = remember(note.id) { mutableStateMapOf<Int, String>().apply { carried?.notes?.let { putAll(it) } } }
    val panePages = remember(note.id) { mutableStateMapOf<Int, Int>().apply { carried?.pages?.let { putAll(it) } } }
    // Each other part's canvas, for the glass to see and the bar's undo to reach.
    val paneViews = remember(note.id) { mutableStateMapOf<Int, InkCanvasView>() }
    // The part written in last: the bar's undo and redo are for it. Every part
    // takes the same tools, so this is the only thing the bar has to pick.
    var activePane by remember(note.id) { mutableIntStateOf(0) }
    var paneEdits by remember { mutableIntStateOf(0) }
    // Each other part's turn; this note's own is noteRotation.
    val paneRotations = remember(note.id) { mutableStateMapOf<Int, Float>() }
    // Which part the page panel shows: this note's, or another part's.
    var sidebarPane by remember(note.id) { mutableIntStateOf(0) }
    // Which part a note is being picked for, from the line between the parts.
    var splitPickingFor by remember { mutableStateOf<Int?>(null) }
    var choosingSplit by remember { mutableStateOf(false) }
    var showStudio by remember { mutableStateOf(false) }
    val screenConfig = LocalConfiguration.current
    LaunchedEffect(Unit) { AppExperience.init(context) }
    val workspaceSession = remember(note.id) { NoteWorkspaceSession(note.id, store.noteDir(note.id)) }
    val workspaceRenderer = remember(note.id) { WorkspaceCanvasOverlayRenderer() }
    DisposableEffect(workspaceSession) {
        onDispose { workspaceSession.dispose() }
    }
    // Split, the bar floats over the parts at a narrower size: the whole bar
    // (1/4) shows as 2/4 while the screen is split, and nothing is docked, so
    // the bar lies over the notes instead of over one part's edge. The size
    // that was chosen is kept for when the split ends.
    // A phone, or a window narrower than a small tablet, the same: the whole
    // bar is laid out 800 dp wide and shrunk to fit, which on a 360 dp phone
    // drew every button and word at under half size.
    val narrowWindow = LocalConfiguration.current.screenWidthDp < FULL_BAR_MIN_WIDTH_DP
    // Split, the whole bar (1/4) still floats across the top, over the parts.
    val shownToolbarSize = if (narrowWindow && toolbarSize == 0) 1 else toolbarSize
    val barDocked = docked && split == null
    // The docked side bar's width, so what else lives on that edge can stand clear of it.
    var sideBarWidth by remember { mutableIntStateOf(0) }
    // Prediction, smoothing, line style and shape straightening belong to
    // the tool in hand; picking up another tool brings its own.
    val prediction = pen.leadMs != 0
    val predictionLeadMs = if (pen.leadMs == LEAD_AUTO) 0 else pen.leadMs
    var deferDetail by remember { mutableStateOf(penStore.deferDetail) }
    val stabilizer = pen.stabilizer
    var highlighterAboveInk by remember { mutableStateOf(penStore.highlighterAboveInk) }
    var meshInk by remember { mutableStateOf(penStore.meshInk) }
    var compatWetInk by remember { mutableStateOf(penStore.compatWetInk) }
    var compatInkInWindow by remember { mutableStateOf(penStore.compatInkInWindow) }
    var whiteboard by remember { mutableStateOf(penStore.whiteboard) }
    var whiteboardColor by remember { mutableIntStateOf(penStore.whiteboardColor) }
    var whiteboardMargin by remember { mutableFloatStateOf(penStore.whiteboardMargin) }
    var partialEraser by remember { mutableStateOf(penStore.partialEraser) }
    var gestures by remember { mutableStateOf(penStore.gestures) }
    var choosingShape by remember { mutableStateOf(false) }
    fun setGestures(value: CanvasGestures) { gestures = value; penStore.gestures = value }
    /** Bumped on copy and cut so the paste bar sees the clipboard change. */
    var clipRevision by remember { mutableIntStateOf(0) }
    val autoShapes = pen.autoShapes
    val straightLine = pen.straightLine
    var axisSnap by remember { mutableStateOf(penStore.axisSnap) }
    val dottedPattern = pen.linePattern
    // Degrees, any angle: three fingers turn the note freely. See InkCanvasView.onRotateNote.
    var noteRotation by remember { mutableFloatStateOf(penStore.noteRotation.toFloat()) }
    // Null until it is dragged: the bar sits centred at the top by default, and
    // there is no sensible centre to store before anything has been measured.
    var barOffset by remember { mutableStateOf<Offset?>(null) }
    // The bar's size when it was last moved: a bar left in the lower half (or
    // the right half) keeps that edge where it was as it changes size, rather
    // than growing down off the screen and being pushed back. Not state; read
    // where the bar is placed.
    val barMovedSize = remember { arrayOf(IntSize.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    // Where the note area is in the window, and a note being dragged over it from the list.
    var containerOrigin by remember { mutableStateOf(Offset.Zero) }
    var noteDrag by remember { mutableStateOf<Offset?>(null) }
    var barSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    // A docked browser can leave a phone-sized note on a tablet.
    val isPhone = isPhoneLayout(screenConfig.screenWidthDp, screenConfig.screenHeightDp) ||
        (containerSize.width > 0 && containerSize.width < PHONE_SHORT_EDGE_DP * density.density)
    // Bumped when a note is made from inside this one - a practice page - so the lists below find it.
    var notesRevision by remember { mutableIntStateOf(0) }
    val otherNotes = remember(note.id, notesRevision) { store.list().filter { it.id != note.id } }
    val referenceNotes = remember(note, otherNotes) { listOf(note) + otherNotes }
    val initialReferenceNoteId = remember(note.id, referenceNotes) {
        penStore.referenceNote?.takeIf { saved -> referenceNotes.any { it.id == saved } } ?: note.id
    }
    val initialReferencePage = remember(initialReferenceNoteId, referenceNotes) {
        val count = referenceNotes.first { it.id == initialReferenceNoteId }.pageCount
        restoredPage(penStore.lastPage(initialReferenceNoteId), count)
    }

    // The three-finger reference panel: a second, live InkCanvasView floating
    // over this one, on whichever note and page it is pointed at - any note,
    // not only this one, and writable, since a reference worth keeping open
    // is usually a reference worth adding to. The note it shows is remembered
    // in preferences, so it is still the same one after a close, after leaving
    // the note, and after the app has been shut.
    var referenceOpen by remember { mutableStateOf(false) }
    /**
     * A note for a new part of the split: one not open in any other part,
     * the most recently changed first, else this note, which a part can
     * show beside itself.
     */
    fun freePaneNote(forPane: Int): String {
        val used = paneNotes.filterKeys { it != forPane }.values.toSet()
        return otherNotes.firstOrNull { it.id !in used }?.id ?: note.id
    }
    /** Splits the screen the way [preset] does, keeping the notes parts already had; null ends the split. */
    fun applySplit(preset: SplitPreset?) {
        choosingSplit = false
        if (preset == null) {
            split = null
            paneNotes.clear()
            panePages.clear()
            return
        }
        val tree = preset.tree()
        val ids = tree.paneIds().filter { it != 0 }
        (paneNotes.keys - ids.toSet()).forEach { paneNotes.remove(it); panePages.remove(it) }
        for (id in ids) if (id !in paneNotes) paneNotes[id] = freePaneNote(id)
        // A part of the split is where another note goes now.
        referenceOpen = false
        split = tree
    }
    /**
     * Closes the parts [ids]. When this note's own part is among them, the
     * part beside it takes over the screen, with its note, and the rest of
     * the split stays around it.
     */
    fun closeSplitPanes(ids: Set<Int>) {
        val tree = split ?: return
        fun forget(id: Int) { paneNotes.remove(id); panePages.remove(id); paneViews.remove(id) }
        val promotion = tree.promoteAfterClosing(ids)
        if (promotion == null) {
            ids.forEach(::forget)
            split = tree.removePanes(ids) as? SplitNode.Branch
            if (activePane in ids) activePane = 0
            return
        }
        val heir = paneNotes[promotion.newMain]?.let { id -> referenceNotes.firstOrNull { it.id == id } }
        if (heir == null || heir.id == note.id) {
            // The part taking over shows this same note: the screen keeps it.
            ids.forEach(::forget)
            forget(promotion.newMain)
            split = promotion.tree
            activePane = 0
            return
        }
        val gone = ids + promotion.newMain
        promotion.tree?.let { left ->
            SplitCarry.put(heir.id, SplitCarry.Held(left,
                paneNotes.filterKeys { it !in gone }, panePages.filterKeys { it !in gone }))
        }
        onOpenNote(heir)
    }
    /** Shows [picked] in part [id]; in this note's own part, it becomes the screen's note. */
    fun openInPane(id: Int, picked: NoteMeta) {
        if (id != 0) {
            paneNotes[id] = picked.id
            panePages[id] = restoredPage(penStore.lastPage(picked.id), picked.pageCount)
            return
        }
        if (picked.id == note.id) return
        split?.let { SplitCarry.put(picked.id, SplitCarry.Held(it, paneNotes.toMap(), panePages.toMap())) }
        onOpenNote(picked)
    }
    /** The part written in last, if it is another part still on the screen; null for this note's own. */
    fun otherActivePart(): Int? = activePane.takeIf { it != 0 && split?.paneIds()?.contains(it) == true }
    /** The turn of the part written in last. */
    fun activeRotation(): Float = otherActivePart()?.let { paneRotations[it] ?: 0f } ?: noteRotation
    /** The bar's rotate button: the next quarter turn, for the part written in last. */
    fun turnActivePart() {
        val other = otherActivePart()
        if (other != null) {
            paneRotations[other] = ((((paneRotations[other] ?: 0f) / 90f).roundToInt() + 1) * 90 % 360).toFloat()
        } else {
            noteRotation = (((noteRotation / 90f).roundToInt() + 1) * 90 % 360).toFloat()
            penStore.noteRotation = noteRotation.roundToInt()
        }
    }
    var referenceNoteId by remember { mutableStateOf(initialReferenceNoteId) }
    AgentChatNote(note)
    // The notes on screen: this one, each part of a split, the reference panel's. The note commands leave them be.
    HoldOpenNotes(buildSet {
        add(note.id)
        addAll(paneNotes.values)
        if (referenceOpen) referenceNoteId?.let { add(it) }
    })
    var referencePage by remember { mutableIntStateOf(initialReferencePage) }
    // Whether the page in the panel is fitted to the panel's width. Off, it
    // keeps whatever zoom it was put at.
    var referenceFit by remember { mutableStateOf(penStore.referenceFit) }
    var referenceOffset by remember { mutableStateOf(Offset.Zero) }
    // The size the owner gave it, kept between openings; what is shown is that, made to fit the window.
    // Kept apart, so a window made smaller for a moment (a sidebar, the keyboard, a split) does not
    // leave the panel small once it is big again.
    var referenceWanted by remember {
        mutableStateOf(with(density) {
            Size(penStore.referenceWidthDp.takeIf { it > 0f }?.dp?.toPx() ?: 340.dp.toPx(),
                penStore.referenceHeightDp.takeIf { it > 0f }?.dp?.toPx() ?: 440.dp.toPx())
        })
    }
    var referenceSize by remember { mutableStateOf(referenceWanted) }
    // A resize from one of the panel's four corners: the outline of where it
    // will be, and the drag so far. Folded into the place and size when the
    // hand lifts, so the page inside is laid out once, at its new size.
    var referenceDraft by remember { mutableStateOf<PanelBounds?>(null) }
    var referenceResizeDrag by remember { mutableStateOf(Offset.Zero) }
    fun resizeReference(horizontal: FrameHandle, vertical: FrameHandle, dx: Float, dy: Float) {
        val minSize = with(density) { REFERENCE_MIN_SIZE.toPx() }
        val drag = referenceResizeDrag + Offset(dx, dy)
        referenceResizeDrag = drag
        val start = PanelBounds(referenceOffset.x, referenceOffset.y, referenceSize.width, referenceSize.height)
        referenceDraft = frameResize(
            start, horizontal, vertical, drag.x, drag.y, minSize,
            containerSize.width.toFloat(), containerSize.height.toFloat(),
        )
    }
    // The window it floats in changed - turned, resized, split, a sidebar
    // opened beside it: put the panel back inside, smaller if it must be, so
    // its bar can always be taken hold of again. Dragging already stops at
    // the edges; only a change of window could leave it outside.
    LaunchedEffect(containerSize) {
        if (containerSize.width <= 0 || containerSize.height <= 0) return@LaunchedEffect
        val minSize = with(density) { REFERENCE_MIN_SIZE.toPx() }
        val kept = clampPanel(
            PanelBounds(referenceOffset.x, referenceOffset.y, referenceWanted.width, referenceWanted.height),
            containerSize.width.toFloat(), containerSize.height.toFloat(), minSize,
        )
        referenceOffset = Offset(kept.left, kept.top)
        referenceSize = Size(kept.width, kept.height)
    }
    // Its top bar, dragged: the panel goes where the hand takes it. Three
    // fingers no longer move it; on the panel as on the page they only open
    // and close it.
    fun moveReference(dx: Float, dy: Float) {
        val (x, y) = movePanel(
            referenceOffset.x, referenceOffset.y, referenceSize.width, referenceSize.height, dx, dy,
            containerSize.width.toFloat(), containerSize.height.toFloat(),
        )
        referenceOffset = Offset(x, y)
    }
    // A page's attachments: the page being attached to, and the comment open in its card.
    var attachingPage by remember { mutableStateOf<Int?>(null) }
    // Where on the page a comment points, when it was asked for from a long press there.
    var attachAnchor by remember { mutableStateOf<android.graphics.PointF?>(null) }
    var openComment by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    /**
     * An attached page, opened where another note is opened over this one: in
     * the popup, or in the second part of a split.
     */
    fun openAttachedPage(attachment: PageAttachment) {
        val target = referenceNotes.firstOrNull { it.id == attachment.noteId }
            ?: store.list().firstOrNull { it.id == attachment.noteId }?.also { notesRevision++ }
        if (target == null) {
            KToast.makeText(context, "The attached note is gone", Toast.LENGTH_SHORT).show()
            return
        }
        val page = attachment.pageIndex.coerceIn(0, (target.pageCount - 1).coerceAtLeast(0))
        if (split != null) {
            paneNotes[1] = target.id
            panePages[1] = page
            return
        }
        referenceNoteId = target.id
        penStore.referenceNote = target.id
        referencePage = page
        referenceOpen = true
    }
    val maxBarWidth = with(density) {
        (containerSize.width.takeIf { it > 0 } ?: Int.MAX_VALUE).toDp()
    }
    // The smaller bars leave the way back in the top left corner. Across the
    // top, a bar centred in a narrow window would lie over it, so there it
    // starts past the button instead, and is no wider than the room left.
    val backReserve = 12.dp + barButtonSize() + Ui.Space.s
    val chromeScale = LocalChromeScale.current
    val wantedBarWidth = glassToolbarWidth(shownToolbarSize, chromeScale, ToolbarLayout.config.tools(shownToolbarSize).size)
    val crowdsAcross = shownToolbarSize > 0 && (maxBarWidth - wantedBarWidth) / 2 < backReserve
    val acrossRoom = if (crowdsAcross) (maxBarWidth - backReserve - 12.dp).coerceAtLeast(120.dp) else maxBarWidth
    // Too narrow for the bar's rows, a bar across would fold onto one more:
    // it runs down the side instead until the window is wide again.
    val barWraps = shownToolbarSize > 0 && !ToolbarOrientation.vertical &&
        glassBarWraps(ToolbarLayout.config.tools(shownToolbarSize), acrossRoom, wantedBarWidth, chromeScale,
            base = glassToolbarWidth(shownToolbarSize, chromeScale))
    // The smaller bars may run down the side (see ToolbarOrientation); the whole bar never does.
    val barVertical = (ToolbarOrientation.vertical || barWraps) && shownToolbarSize > 0
    val barRight = barVertical && ToolbarOrientation.right
    val barCrowdsBack = crowdsAcross && !barVertical
    val barRoom = if (barCrowdsBack) acrossRoom else maxBarWidth
    val barClearStartPx = with(density) { if (barCrowdsBack) backReserve.toPx() else 0f }
    val toolbarEffects = rememberMotionAllowed() && !LocalSkinSettings.current.highContrast
    // While the Functions button is dragged the bar's width follows the finger
    // (see BarLiveResize); let go, it settles on its size with the bar's spring.
    var liveBarWidth by remember { mutableStateOf<Dp?>(null) }
    val floatingBarWidth = animateDpAsState(
        liveBarWidth ?: minOf(barRoom, wantedBarWidth),
        // Material and Glassmorphism switch sizes at once; only iOS morphs.
        when {
            liveBarWidth != null -> snap()
            toolbarEffects -> ToolbarMotion.spec()
            else -> tween(0)
        },
        label = "Top bar mode width",
    )
    // Centred, the button moves half as far as the bar grows; from a fixed start, as far.
    val barCentred = (barDocked || barOffset == null) && !barCrowdsBack
    val barLiveResize = BarLiveResize(
        widthOf = { level -> minOf(barRoom, glassToolbarWidth(level, chromeScale, ToolbarLayout.config.tools(level).size)) },
        follow = if (barCentred) 0.5f else 1f,
        onWidth = { liveBarWidth = it },
    )
    var showLatency by remember { mutableStateOf(false) }
    // The Lab's benchmark: running, and the report it ends with.
    var benchRunning by remember { mutableStateOf(false) }
    var benchReport by remember { mutableStateOf<String?>(null) }
    var benchmark by remember { mutableStateOf<LabBenchmark?>(null) }
    var benchmarkJob by remember { mutableStateOf<Job?>(null) }
    var benchmarkOriginalMode by remember { mutableStateOf<EditMode?>(null) }
    var confirmClearAll by remember { mutableStateOf(false) }
    var showPages by remember { mutableStateOf(false) }
    // The bar and the rest of the chrome over the note, put away upwards by
    // taps on the page's right edge (see EDGE_HIDE_CHROME).
    val chromeHide = rememberChromeHideState(toolbarEffects)
    val chromeAway = { chromeHide.away.value }
    var pageGridColumns by remember { mutableIntStateOf(penStore.pageGridColumns) }
    // Whether the pen put the panel away. It then goes in one frame, without
    // the slide: a panel of glass and thumbnails animating out is GPU and UI
    // thread work landing on the very first frames of the stroke.
    var pagesClosedByPen by remember { mutableStateOf(false) }
    // The page panel's body search. Held here, not in the panel, so the query
    // and the place in its results outlive the panel closing under the pen.
    val noteSearch = remember(note.id) {
        NoteSearchState(store.pagesDir(note.id))
    }
    var goToPage by remember { mutableStateOf(false) }
    /** Where the settings sidebar is, or null while it is closed. */
    var settingsNav by remember { mutableStateOf<SidebarNav?>(null) }
    fun openSettings(page: SettingsPage) { settingsNav = SidebarNav.at(page) }
    // The edge holds one panel with a tab for each of these (see SidePanel).
    // Opening one puts it in the place of the one there rather than stacking
    // them. The web in a window of its own is not in the panel.
    val sidePanel = remember {
        fun close(slot: SideSheetSlot) = when (slot) {
            SideSheetSlot.PAGES -> showPages = false
            SideSheetSlot.LAYERS -> showLayers = false
            SideSheetSlot.AGENT -> AgentChat.open = false
            SideSheetSlot.WEB -> webUrl = null
            SideSheetSlot.SETTINGS -> settingsNav = null
        }
        fun opened() = listOfNotNull(
            SideSheetSlot.PAGES.takeIf { showPages }, SideSheetSlot.SETTINGS.takeIf { settingsNav != null },
            SideSheetSlot.LAYERS.takeIf { showLayers }, SideSheetSlot.AGENT.takeIf { AgentChat.open },
            SideSheetSlot.WEB.takeIf { webUrl != null && !webPopup },
        )
        SidePanelHost(::opened, ::close, pick = { slot ->
            // All in one go, so no frame has two parts in it, or none.
            opened().forEach { if (it != slot) close(it) }
            when (slot) {
                SideSheetSlot.PAGES -> showPages = true
                SideSheetSlot.LAYERS -> showLayers = true
                SideSheetSlot.AGENT -> AgentChat.show(context)
                SideSheetSlot.WEB -> if (webUrl == null) webUrl = lastWebUrl ?: lastAiSite(context) ?: SEARCH_HOME
                SideSheetSlot.SETTINGS -> if (settingsNav == null) settingsNav = SidebarNav()
            }
        })
    }
    DisposableEffect(sidePanel) {
        SidePanel.host = sidePanel
        onDispose { if (SidePanel.host === sidePanel) SidePanel.host = null }
    }
    LaunchedEffect(showPages, settingsNav != null, showLayers, AgentChat.open, webUrl != null && !webPopup) { sidePanel.settle() }
    var pageLayout by remember { mutableStateOf(penStore.pageLayoutOf(note.id)) }
    var pageTone by remember { mutableIntStateOf(penStore.pageTone) }
    var edits by remember { mutableIntStateOf(0) }
    val resumePage = remember(note.id, note.pageCount) {
        restoredPage(penStore.lastPage(note.id), note.pageCount)
    }
    var pageCount by remember(note.id) { mutableIntStateOf(note.pageCount) }
    var currentPage by remember(note.id) { mutableIntStateOf(resumePage) }
    LaunchedEffect(note.id, currentPage) {
        TerminalSession.contextVars = TerminalContextVars(currentNoteId = note.id, currentPageNumber = currentPage + 1)
    }
    // 빠른 스크러버는 처음부터 화면을 차지하지 않고, 실제로 세 페이지 경계를
    // 지나 긴 노트 탐색이 필요해진 순간부터 나타납니다.
    var pagesTraversed by remember(note.id) { mutableIntStateOf(0) }
    var pageScrubberVisible by remember(note.id) { mutableStateOf(false) }
    // 마지막 페이지 이동마다 이전 타이머가 취소됩니다. 이동이 멈춘 뒤에만 사라집니다.
    // The timer lives with the scrubber below, in a scope of its own.
    var pageScrubberActivity by remember(note.id) { mutableIntStateOf(0) }
    // A multiple of fit-to-width, which is the 100% anybody means.
    var zoom by remember { mutableFloatStateOf(1f) }
    // The zoom as the canvas last reported it. During a pinch or a fling only
    // this moves; [zoom], which the toolbar label reads, catches up when the
    // hand lifts, so the bar is not recomposed thirty times a second meanwhile.
    val liveZoom = remember { floatArrayOf(1f) }
    var zoomMenu by remember { mutableStateOf(false) }
    var canvas by remember { mutableStateOf<InkCanvasView?>(null) }
    fun stopBenchmark() {
        benchmarkJob?.cancel()
        benchmarkJob = null
        val running = benchmark
        benchmark = null
        running?.cancel()
        benchRunning = false
        benchmarkOriginalMode?.let { mode = it }
        benchmarkOriginalMode = null
    }
    BackHandler(enabled = benchRunning) { stopBenchmark() }
    val imagePreviews = remember(note.id, store) {
        CanvasImagePreviews(IMAGE_CACHE_BYTES,
            file = { key ->
                if (key.startsWith("t:")) store.templateFile(key.substring(2))
                else store.imageFile(note.id, key.substring(2))
            },
            onReady = { canvas?.imagePreviewReady() })
    }
    DisposableEffect(imagePreviews) { onDispose { imagePreviews.close() } }
    // Whether undo and redo have anything, each its own state: read as the
    // edit counter, every stroke recomposed the whole toolbar on the UI thread
    // at the pen-up, as the next stroke was starting. Derived, the toolbar
    // recomposes only when one of the two actually changes.
    val canUndoNow by remember { derivedStateOf {
        edits; paneEdits
        (paneViews[activePane]?.takeIf { activePane != 0 } ?: canvas)?.canUndo() == true
    } }
    val canRedoNow by remember { derivedStateOf { edits; canvas?.canRedo() == true } }
    benchReport?.let { report ->
        val clipboardForReport = LocalClipboardManager.current
        AlertDialog(
            onDismissRequest = { benchReport = null },
            title = { Text("Benchmark") },
            text = {
                Column(Modifier.heightIn(max = Ui.Size.dialogBody).verticalScroll(rememberScrollState())) {
                    // Numbers and fixed labels, for pasting beside another run: shown as they are.
                    androidx.compose.material3.Text(report, style = MaterialTheme.typography.bodySmall,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                }
            },
            confirmButton = {
                TextButton(onClick = { clipboardForReport.setText(AnnotatedString(report)) }) { Text("Copy") }
            },
            dismissButton = { TextButton(onClick = { benchReport = null }) { Text("Close") } },
        )
    }
    // The way back after a jump is offered for a while, then let go: it used to stay until
    // gone back through, however far the page had been left behind.
    LaunchedEffect(backTick) {
        if (backTick == 0) return@LaunchedEffect
        delay(BACK_OFFER_MS)
        canvas?.dismissBack()
    }
    // The AI site last opened in the web panel, kept so a capture sent to
    // the chat goes to that one.
    LaunchedEffect(webUrl) {
        val url = webUrl ?: return@LaunchedEffect
        lastWebUrl = url
        if (isAiAddress(url, aiSites())) rememberAiSite(context, url)
    }
    // A capture headed straight for the chat in the web panel, not the capture dialog.
    var captureToAi by remember { mutableStateOf(false) }
    var modeBeforeAiCapture by remember { mutableStateOf<EditMode?>(null) }
    // Another tool picked before the drag: the capture for the chat is off.
    LaunchedEffect(mode) {
        if (mode != EditMode.CAPTURE && modeBeforeAiCapture != null) {
            captureToAi = false
            modeBeforeAiCapture = null
        }
    }
    /**
     * Puts [bitmap] in the chat open beside the note - opening one if none is
     * - as a paste into its message box (see [AiAttach]). The page may still
     * be loading, so it is offered again for a few seconds; a chat that never
     * takes it gets it the old way, waiting for its "+ › Files".
     */
    fun sendToAi(bitmap: Bitmap) {
        // Into the chat already open beside the note; otherwise the one used
        // last, not always the first in the list.
        if (webUrl?.let { isAiAddress(it, aiSites()) } != true) webUrl = lastAiSite(context) ?: AI_SITES.first().second
        scope.launch {
            val encoded = withContext(Dispatchers.Default) { runCatching { AiAttach.encode(bitmap) }.getOrNull() }
            if (encoded == null) {
                KToast.makeText(context, "Couldn't save the capture", Toast.LENGTH_SHORT).show()
                return@launch
            }
            var result = AiAttach.NONE
            val until = android.os.SystemClock.uptimeMillis() + AI_ATTACH_WAIT_MS
            while (true) {
                val web = browser.value
                if (web != null && web.progress >= 100) result = AiAttach.offer(web, encoded)
                if (AiAttach.taken(result) || android.os.SystemClock.uptimeMillis() > until) break
                delay(AI_ATTACH_RETRY_MS)
            }
            if (AiAttach.taken(result)) {
                KToast.makeText(context, "Attached to the chat", Toast.LENGTH_SHORT).show()
            } else {
                val uri = withContext(Dispatchers.IO) { captureUri(context, bitmap) }
                if (uri == null) {
                    KToast.makeText(context, "Couldn't save the capture", Toast.LENGTH_SHORT).show()
                } else {
                    pendingAttachment.value = uri
                    // Naming the two taps: the sheet behind "+" offers a
                    // camera and a photo picker too, and neither of those
                    // is the file chooser this capture is waiting for.
                    KToast.makeText(context, "Tap + in the chat and choose \"Files\"", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    /** The region just captured, rendered sharp enough to read and sent to the chat. */
    fun sendCaptureToAi() {
        captureToAi = false
        modeBeforeAiCapture?.let { mode = it }
        modeBeforeAiCapture = null
        val view = canvas ?: return
        val region = view.lastCapture ?: return
        scope.launch {
            val longest = maxOf(region.rect.width(), region.rect.height(), 1f)
            val scale = minOf(AI_CAPTURE_MAX_PX / longest, maxOf(region.screenScale, 1f) * 2f)
            val bitmap = withContext(Dispatchers.Default) { view.renderCapture(region, scale) }
            if (bitmap == null) KToast.makeText(context, "Couldn't render the capture at this size", Toast.LENGTH_SHORT).show()
            else sendToAi(bitmap)
        }
    }
    /** From the chat: drag over the part of the note to send. */
    fun startAiCapture() {
        modeBeforeAiCapture = mode.takeIf { it != EditMode.CAPTURE } ?: EditMode.PEN
        captureToAi = true
        mode = EditMode.CAPTURE
        KToast.makeText(context, "Drag over the part to send to the chat", Toast.LENGTH_SHORT).show()
    }
    /**
     * Pages of the note to the chat, as the sheet asked (Todo.md, P1-P3): a PDF
     * of them, with or without the ink, or one page as a picture. Handed to the chat's
     * message box where it takes files that way; otherwise kept for its
     * "+ › Files".
     */
    fun sendNoteToChat(request: ChatRequest) {
        val view = canvas ?: return
        if (webUrl?.let { isAiAddress(it, aiSites()) } != true) webUrl = lastAiSite(context) ?: AI_SITES.first().second
        val pages = view.snapshotPages(request.pages)
        if (pages.isEmpty()) return
        val look = view.layers.translucentLook()
        scope.launch {
            val made = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = java.io.File(context.cacheDir, "shared/chat").apply { deleteRecursively(); mkdirs() }
                    val out = mutableListOf<Pair<java.io.File, String>>()
                    val pdf = java.io.File(dir, chatFileName(note.title,
                        if (pages.size == 1) "page ${request.pages.first() + 1}" else "${pages.size} pages", "pdf"))
                    val written = pdf.outputStream().use { stream ->
                        writeVectorPdf(context, store.pdfFile(note.id),
                            pages.map { page ->
                                if (request.withInk) VectorPdfPage(page, page.strokes, page.masks.map { m -> m.stroke }, look)
                                else VectorPdfPage(page, emptyList(), emptyList())
                            },
                            { imageId -> store.imageFile(note.id, imageId) }, stream)
                    }
                    if (!written) return@runCatching null
                    if (request.format == ChatFormat.PICTURE) {
                        // The one page, drawn from its PDF, so the picture is the page exactly as the PDF has it.
                        val png = java.io.File(dir, pdf.nameWithoutExtension + ".png")
                        android.graphics.pdf.PdfRenderer(android.os.ParcelFileDescriptor.open(pdf,
                            android.os.ParcelFileDescriptor.MODE_READ_ONLY)).use { renderer ->
                            renderer.openPage(0).use { page ->
                                val scale = AI_CAPTURE_MAX_PX / maxOf(page.width, page.height).toFloat()
                                val bitmap = Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1),
                                    (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                                bitmap.eraseColor(android.graphics.Color.WHITE)
                                page.render(bitmap, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                png.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                bitmap.recycle()
                            }
                        }
                        pdf.delete()
                        out += png to "image/png"
                    } else out += pdf to "application/pdf"
                    out
                }.getOrNull()
            }
            if (made.isNullOrEmpty()) {
                KToast.makeText(context, "Couldn't make the file for the chat", Toast.LENGTH_SHORT).show()
                return@launch
            }
            // Into the page's message box where it takes files that way, as a
            // capture is; a large file waits for "+ › Files" instead.
            var result = AiAttach.NONE
            if (made.sumOf { it.first.length() } <= CHAT_INLINE_BYTES) {
                val encoded = withContext(Dispatchers.Default) {
                    made.map { (file, mime) -> Triple(android.util.Base64.encodeToString(file.readBytes(), android.util.Base64.NO_WRAP), mime, file.name) }
                }
                val until = android.os.SystemClock.uptimeMillis() + AI_ATTACH_WAIT_MS
                while (true) {
                    val web = browser.value
                    if (web != null && web.progress >= 100) result = AiAttach.offerFiles(web, encoded)
                    if (AiAttach.taken(result) || android.os.SystemClock.uptimeMillis() > until) break
                    delay(AI_ATTACH_RETRY_MS)
                }
            }
            if (AiAttach.taken(result)) {
                KToast.makeText(context, "Attached to the chat", Toast.LENGTH_SHORT).show()
            } else {
                pendingChatFiles.value = made.map { (file, _) ->
                    androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
                }
                KToast.makeText(context, "Tap + in the chat and choose \"Files\"", Toast.LENGTH_LONG).show()
            }
        }
    }
    /** From the chat: the page in view, whole, in one tap. */
    fun sendPageToAi() {
        val view = canvas ?: return
        captureToAi = true
        view.captureWholePage()
    }
    /** Puts [text] on the page as a text box in the middle of the screen. */
    fun putTypedText(text: String) {
        val content = TextBoxContent(text.take(4000))
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching {
                val bitmap = renderTextBox(content)
                try { store.addImage(note.id, bitmap)?.let { Triple(it.first, bitmap.width, bitmap.height) } }
                finally { bitmap.recycle() }
            }.getOrNull() }
            if (result != null) {
                canvas?.putTextBox(result.first, result.second, result.third, content)
                edits++
            }
        }
    }
    if (goToPage) canvas?.let { view ->
        GoToPageDialog(view.document.pages.size, onGo = { view.jumpToPage(it) }, onDismiss = { goToPage = false })
    }
    val study = remember(note.id) { MaskStudy(store.studyFile(note.id)) }
    var studyRevision by remember { mutableIntStateOf(0) }
    var session by remember { mutableStateOf<StudySession?>(null) }
    var renamingMask by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var selectedText by remember { mutableStateOf<String?>(null) }
    var selectedPdf by remember { mutableStateOf<PdfSelection?>(null) }
    var selectionPreview by remember { mutableStateOf<Bitmap?>(null) }
    var selectionColorMode by remember { mutableStateOf<EditMode?>(null) }
    var opened by remember { mutableStateOf<Pair<Document, PdfSource?>?>(null) }
    LaunchedEffect(selectedPdf) {
        selectionPreview = null
        val selected = selectedPdf ?: return@LaunchedEffect
        delay(120)
        selectionPreview = withContext(Dispatchers.IO) { opened?.second?.renderSelection(selected) }
    }
    val clipboard = LocalClipboardManager.current
    var showPalette by remember { mutableStateOf(false) }

    // The page asked for a file and no capture was waiting, so the user picks
    // one. The callback must always be answered, or the page's upload button
    // stays dead until it is reloaded.
    val pickForWeb = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        webChooser.value?.onReceiveValue(if (uri == null) emptyArray() else arrayOf(uri))
        webChooser.value = null
    }

    fun addImageFrom(uri: Uri) {
        scope.launch {
            // Decoding and copying a camera-sized photo is not main-thread work.
            val added = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use {
                        store.addImage(note.id, it)
                    }
                }.getOrNull()
            }
            if (added == null) {
                KToast.makeText(context, "Couldn't read that image", Toast.LENGTH_SHORT).show()
                return@launch
            }
            canvas?.insertImage(added.first, added.second)
            mode = EditMode.IMAGE
            edits++
        }
    }
    // The gallery, not the file browser: the system photo picker opens on the
    // pictures themselves and needs no storage permission.
    /** Puts [content] on the page as a text box or table: in place of [replacing], or at [position]. */
    fun placeText(content: TextBoxContent, replacing: PageImage?, position: Triple<Int, Float, Float>?) {
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching {
                val bitmap = renderTextBox(content)
                try {
                    val image = store.addImage(note.id, bitmap) ?: error("Couldn't save the text")
                    Triple(image.first, bitmap.width, bitmap.height)
                } finally { bitmap.recycle() }
            } }
            result.onSuccess { (id, width, height) ->
                canvas?.putTextBox(id, width, height, content, replacing, position)
                edits++
            }.onFailure {
                KToast.makeText(context, it.message ?: "Couldn't save the text", Toast.LENGTH_LONG).show()
            }
        }
    }

    /** What is being typed on the page goes onto it; nothing typed, nothing changes. */
    fun commitInlineText() {
        val target = inlineText ?: return
        inlineText = null
        val typed = inlineDraft.trimEnd()
        if (typed.isBlank()) return
        val base = target.initial ?: TextBoxContent(typed)
        placeText(base.copy(text = typed, size = inlineSize, html = null, markdown = textMarkdown),
            target.replacing, target.position)
    }

    /** Typing starts on the page: at [position], or over the box [replacing] holding [initial]. */
    fun openInlineText(position: Triple<Int, Float, Float>?, replacing: PageImage?, initial: TextBoxContent?) {
        commitInlineText()
        val view = canvas ?: return
        val pageIndex = position?.first ?: replacing?.let(view::pageIndexOfImage) ?: return
        // Off the pages (the whiteboard) is a place for text too.
        if (pageIndex < 0 && !view.isBoard(pageIndex)) return
        val x = position?.second ?: replacing?.x ?: 0f
        val y = position?.third ?: replacing?.y ?: 0f
        val at = view.windowPointOfPage(pageIndex, x, y)
        inlineDraft = initial?.text.orEmpty()
        inlineSize = initial?.size ?: 32f
        inlineText = InlineTextTarget(position, replacing, Offset(at.x, at.y), view.pageScaleOnScreen(), initial)
    }

    /** The page tapped with the text tool: typing there. */
    fun textAt(page: Int, x: Float, y: Float) {
        if (inlineText != null) { commitInlineText(); return }
        openInlineText(Triple(page, x, y), null, null)
    }

    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) addImageFrom(uri)
    }

    // Back leaves the note. On Android 14 and later the note follows the
    // back gesture as it is made, drawing in towards the card it goes back
    // to, and comes back if the gesture is let go of (see NoteBack).
    val backMoves = rememberMotionAllowed() && !InteractionGovernor.lightMode
    androidx.activity.compose.PredictiveBackHandler { gesture ->
        try {
            gesture.collect { event -> if (backMoves) NoteBack.follow(event.progress, event.swipeEdge) }
            NoteBack.reset()
            onBack()
        } catch (cancelled: kotlin.coroutines.cancellation.CancellationException) {
            NoteBack.reset()
            throw cancelled
        }
    }
    // Back clears a selection first, the way dismissing anything else works -
    // one step out per press. Composed after the one above, so it comes first.
    BackHandler(enabled = selectedText != null) { canvas?.clearSelection() }

    // Text being typed on the page goes on it when the tool changes or Back is pressed.
    LaunchedEffect(mode) { if (mode != EditMode.TEXT) commitInlineText() }
    BackHandler(enabled = inlineText != null) { commitInlineText() }

    // Adding a page asks what kind: size, paper and where it goes.
    var addingPage by remember { mutableStateOf(false) }
    var pageTemplateRevision by remember { mutableIntStateOf(0) }
    val pageTemplates by produceState(emptyList<UserPageTemplate>(), store, pageTemplateRevision) {
        value = withContext(Dispatchers.IO) { store.pageTemplates() }
    }
    if (addingPage) AddPageDialog(
        userTemplates = pageTemplates,
        onDismiss = { addingPage = false },
        templateFile = store::templateFile,
        onRenameTemplate = { id, name -> store.renamePageTemplate(id, name).also { if (it) pageTemplateRevision++ } },
        onDeleteTemplate = { id -> store.deletePageTemplate(id).also { if (it) pageTemplateRevision++ } },
        onMoveTemplate = { id, delta -> store.movePageTemplate(id, delta).also { if (it) pageTemplateRevision++ } },
        noteId = note.id,
        onAdd = { spec ->
        addingPage = false
        canvas?.let { view ->
            val at = view.addPage(view.currentPageIndex(), spec.width, spec.height, spec.paper, spec.atEnd)
            view.scrollToPage(at)
        }
        edits++
    })

    // Split screen and pop-up view resize the window, and every resize is a
    // configuration change; reading it here re-evaluates this then.
    val sharedScreen = LocalConfiguration.current.let {
        (context as? ComponentActivity)?.isInMultiWindowMode == true
    }
    // Split, the parts share one PDF budget rather than each holding a whole one.
    val partCount = split?.paneIds()?.size ?: 1
    LaunchedEffect(opened, partCount) { opened?.second?.shareBudget(partCount) }

    // Opening a note decodes every stroke it holds and parses the PDF header.
    // On the main thread that is a visible freeze, and it grows with the note.
    LaunchedEffect(note.id) {
        // The note as it was before this visit, put aside beside the reading (NoteHistory): a change
        // regretted after the note is closed, when its undo is gone, can still be taken back.
        launch(Dispatchers.IO) { runCatching { NoteHistory(context).keep(note.id) } }
        opened = withContext(Dispatchers.IO) {
            // The PDF and the page list do not depend on each other; open them
            // side by side rather than one after the other.
            val pdf = async {
                PdfHold.take(store.pdfFile(note.id), PdfSource.cacheBytesFor(context))
            }
            store.load(note.id) to pdf.await()
        }
    }

    // One panel, shown either docked beside the note or floating over it. The
    // WebView is the same instance in both, so switching keeps the page.
    val panel: @Composable (Modifier, ((Float, Float) -> Unit)?) -> Unit = { panelModifier, onMove ->
        WebPanel(
            url = webUrl.orEmpty(),
            holder = browser,
            rendererGeneration = browserGeneration,
            onRendererGone = { failed ->
                if (browser.value === failed) {
                    (failed.parent as? android.view.ViewGroup)?.removeView(failed)
                    failed.destroy()
                    browser.value = null
                    browserGeneration++
                }
            },
            popup = webPopup,
            onTogglePopup = { webPopup = !webPopup },
            desktop = webDesktop,
            onToggleDesktop = { webDesktop = !webDesktop },
            log = webLog,
            showLog = showWebLog,
            onToggleLog = { showWebLog = !showWebLog },
            onClose = {
                webUrl = null
                webPopup = false
            },
            onSite = { webUrl = it },
            onCaptureToChat = ::startAiCapture,
            onSendPage = ::sendPageToAi,
            insets = onMove == null,
            onMove = onMove,
            onAttachNote = { attachingToChat = true },
            onFile = { callback ->
                val ready = pendingAttachment.value
                val files = pendingChatFiles.value
                if (files.isNotEmpty()) {
                    pendingChatFiles.value = emptyList()
                    callback.onReceiveValue(files.toTypedArray())
                } else if (ready != null) {
                    pendingAttachment.value = null
                    callback.onReceiveValue(arrayOf(ready))
                } else {
                    webChooser.value = callback
                    pickForWeb.launch("*/*")
                }
            },
            modifier = panelModifier,
        )
    }

    // One toolbar, placed two ways: flush along the top edge, or floating
    // over the page where it can be dragged and folded away.
    // With a level, the same bar drawn as a picture for the settings previews:
    // that size, floating, reporting nothing back.
    val toolbar: @Composable (Modifier, Int?) -> Unit = { barModifier, previewLevel ->
        CompositionLocalProvider(LocalBarLiveResize provides if (previewLevel == null) barLiveResize else null) {
        Toolbar(
            note = note,
            otherNotes = otherNotes,
            pen = pen,
            toolPens = settings,
            autoVertical = barWraps && previewLevel == null,
            toolbarTargetWidth = if (previewLevel != null)
                    glassToolbarWidth(previewLevel, LocalChromeScale.current, ToolbarLayout.config.tools(previewLevel).size)
                else minOf(barRoom, glassToolbarWidth(shownToolbarSize, LocalChromeScale.current, ToolbarLayout.config.tools(shownToolbarSize).size)),
            mode = mode,
            shapeKind = shapeKind,
            straightLine = straightLine,
            onToggleStraightLine = {
                val updated = pen.copy(straightLine = !pen.straightLine)
                settings = settings + (mode to updated)
            },
            canUndo = canUndoNow,
            canRedo = canRedoNow,
            onEditPen = { editingPen = true },
            onMode = { picked ->
                // Leaving a mode takes its leftovers with it: a selection that
                // cannot be extended any more, a picture with handles on it,
                // strokes held in a lasso that is no longer in hand.
                canvas?.clearSelection()
                canvas?.clearImageSelection()
                canvas?.clearLassoSelection()
                // Tapping the tool already in hand opens its settings rather
                // than dropping it: there is no unset mode to fall back to.
                if (mode == picked) editingPen = picked in PenStore.DEFAULTS else mode = picked
            },
            onShape = {
                shapeKind = it
                canvas?.clearSelection()
                canvas?.clearImageSelection()
                mode = EditMode.SHAPE
            },
            onShapeOptions = { choosingShape = true },
            onPickImage = {
                pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onText = {
                // Tapped again, the text tool's own panel: text or table, and how.
                if (mode == EditMode.TEXT) textToolPanel = true
                mode = EditMode.TEXT
                canvas?.clearSelection()
            },
            onAddText = { replacingText = null; textPosition = null; showTextBox = true; mode = EditMode.TEXT },
            onWeb = { webUrl = it },
            onWidth = {
                settings = settings + (mode to pen.copy(width = it,
                    maxWidth = if (pen.maxWidth > 0f) maxOf(pen.maxWidth, it) else 0f))
            },
            onUndo = {
                // Split, the part written in last; its own undo saves it too.
                val pane = paneViews[activePane]?.takeIf { activePane != 0 }
                if (pane != null) pane.onUndo?.invoke() else { canvas?.undo(); edits++ }
            },
            onRedo = {
                val pane = paneViews[activePane]?.takeIf { activePane != 0 }
                if (pane != null) pane.onRedo?.invoke() else { canvas?.redo(); edits++ }
            },
            onZoomLabel = { zoomMenu = true },
            zoomLabel = "${(zoom * 100).roundToInt()}%",
            onAddPage = { addingPage = true },
            onLayers = { showLayers = true },
            onSplit = { choosingSplit = true },
            split = split != null,
            onWorkspace = { showStudio = true },
            onQuickColor = { rgb ->
                val alpha = pen.colorArgb and 0xFF000000.toInt()
                settings = settings + (mode to pen.copy(colorArgb = (rgb and 0xFFFFFF) or alpha))
            },
            recording = recorder != null,
            onVoice = { showVoice = true },
            noteRotation = activeRotation().roundToInt(),
            onRotate = {
                // The button turns to the next quarter, from wherever three fingers left it.
                turnActivePart()
            },
            onTogglePages = { showPages = !showPages },
            sizeLevel = previewLevel ?: shownToolbarSize,
            onSizeLevel = { setToolbarSize(it) },
            onOpenNote = onOpenNote,
            onBack = onBack,
            pageLabel = "${currentPage + 1} / $pageCount",
            onPalette = { showPalette = true },
            docked = barDocked && previewLevel == null,
            onSettings = { openSettings(it) },
            onDragBar = { delta ->
                val at = barPlacement(barOffset, barSize, containerSize, barVertical, barRight, barClearStartPx, barMovedSize[0])
                if (docked) { docked = false; penStore.docked = false }
                barOffset = Offset(at.x + delta.x, at.y + delta.y)
                barMovedSize[0] = barSize
            },
            layerChip = { LayerTargetChip(canvas) { showLayers = true } },
            preview = previewLevel != null,
            modifier = barModifier,
            pinned = docked,
            onTogglePin = {
                docked = !docked
                penStore.docked = docked
            },
        )
        }
    }

    var movingPage by remember { mutableStateOf(false) }
    // The glass looks through the page, so the page records itself - but only
    // while a glass look is on and something can be drawn through it, and not
    // in battery saver, where the panes go solid instead (see SkinSurface).
    val skin = LocalSkin.current
    val look = LocalSkinSettings.current
    val refractiveBackdrop by rememberUpdatedState(skin.isRefractive)
    val holdGlassBackdrop: () -> Boolean = remember { { refractiveBackdrop && ChromeMotion.busy } }
    val backdrop = rememberBackdrop(
        active = skin == Skin.GLASSMORPHISM && BACKDROP_DRAWABLE &&
            (look.blur > 0.1f || look.vibrancy > 0.01f) && !InteractionGovernor.observedPowerSave,
    )
    val liquidBackdrop = if (skin.isRefractive && BACKDROP_DRAWABLE && !InteractionGovernor.observedPowerSave) {
        rememberLiquidGlassBackdrop()
    } else null
    val needsGlassBackdrop = backdrop.layer != null || liquidBackdrop != null
    var pageLayerOrigin by remember { mutableStateOf(Offset.Zero) }
    val popupBackdrop = remember(liquidBackdrop) { liquidBackdrop?.let { GlassPopupBackdrop(it) { pageLayerOrigin } } }
    // Its own function, not part of this one: everything under it is a
    // screen's worth of code, more than one method may hold.
    NoteScreenBody(backdrop, popupBackdrop) {
    Box(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize()) {
    // The page's own ground, behind the bar as well as behind the page. Docked,
    // the bar takes its own room, and that room was the bare window underneath -
    // white above it where the status bar inset is and white in the seam below,
    // with the glass tinting nothing but that white. Painting the paper colour
    // the whole way up closes both gaps and gives the glass something of the
    // page's own to sit on.
    // With the whiteboard on, the desk is the board, in its own colour.
    val desk = if (whiteboard) Color(if (whiteboardColor == 0) WHITEBOARD_WHITE else whiteboardColor) else deskColor()
    val splitGap = with(density) { SPLIT_GAP.toPx() }
    val paneZeroPadding = split?.takeIf { containerSize.width > 0 }?.let { tree ->
        val w = containerSize.width.toFloat()
        val h = containerSize.height.toFloat()
        tree.layout(SplitRect(0f, 0f, w, h), splitGap)[0]?.let { r ->
            with(density) {
                Modifier.padding(start = r.left.toDp(), top = r.top.toDp(), end = (w - r.right).toDp(), bottom = (h - r.bottom).toDp())
            }
        }
    } ?: Modifier
    // The docked web panel lies over the note's right edge by its corner (see
    // below); what is set against that edge stands clear of it by as much.
    val webOverlap = if (webUrl != null && !webPopup) Ui.Corner.sheet else 0.dp
    Box(Modifier.weight(1f).fillMaxHeight().background(desk)) {
    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .onGloballyPositioned { containerOrigin = it.positionInWindow() },
    ) {
        val ready = opened
        // What the glass sees: the ground and the page as the canvas has drawn it, each part of a split where
        // it is and turned as it is. Not the canvas view itself, whose wet-ink surfaces would move with the glass.
        val recordedTurn = remember { floatArrayOf(Float.NaN) }
        val turnStale: () -> Boolean = { recordedTurn[0] != noteRotation }
        val pageBackdrop: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = {
            recordedTurn[0] = noteRotation
            drawRect(desk)
            val parts = split?.layout(SplitRect(0f, 0f, size.width, size.height), splitGap)
            val view = canvas
            if (view != null) {
                val own = parts?.get(0)
                withTransform({
                    if (own != null) {
                        clipRect(own.left, own.top, own.right, own.bottom)
                        translate(own.left, own.top)
                        rotate(noteRotation, Offset(own.width / 2f, own.height / 2f))
                    } else rotate(noteRotation)
                }) {
                    drawIntoCanvas { view.drawBackdrop(it.nativeCanvas) }
                }
            }
            parts?.forEach { (id, r) ->
                val pane = paneViews[id] ?: return@forEach
                if (id == 0) return@forEach
                withTransform({
                    clipRect(r.left, r.top, r.right, r.bottom)
                    translate(r.left, r.top)
                    rotate(paneRotations[id] ?: 0f, Offset(r.width / 2f, r.height / 2f))
                }) {
                    drawIntoCanvas { pane.drawBackdrop(it.nativeCanvas) }
                }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                // A layer of its own, so a small redraw elsewhere in the
                // window (a clock tick, a spinner) is not a redraw of the page.
                .graphicsLayer()
                .recordBackdrop(backdrop, pageBackdrop, stale = turnStale)
                .onGloballyPositioned { pageLayerOrigin = it.positionOnScreen() }
                .then(
                    if (liquidBackdrop != null) {
                        Modifier.captureLiquidGlassBackdrop(
                            liquidBackdrop,
                            // Held while the pen writes and in the settle after each stroke, not only during
                            // it: re-recording the whole page in every gap between strokes, and every glass
                            // pane working its lens and blur out again over it, landed on the next stroke's
                            // first frames and made the pen heavier than under Material. Panning stays live.
                            paused = { !turnStale() &&
                                (InteractionGovernor.observed == Interaction.WRITING ||
                                    InteractionGovernor.observed == Interaction.SETTLING || ChromeMotion.busy ||
                                    (sharedScreen && !WindowFocus.focused)) },
                            source = pageBackdrop,
                        )
                    } else Modifier,
                )
                .background(desk),
        ) {
        if (ready == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    // Split, this note keeps to its own part of the screen.
                    .then(paneZeroPadding)
                    .dropImages(::addImageFrom)
                    // AndroidView를 Backdrop 레이어에 안정적으로 합성합니다.
                    .graphicsLayer {
                        alpha = 1f
                    },
                factory = { viewContext ->
                    InkCanvasView(viewContext).apply {
                        // Let go into PdfHold, so leaving and coming straight back is quick.
                        releasePdf = { PdfHold.release(it) }
                        noteId = note.id
                        pageLoader = { page, epsilon ->
                            store.loadPage(note.id, page, epsilon)
                        }
                        // The page as it was left, shown until its ink has been rebuilt.
                        pagePictureLoader = if (store.isLocked(note.id) || ready.first.layers.translucentLook() != null) null
                            else { page -> store.pagePicture(note.id, page.id) }
                        // The GPU ink renderer's cache sits beside each page file (NativeInk, off unless switched on).
                        NativeInk.enabled(context)
                        pageFileOf = { page -> store.pageInkFile(note.id, page.id) }
                        // Dense pages let go as the note is scrolled are kept as pictures, so coming back to one shows
                        // it at once while its ink is rebuilt. Not for a locked note: its pages are not left as pictures.
                        if (!store.isLocked(note.id)) onPagePictures = { requests -> store.keepPagePictures(note.id, requests, prune = false) }
                        maskLoader = { page, epsilon ->
                            store.loadMasks(note.id, page, epsilon)
                        }
                        // The view restores only after its first measured width
                        // has established fit-to-width, so that fit cannot send
                        // the note back to page one a frame later.
                        ready.first.layoutMode = pageLayout
                        open(ready.first, ready.second, initialPage = resumePage)
                        onStrokesChanged = {
                            edits++
                            pageCount = document.pages.size
                        }
                        onCurrentPageChanged = {
                            val traversed = pagesTraversed + abs(it - currentPage)
                            pagesTraversed = traversed
                            currentPage = it
                            if (shouldShowPageScrubber(traversed, pageCount)) {
                                pageScrubberVisible = true
                                pageScrubberActivity++
                            }
                            // Save while reading, not only while leaving. This
                            // survives process death and makes reopening exact.
                            penStore.setLastPage(note.id, it)
                        }
                        onZoomChanged = {
                            liveZoom[0] = it
                            if (!movingPage) zoom = it
                        }
                        onSelectionChanged = { selectedText = it?.text; selectedPdf = it }
                        onImageSelected = { imageSelected = it; edits++ }
                        onTextRequested = { page, x, y -> textAt(page, x, y) }
                        onLassoSelected = { lassoCount = it; lassoMoves++ }
                        onLassoScreenMoved = { lassoMoves++ }
                        imageLoader = imagePreviews::originalImage
                        imagePreviewLoader = imagePreviews::image
                        imageAdder = { bitmap -> store.addImage(note.id, bitmap)?.first }
                        templateLoader = imagePreviews::originalTemplate
                        templatePreviewLoader = imagePreviews::template
                        // Rendered on a worker; the dialog is a UI thing.
                        onCaptured = { bitmap ->
                            post {
                                captureView = this
                                captureNoteId = null
                                if (captureToAi) sendCaptureToAi() else captured = bitmap
                            }
                        }
                        canvas = this
                    }
                },
                update = { view ->
                    view.onDrawingChanged = null
                    view.holdGlassBackdrop = holdGlassBackdrop
                    view.glassBackdropActive = needsGlassBackdrop
                    workspaceSession.onInvalidateCanvas = { view.post { view.invalidate() } }
                    view.onDrawPageWorkspaceOverlay = { scoped, drawPage, _, drawScale ->
                        workspaceRenderer.drawPage(scoped, drawPage, workspaceSession, drawScale)
                    }
                    view.onViewportInteractionChanged = { moving ->
                        movingPage = moving
                        if (!moving) zoom = liveZoom[0]
                    }
                    view.predictionEnabled = prediction
                    view.predictionLeadMs = predictionLeadMs
                    view.latencyMonitoringEnabled = showLatency || benchRunning
                    view.deferDetail = deferDetail
                    view.stabilizer = stabilizer
                    view.highlighterAboveInk = highlighterAboveInk
                    view.meshInk = meshInk
                    view.compatWetInk = compatWetInk
                    view.wetSurfaceAllowed = !compatInkInWindow
                    view.whiteboard = whiteboard
                    view.boardMargin = whiteboardMargin
                    // Turned inside the canvas, not as a view: a turned view clipped the
                    // page's corners and left the wet ink's surface behind the pen.
                    view.viewRotation = noteRotation
                    view.onRotateNote = { delta ->
                        noteRotation = ((noteRotation + delta) % 360f + 360f) % 360f
                    }
                    view.onRotateNoteEnd = {
                        // Close to square is square: a quarter turn by hand lands a degree or two off.
                        val quarter = (noteRotation / 90f).roundToInt() * 90f
                        if (abs(noteRotation - quarter) <= ROTATION_SNAP_DEGREES) noteRotation = quarter % 360f
                        penStore.noteRotation = noteRotation.roundToInt()
                    }
                    view.softPredictionHead = !sharedScreen && webUrl == null && !referenceOpen
                    view.pageTone = pageTone
                    view.partialEraser = partialEraser
                    view.applyGestures(gestures)
                    view.onPullForPage = { pullingForPage = it }
                    view.onEditTextBox = { replacingText = canvas?.selectedTextBox(); showTextBox = true }
                    // Writing puts the page panel away; using it, scrolling and
                    // zooming do not. Read when it fires, not here, so this
                    // update block does not rerun every time the panel toggles.
                    // Only the panel's own scope reads these (see Isolated
                    // below), so the flip recomposes the panel, not the screen.
                    view.onTouchDown = { noteFocus.clearFocus() }
                    view.onWritingStarted = {
                        activePane = 0
                        if (showPages) {
                            pagesClosedByPen = true
                            showPages = false
                        }
                    }
                    view.shapeCornerRadius = shapeCorner
                    if (mode != EditMode.ERASE && mode in PenStore.DEFAULTS) beforeEraser = mode
                    view.onEraseFinished = if (gestures.eraserReturns && mode == EditMode.ERASE) {
                        { mode = beforeEraser }
                    } else null
                    view.showLinkOverlay = gestures.linkOverlay
                    view.onLinkBackChanged = { canGoBack = it; backPage = view.backTarget(); if (it) backTick++ }
                    view.onLinkHover = { target, x, y -> linkPreview = target?.let { Triple(it, x, y) } }
                    view.onTextBoxResized = { image ->
                        image.textContent?.let { placeText(it.copy(wrapWidth = image.width), image, null) }
                    }
                    view.onOpenNoteLink = { noteId, pageIndex ->
                        store.list().firstOrNull { it.id == noteId }?.let { target ->
                            penStore.setLastPage(target.id, pageIndex)
                            onOpenNote(target)
                        } ?: KToast.makeText(context, "Couldn't find the linked note", Toast.LENGTH_SHORT).show()
                    }
                    view.onLongPressCanvas = if (gestures.longPressMenu) { x, y -> pressMenu = Offset(x, y) } else null
                    view.onAttachmentTapped = { pageIndex, at ->
                        val attachment = view.document.pages.getOrNull(pageIndex)?.attachments?.getOrNull(at)
                        if (attachment != null) when (attachment.kind) {
                            PageAttachment.Kind.PAGE -> openAttachedPage(attachment)
                            PageAttachment.Kind.COMMENT -> openComment = pageIndex to at
                        }
                    }
                    view.autoShapeRecognitionEnabled = autoShapes
                    view.axisSnapEnabled = axisSnap
                    view.dottedPattern = dottedPattern
                    view.nibAngle = pen.nibAngle
                    view.pencilDensity = pen.density
                    view.setPageLayout(pageLayout)
                    view.tool = tool
                    view.flatPressure = mode == EditMode.PEN && !pen.pressure
                    view.readMode = mode == EditMode.READ
                    view.shapeKind = when {
                        mode == EditMode.SHAPE -> shapeKind
                        // Each tool keeps its own; the one in hand decides.
                        straightLine && mode in STRAIGHT_LINE_MODES -> ShapeKind.LINE
                        else -> null
                    }
                    view.textMode = mode == EditMode.TEXT
                    view.imageMode = mode == EditMode.IMAGE || mode == EditMode.TEXT
                    view.captureMode = mode == EditMode.CAPTURE
                    view.maskMode = mode == EditMode.MASK
                    view.lassoMode = mode == EditMode.LASSO
                    // Tape that lets the answer through is not tape, so the
                    // mask tool draws its colour opaque whatever alpha it holds.
                    view.colorArgb =
                        if (mode == EditMode.MASK) pen.colorArgb or 0xFF000000.toInt() else pen.colorArgb
                    view.strokeWidth = pen.width
                    view.prepareBrush()
                    view.eraserWidth = eraserWidth
                    view.onUndo = { canvas?.undo(); edits++ }
                    view.onRedo = { canvas?.redo(); edits++ }
                    view.onEdgeAction = { action ->
                        when (action) {
                            EDGE_HIDE_CHROME -> chromeHide.toggle()
                            EDGE_UNDO -> { canvas?.undo(); edits++ }
                            EDGE_REDO -> { canvas?.redo(); edits++ }
                            EDGE_NEXT_PAGE -> canvas?.let { it.scrollToPage((it.currentPageIndex() + 1).coerceAtMost(it.document.pages.lastIndex)) }
                            EDGE_PREVIOUS_PAGE -> canvas?.let { it.scrollToPage((it.currentPageIndex() - 1).coerceAtLeast(0)) }
                            EDGE_PAGES -> { showPages = !showPages }
                        }
                    }
                    view.onShortcut = { keyCode, event ->
                        val command = event.isCtrlPressed || event.isMetaPressed
                        val digit = keyCode - android.view.KeyEvent.KEYCODE_1
                        when {
                            // The toolbar's order, so Ctrl+3 is the third tool you can see.
                            command && !event.isAltPressed && digit in 0..8 -> {
                                ToolbarLayout.config.shortcutModes(toolbarSize).getOrNull(digit)?.let { picked ->
                                    canvas?.clearSelection()
                                    canvas?.clearImageSelection()
                                    canvas?.clearLassoSelection()
                                    mode = picked
                                }
                                true
                            }
                            command && event.isAltPressed && keyCode == android.view.KeyEvent.KEYCODE_G -> {
                                goToPage = true
                                true
                            }
                            command && keyCode == android.view.KeyEvent.KEYCODE_F -> {
                                // Find means the body search: the panel, on its pages, ready to type.
                                noteSearch.panelTab = 0
                                noteSearch.wantsFocus = true
                                showPages = true
                                true
                            }
                            else -> false
                        }
                    }
                    view.referenceOpen = referenceOpen
                    view.onLinkUrl = { url -> webUrl = url }
                    view.onStrokesCommitted = { pageIndex, strokes ->
                        // One stroke of writing, however many it put down, for when the tips are due.
                        Onboarding.strokes++
                        if (recorder != null) {
                            val at = android.os.SystemClock.elapsedRealtime() - recordingStartedAt
                            for (stroke in strokes) {
                                recordingEvents += RecordingTimeline.Event(view.keyOf(pageIndex, stroke), at)
                            }
                        }
                    }
                    view.onOpenReference = open@{ cx, cy ->
                        // Split, every part already holds a note; a popup over
                        // them would be one more copy of a note to keep apart.
                        if (split != null) return@open
                        // Whichever note it was last pointed at stays pointed
                        // at. Closing the panel is putting a book down, not
                        // throwing it away.
                        referenceOpen = true
                        val w = referenceSize.width
                        val h = referenceSize.height
                        val maxX = (containerSize.width - w).coerceAtLeast(0f)
                        val maxY = (containerSize.height - h).coerceAtLeast(0f)
                        referenceOffset = Offset(
                            (cx - w / 2f).coerceIn(0f, maxX),
                            (cy - h).coerceIn(0f, maxY),
                        )
                    }
                    // Three fingers down the page, with the panel already open,
                    // put it away: the gesture that opened it, run backwards.
                    view.onCloseReference = { referenceOpen = false }
                    // The panel is moved by its top bar and resized by its
                    // corners; see ReferencePanel.
                },
            )
        }
        // An agent's change being made under the page: the hand is kept off it for that moment.
        if (note.id in LiveNotes.holding) AgentChangeVeil()
        }

        // The other parts of a split screen: a note each, where the split
        // puts it, written on with the same tool as this one. Under the bar,
        // which floats over them all.
        val splitTree = split
        if (splitTree != null && containerSize.width > 0) {
            val area = SplitRect(0f, 0f, containerSize.width.toFloat(), containerSize.height.toFloat())
            for ((id, r) in splitTree.layout(area, splitGap)) {
                if (id == 0) continue
                val paneNote = paneNotes[id]?.takeIf { want -> referenceNotes.any { it.id == want } } ?: note.id
                key(id, paneNote) { ReferencePanel(
                    store = store,
                    sharedDocument = if (paneNote == note.id) canvas?.document else null,
                    onSharedOpen = { canvas?.suspendSharedDetail() },
                    onSharedChanged = { canvas?.refreshSharedInk() },
                    // A note open in another part is not offered: two copies of
                    // one note would each save over the other.
                    notes = referenceNotes.filter { candidate ->
                        candidate.id == paneNote || paneNotes.none { (other, open) -> other != id && open == candidate.id }
                    },
                    noteId = paneNote,
                    page = panePages[id] ?: restoredPage(
                        penStore.lastPage(paneNote),
                        referenceNotes.firstOrNull { it.id == paneNote }?.pageCount ?: 1,
                    ),
                    mode = mode,
                    tool = tool,
                    pen = pen,
                    shapeKind = shapeKind,
                    straightLine = straightLine,
                    eraserWidth = eraserWidth,
                    deferDetail = deferDetail,
                    stabilizer = stabilizer,
                    highlighterAboveInk = highlighterAboveInk,
                    meshInk = meshInk,
                    compatWetInk = compatWetInk,
                    partialEraser = partialEraser,
                    gestures = gestures,
                    autoShapes = autoShapes,
                    axisSnap = axisSnap,
                    dottedPattern = dottedPattern,
                    offset = { Offset(r.left, r.top) },
                    size = Size(r.width, r.height),
                    fit = referenceFit,
                    onFit = {
                        referenceFit = it
                        penStore.referenceFit = it
                    },
                    onNoteChange = { picked ->
                        paneNotes[id] = picked
                        val count = referenceNotes.firstOrNull { it.id == picked }?.pageCount ?: 1
                        panePages[id] = restoredPage(penStore.lastPage(picked), count)
                    },
                    onPageChange = {
                        panePages[id] = it
                        penStore.setLastPage(paneNote, it)
                    },
                    onClose = {
                        split = split?.closePane(id)
                        paneNotes.remove(id)
                        panePages.remove(id)
                    },
                    pinned = true,
                    ground = desk,
                    pdfShare = partCount,
                    rotation = paneRotations[id] ?: 0f,
                    onRotate = { delta -> paneRotations[id] = (((paneRotations[id] ?: 0f) + delta) % 360f + 360f) % 360f },
                    onRotateEnd = {
                        val now = paneRotations[id] ?: 0f
                        val quarter = (now / 90f).roundToInt() * 90f
                        if (abs(now - quarter) <= ROTATION_SNAP_DEGREES) paneRotations[id] = quarter % 360f
                    },
                    onCaptured = { bitmap ->
                        captureView = paneViews[id]
                        captureNoteId = paneNotes[id]
                        captured = bitmap
                    },
                    onView = { v ->
                        if (v == null) paneViews.remove(id)
                        else {
                            v.holdGlassBackdrop = holdGlassBackdrop
                            v.glassBackdropActive = needsGlassBackdrop
                            paneViews[id] = v
                        }
                    },
                    onActive = { activePane = id },
                    onEdited = { paneEdits++ },
                ) }
            }
            SplitSeams(
                splitTree, area, splitGap,
                onMove = { seam, fraction -> split = split?.moveSeam(seam.path, seam.index, fraction) },
                onClose = { seam, side ->
                    split?.seamChild(seam.path, seam.index, side)?.let { closeSplitPanes(it.paneIds().toSet()) }
                },
            ) { seam, close ->
                val tree = split ?: SplitNode.Pane(0)
                fun titleOf(id: Int): String =
                    if (id == 0) note.title else referenceNotes.firstOrNull { it.id == paneNotes[id] }?.title ?: ""
                GlassMenuItem(
                    text = { Text("Swap sides") },
                    leadingIcon = { Icon(SwapPartsIcon, contentDescription = null) },
                    onClick = {
                        close()
                        split = split?.swapAt(seam.path, seam.index)
                    },
                )
                for (side in 0..1) {
                    val child = tree.seamChild(seam.path, seam.index, side) ?: continue
                    val sideName = when {
                        seam.sideBySide && side == 0 -> "Left"
                        seam.sideBySide -> "Right"
                        side == 0 -> "Top"
                        else -> "Bottom"
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    // The note's name first, the choices for it under it.
                    SplitSideHeading(sideName,
                        if (child is SplitNode.Pane) titleOf(child.id) else countNoun(child.paneIds().size, "part"))
                    if (child is SplitNode.Pane) {
                        GlassMenuItem(
                            text = { Text("Change note") },
                            leadingIcon = { Icon(AppIcons.note, contentDescription = null) },
                            onClick = {
                                close()
                                splitPickingFor = child.id
                            },
                        )
                        if (tree.paneIds().size < SPLIT_MAX_PANES) {
                            GlassMenuItem(
                                text = { Text("Split in two") },
                                leadingIcon = { Icon(AppIcons.split, contentDescription = null) },
                                onClick = {
                                    close()
                                    split?.let { now ->
                                        val newId = now.nextPaneId()
                                        // Across the line it sits beside: a side-by-side half splits top and bottom.
                                        val next = now.splitPane(child.id, !seam.sideBySide, newId)
                                        if (next != now) {
                                            paneNotes[newId] = freePaneNote(newId)
                                            split = next
                                        }
                                    }
                                },
                            )
                        }
                    }
                    GlassMenuItem(
                        text = { Text("Close") },
                        leadingIcon = { Icon(AppIcons.close, contentDescription = null) },
                        onClick = {
                            close()
                            closeSplitPanes(child.paneIds().toSet())
                        },
                    )
                }
            }
        }
        splitPickingFor?.let { forPane ->
            SplitNotePicker(
                // A note open in another part is not offered: two copies of one
                // note would each save over the other.
                notes = referenceNotes.filter { candidate ->
                    paneNotes.none { (other, open) -> other != forPane && open == candidate.id }
                },
                current = if (forPane == 0) note.id else paneNotes[forPane],
                onPick = { picked ->
                    splitPickingFor = null
                    openInPane(forPane, picked)
                },
                onDismiss = { splitPickingFor = null },
            )
        }

        // Autosave: a burst of strokes writes the note once, in a pause, rather
        // than once per stroke; see autosaveLoop for when.
        //
        // Both loops watch edits from a coroutine instead of using it as a
        // LaunchedEffect key. A key is read during composition, so every pen-up
        // recomposed this whole screen - page host, toolbar and panels - on the
        // UI thread right when the next stroke was starting.
        val latestNote by rememberUpdatedState(note)
        // While an agent's change is made under the screen, nothing it holds is written: that would undo the change.
        val heldForChange = remember { booleanArrayOf(false) }
        LaunchedEffect(Unit) {
            autosaveLoop(edits = { edits }) {
                if (heldForChange[0]) return@autosaveLoop
                val view = canvas ?: return@autosaveLoop
                // Snapshot on the UI thread before the serial worker writes it.
                // Passing the live document to Dispatchers.IO raced pen commits and
                // mesh rebuilds, which is the repeated CME found in crash.log.
                val started = System.nanoTime()
                store.saveLater(latestNote.id, latestNote.title, view.document)
                view.latency.record(PerformanceMetric.SAVE_SNAPSHOT, System.nanoTime() - started)
            }
        }

        // Anything still unsaved when the screen goes away gets written now. If
        // the note was closed before it finished opening, the canvas never took
        // ownership of the PdfSource, so close it here instead of leaking it.
        DisposableEffect(note.id, lifecycleOwner) {
            fun flushLatest() {
                val view = canvas ?: return
                penStore.setLastPage(note.id, view.currentPageIndex())
                // The title as it is now: an agent may have renamed the note while it was open.
                store.flushSave(note.id, latestNote.title, view.document)
                // After that save: a picture of the page in view, for the next opening.
                // Not for a locked note: its pages are not to be lying about as pictures.
                if (!store.isLocked(note.id)) store.keepPagePictures(note.id, view.pagePictureRequests(), prune = false)
            }
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) { stopBenchmark(); flushLatest() }
            }
            lifecycleOwner?.lifecycle?.addObserver(observer)
            onDispose {
                lifecycleOwner?.lifecycle?.removeObserver(observer)
                stopBenchmark()
                val view = canvas
                if (view != null) {
                    flushLatest()
                } else {
                    opened?.second?.close()
                }
            }
        }

        // A change made to this note by an agent or the terminal while it is open
        // (OpenNotes.kt, LiveNotes): written out, held still while it is made,
        // then read again in place, so it shows at once and nothing is written over.
        DisposableEffect(note.id) {
            val screen = object : LiveNoteScreen {
                override fun hold(): Boolean {
                    val view = canvas ?: return false
                    // Not in the middle of a stroke: it would be lost when the note is read again.
                    if (InteractionGovernor.state == Interaction.WRITING) return false
                    heldForChange[0] = true
                    store.flushSave(latestNote.id, latestNote.title, view.document, closing = false)
                    return true
                }

                // A read made while the note is open sees what is on screen: written out first, if anything is new.
                override fun flush() {
                    if (!heldForChange[0]) canvas?.let { store.flushSave(latestNote.id, latestNote.title, it.document, closing = false) }
                }

                override fun letGo(changed: Boolean, done: () -> Unit) = letGo(changed, null, done)

                override fun letGo(changed: Boolean, inkPages: Set<String>?, done: () -> Unit) {
                    if (!changed) { heldForChange[0] = false; done(); return }
                    scope.launch {
                        try {
                            val fresh = runCatching {
                                withContext(Dispatchers.IO) {
                                    store.load(note.id) to store.list().firstOrNull { it.id == note.id }
                                }
                            }.getOrNull()
                            val view = canvas
                            if (fresh != null && view != null) {
                                fresh.first.layoutMode = pageLayout
                                // In place where it can be: only what changed is read and drawn again.
                                if (!view.refreshInPlace(fresh.first, inkPages)) view.reload(fresh.first)
                                pageCount = fresh.first.pages.size
                                fresh.second?.let(onNoteChanged)
                            }
                        } finally {
                            // Whatever happened, the screen is not left held.
                            heldForChange[0] = false
                            done()
                        }
                    }
                }
            }
            LiveNotes.register(note.id, screen)
            onDispose { LiveNotes.unregister(note.id, screen) }
        }

        if (showLatency) {
            LatencyHud(
                report = {
                    canvas?.let { Measurements.overlay(it, (liveZoom[0] * 100).roundToInt()) }.orEmpty()
                },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(ChromeInsets)
                    .padding(top = 84.dp, start = 24.dp),
            )
        }

        // Its own scope: the scrubber's timer key moves with every page passed
        // in a fling, and read out here it recomposed the whole screen each time.
        Isolated {
        LaunchedEffect(pageScrubberActivity) {
            if (!pageScrubberVisible) return@LaunchedEffect
            delay(PAGE_SCRUBBER_IDLE_MS)
            pageScrubberVisible = false
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = pageScrubberVisible && !showPages,
            enter = fadeIn(Ui.Motion.tween()),
            exit = fadeOut(Ui.Motion.tween()),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = webOverlap)
                .awayUpwards(chromeAway)
                .fillMaxHeight(0.70f)
                .windowInsetsPadding(ChromeInsets)
                // Beside a bar docked down the right, not under it.
                .padding(end = 6.dp + if (!isPhone && barRight && barDocked) with(LocalDensity.current) { sideBarWidth.toDp() } + Ui.Space.s else 0.dp),
        ) {
            PageScrubber(
                currentPage = currentPage,
                pageCount = pageCount,
                onJump = { page ->
                    penStore.setLastPage(note.id, page)
                    canvas?.scrollToPage(page)
                },
                modifier = Modifier.fillMaxHeight(),
                thumbnail = { index -> canvas?.pageThumbnail(index, SCRUBBER_THUMBNAIL_PX) },
            )
        }
        }

        // A note dragged from the list: the half it would open in, lit.
        noteDrag?.let { at ->
            val local = at - containerOrigin
            val w = containerSize.width.toFloat()
            val h = containerSize.height.toFloat()
            if (w > 0f && h > 0f && local.x in 0f..w && local.y in 0f..h) {
                val zone = noteDropZone(local.x / w, local.y / h)
                val tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    val (l, t, r, b) = when (zone) {
                        DROP_LEFT -> listOf(0f, 0f, size.width / 2f, size.height)
                        DROP_RIGHT -> listOf(size.width / 2f, 0f, size.width, size.height)
                        DROP_TOP -> listOf(0f, 0f, size.width, size.height / 2f)
                        else -> listOf(0f, size.height / 2f, size.width, size.height)
                    }
                    drawRect(tint, topLeft = Offset(l, t), size = androidx.compose.ui.geometry.Size(r - l, b - t))
                }
            }
        }

        // The whiteboard's room either side is set in the note's view settings
        // ("Room either side"); the two grips that also set it at the lower
        // corners read as stray grey bars and are gone.

        // The smaller bars have no top row, so no way back: a round button of
        // the bar's own material in the top corner, the height of the bar's
        // tool strip and level with it. Down the side, it heads the bar's
        // column instead. Under the bar, should the bar be carried over it.
        if (!isPhone && shownToolbarSize > 0 && !collapsed) {
            // The bar's box sits 12dp in when it floats and against the edge when docked.
            val barInset = if (barDocked) 0.dp else 12.dp
            RoundBarButton(
                "Back to notes", AppIcons.back,
                onClick = {
                    settingsNav = null
                    onBack()
                },
                modifier = Modifier.awayUpwards(chromeAway).then(when {
                    barRight -> Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = webOverlap)
                        .windowInsetsPadding(ChromeInsets)
                        .padding(top = 12.dp, end = (if (barDocked) Ui.Space.s else 12.dp) + BAR_CAPSULE_SIDE)
                    barVertical -> Modifier
                        .align(Alignment.TopStart)
                        .windowInsetsPadding(ChromeInsets)
                        .padding(top = 12.dp, start = (if (barDocked) Ui.Space.s else 12.dp) + BAR_CAPSULE_SIDE)
                    else -> Modifier
                        .align(Alignment.TopStart)
                        .windowInsetsPadding(ChromeInsets)
                        .padding(start = 12.dp, top = barInset + BAR_CAPSULE_TOP)
                }),
            )
        }

        // While the chrome is away, a tab at the top brings it back.
        if (chromeHide.hidden) ChromePullTab(chromeHide,
            Modifier.align(Alignment.TopCenter).windowInsetsPadding(ChromeInsets))

        // The same gap above the bar at the top as below it at the bottom: the
        // larger of the two system bars', where it was the status bar's at the
        // top and the navigation bar's at the bottom, and the bar sat at a
        // different height at each end.
        val barEdgeGap = with(density) {
            maxOf(ChromeInsets.getTop(this), ChromeInsets.getBottom(this)).toDp()
        }
        // Docked and floating bars share the same stacking order, below panels and dialogs.
        if (!isPhone && barDocked && !collapsed) {
            toolbar(
                Modifier.toolbarTurnMorph(barVertical to barRight, toolbarEffects)
                    .awayUpwards(chromeAway).then(when {
                    // Docked down the side: against the chosen edge, in the middle of it.
                    barRight -> Modifier.align(Alignment.CenterEnd)
                        .padding(end = webOverlap)
                        .onSizeChanged { sideBarWidth = it.width }
                        .windowInsetsPadding(ChromeInsets.only(WindowInsetsSides.End + WindowInsetsSides.Vertical))
                        .padding(top = backReserve, end = Ui.Space.s)
                    barVertical -> Modifier.align(Alignment.CenterStart)
                        .windowInsetsPadding(ChromeInsets.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
                        .padding(top = backReserve, start = Ui.Space.s)
                    // Past the way back, when centred it would lie over it.
                    shownToolbarSize > 0 && barCrowdsBack -> Modifier.align(Alignment.TopStart).padding(start = backReserve)
                        .glassToolbarAnimatedWidth(floatingBarWidth)
                        .windowInsetsPadding(ChromeInsets.only(WindowInsetsSides.Top))
                    shownToolbarSize > 0 -> Modifier.align(Alignment.TopCenter).glassToolbarAnimatedWidth(floatingBarWidth)
                        .windowInsetsPadding(ChromeInsets.only(WindowInsetsSides.Top))
                    else -> Modifier.align(Alignment.TopCenter).fillMaxWidth()
                }),
                null,
            )
        }
        if (!isPhone && !barDocked && !collapsed) {
            toolbar(
                Modifier
                    .align(Alignment.TopStart)
                    // Turning across or down the side, it travels between the two.
                    .toolbarTurnMorph(barVertical to barRight, toolbarEffects)
                    .awayUpwards(chromeAway)
                    // Capped, not just clamped. The tool row scrolls, and a
                    // scrolling row takes every pixel it is offered, so on a
                    // landscape tablet the bar stretched the whole 2960px with
                    // the tools huddled in the first third of it.
                    // Intrinsic text must not resize the whole bar when the pen
                    // type or a value such as 9.9/10 changes. Down the side, the
                    // bar is as wide as its tools and takes no width from this.
                    .then(if (barVertical) Modifier else Modifier.glassToolbarAnimatedWidth(floatingBarWidth))
                    // Placed and clamped together: the folded handle can be
                    // dragged anywhere, and unfolding measures the wide bar and
                    // pulls it back inside rather than letting it hang off.
                    // Placed from the size measured in this same pass: the size
                    // reported afterwards lags a frame, and a bar kept to the
                    // bottom edge would shake as it grew.
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        layout(placeable.width, placeable.height) {
                            placeable.place(barPlacement(barOffset, IntSize(placeable.width, placeable.height), containerSize,
                                barVertical, barRight, barClearStartPx, barMovedSize[0]))
                        }
                    }
                    .onSizeChanged { barSize = it }
                    .windowInsetsPadding(ChromeInsets.only(WindowInsetsSides.Horizontal))
                    .padding(vertical = barEdgeGap)
                    .padding(12.dp),
                null,
            )
        }

        if (!isPhone && collapsed) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .offset { barPlacement(barOffset, barSize, containerSize) }
                    .onSizeChanged { barSize = it }
                    .windowInsetsPadding(ChromeInsets.only(WindowInsetsSides.Horizontal))
                    .padding(vertical = barEdgeGap)
                    .padding(12.dp),
            ) {
                CollapsedToolbar(
                    onExpand = { setToolbarSize(0) },
                    onDrag = { delta ->
                        val at = barPlacement(barOffset, barSize, containerSize)
                        barOffset = Offset(at.x + delta.x, at.y + delta.y)
                        barMovedSize[0] = barSize
                    },
                )
            }
        }

        if (isPhone && !chromeHide.hidden) {
            // Measure the top row first so a tall tool tray scrolls below it.
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceBetween) {
                PhoneNoteTopBar(
                    title = note.title.ifBlank { "Untitled" },
                    pageLabel = "${currentPage + 1}/$pageCount",
                    canUndo = canUndoNow,
                    canRedo = canRedoNow,
                    onBack = onBack,
                    onUndo = {
                        val pane = paneViews[activePane]?.takeIf { activePane != 0 }
                        if (pane != null) pane.onUndo?.invoke() else { canvas?.undo(); edits++ }
                    },
                    onRedo = {
                        val pane = paneViews[activePane]?.takeIf { activePane != 0 }
                        if (pane != null) pane.onRedo?.invoke() else { canvas?.redo(); edits++ }
                    },
                    onPages = { showPages = !showPages },
                    onSettings = { openSettings(SettingsPage.ROOT) },
                )
                PhoneNoteBottomDock(
                    mode = mode,
                    pen = pen,
                    onMode = { picked ->
                        canvas?.clearSelection()
                        canvas?.clearImageSelection()
                        canvas?.clearLassoSelection()
                        mode = picked
                    },
                    onQuickColor = { rgb ->
                        val alpha = pen.colorArgb and 0xFF000000.toInt()
                        settings = settings + (mode to pen.copy(colorArgb = (rgb and 0xFFFFFF) or alpha))
                    },
                    onWidth = {
                        settings = settings + (mode to pen.copy(
                            width = it,
                            maxWidth = if (pen.maxWidth > 0f) maxOf(pen.maxWidth, it) else 0f,
                        ))
                    },
                    onFullPenSettings = { editingPen = true },
                    onPickImage = {
                        pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onAddText = { replacingText = null; textPosition = null; showTextBox = true; mode = EditMode.TEXT },
                    onLayers = { showLayers = true },
                    onVoice = { showVoice = true },
                    onStudio = { showStudio = true },
                    onAddPage = { addingPage = true },
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }

        // Above the page and the bar, on the same glass as the bar.
        ClockOverlay()

        // The bar, part by part: the first time a note is opened, and from the tutorial.
        var noteTour by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (Onboarding.noteTourDone(context)) return@LaunchedEffect
            // Once the bar has been laid out, so every mark knows where it points.
            delay(NOTE_TOUR_DELAY_MS)
            noteTour = true
        }
        if (noteTour) CoachMarks(NoteCoachTargets, NOTE_MARKS) {
            Onboarding.finishNoteTour(context)
            noteTour = false
        }
        if (Onboarding.tutorialOpen) TutorialOverlay(
            onClose = { Onboarding.tutorialOpen = false },
            onShowOnScreen = {
                Onboarding.tutorialOpen = false
                noteTour = true
            },
        )

        // A tip now and then, at the bottom, clear of the bar; only between strokes.
        NoteTips(
            onLastPage = { currentPage >= pageCount - 1 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(ChromeInsets)
                .padding(horizontal = Ui.Space.l, vertical = Ui.Space.xl),
        )

        // Settings live in a sidebar along the edge, over the page and the
        // bar, with its own screens inside it rather than dialogs on dialogs.
        // Isolated: opening it, moving between its screens and what its quick
        // actions read (zoom, rotation, the page panel) recompose the sidebar,
        // not the note behind it.
        Isolated {
        // Kept on screen after it is closed, for as long as it takes to slide
        // away; Material shows and removes it at once.
        AnimatedSettingsSidebar(settingsNav) { nav, appear, closing ->
            NoteSettingsSidebar(
                appear = appear,
                closing = closing,
                nav = nav,
                onNav = { settingsNav = it },
                onClose = { settingsNav = null },
                widthDp = SidePanel.width(penStore),
                onWidthChange = { SidePanel.keepWidth(penStore, it) },
                quickActions = listOf(
                    GlassToolbarAction(if (docked) "Undock bar" else "Dock bar",
                        if (docked) AppIcons.undock else AppIcons.dock, selected = docked, id = Fn.DOCK) {
                        docked = !docked
                        penStore.docked = docked
                    },
                    GlassToolbarAction("Rotate · ${activeRotation().roundToInt()}°", AppIcons.rotate, id = Fn.ROTATE) {
                        turnActivePart()
                    },
                    // The screen itself, not the page: whether the app turns with the tablet.
                    GlassToolbarAction(if (ScreenRotation.follows) "Screen turns" else "Screen held",
                        if (ScreenRotation.follows) AppIcons.rotate else Reicons.Lock,
                        selected = !ScreenRotation.follows, id = Fn.SCREEN) { ScreenRotation.toggle(context) },
                    GlassToolbarAction("Zoom · ${(zoom * 100).roundToInt()}%", AppIcons.zoom, id = Fn.ZOOM) { zoomMenu = true },
                    // The calculator, the clock, the calendar and the to-do list, one panel.
                    GlassToolbarAction("Tools", AppIcons.tools) { Planner.show(Planner.lastPanel) },
                    GlassToolbarAction("Terminal", AppIcons.terminal) { TerminalSession.show() },
                    GlassToolbarAction("Split notes", AppIcons.split, selected = split != null) {
                        settingsNav = null
                        choosingSplit = true
                    },
                ),
                webActions = listOf(GlassToolbarAction("Search the web", AppIcons.web) { webUrl = SEARCH_HOME }) +
                    aiSites().map { (name, url) -> GlassToolbarAction(name, AppIcons.ai) { webUrl = url } } +
                    // The agents on this tablet, beside the AI sites: asked from the sidebar, set up in the connection panel.
                    listOf(
                        GlassToolbarAction("Ask an agent", AppIcons.ai) { AgentChat.show(context) },
                        GlassToolbarAction("Agent connection", AppIcons.terminal) { AgentPanelState.open = true },
                    ),
                onOpenSite = { webUrl = it },
                penSettings = {
                    GlobalPenSettings(
                        gestures = gestures,
                        onGestures = { setGestures(it) },
                        deferDetail = deferDetail,
                        onDeferDetail = { deferDetail = it; penStore.deferDetail = it },
                        meshInk = meshInk,
                        onMeshInk = { meshInk = it; penStore.meshInk = it },
                        compatWetInk = compatWetInk,
                        onCompatWetInk = { compatWetInk = it; penStore.compatWetInk = it },
                        compatInkInWindow = compatInkInWindow,
                        onCompatInkInWindow = { compatInkInWindow = it; penStore.compatInkInWindow = it },
                        onPenInHand = {
                            if (mode !in PenStore.DEFAULTS) mode = EditMode.PEN
                            editingPen = true
                        },
                    )
                },
                appearance = {
                    AppearanceSettings(LocalSkinSettings.current, onLookChange,
                        toolbarSize = toolbarSize, onToolbarSize = { setToolbarSize(it) })
                },
                touch = { TouchGestureSettings(gestures) { setGestures(it) } },
                toolbar = { done ->
                    ToolbarCustomizeScreen(
                        initialStage = toolbarSize,
                        preview = { level -> toolbar(Modifier, level) },
                        onFinished = done,
                    )
                },
                noteView = {
                    val meta = remember(edits) { store.list().firstOrNull { it.id == note.id } ?: note }
                    var confirmDelete by remember { mutableStateOf(false) }
                    var filing by remember { mutableStateOf(false) }
                    SettingsCard {
                        SettingsSectionHeader("Whiteboard")
                        SettingsToggle("Write on the desk around the pages", whiteboard, {
                            whiteboard = it
                            penStore.whiteboard = it
                        }, hint = "The space beside the pages becomes a whiteboard for the pen and the eraser. " +
                            "What is written there stays with the note and is left out of PDFs.")
                        if (whiteboard) {
                            Text("Colour", style = MaterialTheme.typography.bodyLarge)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                                WHITEBOARD_COLORS.forEach { (argb, label) ->
                                    SettingsChoiceChip(selected = whiteboardColor == argb, onClick = {
                                        whiteboardColor = argb
                                        penStore.whiteboardColor = argb
                                    }, label = label)
                                }
                            }
                            Text("Room either side ${(whiteboardMargin * 100).roundToInt()}%",
                                style = MaterialTheme.typography.bodyLarge)
                            SkinSlider(
                                value = whiteboardMargin,
                                onValueChange = {
                                    whiteboardMargin = it
                                    penStore.whiteboardMargin = it
                                },
                                valueRange = BOARD_MARGIN_MIN..BOARD_MARGIN_MAX,
                                step = 0.01f,
                            )
                            SettingsNote("Of the page's width. Small, and the page barely slides sideways. " +
                                "In the note, the grips at the lower left and right edges set it too.")
                        }
                    }
                    SettingsCard {
                        SettingsSectionHeader("Page layout")
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                            listOf(PageLayoutMode.VERTICAL to "Vertical scroll", PageLayoutMode.HORIZONTAL to "Horizontal scroll",
                                PageLayoutMode.SPREAD_2X1 to "Two pages", PageLayoutMode.SPREAD_COVER to "Two pages, cover alone",
                                PageLayoutMode.GRID_2X2 to "Four pages").forEach { (layout, label) ->
                                SettingsChoiceChip(selected = pageLayout == layout, onClick = {
                                    pageLayout = layout
                                    penStore.setPageLayoutOf(note.id, layout)
                                    canvas?.setPageLayout(layout)
                                }, label = label)
                            }
                        }
                    }
                    SettingsCard {
                        SettingsSectionHeader("Page tone")
                        SettingsChoices(
                            "Screen color",
                            listOf(PAGE_TONE_NORMAL to "Normal", PAGE_TONE_SEPIA to "Sepia", PAGE_TONE_NIGHT to "Night"),
                            pageTone,
                            hint = "Changes only what the screen shows. The note and its exports keep their colors, " +
                                "and at night the stroke being written shows in its own color for a moment.",
                        ) { tone ->
                            pageTone = tone
                            penStore.pageTone = tone
                        }
                    }
                    SettingsCard {
                        SettingsSectionHeader("This note")
                        Text(note.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        SettingsToggle("Favorite", meta.favorite, { store.setFavorite(note.id, it); edits++ })
                        TextButton(onClick = { filing = true }) { Text("Move to folder") }
                        TextButton(onClick = {
                            canvas?.let { view -> exportingPages = view.snapshotPages(view.document.pages.indices.toList()) }
                            savePagesPdf.launch(safeFileName(note.title) + ".pdf")
                        }) { Text("Export as PDF") }
                        val canLock = meta.locked || NoteLock(context).hasPassword
                        TextButton(
                            enabled = canLock,
                            onClick = { store.setLocked(note.id, !meta.locked); edits++ },
                            modifier = Modifier.disabledReason(if (canLock) null else "No password set yet"),
                        ) { Text(if (meta.locked) "Unlock" else "Lock with password") }
                        if (!canLock) SettingsNote("Set a password from the note list to lock notes.")
                        if (!confirmDelete) {
                            TextButton(onClick = { confirmDelete = true }) {
                                Text("Move to trash", color = MaterialTheme.colorScheme.error)
                            }
                        } else {
                            // Asked in place: one more tap, not one more dialog.
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Move this note to the trash?", style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f))
                                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
                                TextButton(onClick = {
                                    confirmDelete = false
                                    settingsNav = null
                                    store.moveToTrash(note.id)
                                    onBack()
                                }) { Text("Move", color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                    if (filing) FolderDialog(current = meta.folder, folders = remember { store.folders() },
                        onDismiss = { filing = false }, onPick = { store.setFolder(note.id, it); filing = false; edits++ })
                },
                diagnostics = {
                    DiagnosticsSettings(
                        view = canvas,
                        penControls = {
                            PenTuningControls(pen, gestures,
                                onPen = { next -> settings = settings + (mode to next) },
                                onGestures = { setGestures(it) })
                        },
                        overlay = showLatency,
                        onOverlay = { showLatency = it },
                        zoomPercent = (zoom * 100).roundToInt(),
                        benchmarkRunning = benchRunning,
                        onBenchmark = {
                            val view = canvas
                            if (benchRunning) stopBenchmark()
                            else if (view != null) {
                                // With a pen in hand and the panel out of the way, as when writing.
                                benchmarkOriginalMode = mode
                                mode = EditMode.PEN
                                settingsNav = null
                                benchRunning = true
                                benchmarkJob = scope.launch {
                                    // The panel slides away and the tool reaches the canvas first.
                                    delay(900)
                                    val runner = LabBenchmark(view)
                                    benchmark = runner
                                    runner.run((zoom * 100).roundToInt()) { report ->
                                        if (benchmark === runner) {
                                            benchmark = null
                                            benchRunning = false
                                            benchmarkOriginalMode?.let { mode = it }
                                            benchmarkOriginalMode = null
                                            benchReport = report
                                        }
                                    }
                                }
                            }
                        },
                    )
                },
                onResetToolbar = {
                    // What resetToolbar cannot reach: the size, the pin and the place, which live here.
                    setToolbarSize(0)
                    docked = false
                    penStore.docked = false
                    barOffset = null
                },
            )
        }
        }

        /**
         * Plays the recording at [path] at the chosen speed, and at its end
         * stops, starts the next or begins it again, as [PenStore.playMode] says.
         */
        fun playRecording(path: String) {
            voicePlayer?.release()
            voicePlayer = null
            val player = android.media.MediaPlayer()
            val started = runCatching {
                player.setDataSource(path)
                player.prepare()
                player.isLooping = penStore.playMode == PLAY_LOOP_ONE
                player.setOnCompletionListener {
                    it.release(); voicePlayer = null; playingFile = null
                    if (penStore.playMode == PLAY_NEXT) {
                        val all = store.recordings(note.id)
                        all.getOrNull(all.indexOfFirst { f -> f.path == path } + 1)?.let { next -> playNextRecording = next.path }
                    }
                }
                player.start()
                setPlaybackSpeed(player, playbackSpeed)
            }.isSuccess
            if (started) {
                voicePlayer = player; playingFile = path
                playingTimeline = RecordingTimeline.load(java.io.File(path))
            } else { player.release(); playingFile = null }
        }

        // A finished recording asked for the next: start it the way the play button would.
        LaunchedEffect(playNextRecording) {
            val path = playNextRecording ?: return@LaunchedEffect
            playNextRecording = null
            playRecording(path)
        }
        if (showVoice) {
            val recordings = remember(note.id, voiceRevision) { store.recordings(note.id) }
            // The same panel as every other one off the bar: the bar's glass,
            // grown out of the button that opened it and folded back into it.
            val voicePanel = rememberToolPanelState()
            val closeVoice = { voicePanel.close { showVoice = false } }
            fun withMicrophone(then: () -> Unit) {
                if (androidx.core.content.ContextCompat.checkSelfPermission(
                        context, android.Manifest.permission.RECORD_AUDIO,
                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED) then()
                else requestAudioPermission.launch(android.Manifest.permission.RECORD_AUDIO)
            }
            ToolPanel(
                title = "Microphone",
                state = voicePanel,
                onOutside = closeVoice,
                maxWidth = 460.dp,
                actions = {
                    IconButton(onClick = closeVoice) { Icon(Reicons.Close, contentDescription = "Close") }
                },
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    VoiceRecordButton(
                        active = recorder != null,
                        label = if (recorder == null) "Record" else "Stop",
                        onClick = { if (recorder != null) stopRecording() else withMicrophone { startRecording() } },
                    )
                    VoiceRecordButton(
                        active = false,
                        label = "Dictation",
                        enabled = recorder == null,
                        onClick = {
                            voicePanel.close {
                                showVoice = false
                                withMicrophone { dictating = true }
                            }
                        },
                    )
                }
                PanelSectionHeader("When finished")
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    listOf(PLAY_STOP to "Stop", PLAY_NEXT to "Next recording", PLAY_LOOP_ONE to "Repeat one").forEach { (mode, label) ->
                        SettingsChoiceChip(selected = playMode == mode, onClick = {
                            playMode = mode
                            penStore.playMode = mode
                            voicePlayer?.isLooping = mode == PLAY_LOOP_ONE
                        }, label = label, modifier = Modifier.padding(end = Ui.Space.s))
                    }
                }
                PanelSectionHeader("Recordings")
                if (recordings.isEmpty()) {
                    Text("None yet. What you record is kept with this note.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                for (file in recordings) Row(verticalAlignment = Alignment.CenterVertically) {
                    val label = runCatching {
                        dateFormat.format(Date(file.nameWithoutExtension.toLong()))
                    }.getOrDefault(file.nameWithoutExtension)
                    Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = {
                        if (playingFile == file.path) {
                            voicePlayer?.release(); voicePlayer = null; playingFile = null
                        } else playRecording(file.path)
                    }) { Text(if (playingFile == file.path) "Stop" else "Play") }
                    TextButton(onClick = { shareFile(context, file, "audio/*") }) { Text("Export") }
                    TextButton(onClick = {
                        if (playingFile == file.path) {
                            voicePlayer?.release(); voicePlayer = null; playingFile = null
                        }
                        file.delete()
                        RecordingTimeline.fileFor(file).delete()
                        voiceRevision++
                    }) { Text("Delete") }
                }
            }
        }

        if (editingPen) {
            PenDialog(
                mode = mode,
                pen = pen,
                highlighterAboveInk = highlighterAboveInk,
                onHighlighterAboveInk = {
                    highlighterAboveInk = it; penStore.highlighterAboveInk = it
                },
                onAllPens = {
                    editingPen = false
                    openSettings(SettingsPage.PEN)
                },
                partialEraser = partialEraser,
                onPartialEraser = { partialEraser = it; penStore.partialEraser = it },
                gestures = gestures,
                onGestures = { setGestures(it) },
                onClearPage = {
                    canvas?.let { it.clearPage(it.currentPageIndex()) }
                    edits++
                    editingPen = false
                },
                onClearAll = {
                    editingPen = false
                    confirmClearAll = true
                },
                onCornerRadius = { shapeCorner = it },
                onEyedropper = {
                    val picking = mode
                    editingPen = false
                    canvas?.pickColor { picked ->
                        val current = settings[picking] ?: return@pickColor
                        // The picked hue at the alpha the tool already had: a highlighter stays see-through.
                        val alpha = current.colorArgb and 0xFF000000.toInt()
                        settings = settings + (picking to current.copy(colorArgb = (picked and 0xFFFFFF) or alpha))
                        editingPen = true
                    }
                },
                axisSnap = axisSnap,
                onAxisSnap = { axisSnap = it; penStore.axisSnap = it },
                onDismiss = { editingPen = false },
                onConfirm = { saved ->
                    settings = settings + (mode to saved)
                    penStore.save(settings)
                    editingPen = false
                },
            )
        }

        if (showPalette) {
            PaletteDialog(
                onDismiss = { showPalette = false },
                onPick = { rgb ->
                    val recoloured = paletteColorArgb(pen.colorArgb, rgb)
                    settings = settings + (mode to pen.copy(colorArgb = recoloured))
                    showPalette = false
                },
            )
        }

        captured?.let { preview ->
            /**
             * Renders the capture again at the size picked in the dialog and
             * hands it on. Off the main thread: a 4096 px render of a dense page
             * is a visible pause. Dropped if the dialog was closed meanwhile.
             */
            fun withOutput(use: (Bitmap) -> Unit) {
                val view = captureView ?: canvas
                val region = view?.lastCapture
                if (view == null || region == null) { use(preview); return }
                val options = captureOptions
                captureBusy = true
                scope.launch {
                    val plan = captureOutputPlan(region, options.size)
                    val output = withContext(Dispatchers.Default) { view.renderCapture(region, plan.scale) }
                    captureBusy = false
                    if (captured == null) return@launch
                    if (output == null) {
                        KToast.makeText(context, "Couldn't render the capture at this size", Toast.LENGTH_SHORT).show()
                    } else use(output)
                }
            }
            CaptureDialog(
                bitmap = preview,
                region = (captureView ?: canvas)?.lastCapture,
                options = captureOptions,
                onOptions = {
                    captureOptions = it
                    captureOptionPrefs.edit().putString("options", it.encode()).apply()
                },
                busy = captureBusy,
                onPaste = {
                    withOutput { bitmap ->
                        val added = store.addImage(note.id, bitmap)
                        if (added != null) {
                            canvas?.insertImage(added.first, added.second)
                            mode = EditMode.IMAGE
                            edits++
                        }
                        captured = null
                    }
                },
                onCarryLinked = {
                    withOutput { bitmap ->
                        val view = captureView ?: canvas
                        val source = view?.lastCapturePage ?: -1
                        val pageId = view?.pageIdAt(source)
                        // Linked back to the note it was taken from, which in a split or the panel is not this one.
                        val from = captureNoteId?.let { id -> referenceNotes.firstOrNull { it.id == id } } ?: note
                        if (pageId != null) {
                            SnipLink.pending = SnipLink.Snip(bitmap, from.id, from.title, pageId, source)
                            KToast.makeText(context, "Go to the note and page to paste it into, then tap \"Paste here\"",
                                Toast.LENGTH_LONG).show()
                        }
                        captured = null
                    }
                },
                onAttach = {
                    withOutput { bitmap ->
                        sendToAi(bitmap)
                        captured = null
                    }
                },
                onShare = {
                    withOutput { bitmap ->
                        shareBitmap(context, bitmap, captureOptions.format, captureOptions.jpegQuality)
                        captured = null
                    }
                },
                onSave = {
                    withOutput { bitmap ->
                        captured = null
                        val options = captureOptions
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                saveToGallery(context,
                                    "Notesis-capture-${System.currentTimeMillis()}.${options.format.extension}",
                                    bitmap, options.format, options.jpegQuality)
                            }
                            KToast.makeText(context, if (ok) "Saved to the gallery" else "Couldn't save the capture",
                                Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onDismiss = { captured = null },
            )
        }

        SnipLink.pending?.let { snip ->
            SkinSurface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(ChromeInsets)
                    .padding(top = 150.dp),
            ) {
                Row(Modifier.padding(horizontal = Ui.Space.s, vertical = Ui.Space.xs), verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        snip.bitmap.asImageBitmap(), contentDescription = null,
                        modifier = Modifier.size(40.dp).clip(Ui.Shape.preview),
                        contentScale = ContentScale.Crop,
                    )
                    Text(
                        if (snip.noteId == note.id) " Capture from page ${snip.pageIndex + 1}"
                        else " Capture from ${snip.noteTitle}, page ${snip.pageIndex + 1}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 220.dp),
                    )
                    TextButton(onClick = {
                        val added = store.addImage(note.id, snip.bitmap)
                        if (added != null) {
                            canvas?.insertLinkedImage(added.first, added.second, SnipLink.linkFor(snip, note.id))
                            mode = EditMode.IMAGE
                            edits++
                        }
                        SnipLink.pending = null
                    }) { Text("Paste here") }
                    TextButton(onClick = { SnipLink.pending = null }) { Text("Cancel") }
                }
            }
        }

        if (lassoCount > 0) {
            // Next to the selection, above it when there is room, rather than
            // across the bottom of the screen far from what it acts on.
            AnchoredMenu(
                target = {
                    // Read at placement: a pan re-places the bar, nothing recomposes.
                    lassoMoves
                    canvas?.let { v ->
                        v.lassoScreenBounds()?.let { box ->
                            val at = IntArray(2).also(v::getLocationInWindow)
                            androidx.compose.ui.geometry.Rect(box.left + at[0], box.top + at[1],
                                box.right + at[0], box.bottom + at[1])
                        }
                    }
                },
                modifier = Modifier.matchParentSize(),
            ) {
            LassoActions(
                floating = true,
                count = lassoCount,
                onDelete = {
                    canvas?.deleteLassoSelection()
                    edits++
                },
                onTransform = { factor, degrees ->
                    canvas?.transformLassoSelection(factor, degrees)
                    edits++
                },
                onRecolor = {
                    canvas?.recolorLassoSelection(settings.getValue(EditMode.PEN).colorArgb)
                    edits++
                },
                recolorChoices = listOf(settings.getValue(EditMode.PEN).colorArgb) + penStore.quickColors,
                onRecolorTo = { argb ->
                    canvas?.recolorLassoSelection(argb)
                    edits++
                },
                onDuplicate = {
                    canvas?.duplicateLassoSelection()
                    edits++
                },
                onCopy = {
                    canvas?.copyLassoSelection()
                    clipRevision++
                },
                onCut = {
                    canvas?.cutLassoSelection()
                    clipRevision++
                    edits++
                },
                locked = edits.let { canvas?.lassoSelectionLocked() == true },
                onLock = { locked ->
                    canvas?.lockLassoSelection(locked)
                    edits++
                },
                onLink = { linking = true },
                onAddToLibrary = {
                    val kept = canvas?.lassoClipWithPreview()
                    if (kept != null) scope.launch {
                        val id = withContext(Dispatchers.IO) { store.addToLibrary(kept.first, kept.second) }
                        KToast.makeText(context, if (id != null) "Added to library" else "Couldn't add to library",
                            Toast.LENGTH_SHORT).show()
                    }
                },
                grouped = edits.let { canvas?.lassoSelectionGrouped() == true },
                onGroup = { grouped ->
                    canvas?.groupLassoSelection(grouped)
                    edits++
                },
                onDone = { canvas?.clearLassoSelection() },
            )
            }
        } else if (mode == EditMode.LASSO) {
            PasteBar(
                clipRevision = clipRevision,
                wholeOnly = gestures.lassoWholeOnly,
                onWholeOnly = { setGestures(gestures.copy(lassoWholeOnly = it)) },
                onPaste = {
                    canvas?.paste(it)
                    edits++
                },
                gestures = gestures,
                onGestures = { setGestures(it) },
                onLibrary = { showLibrary = true },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        if (linking) canvas?.let { view ->
            LinkDialog(
                current = view.lassoLink(),
                pageCount = view.document.pages.size,
                notes = remember { store.list().filter { it.id != note.id } },
                pageId = { view.pageIdAt(it) },
                onSave = { target -> view.setLassoLink(target); linking = false; edits++ },
                onDismiss = { linking = false },
            )
        }
        if (canGoBack) SkinSurface(
            modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(ChromeInsets).padding(top = 72.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { canvas?.goBack() }, modifier = Modifier.padding(start = Ui.Space.s, top = Ui.Space.xs, bottom = Ui.Space.xs)) {
                    Icon(Reicons.ArrowBack, contentDescription = null)
                    Text(backPage?.let { " Back to page ${it + 1}" } ?: " Back to previous spot")
                }
                // Put away at once, for whoever does not mean to go back.
                IconButton(onClick = { canvas?.dismissBack() }) {
                    Icon(Reicons.Close, contentDescription = "Dismiss")
                }
            }
        }
        sendingPages?.let { (indices, move) ->
            val others = remember { store.list().filter { it.id != note.id && it.kind == NoteKind.INK } }
            AlertDialog(
                onDismissRequest = { sendingPages = null },
                title = { Text(if (move) "Move ${countNoun(indices.size, "page")} to…" else "Copy ${countNoun(indices.size, "page")} to…") },
                text = {
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(others, key = { it.id }) { target ->
                            Text(target.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    val pages = canvas?.snapshotPages(indices).orEmpty()
                                    sendingPages = null
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) { store.appendPages(target.id, note.id, pages) }
                                        if (ok && move) { canvas?.deletePages(indices); edits++ }
                                        KToast.makeText(context, if (ok) "Added ${countNoun(pages.size, "page")} to \"${target.title}\""
                                            else if (move) "Couldn't move the pages" else "Couldn't copy the pages", Toast.LENGTH_SHORT).show()
                                    }
                                }.padding(12.dp))
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { sendingPages = null }) { Text("Cancel") } },
            )
        }
        if (confirmClearAll) AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("Clear all writing?") },
            text = {
                Text("The writing on all ${pageCount} pages of this note goes. Pictures, tape and the PDF stay, " +
                    "and Undo brings the writing back.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAll = false
                    if ((canvas?.clearAllInk() ?: 0) > 0) edits++
                }) { Text("Clear all") }
            },
            dismissButton = { TextButton(onClick = { confirmClearAll = false }) { Text("Cancel") } },
        )
        if (choosingSplit) SplitPickerPanel(
            current = split,
            onPick = { preset -> applySplit(preset) },
            onDismiss = { choosingSplit = false },
        )
        if (attachingToChat) canvas?.let { view ->
            ChatAttachSheet(
                current = view.currentPageIndex(), count = view.document.pages.size,
                onDismiss = { attachingToChat = false },
                onSend = { request -> attachingToChat = false; sendNoteToChat(request) },
            )
        }
        if (choosingShape) ShapePickerDialog(
            current = shapeKind,
            holdToShape = gestures.holdToDraw,
            onHoldToShape = { setGestures(gestures.copy(holdToDraw = it)) },
            cornerRadius = shapeCorner,
            onCornerRadius = { shapeCorner = it; penStore.shapeCornerRadius = it },
            color = (settings[EditMode.SHAPE] ?: PenStore.DEFAULTS.getValue(EditMode.SHAPE)).colorArgb,
            onColor = { rgb ->
                val shapePen = settings[EditMode.SHAPE] ?: PenStore.DEFAULTS.getValue(EditMode.SHAPE)
                // The picked hue at the alpha the shape pen already had.
                settings = settings + (EditMode.SHAPE to shapePen.copy(
                    colorArgb = (rgb and 0xFFFFFF) or (shapePen.colorArgb and 0xFF000000.toInt())))
            },
            onPenSettings = {
                choosingShape = false
                mode = EditMode.SHAPE
                editingPen = true
            },
            onPick = { picked ->
                choosingShape = false
                shapeKind = picked
                canvas?.clearSelection()
                canvas?.clearImageSelection()
                mode = EditMode.SHAPE
            },
            onDismiss = { choosingShape = false },
        )
        if (showLibrary) LibraryDialog(store, onPaste = { clip ->
            showLibrary = false
            canvas?.paste(clip)
            edits++
        }, onDismiss = { showLibrary = false })
        if (showStudio) NoteStudioSheet(
            note = note,
            page = canvas?.document?.pages?.getOrNull(currentPage),
            pageIndex = currentPage,
            canvas = canvas,
            session = workspaceSession,
            onDismiss = { showStudio = false },
            onEdited = { edits++ },
        )
        InfiniteCanvasMinimapOverlay(
            canvas = canvas,
            session = workspaceSession,
            modifier = Modifier.align(Alignment.BottomEnd),
        )
        PresentationHudOverlay(
            canvas = canvas,
            session = workspaceSession,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        // Follow along: what was being written at this point of the recording
        // is marked, and its page brought up.
        LaunchedEffect(playingFile, playingTimeline, canvas) {
            val view = canvas ?: return@LaunchedEffect
            if (playingFile == null || playingTimeline.isEmpty()) {
                view.setPlaybackHighlight(emptyMap())
                view.onStrokeTapped = null
                return@LaunchedEffect
            }
            val timeline = playingTimeline
            fun pageOf(key: String) = view.document.pages.indexOfFirst { key.startsWith(it.id + ":") }
            view.onStrokeTapped = { pageIndex, stroke ->
                val key = view.keyOf(pageIndex, stroke)
                val event = timeline.firstOrNull { it.key == key }
                if (event != null) runCatching { voicePlayer?.seekTo(event.atMs.toInt()) }
                event != null
            }
            var followed = -1
            try {
                while (true) {
                    val player = voicePlayer ?: break
                    val position = runCatching { player.currentPosition.toLong() }.getOrNull() ?: break
                    val recent = RecordingTimeline.around(timeline, position, PLAYBACK_WINDOW_MS)
                    view.setPlaybackHighlight(
                        recent.groupBy { pageOf(it.key) }
                            .filterKeys { it >= 0 }
                            .mapValues { (_, events) -> events.map { it.key }.toSet() },
                    )
                    val newest = recent.lastOrNull()?.let { pageOf(it.key) } ?: -1
                    if (newest >= 0 && newest != followed) {
                        followed = newest
                        if (newest != view.currentPageIndex()) view.scrollToPage(newest)
                    }
                    delay(PLAYBACK_TICK_MS)
                }
            } finally {
                view.setPlaybackHighlight(emptyMap())
                view.onStrokeTapped = null
            }
        }
        if (playingFile != null && !showVoice) SkinSurface(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(ChromeInsets)
                .padding(Ui.Space.l),
        ) {
            Row(Modifier.padding(horizontal = Ui.Space.s, vertical = Ui.Space.xs), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (playingTimeline.isEmpty()) "Playing recording"
                    else "Playing recording · In read mode, tap ink to jump to that moment",
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = { voicePlayer?.let { seekBy(it, -SKIP_MS) } }) { Text("−15 s") }
                TextButton(onClick = { voicePlayer?.let { seekBy(it, SKIP_MS) } }) { Text("+15 s") }
                TextButton(onClick = {
                    playbackSpeed = nextPlaybackSpeed(playbackSpeed)
                    penStore.playbackSpeed = playbackSpeed
                    voicePlayer?.let { setPlaybackSpeed(it, playbackSpeed) }
                }) { Text("${formatSpeed(playbackSpeed)}×") }
                TextButton(onClick = {
                    playMode = (playMode + 1) % 3
                    penStore.playMode = playMode
                    voicePlayer?.isLooping = playMode == PLAY_LOOP_ONE
                }) { Text(when (playMode) { PLAY_NEXT -> "Next recording"; PLAY_LOOP_ONE -> "Repeat one"; else -> "Stop when finished" }) }
                TextButton(onClick = {
                    voicePlayer?.release(); voicePlayer = null; playingFile = null
                }) { Text("Stop") }
            }
        }
        session?.let { run ->
            StudyBar(
                session = run,
                name = canvas?.document?.pages?.getOrNull(run.pageIndex)?.let { page ->
                    run.current?.let { maskIndex ->
                        page.masks.getOrNull(maskIndex)?.let { study.record(MaskStudy.keyOf(page.id, it.stroke)).name }
                    }
                }.orEmpty(),
                onShow = {
                    run.current?.let { canvas?.setMaskRevealed(run.pageIndex, it, true) }
                    session = run.copy(showing = true)
                    edits++
                },
                onAnswer = { right ->
                    val page = canvas?.document?.pages?.getOrNull(run.pageIndex)
                    val maskIndex = run.current
                    if (page != null && maskIndex != null) {
                        page.masks.getOrNull(maskIndex)?.let { study.answer(MaskStudy.keyOf(page.id, it.stroke), right) }
                        canvas?.setMaskRevealed(run.pageIndex, maskIndex, true)
                    }
                    session = run.copy(
                        position = run.position + 1,
                        showing = false,
                        right = run.right + if (right) 1 else 0,
                        wrong = run.wrong + if (right) 0 else 1,
                        missed = if (right || maskIndex == null) run.missed else run.missed + maskIndex,
                    )
                    studyRevision++
                    edits++
                },
                onRetryMissed = {
                    canvas?.setMasksRevealed(run.pageIndex, false)
                    session = StudySession(run.pageIndex, run.missed)
                    edits++
                },
                onClose = { session = null },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
        renamingMask?.let { (index, maskIndex) ->
            val page = canvas?.document?.pages?.getOrNull(index)
            val mask = page?.masks?.getOrNull(maskIndex)
            if (page == null || mask == null) {
                renamingMask = null
            } else {
                val key = MaskStudy.keyOf(page.id, mask.stroke)
                var name by remember(key) { mutableStateOf(study.record(key).name) }
                AlertDialog(
                    onDismissRequest = { renamingMask = null },
                    title = { Text("Mask name") },
                    text = {
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            singleLine = true,
                            placeholder = { Text("Mask ${maskIndex + 1}") },
                        )
                    },
                    confirmButton = { TextButton(onClick = {
                        study.rename(key, name)
                        studyRevision++
                        renamingMask = null
                    }) { Text("Save") } },
                    dismissButton = { TextButton(onClick = { renamingMask = null }) { Text("Cancel") } },
                )
            }
        }

        if (showTextBox) TextBoxDialog(textDialogInitial ?: replacingText?.textContent,
            onDismiss = { showTextBox = false; textDialogInitial = null }, onSave = { content ->
                val replacing = replacingText
                textDialogInitial = null
                scope.launch {
                    val result = withContext(Dispatchers.IO) { runCatching {
                        val bitmap = renderTextBox(content)
                        try {
                            val image = store.addImage(note.id, bitmap) ?: error("Couldn't save the text")
                            Triple(image.first, bitmap.width, bitmap.height)
                        } finally { bitmap.recycle() }
                    } }
                    result.onSuccess { (id, width, height) ->
                        canvas?.putTextBox(id, width, height, content, replacing, textPosition)
                        mode = EditMode.TEXT
                        edits++
                        showTextBox = false
                    }.onFailure {
                        KToast.makeText(context, it.message ?: "Couldn't save the text", Toast.LENGTH_LONG).show()
                    }
                }
            })

        linkPreview?.let { (target, x, y) ->
            val linkedNote = target.takeIf { it.startsWith("note:") }?.removePrefix("note:")?.substringBefore('#')
                ?.let { id -> otherNotes.firstOrNull { it.id == id } }
            val pageIndex = target.takeIf { it.startsWith("page:") }?.removePrefix("page:")
                ?.let { id -> canvas?.document?.pages?.indexOfFirst { it.id == id } }
            LinkPreviewCard(
                windowAt = Offset(x, y),
                title = when {
                    linkedNote != null -> linkedNote.title
                    pageIndex != null && pageIndex >= 0 -> "Page ${pageIndex + 1}"
                    else -> target
                },
                file = linkedNote?.thumbnail,
                picture = if (pageIndex != null && pageIndex >= 0) remember(target) { canvas?.pageThumbnail(pageIndex, 360) } else null,
            )
        }
        inlineText?.let { target ->
            InlineTextEditor(
                target = target,
                // Where the text goes, read again every frame: it moves and
                // scales with the page as it is scrolled and zoomed.
                locate = locate@{
                    val view = canvas ?: return@locate null
                    val pageIndex = target.position?.first ?: target.replacing?.let(view::pageIndexOfImage) ?: return@locate null
                    if (pageIndex < 0) return@locate null
                    val x = target.position?.second ?: target.replacing?.x ?: 0f
                    val y = target.position?.third ?: target.replacing?.y ?: 0f
                    val at = view.windowPointOfPage(pageIndex, x, y)
                    Offset(at.x, at.y) to view.pageScaleOnScreen()
                },
                markdown = textMarkdown,
                text = inlineDraft,
                onText = { inlineDraft = it },
                size = inlineSize,
                onSize = { inlineSize = it },
                onMoreStyles = {
                    // The full editor, with what has been typed so far.
                    val base = target.initial ?: TextBoxContent(inlineDraft)
                    textDialogInitial = base.copy(text = inlineDraft, size = inlineSize, html = null, markdown = textMarkdown)
                    replacingText = target.replacing
                    textPosition = target.position
                    inlineText = null
                    showTextBox = true
                },
                onDone = { commitInlineText() },
            )
        }
        if (textToolPanel) AlertDialog(
            onDismissRequest = { textToolPanel = false },
            title = { Text("Text tool") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                    SettingsToggle("Markdown and LaTeX", textMarkdown, {
                        textMarkdown = it; penStore.textMarkdown = it
                    }, hint = "# heading, **bold**, *italic*, - list, - [ ] box, `code`, > quote, | table |, \$x^2\$, \$\$\\frac{a}{b}\$\$")
                    SettingsNote("Tap the page to type there.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    textToolPanel = false
                    replacingText = null; textPosition = null; textDialogInitial = null; showTextBox = true
                }) { Text("Add styled text") }
            },
            dismissButton = { TextButton(onClick = { textToolPanel = false }) { Text("Close") } },
        )

        if (imageSelected) {
            val selectedBox = edits.let { canvas?.selectedImageBox() ?: PageImage.BOX_NONE }
            ImageActions(
                isText = canvas?.selectedTextBox() != null,
                box = selectedBox,
                onFold = { canvas?.toggleSelectedFolded(); edits++ },
                onEdit = {
                    val box = canvas?.selectedTextBox()
                    val content = box?.textContent
                    when {
                        box == null || content == null -> Unit
                        // Plain or Markdown text is changed where it is; styled text in the full editor.
                        content.html == null -> openInlineText(null, box, content)
                        else -> { replacingText = box; showTextBox = true }
                    }
                },
                onDelete = {
                    canvas?.deleteSelectedImage()
                    edits++
                },
                onDone = { canvas?.clearImageSelection() },
                onCrop = { editingPicture = 1 },
                onStyle = { editingPicture = 2 },
                onRotate = { canvas?.rotateSelectedImage(90f); edits++ },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // Crop and corner/border make a new picture file; the old one stays for undo.
        val picture = if (editingPicture != 0) canvas?.selectedPicture() else null
        val pictureBitmap = remember(picture?.id) {
            picture?.let { runCatching { android.graphics.BitmapFactory.decodeFile(store.imageFile(note.id, it.id).path) }.getOrNull() }
        }
        fun storePicture(bitmap: android.graphics.Bitmap, area: android.graphics.RectF) {
            scope.launch {
                val added = withContext(Dispatchers.IO) { store.addImage(note.id, bitmap) }
                if (added != null) { canvas?.replaceSelectedImage(added.first, area); edits++ }
                else KToast.makeText(context, "Couldn't save the image", Toast.LENGTH_SHORT).show()
            }
        }
        if (picture == null || pictureBitmap == null) {
            if (editingPicture != 0) editingPicture = 0
        } else if (editingPicture == 1) {
            ImageCropDialog(pictureBitmap, onCrop = { shape, area, outline ->
                editingPicture = 0
                storePicture(cropBitmap(pictureBitmap, shape, area, outline), area)
            }, onDismiss = { editingPicture = 0 })
        } else if (editingPicture == 2) {
            ImageStyleDialog(
                opacity = picture.opacity,
                onOpacity = { canvas?.setSelectedImageOpacity(it) },
                onDecorate = { corner, border, color ->
                    editingPicture = 0
                    storePicture(decorateBitmap(pictureBitmap, corner, border, color), android.graphics.RectF(0f, 0f, 1f, 1f))
                },
                onDismiss = { editingPicture = 0; edits++ },
            )
        }
        // The layer panel slides in from the end, like the page sidebar; the
        // canvas saves every change itself.
        // On the sidebar's springs, moved by its layer, its glass not blurred
        // again on each frame of the slide (see [SlideInPanel]).
        SlideInSheet(visible = showLayers && canvas != null) { appear ->
            canvas?.let { view ->
                LayerPanel(view, onClose = { showLayers = false }, modifier = Modifier.padding(end = webOverlap), appear = appear)
            }
        }
        if (pullingForPage) Box(
            Modifier
                .align(if (pageLayout == PageLayoutMode.HORIZONTAL) Alignment.CenterEnd else Alignment.BottomCenter)
                .padding(end = webOverlap)
                .padding(32.dp)
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0xFF1E88E5)),
            contentAlignment = Alignment.Center,
        ) { Text("+", color = Color.White, style = MaterialTheme.typography.headlineMedium) }
        if (dictating) DictationDialog(
            onInsert = { text -> dictating = false; putTypedText(text) },
            onCopy = { text -> clipboard.setText(AnnotatedString(text)) },
            onDismiss = { dictating = false },
        )

        pressMenu?.let { at ->
            val system = context.getSystemService(android.content.ClipboardManager::class.java)
            val clip = system?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
            val inkClip = InkClipboard.clips.firstOrNull()
            Box(Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }) {
                DropdownMenu(true, onDismissRequest = { pressMenu = null }) {
                    if (inkClip != null) DropdownMenuItem(text = { Text("Paste (${countNoun(inkClip.size, "item")})") }, onClick = {
                        pressMenu = null
                        canvas?.paste(inkClip)
                        edits++
                    })
                    val pastedText = clip?.coerceToText(context)?.toString()?.takeIf { clip.uri == null && it.isNotBlank() }
                    if (pastedText != null) DropdownMenuItem(text = { Text("Paste text") }, onClick = {
                        pressMenu = null
                        putTypedText(pastedText)
                    })
                    val uri = clip?.uri
                    if (uri != null) DropdownMenuItem(text = { Text("Paste image") }, onClick = {
                        pressMenu = null
                        scope.launch {
                            val added = withContext(Dispatchers.IO) {
                                runCatching { context.contentResolver.openInputStream(uri)?.use { store.addImage(note.id, it) } }.getOrNull()
                            }
                            if (added != null) { canvas?.insertImage(added.first, added.second); edits++ }
                            else KToast.makeText(context, "Couldn't paste the image", Toast.LENGTH_SHORT).show()
                        }
                    })
                    if (inkClip == null && pastedText == null && uri == null) {
                        DropdownMenuItem(text = { Text("Nothing to paste") }, onClick = { pressMenu = null }, enabled = false)
                    }
                }
            }
        }

        attachingPage?.let { index ->
            AttachToPageDialog(
                pageNumber = index + 1,
                onPractice = {
                    attachingPage = null
                    attachAnchor = null
                    if ((canvas?.addSidePage(index) ?: -1) >= 0) edits++
                },
                onComment = { text, url ->
                    val anchor = attachAnchor
                    attachingPage = null
                    attachAnchor = null
                    canvas?.addPageAttachment(index, PageAttachment(PageAttachment.Kind.COMMENT, text = text, url = url,
                        x = anchor?.x ?: -1f, y = anchor?.y ?: -1f))
                    edits++
                },
                onDismiss = { attachingPage = null; attachAnchor = null },
            )
        }
        openComment?.let { (index, at) ->
            val attachment = canvas?.document?.pages?.getOrNull(index)?.attachments?.getOrNull(at)
            if (attachment == null) SideEffect { openComment = null } else PageCommentDialog(
                pageNumber = index + 1,
                attachment = attachment,
                onOpenLink = { webUrl = it; openComment = null },
                onSave = { canvas?.updatePageAttachment(index, at, it); edits++; openComment = null },
                onRemove = { canvas?.removePageAttachment(index, at); edits++; openComment = null },
                onHideTabs = { canvas?.setPageAttachmentsHidden(index, true); edits++; openComment = null },
                onDismiss = { openComment = null },
            )
        }

        if (zoomMenu) {
            ZoomPresetDialog(
                current = zoom,
                onPick = { percent ->
                    canvas?.zoomTo(percent / 100f)
                    zoomMenu = false
                },
                onDismiss = { zoomMenu = false },
            )
        }

        selectionColorMode?.let { colorMode ->
            PenDialog(mode = colorMode, pen = settings.getValue(colorMode),
                highlighterAboveInk = highlighterAboveInk,
                onHighlighterAboveInk = {
                    highlighterAboveInk = it; penStore.highlighterAboveInk = it
                },
                axisSnap = axisSnap,
                onAxisSnap = { axisSnap = it; penStore.axisSnap = it },
                onDismiss = { selectionColorMode = null }, onConfirm = {
                    settings = settings + (colorMode to it)
                    penStore.save(settings)
                    selectionColorMode = null
                })
        }
        selectedText?.let { text ->
            PdfSelectionActions(
                preview = selectionPreview,
                highlightColor = settings.getValue(EditMode.HIGHLIGHTER).colorArgb,
                maskColor = settings.getValue(EditMode.MASK).colorArgb,
                onHighlightColor = { selectionColorMode = EditMode.HIGHLIGHTER },
                onMaskColor = { selectionColorMode = EditMode.MASK },
                onCopy = {
                    clipboard.setText(AnnotatedString(LatexClipboardText.convert(text)))
                    canvas?.clearSelection()
                },
                onHighlight = {
                    canvas?.highlightSelection(settings.getValue(EditMode.HIGHLIGHTER).colorArgb)
                    edits++
                },
                onMask = {
                    canvas?.maskSelection(settings.getValue(EditMode.MASK).colorArgb)
                    edits++
                },
                onStrike = {
                    canvas?.strikeSelection(settings.getValue(EditMode.PEN).colorArgb)
                    edits++
                },
                // The device's own translators (Google Translate, DeepL, Papago...) answer this.
                onTranslate = { sendSelectedText(context, text, android.content.Intent.ACTION_PROCESS_TEXT) },
                onSearch = {
                    webUrl = SEARCH_HOME + "search?q=" + java.net.URLEncoder.encode(text, "UTF-8")
                    canvas?.clearSelection()
                },
                onShare = { sendSelectedText(context, text, android.content.Intent.ACTION_SEND) },
                onDismiss = { canvas?.clearSelection() },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // Qualified: the enclosing Row puts RowScope.AnimatedVisibility in scope
        // too, and it wins the overload without a receiver to call it on.
        // In a scope of its own, so opening and closing it - writing closes
        // it - recomposes the panel and nothing else: not the page host, not
        // the toolbar, not the AndroidView's update.
        Isolated {
        // Opened by hand, it closes the usual way again.
        LaunchedEffect(showPages) { if (showPages) pagesClosedByPen = false }
        SlideInSheet(visible = showPages, instantExit = pagesClosedByPen) { appear ->
        Box(Modifier.fillMaxSize().padding(end = webOverlap)) {
            // Split, the panel can be about any part's note (see sources below).
            val sidePane = sidebarPane.takeIf { it == 0 || paneViews.containsKey(it) } ?: 0
            val sideCanvas = if (sidePane != 0) paneViews[sidePane] else canvas
            fun sideEdited() { if (sidePane != 0) sideCanvas?.onStrokesChanged?.invoke() else edits++ }
            val sideSources = split?.paneIds()?.mapNotNull { id ->
                when {
                    id == 0 -> 0 to note.title
                    paneViews.containsKey(id) -> id to (referenceNotes.firstOrNull { it.id == paneNotes[id] }?.title ?: "")
                    else -> null
                }
            }.orEmpty()
            PageSidebar(
                pdfOutline = if (sidePane == 0) pdfOutline else emptyList(),
                document = sideCanvas?.document,
                currentPage = if (sidePane == 0) currentPage else sideCanvas?.currentPageIndex() ?: 0,
                edits = edits + paneEdits,
                study = study,
                studyRevision = studyRevision,
                // Naming, studying, sending and attaching are this note's; another part's panel shows and reveals.
                onRenameMask = { index, maskIndex -> if (sidePane == 0) renamingMask = index to maskIndex },
                onAnswerMask = answer@{ index, maskIndex, right ->
                    if (sidePane != 0) return@answer
                    sideCanvas?.document?.pages?.getOrNull(index)?.masks?.getOrNull(maskIndex)?.let { mask ->
                        study.answer(MaskStudy.keyOf(sideCanvas!!.document.pages[index].id, mask.stroke), right)
                        studyRevision++
                    }
                },
                onStudy = study@{ index, filter ->
                    if (sidePane != 0) return@study
                    val page = sideCanvas?.document?.pages?.getOrNull(index)
                    val day = today()
                    val queue = if (page == null) emptyList() else page.masks.indices.filter { maskIndex ->
                        val record = study.record(MaskStudy.keyOf(page.id, page.masks[maskIndex].stroke))
                        when (filter) {
                            StudyFilter.ALL -> true
                            StudyFilter.WRONG -> record.last == MaskRecord.RESULT_WRONG
                            StudyFilter.DUE -> maskDue(record, day)
                        }
                    }
                    if (queue.isNotEmpty()) {
                        sideCanvas?.setMasksRevealed(index, false)
                        sideCanvas?.scrollToPage(index)
                        session = StudySession(index, queue)
                        showPages = false
                        sideEdited()
                    }
                },
                userTemplates = pageTemplates,
                // Remembered, so the way back returns to where the panel was opened from.
                onJump = { sideCanvas?.jumpToPage(it) },
                onReveal = { index, revealed ->
                    sideCanvas?.setMasksRevealed(index, revealed)
                    sideEdited()
                },
                onClearMasks = {
                    sideCanvas?.clearMasks(it)
                    sideEdited()
                },
                onRevealMask = { index, maskIndex, revealed ->
                    sideCanvas?.setMaskRevealed(index, maskIndex, revealed)
                    sideEdited()
                },
                onDeleteMask = { index, maskIndex ->
                    sideCanvas?.deleteMask(index, maskIndex)
                    sideEdited()
                },
                onAdd = { if (sidePane == 0) addingPage = true else sideCanvas?.let { it.addPage(it.currentPageIndex()); sideEdited() } },
                onDelete = {
                    sideCanvas?.deletePage(it)
                    sideEdited()
                },
                onMove = { index, delta ->
                    sideCanvas?.movePage(index, delta)
                    sideEdited()
                },
                onDuplicate = {
                    sideCanvas?.duplicatePage(it)
                    sideEdited()
                },
                onBackground = { index, background ->
                    sideCanvas?.setBackground(index, background)
                    sideEdited()
                },
                onTemplate = { index, templateId ->
                    sideCanvas?.setPageTemplate(index, templateId)
                    sideEdited()
                },
                onSetToc = { index, title ->
                    sideCanvas?.setPageToc(index, title)
                    sideEdited()
                },
                onHighlightToc = { index, highlighted ->
                    sideCanvas?.setPageTocHighlighted(index, highlighted)
                    sideEdited()
                },
                onTocLevel = { index, level ->
                    sideCanvas?.setPageTocLevel(index, level)
                    sideEdited()
                },
                onBookmark = { index, marked ->
                    sideCanvas?.setPageBookmarked(index, marked)
                    sideEdited()
                },
                onRotate = { index, clockwise ->
                    sideCanvas?.rotatePage(index, clockwise)
                    sideEdited()
                },
                onBackgroundAll = { background, templateId ->
                    sideCanvas?.setBackgroundAll(background, templateId)
                    sideEdited()
                },
                onDeletePages = { sideCanvas?.deletePages(it); sideEdited() },
                onPageSize = { index, w, h, all -> sideCanvas?.setPageSize(index, w, h, all); sideEdited() },
                onDuplicatePages = { indices ->
                    // Last first, so each copy lands right after its own page.
                    indices.sortedDescending().forEach { sideCanvas?.duplicatePage(it) }
                    sideEdited()
                },
                onExportPages = { indices ->
                    exportingPages = sideCanvas?.snapshotPages(indices)
                    exportingLook = sideCanvas?.layers?.translucentLook()
                    if (exportingPages != null) savePagesPdf.launch(safeFileName(note.title) + "-pages.pdf")
                },
                onSendPages = { indices, move -> if (sidePane == 0) sendingPages = indices to move },
                pageThumbnail = { index, widthPx, onReady -> sideCanvas?.requestPageThumbnail(index, widthPx, renderPdf = true, onReady) },
                stalePageThumbnail = { index -> sideCanvas?.stalePageThumbnail(index) },
                widthDp = SidePanel.width(penStore),
                onWidthChange = { SidePanel.keepWidth(penStore, it) },
                onClose = { showPages = false },
                columns = pageGridColumns,
                onColumns = { pageGridColumns = it; penStore.pageGridColumns = it },
                notes = referenceNotes,
                currentNoteId = note.id,
                onOpenNote = { picked ->
                    showPages = false
                    onOpenNote(picked)
                },
                onDragNote = { noteDrag = it },
                onDropNote = { picked, at ->
                    noteDrag = null
                    val local = at - containerOrigin
                    val w = containerSize.width.toFloat()
                    val h = containerSize.height.toFloat()
                    if (w > 0f && h > 0f && local.x in 0f..w && local.y in 0f..h) {
                        val zone = noteDropZone(local.x / w, local.y / h)
                        val sideBySide = zone == DROP_LEFT || zone == DROP_RIGHT
                        val before = zone == DROP_LEFT || zone == DROP_TOP
                        val current = split
                        val newId: Int?
                        if (current == null) {
                            newId = 1
                            referenceOpen = false
                            split = SplitNode.Branch(sideBySide,
                                if (before) listOf(SplitNode.Pane(1), SplitNode.Pane(0)) else listOf(SplitNode.Pane(0), SplitNode.Pane(1)))
                        } else {
                            // Into the part it was dropped on, on the side it was dropped.
                            val parts = current.layout(SplitRect(0f, 0f, w, h), with(density) { SPLIT_GAP.toPx() })
                            val target = parts.entries.firstOrNull { (_, r) ->
                                local.x in r.left..r.right && local.y in r.top..r.bottom
                            }?.key ?: 0
                            val id = current.nextPaneId()
                            val next = current.splitPane(target, sideBySide, id)
                            newId = if (next == current) null else id
                            split = next
                        }
                        if (newId != null) {
                            paneNotes[newId] = picked.id
                            panePages[newId] = restoredPage(penStore.lastPage(picked.id), picked.pageCount)
                            showPages = false
                        }
                    }
                },
                onOpenBeside = { picked ->
                    // The note beside this one: the first other part of a split, made if need be.
                    if (split == null) applySplit(SplitPreset.SIDE_BY_SIDE)
                    paneNotes[1] = picked.id
                    panePages[1] = restoredPage(penStore.lastPage(picked.id), picked.pageCount)
                    showPages = false
                },
                onNewNote = {
                    scope.launch {
                        val created = withContext(Dispatchers.IO) { store.create("Untitled note") }
                        showPages = false
                        onOpenNote(created)
                    }
                },
                onAttach = { if (sidePane == 0) attachingPage = it },
                sources = sideSources,
                source = sidePane,
                onSource = { sidebarPane = it },
                onAttachmentsHidden = { index, hidden ->
                    sideCanvas?.setPageAttachmentsHidden(index, hidden)
                    sideEdited()
                },
                search = noteSearch,
                searchView = sideCanvas,
                onSearchHit = { hit ->
                    val view = sideCanvas
                    val pages = view?.document?.pages
                    if (view != null && pages != null) {
                        // By id: the page may have moved since the search ran.
                        val index = pages.indexOfFirst { it.id == hit.pageId }.takeIf { it >= 0 } ?: hit.pageIndex
                        val page = pages.getOrNull(index)
                        val box = hit.box
                        if (box != null) {
                            view.showSearchHit(index, listOf(android.graphics.RectF(box.left, box.top, box.right, box.bottom)))
                        } else if (hit.source == SearchSource.PDF && page != null && page.pdfPageIndex >= 0) {
                            val pdfIndex = page.pdfPageIndex
                            val query = noteSearch.query.trim()
                            // Looked up ahead by the search (see NoteSearchPanel): marked at once.
                            val known = view.cachedPdfMatchBounds(pdfIndex, query, hit.occurrence)
                            if (known != null) {
                                view.showSearchHit(index, known)
                            } else {
                                // The PDF knows where its own text is; asking it opens
                                // one page off the main thread. Until it answers, the
                                // page is already in view.
                                view.scrollToPage(index)
                                scope.launch {
                                    val rects = withContext(Dispatchers.IO) {
                                        view.pdfMatchBounds(pdfIndex, query, hit.occurrence)
                                    }
                                    if (noteSearch.hits.getOrNull(noteSearch.selected) == hit) view.showSearchHit(index, rects)
                                }
                            }
                        } else {
                            view.showSearchHit(index, emptyList())
                        }
                    }
                },
            appear = appear,
            )
        }
        }
        }

        // Scale from nothing rather than sliding in from an edge: it opens
        // from wherever the gesture was, not from a side of the screen.
        // Qualified like the sidebar's below: the enclosing scopes put more
        // than one overload in reach, and this is the one without a receiver.
        val activeReferenceNoteId = referenceNoteId
            .takeIf { id -> referenceNotes.any { it.id == id } }
            ?: note.id
        androidx.compose.animation.AnimatedVisibility(
            visible = referenceOpen,
            enter = fadeIn(Ui.Motion.tween()) +
                scaleIn(
                    animationSpec = Ui.Motion.spring(Spring.DampingRatioNoBouncy),
                    initialScale = 0.94f,
                    transformOrigin = TransformOrigin(0.5f, 0.18f),
                ) +
                slideInVertically(animationSpec = Ui.Motion.tween()) { -it / 18 },
            exit = fadeOut(Ui.Motion.tween()) +
                scaleOut(Ui.Motion.tween(), targetScale = 0.97f) +
                slideOutVertically(animationSpec = Ui.Motion.tween()) { it / 22 },
        ) {
            key(activeReferenceNoteId) { ReferencePanel(
                store = store,
                sharedDocument = if (activeReferenceNoteId == note.id) canvas?.document else null,
                onSharedOpen = { canvas?.suspendSharedDetail() },
                onSharedChanged = { canvas?.refreshSharedInk() },
                notes = referenceNotes,
                // The remembered note may have been deleted since; fall back to
                // the one being written on rather than to a blank panel.
                noteId = activeReferenceNoteId,
                onView = { referenceView = it },
                onCaptured = { bitmap ->
                    captureView = referenceView
                    captureNoteId = activeReferenceNoteId
                    captured = bitmap
                },
                page = referencePage,
                mode = mode,
                tool = tool,
                pen = pen,
                shapeKind = shapeKind,
                straightLine = straightLine,
                eraserWidth = eraserWidth,
                deferDetail = deferDetail,
                stabilizer = stabilizer,
                highlighterAboveInk = highlighterAboveInk,
                meshInk = meshInk,
                compatWetInk = compatWetInk,
                partialEraser = partialEraser,
                gestures = gestures,
                autoShapes = autoShapes,
                axisSnap = axisSnap,
                dottedPattern = dottedPattern,
                offset = { referenceOffset },
                size = referenceSize,
                draft = { referenceDraft },
                onResize = { horizontal, vertical, dx, dy -> resizeReference(horizontal, vertical, dx, dy) },
                onResizeEnd = { view ->
                    val draft = referenceDraft
                    referenceDraft = null
                    referenceResizeDrag = Offset.Zero
                    if (draft != null) {
                        val widthFactor = draft.width / referenceSize.width
                        referenceOffset = Offset(draft.left, draft.top)
                        referenceSize = Size(draft.width, draft.height)
                        // The size chosen by hand is the one kept, and the one the panel opens at next time.
                        referenceWanted = referenceSize
                        with(density) {
                            penStore.referenceWidthDp = draft.width.toDp().value
                            penStore.referenceHeightDp = draft.height.toDp().value
                        }
                        // Spent by the view when the new size arrives.
                        if (abs(widthFactor - 1f) > 0.001f) view?.onNextResize(widthFactor, fitInstead = referenceFit)
                    }
                },
                onMove = { dx, dy -> moveReference(dx, dy) },
                fit = referenceFit,
                onFit = {
                    referenceFit = it
                    penStore.referenceFit = it
                },
                onNoteChange = {
                    referenceNoteId = it
                    penStore.referenceNote = it
                    val count = referenceNotes.firstOrNull { candidate -> candidate.id == it }
                        ?.pageCount ?: 1
                    // 다른 노트로 바꿀 때도 그 노트를 마지막으로 읽던 페이지에서 엽니다.
                    referencePage = restoredPage(penStore.lastPage(it), count)
                },
                onPageChange = {
                    referencePage = it
                    // 일반 화면과 팝업 화면이 같은 마지막 페이지 값을 공유합니다.
                    penStore.setLastPage(activeReferenceNoteId, it)
                },
                onClose = {
                    referenceDraft = null
                    referenceResizeDrag = Offset.Zero
                    referenceOpen = false
                },
            ) }
        }

    }
    }

        if (!webPopup) {
            webUrl?.let {
                // Docked, the panel runs to the window's top, right and bottom
                // edges and meets the note with nothing between them. Its corners
                // stay round; what shows past them is the note's own desk, never
                // bare window. Its left edge is the seam: drag the handle on it
                // to give the browser more room, or less - a pill on the panel's
                // own edge that goes solid while it is held.
                var draggingHandle by remember { mutableStateOf(false) }
                // The width every tab of the side panel shares; [webRoom] is the window's, in dp, from the last measure.
                val webRoom = remember { floatArrayOf(Float.POSITIVE_INFINITY) }
                val sharedWidth = SidePanel.width(penStore)
                fun webWidth() = webPanelWidth(sharedWidth, webRoom[0]).dp
                fun keepWebWidth(wanted: Dp) {
                    // Filling a small window, it has no width of its own to keep.
                    if (webRoom[0] >= SETTINGS_SIDEBAR_FULL_BELOW_DP) SidePanel.keepWidth(penStore, webPanelWidth(wanted.value, webRoom[0]))
                }
                // Laid over the note by its own corner: what shows past the
                // round corners on the note's side is the note, not a band of
                // desk beside it. The desk stays only behind the window side.
                val overlap = Ui.Corner.sheet
                val desk = deskColor()
                Box(
                    Modifier
                        .fillMaxHeight()
                        .layout { measurable, constraints ->
                            val shift = overlap.roundToPx()
                            webRoom[0] = constraints.maxWidth.toDp().value
                            val full = webWidth().roundToPx()
                            val placeable = measurable.measure(constraints.copy(minWidth = full, maxWidth = full))
                            layout((full - shift).coerceAtLeast(0), placeable.height) { placeable.place(-shift, 0) }
                        }
                        .drawBehind {
                            drawRect(desk, topLeft = Offset(size.width / 2f, 0f),
                                size = androidx.compose.ui.geometry.Size(size.width / 2f, size.height))
                        },
                ) {
                    panel(Modifier.fillMaxSize(), null)
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .height(120.dp)
                            .width(24.dp)
                            .pointerInput(sharedWidth) {
                                fun letGo() {
                                    // Pulled well past its narrowest, the panel is put away.
                                    if (webReach.value?.let { pulledToClose(SETTINGS_SIDEBAR_MIN_DP - it.value) } == true) {
                                        webUrl = null
                                        webPopup = false
                                    } else draftWebWidth.value?.let { keepWebWidth(it) }
                                    draftWebWidth.value = null
                                    webReach.value = null
                                    draggingHandle = false
                                }
                                detectHorizontalDragGestures(
                                    onDragStart = {
                                        draggingHandle = true
                                        draftWebWidth.value = webWidth()
                                        webReach.value = webWidth()
                                    },
                                    onDragEnd = { letGo() },
                                    onDragCancel = { letGo() },
                                ) { change, drag ->
                                    change.consume()
                                    val reach = (webReach.value ?: webWidth()) - drag.toDp()
                                    webReach.value = reach
                                    // The outline follows the finger below the narrowest, to show where it would close.
                                    draftWebWidth.value = reach.coerceIn(0.dp, WEB_PANEL_MAX)
                                }
                            }
                            .semantics {
                                contentDescription = "Resize the web panel"
                                customActions = listOf(
                                    CustomAccessibilityAction("Make wider") {
                                        keepWebWidth(webWidth() + 60.dp); true
                                    },
                                    CustomAccessibilityAction("Make narrower") {
                                        keepWebWidth(webWidth() - 60.dp); true
                                    },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            Modifier
                                .size(width = 5.dp, height = 56.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outline.copy(alpha = if (draggingHandle) 0.95f else 0.6f)),
                        )
                    }
                }
            }
        }
    }
    // Draw the docked resize outline in its own sibling layer so dragging the handle
    // never invalidates the Row holding InkCanvasView and the live WebView.
    Spacer(Modifier.fillMaxSize().drawBehind {
        draftWebWidth.value?.let { draft ->
            val pulledShut = webReach.value?.let { pulledToClose(SETTINGS_SIDEBAR_MIN_DP - it.value) } == true
            val left = size.width - draft.toPx()
            drawRect(
                // Red once letting go would put the panel away.
                color = if (pulledShut) Color(0x77E5484D) else Color(0x773B7DDD),
                topLeft = Offset(left, 0f),
                size = Size(draft.toPx(), size.height),
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    })
    }
    }


    if (webPopup && webUrl != null) {
        Dialog(
            onDismissRequest = { webPopup = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            // A window over the note: moved by the strip along its top, sized
            // from any corner or edge, and put back beside the note by a tap
            // past it.
            val popupDraft = remember { mutableStateOf<PanelBounds?>(null) }
            val popupDrag = remember { arrayOf(Offset.Zero) }
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(ChromeInsets)
                    .pointerInput(Unit) { detectTapGestures { webPopup = false } },
            ) {
                val area = with(density) { Size(maxWidth.toPx(), maxHeight.toPx()) }
                val minSize = with(density) { WEB_POPUP_MIN.toPx() }
                val bounds = webWindow?.let { clampPanel(it, area.width, area.height, minSize) }
                    ?: PanelBounds(area.width * 0.075f, area.height * 0.075f, area.width * 0.85f, area.height * 0.85f)
                val latestBounds by rememberUpdatedState(bounds)
                Box(
                    Modifier
                        .offset { IntOffset(bounds.left.roundToInt(), bounds.top.roundToInt()) }
                        .size(with(density) { bounds.width.toDp() }, with(density) { bounds.height.toDp() })
                        // Taps inside the window are the window's.
                        .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    panel(Modifier.fillMaxSize()) { dx, dy ->
                        val cur = latestBounds
                        val (x, y) = movePanel(cur.left, cur.top, cur.width, cur.height, dx, dy, area.width, area.height)
                        webWindow = cur.copy(left = x, top = y)
                    }
                    FrameGrips(
                        onResize = { h, v, dx, dy ->
                            val cur = latestBounds
                            popupDrag[0] += Offset(dx, dy)
                            popupDraft.value = frameResize(cur, h, v, popupDrag[0].x, popupDrag[0].y, minSize, area.width, area.height)
                        },
                        onEnd = {
                            popupDraft.value?.let { webWindow = it }
                            popupDraft.value = null
                            popupDrag[0] = Offset.Zero
                        },
                    )
                }
                // Draw the floating resize outline in its own sibling layer so dragging
                // a corner/edge never invalidates the live WebView beneath it.
                Spacer(Modifier.fillMaxSize().drawBehind {
                    popupDraft.value?.let { d ->
                        val r = Ui.Corner.sheet.toPx()
                        drawRoundRect(
                            color = Color(0xCC3B7DDD),
                            topLeft = Offset(d.left, d.top),
                            size = Size(d.width, d.height),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r),
                            style = Stroke(width = 2.5.dp.toPx()),
                        )
                    }
                })
            }
        }
    }
}

/**
 * A run through one page's tape: lift the strip to check, then say whether the
 * answer was right. At the end, the misses can be gone over again on their own.
 */
@Composable
internal fun StudyBar(
    session: StudySession,
    name: String,
    onShow: () -> Unit,
    onAnswer: (Boolean) -> Unit,
    onRetryMissed: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SkinSurface(
        modifier = modifier
            .windowInsetsPadding(ChromeInsets)
            .padding(Ui.Space.l),
    ) {
        Row(
            Modifier.padding(horizontal = Ui.Space.s, vertical = Ui.Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (session.done) {
                Text(
                    "${session.right} of ${session.queue.size} correct",
                    style = MaterialTheme.typography.bodyMedium,
                )
                ToolbarDivider()
                if (session.missed.isNotEmpty()) {
                    TextButton(onClick = onRetryMissed) { Text("Retry ${session.missed.size} missed") }
                }
            } else {
                Text(
                    "${session.position + 1} / ${session.queue.size}" +
                        if (name.isNotBlank()) " · $name" else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
                ToolbarDivider()
                if (!session.showing) {
                    TextButton(onClick = onShow) { Text("Show answer") }
                } else {
                    TextButton(onClick = { onAnswer(true) }) {
                        Text("Correct", color = MaterialTheme.colorScheme.primary)
                    }
                    TextButton(onClick = { onAnswer(false) }) {
                        Text("Wrong", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            TextButton(onClick = onClose) { Text("Finish") }
        }
    }
}

/** What the loop caught, and what can be done with it. */
@Composable
internal fun LassoActions(
    count: Int,
    onDelete: () -> Unit,
    onTransform: ((scale: Float, degrees: Float) -> Unit)? = null,
    onRecolor: (() -> Unit)? = null,
    /** Colours offered for the selection besides the pen's; picking one recolours it. */
    recolorChoices: List<Int> = emptyList(),
    onRecolorTo: ((Int) -> Unit)? = null,
    onDuplicate: (() -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onCut: (() -> Unit)? = null,
    locked: Boolean = false,
    onLock: ((Boolean) -> Unit)? = null,
    onAddToLibrary: (() -> Unit)? = null,
    onLink: (() -> Unit)? = null,
    grouped: Boolean = false,
    onGroup: ((Boolean) -> Unit)? = null,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    /** Placed by [AnchoredMenu] next to the selection: it keeps clear of the bars itself. */
    floating: Boolean = false,
) {
    val candidate = DesignChoices.of(DesignArea.SELECTION_BAR)
    if (candidate != DesignVariant.CURRENT) {
        val acts = buildList {
            if (onCopy != null) add(SelectionAct("Copy", Reicons.ContentCopy, onClick = onCopy))
            if (onCut != null) add(SelectionAct("Cut", Reicons.CropFree, onClick = onCut))
            if (onDuplicate != null) add(SelectionAct("Duplicate", Reicons.AutoAwesomeMosaic, onClick = onDuplicate))
            if (onRecolorTo == null && onRecolor != null) add(SelectionAct("Use current pen color", Reicons.Palette, onClick = onRecolor))
            if (onLink != null) add(SelectionAct("Link", Reicons.Launch, onClick = onLink))
            if (onAddToLibrary != null) add(SelectionAct("Add to library", Reicons.Bookmark, onClick = onAddToLibrary))
            if (onGroup != null) add(SelectionAct(if (grouped) "Ungroup" else "Group", Reicons.Category) { onGroup(!grouped) })
            if (onLock != null) add(SelectionAct(if (locked) "Unlock" else "Lock", Reicons.Lock) { onLock(!locked) })
            add(SelectionAct("Delete", Reicons.Delete, danger = true, onClick = onDelete))
        }
        LassoActionsCandidate(candidate, count, acts, onTransform, recolorChoices, onRecolorTo, onDone,
            if (floating) modifier else modifier.windowInsetsPadding(ChromeInsets).padding(Ui.Space.l))
        return
    }
    SkinSurface(
        modifier = if (floating) modifier else modifier
            .windowInsetsPadding(ChromeInsets)
            .padding(Ui.Space.l),
    ) {
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Ui.Space.s, vertical = Ui.Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${countNoun(count, "item")} · Drag to move", style = MaterialTheme.typography.bodyMedium)
            ToolbarDivider()
            if (onTransform != null) {
                IconButton(onClick = { onTransform(0.8f, 0f) }) {
                    Icon(Reicons.Remove, contentDescription = "Shrink")
                }
                IconButton(onClick = { onTransform(1.25f, 0f) }) {
                    Icon(Reicons.Add, contentDescription = "Enlarge")
                }
                IconButton(onClick = { onTransform(1f, 15f) }) {
                    Icon(Reicons.Refresh, contentDescription = "Rotate 15°")
                }
            }
            if (onRecolorTo != null && recolorChoices.isNotEmpty()) {
                // Change colour: a row of swatches, the pen's colour first.
                var picking by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { picking = true }) {
                        Icon(Reicons.Palette, contentDescription = "Change color")
                    }
                    DropdownMenu(picking, onDismissRequest = { picking = false }) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                            recolorChoices.distinct().forEach { argb ->
                                Box(
                                    Modifier
                                        .padding(4.dp)
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb or 0xFF000000.toInt()))
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                        .clickable { picking = false; onRecolorTo(argb) },
                                )
                            }
                        }
                    }
                }
            } else if (onRecolor != null) IconButton(onClick = onRecolor) {
                Icon(Reicons.Palette, contentDescription = "Use current pen color")
            }
            if (onDuplicate != null) IconButton(onClick = onDuplicate) {
                Icon(Reicons.ContentCopy, contentDescription = "Duplicate")
            }
            if (onCopy != null) TextButton(onClick = onCopy) { Text("Copy") }
            if (onCut != null) TextButton(onClick = onCut) { Text("Cut") }
            if (onLink != null) TextButton(onClick = onLink) { Text("Link") }
            if (onAddToLibrary != null) TextButton(onClick = onAddToLibrary) { Text("Add to library") }
            if (onGroup != null) TextButton(onClick = { onGroup(!grouped) }) {
                Text(if (grouped) "Ungroup" else "Group")
            }
            if (onLock != null) TextButton(onClick = { onLock(!locked) }) {
                Text(if (locked) "Unlock" else "Lock")
            }
            TextButton(onClick = onDelete) {
                Icon(Reicons.Delete, contentDescription = null)
                Text(" Delete")
            }
            TextButton(onClick = onDone) { Text("Done") }
        }
    }
}

/**
 * The lasso in hand with nothing caught: how the next loop selects, and what
 * was copied, the newest pasted with one tap and the rest of the last ten
 * from the list beside it.
 */
@Composable
internal fun PasteBar(
    clipRevision: Int,
    wholeOnly: Boolean,
    onWholeOnly: (Boolean) -> Unit,
    onPaste: (InkClipboard.Clip) -> Unit,
    gestures: CanvasGestures = CanvasGestures(),
    onGestures: (CanvasGestures) -> Unit = {},
    onLibrary: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val clips = remember(clipRevision) { InkClipboard.clips.toList() }
    var open by remember { mutableStateOf(false) }
    SkinSurface(
        modifier = modifier
            .windowInsetsPadding(ChromeInsets)
            .padding(Ui.Space.l),
    ) {
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = Ui.Space.s, vertical = Ui.Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onLibrary) { Text("Library") }
            SettingsChoiceChip(selected = !gestures.lassoRect,
                onClick = { onGestures(gestures.copy(lassoRect = false)) },
                label = "Freeform", modifier = Modifier.padding(end = Ui.Space.s))
            SettingsChoiceChip(selected = gestures.lassoRect,
                onClick = { onGestures(gestures.copy(lassoRect = true)) },
                label = "Rectangle", modifier = Modifier.padding(end = Ui.Space.s))
            SettingsChoiceChip(selected = wholeOnly, onClick = { onWholeOnly(!wholeOnly) },
                label = "Fully enclosed only")
            SettingsChoiceChip(selected = gestures.snapToAlign,
                onClick = { onGestures(gestures.copy(snapToAlign = !gestures.snapToAlign)) },
                label = "Snap to align", modifier = Modifier.padding(start = 6.dp))
            // What it lines up with, each on its own, as Canva's guides.
            if (gestures.snapToAlign) Box {
                var guides by remember { mutableStateOf(false) }
                TextButton(onClick = { guides = true }) { Text("Guides") }
                DropdownMenu(guides, onDismissRequest = { guides = false }) {
                    listOf(
                        "Page edges and centre" to SnapTo.PAGE,
                        "Page margins" to SnapTo.MARGINS,
                        "Pictures and text boxes" to SnapTo.OBJECTS,
                        "Handwriting" to SnapTo.INK,
                        "Even spacing" to SnapTo.SPACING,
                    ).forEach { (label, bit) ->
                        val on = gestures.snapTo and bit != 0
                        DropdownMenuItem(
                            text = { Text((if (on) "✓ " else "    ") + label) },
                            onClick = { onGestures(gestures.copy(snapTo = gestures.snapTo xor bit)) },
                        )
                    }
                }
            }
            SettingsChoiceChip(selected = gestures.keepAspect,
                onClick = { onGestures(gestures.copy(keepAspect = !gestures.keepAspect)) },
                label = "Keep aspect ratio", modifier = Modifier.padding(start = 6.dp))
            ToolbarDivider()
            var types by remember { mutableStateOf(false) }
            Box {
                TextButton(onClick = { types = true }) { Text("Select types") }
                DropdownMenu(types, onDismissRequest = { types = false }) {
                    listOf(
                        "Pen" to gestures.lassoInk,
                        "Highlighter" to gestures.lassoHighlighter,
                        "Images" to gestures.lassoPictures,
                        "Text boxes" to gestures.lassoText,
                        "Locked objects" to gestures.selectLocked,
                    ).forEachIndexed { index, (label, on) ->
                        DropdownMenuItem(
                            text = { Text((if (on) "✓ " else "    ") + label) },
                            onClick = {
                                onGestures(when (index) {
                                    0 -> gestures.copy(lassoInk = !on)
                                    1 -> gestures.copy(lassoHighlighter = !on)
                                    2 -> gestures.copy(lassoPictures = !on)
                                    3 -> gestures.copy(lassoText = !on)
                                    else -> gestures.copy(selectLocked = !on)
                                })
                            },
                        )
                    }
                }
            }
            if (clips.isNotEmpty()) {
                ToolbarDivider()
                TextButton(onClick = { onPaste(clips.first()) }) { Text("Paste") }
                Box {
                    TextButton(onClick = { open = true }) { Text("Clipboard ${clips.size}") }
                    DropdownMenu(open, onDismissRequest = { open = false }) {
                        clips.forEachIndexed { index, clip ->
                            DropdownMenuItem(
                                text = { Text("${index + 1}. ${countNoun(clip.size, "item")}") },
                                onClick = { open = false; onPaste(clip) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Delete or let go of the picture in hand. */
@Composable
internal fun ImageActions(
    isText: Boolean,
    box: Int = PageImage.BOX_NONE,
    onFold: () -> Unit = {},
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
    onCrop: () -> Unit = {},
    onStyle: () -> Unit = {},
    onRotate: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    SkinSurface(
        modifier = modifier
            .windowInsetsPadding(ChromeInsets)
            .padding(Ui.Space.l),
    ) {
        Row(
            Modifier.padding(horizontal = Ui.Space.s, vertical = Ui.Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(when (box) {
                PageImage.BOX_STICKY -> "Sticky note"
                PageImage.BOX_CHECK -> "Checkbox"
                else -> if (isText) "Text" else "Photo"
            }, style = MaterialTheme.typography.bodyMedium)
            if (box == PageImage.BOX_STICKY) TextButton(onClick = onFold) { Text("Fold/Unfold") }
            // A grid from before tables were taken out is a picture like any other.
            if (isText) TextButton(onClick = onEdit) { Text("Edit") }
            else if (box != PageImage.BOX_CHECK) {
                TextButton(onClick = onCrop) { Text("Crop") }
                TextButton(onClick = onStyle) { Text("Style") }
            }
            IconButton(onClick = onRotate) { Icon(Reicons.Refresh, contentDescription = "Rotate 90°") }
            ToolbarDivider()
            TextButton(onClick = onDelete) {
                Icon(Reicons.Delete, contentDescription = null)
                Text(" Delete")
            }
            TextButton(onClick = onDone) { Text("Done") }
        }
    }
}

/**
 * Where the toolbar actually sits: the drag offset, clamped so the thing being
 * placed stays entirely inside the canvas. A null offset means it has never
 * been moved, which is the middle of the top edge.
 */
internal fun barPlacement(offset: Offset, bar: IntSize, container: IntSize): IntOffset {
    if (bar.width == 0 || container.width == 0) {
        return IntOffset(offset.x.toInt(), offset.y.toInt())
    }
    val maxX = (container.width - bar.width).toFloat().coerceAtLeast(0f)
    val maxY = (container.height - bar.height).toFloat().coerceAtLeast(0f)
    return IntOffset(offset.x.coerceIn(0f, maxX).toInt(), offset.y.coerceIn(0f, maxY).toInt())
}

internal fun barPlacement(
    offset: Offset?, bar: IntSize, container: IntSize, vertical: Boolean = false, right: Boolean = false,
    /** Across the top, how far in from the left it must start to keep clear of the way back. */
    clearStart: Float = 0f,
    /** The bar's size when [offset] was set; see [anchoredBarOffset]. */
    movedSize: IntSize = IntSize.Zero,
): IntOffset {
    // Not moved yet: across the top in the middle, or down the chosen side in the middle.
    val start = offset?.let { anchoredBarOffset(it, movedSize, bar, container) }
        ?: if (vertical) Offset(if (right) (container.width - bar.width).toFloat() else 0f, (container.height - bar.height) / 2f)
        else Offset(maxOf((container.width - bar.width) / 2f, clearStart), 0f)
    return barPlacement(start, bar, container)
}

/**
 * Where a bar moved to [offset] at [movedSize] goes now that it is [size]:
 * in the lower third of [container] its bottom edge stays where it was, in
 * the right third its right edge, in the middle its middle, so it grows away
 * from the edge it is kept to - as a bar at the top grows down from it -
 * instead of into the edge.
 */
internal fun anchoredBarOffset(offset: Offset, movedSize: IntSize, size: IntSize, container: IntSize): Offset {
    if (movedSize.width <= 0 || movedSize.height <= 0 || container.width <= 0 || container.height <= 0) return offset
    // Where it actually sat when it was moved, clamped as it was drawn.
    val x = offset.x.coerceIn(0f, (container.width - movedSize.width).coerceAtLeast(0).toFloat())
    val y = offset.y.coerceIn(0f, (container.height - movedSize.height).coerceAtLeast(0).toFloat())
    return Offset(
        anchoredAxis(offset.x, x, movedSize.width, size.width, container.width),
        anchoredAxis(offset.y, y, movedSize.height, size.height, container.height),
    )
}

/** One axis of [anchoredBarOffset]: the far edge kept past two thirds, the middle kept in the middle third. */
internal fun anchoredAxis(asSet: Float, placed: Float, moved: Int, now: Int, room: Int): Float {
    val centre = placed + moved / 2f
    return when {
        centre > room * 2f / 3f -> placed + moved - now
        centre >= room / 3f -> centre - now / 2f
        else -> asSet
    }
}


/**
 * A page-scale scrollbar: the whole note is reachable with one short drag.
 *
 * The visible thumb is deliberately smaller than its 52dp touch target, a
 * capsule of the chrome's own surface, so the rail is not visually heavy.
 */
@Composable
internal fun PageScrubber(
    currentPage: Int,
    pageCount: Int,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** A small picture of a page, shown beside the handle while it is dragged; null while it renders. */
    thumbnail: ((Int) -> android.graphics.Bitmap?)? = null,
) {
    if (pageCount <= 1) return
    val page = restoredPage(currentPage, pageCount)
    val fraction = page.toFloat() / (pageCount - 1).toFloat()
    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme
    val thumbHeight = 52.dp
    val thumbHeightPx = with(density) { thumbHeight.toPx() }
    var trackHeight by remember { mutableIntStateOf(0) }
    var dragging by remember { mutableStateOf(false) }
    val thumbWidth by animateDpAsState(
        targetValue = 34.dp,
        animationSpec = Ui.Motion.tween(),
        label = "page scrubber width",
    )
    val travel = (trackHeight - thumbHeightPx).coerceAtLeast(0f)
    // Held, the handle follows the finger, not the page it lands on; let go,
    // it eases onto that page's place on the track.
    var dragFraction by remember { mutableFloatStateOf(NOT_DRAGGING) }
    var pressed by remember { mutableStateOf(false) }
    val shown = sliderShownFraction(fraction, dragFraction, animate = true)
    val thumbY = (shown * travel).roundToInt()

    fun jumpAt(y: Float) {
        if (dragging && travel > 0f) dragFraction = ((y - thumbHeightPx / 2f) / travel).coerceIn(0f, 1f)
        onJump(scrubbedPage(y, trackHeight.toFloat(), thumbHeightPx, pageCount))
    }

    Box(
        modifier
            .width(52.dp)
            .onSizeChanged { trackHeight = it.height }
            // A screen reader gets the rail as what it is: a page position
            // that can be read and set, rather than an unlabelled strip.
            .semantics {
                contentDescription = "Page ${page + 1} of $pageCount"
                progressBarRangeInfo = ProgressBarRangeInfo(
                    page.toFloat(), 0f..(pageCount - 1).toFloat(), (pageCount - 2).coerceAtLeast(0),
                )
                setProgress { target ->
                    onJump(target.roundToInt().coerceIn(0, pageCount - 1))
                    true
                }
            }
            .pointerInput(pageCount, trackHeight, onJump) {
                detectDragGestures(
                    onDragStart = {
                        dragging = true
                        jumpAt(it.y)
                    },
                    onDragEnd = { dragging = false; dragFraction = NOT_DRAGGING },
                    onDragCancel = { dragging = false; dragFraction = NOT_DRAGGING },
                ) { change, _ ->
                    change.consume()
                    jumpAt(change.position.y)
                }
            }
            .pointerInput(pageCount, trackHeight, onJump) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { jumpAt(it.y) },
                )
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            Modifier
                .align(Alignment.Center)
                .width(4.dp)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(scheme.onSurface.copy(alpha = 0.12f)),
        ) {
            if (shown > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(shown)
                        .clip(CircleShape)
                        .background(scheme.primary),
                )
            }
        }
        val pageLabel: @Composable () -> Unit = {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "${page + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurface,
                )
            }
        }
        val thumbPlace = Modifier
            .align(Alignment.TopCenter)
            .offset { IntOffset(0, thumbY) }
            .size(thumbWidth, thumbHeight)
        // Dragged, the page under the finger is pictured beside the handle,
        // so a long jump can be aimed without waiting for the page to land.
        if (dragging && thumbnail != null) {
            var picture by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
            LaunchedEffect(page) {
                // The PDF preview may still be rendering: ask a few times.
                repeat(THUMBNAIL_ATTEMPTS) {
                    val ready = thumbnail(page)
                    if (ready != null) {
                        picture = ready
                        return@LaunchedEffect
                    }
                    delay(THUMBNAIL_RETRY_MS)
                }
            }
            picture?.let { bitmap ->
                val previewWidth = SCRUBBER_PREVIEW_WIDTH
                val previewHeight = previewWidth * bitmap.height / bitmap.width.coerceAtLeast(1)
                val previewHeightPx = with(density) { previewHeight.toPx() }
                val previewY = (thumbY + thumbHeightPx / 2f - previewHeightPx / 2f)
                    .coerceIn(0f, (trackHeight - previewHeightPx).coerceAtLeast(0f)).roundToInt()
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset { IntOffset(-(52.dp + 8.dp).roundToPx(), previewY) }
                        .requiredSize(previewWidth, previewHeight)
                        .then(if (LocalSkinSettings.current.shadows) Modifier.shadow(6.dp, Ui.Shape.preview) else Modifier)
                        .clip(Ui.Shape.preview)
                        .background(Color.White)
                        .border(0.5.dp, scheme.outlineVariant, Ui.Shape.preview),
                ) {
                    Image(bitmap.asImageBitmap(), contentDescription = "Page ${page + 1} preview",
                        modifier = Modifier.fillMaxSize())
                    Text(
                        "${page + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(Ui.Space.xs)
                            .background(Color.Black.copy(alpha = 0.55f), Ui.Shape.badge)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                }
            }
        }
        SkinSurface(modifier = thumbPlace, corner = 100.dp) { pageLabel() }
    }
}

