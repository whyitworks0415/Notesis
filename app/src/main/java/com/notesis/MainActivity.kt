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


class MainActivity : ComponentActivity() {

    private var incomingViewerRequest: ViewerRequest? by mutableStateOf(null)
    private var incomingImportedNote: NoteMeta? by mutableStateOf(null)
    private lateinit var noteStore: NoteStore

    // Full screen: the bars come back on a swipe and leave again on their own.
    // Not in split screen or pop-up view: the system keeps its bars there
    // whatever is asked, and asking had some phones (Samsung's split screen)
    // report them hidden while still drawing them over the top of the window.
    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            if (isInMultiWindowMode) {
                show(WindowInsetsCompat.Type.systemBars())
            } else {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        hideSystemBars()
    }

    // A dialog or the keyboard taking focus can bring the bars back.
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        WindowFocus.focused = hasFocus
        if (hasFocus) hideSystemBars()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        recordCrashes()
        // Before any native library: after runs that did not end cleanly it is left out (see LabGuard).
        LabGuard.load(this)
        if (!LabGuard.nativeOff) SpatialNative.prepare()
        LabPerformance.load(this)
        InkTuning.load(this)
        // Android 15+ draws behind the system bars whether or not you ask, so
        // opt in properly and let the insets be dispatched instead of guessed.
        enableEdgeToEdge()
        hideSystemBars()
        StudyClock.init(applicationContext)
        // The language before any word is shown.
        L10n.init(applicationContext)
        // Before any screen: the glass reads battery saver from it from the first frame.
        InteractionGovernor.init(applicationContext)
        Planner.init(applicationContext)
        ToolbarMotion.init(applicationContext)
        ToolbarOrientation.init(applicationContext)
        WebSites.init(applicationContext)
        ToolbarScale.init(applicationContext)
        UiScale.init(applicationContext)
        // Held the way it was left, if turning with the tablet was switched off.
        ScreenRotation.init(applicationContext)
        ScreenRotation.apply(this)
        // A real start, not a rotation: first-run mode shows the welcome and the tutorial again.
        if (savedInstanceState == null) Onboarding.startAsFirstRunIfAsked(applicationContext)
        // One store for the app, which the note commands (the terminal, an agent's connection) use too.
        val store = SharedNotes.store(this)
        noteStore = store
        // The agent connection, if the owner left it on: listening again after the app was shut.
        AgentService.apply(applicationContext)
        // Only when switched on: off, the scheduler is not even started.
        if (AutoBackup.target(this) != BackupTarget.OFF) runCatching { AutoBackup.schedule(applicationContext) }
        val prefs = PenStore(this)
        ToolbarLayout.load(this)
        AppIconStyle.load(this)
        MotionPrefs.load(this)
        val lookStore = SkinSettingsStore(this)
        AppSkin.load(this)
        // The lens's program built while nothing else is going on, rather than
        // on the main thread in the frame the first popup of the glass opens.
        if (AppSkin.current == Skin.LIQUID_GLASS) {
            android.os.Looper.myQueue().addIdleHandler {
                prewarmLiquidLens()
                prewarmSelectionLens(applicationContext)
                false
            }
        }
        acceptDocumentIntent(intent)
        setContent {
            // Hoisted to the top so a change repaints every bar at once rather
            // than whichever screen happened to be looking.
            var look by remember { mutableStateOf(lookStore.load()) }
            val skin = AppSkin.current
            var settingsOpen by remember { mutableStateOf(false) }
            // The fastest refresh rate the panel has, unless turned off or saving power.
            LaunchedEffect(InteractionGovernor.highRefresh, InteractionGovernor.observedPowerSave, WindowFocus.focused) {
                DisplayRate.apply(this@MainActivity)
            }
            // The app's own brightness and dimming, if set, on the window it draws in.
            LaunchedEffect(Unit) { AppBrightness.load(this@MainActivity); HomeLooks.load(this@MainActivity); DesignChoices.load(this@MainActivity) }
            LaunchedEffect(AppBrightness.level, AppBrightness.screenLevel) { AppBrightness.apply(this@MainActivity) }
            // This tablet could not keep up: asked once whether to run light.
            if (JankWatch.suggest) {
                AlertDialog(
                    onDismissRequest = { JankWatch.answered(this@MainActivity, turnOn = false) },
                    title = { Text("Turn on Light mode?") },
                    text = { Text("This tablet is dropping frames. Light mode shows menus and panels without motion " +
                        "and does less in the background, so writing and scrolling keep up. " +
                        "It can be turned off again in Settings.") },
                    confirmButton = { TextButton(onClick = { JankWatch.answered(this@MainActivity, turnOn = true) }) { Text("Turn on") } },
                    dismissButton = { TextButton(onClick = { JankWatch.answered(this@MainActivity, turnOn = false) }) { Text("Not now") } },
                )
            }
            // The whole scheme is built from the accent rather than painted over
            // Material's baseline, so the purple that used to survive in every
            // container, outline and tint goes when the accent does. Kept until
            // the accent changes: forty tones is forty bisections, which is
            // nothing once and not nothing on every recomposition.
            val darkMode = look.themeMode == AppThemeMode.DARK
            val scheme = remember(look.accent, look.highContrast, darkMode, look.dynamicColor, look.amoled, skin) {
                // The sheet looks have colours of their own, whatever accent was chosen for the others.
                skin.sheet?.schemeFor(darkMode, look.highContrast) ?: lookScheme(this@MainActivity, look)
            }
            // edge-to-edge 시스템 바의 아이콘도 앱 모드와 동시에 바꿉니다.
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    val darkBars = darkMode || skin.sheet?.alwaysDark == true
                    isAppearanceLightStatusBars = !darkBars
                    isAppearanceLightNavigationBars = !darkBars
                }
            }
            // The look reaches Material's own components through the theme, so
            // dialogs, menus and cards follow it without a call site knowing.
            MaterialTheme(
                // Noir's chrome is dark whatever the theme: its text is inked as the dark theme's is.
                colorScheme = skinColors(scheme, if (skin.sheet?.alwaysDark == true) look.copy(themeMode = AppThemeMode.DARK) else look, skin),
                typography = remember(skin) { chromeTypography().let { base -> skin.sheet?.type?.invoke(base) ?: base } },
                shapes = skin.sheet?.shapes ?: Ui.shapes,
            ) {
            ProvideSkin(skin, look, onLiquidStyle = { style ->
                val next = look.copy(liquidStyle = style)
                look = next
                lookStore.save(next)
            }) {
            // The system's largest font sizes, kept to one the bars, buttons
            // and panels have room for: past it their words were cut off
            // rather than the controls growing, most of all on a phone.
            val systemDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides remember(systemDensity, UiScale.scale) { scaledDensity(systemDensity, UiScale.drawn) }) {
                var openNote by remember { mutableStateOf<NoteMeta?>(null) }
                // Lives here rather than in the list, which leaves composition
                // while a note is open and used to come back at the top level.
                var libraryFolder by remember { mutableStateOf("") }
                // The library's scroll position, kept while a note is open (see HomeScreen).
                val libraryGrid = rememberLazyGridState()
                // A note opens out of its card and goes back into it (see NoteFlight.kt).
                val flightMoves = rememberMotionAllowed() && !InteractionGovernor.lightMode
                fun closeNote(closed: NoteMeta) {
                    // Back to where the note lives, which is also where it was
                    // opened from unless it was found by searching.
                    libraryFolder = closed.folder
                    NoteFlights.close(closed.id,
                        if (closed.locked) null else FileBitmaps.newestCached(closed.thumbnail, NOTE_CARD_PICTURE_PX), flightMoves)
                    openNote = null
                    incomingImportedNote = null
                }
                var pickedDocument by remember { mutableStateOf<ViewerRequest?>(null) }
                // A folder of Markdown files opened as a vault, and the file open in it.
                var vaultTree by remember { mutableStateOf<Uri?>(null) }
                var vaultFile by remember { mutableStateOf<VaultFile?>(null) }
                var vaultFromHome by remember { mutableStateOf(false) }
                // The notes a followed [[link]] came from, for the way back.
                val vaultBack = remember { mutableStateListOf<VaultFile>() }
                val markdownBack = remember { mutableStateListOf<NoteMeta>() }
                val vault = remember(vaultTree) { vaultTree?.let { MarkdownVault(this@MainActivity, it) } }
                val pickVault = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                    if (uri != null) {
                        MarkdownVault.adopt(this@MainActivity, uri)
                        vaultFile = null
                        vaultBack.clear()
                        vaultTree = uri
                    }
                }
                fun openVault() {
                    val last = MarkdownVault.last(this@MainActivity)
                    if (last != null) vaultTree = last else pickVault.launch(null)
                }
                // A locked note opens only past the master password, once per run of the app.
                val noteLock = remember { NoteLock(this@MainActivity) }
                val unlocked = remember { mutableStateListOf<String>() }
                var unlocking by remember { mutableStateOf<NoteMeta?>(null) }
                fun requestOpen(meta: NoteMeta?) {
                    if (meta != null && store.isLocked(meta.id) && meta.id !in unlocked) unlocking = meta
                    else if (meta != null && NoteFlights.open(meta.id, flightMoves) {
                            // Timed from when the note is put in place, after its card has grown.
                            NoteOpenClock.tapped()
                            openNote = meta
                        }) Unit
                    else {
                        // The clock for how long the note takes to open starts at the tap.
                        if (meta != null) NoteOpenClock.tapped()
                        openNote = meta
                    }
                }
                unlocking?.let { target ->
                    UnlockDialog(
                        lock = noteLock,
                        title = target.title,
                        onUnlocked = {
                            unlocked += target.id
                            unlocking = null
                            openNote = target
                        },
                        onDismiss = { unlocking = null },
                    )
                }
                val viewedDocument = incomingViewerRequest ?: pickedDocument
                val note = openNote ?: incomingImportedNote
                // One ticker for the whole app: timer, alarms and study time
                // move on whichever screen is showing. Stopped while the app
                // is out of sight; the first tick back catches up on whatever
                // ended meanwhile, since all of it is kept as wall-clock moments.
                LaunchedEffect(Unit) {
                    this@MainActivity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        while (true) {
                            StudyClock.tick()
                            delay(CLOCK_TICK_MS)
                        }
                    }
                }
                // Study time is counted while a note is what is open.
                val studying = viewedDocument == null && !settingsOpen && note != null
                SideEffect { StudyClock.noteOpen = studying }
                Box(Modifier.fillMaxSize()) {
                if (viewedDocument != null) {
                    ReadOnlyDocumentScreen(
                        request = viewedDocument,
                        onBack = {
                            incomingViewerRequest = null
                            pickedDocument = null
                        },
                        onImport = { title, markdown ->
                            val created = store.createMarkdown(title.ifBlank { "Imported document" }, markdown)
                            incomingViewerRequest = null
                            pickedDocument = null
                            openNote = created
                        },
                        // The document set as PDF pages, kept as a note to write on.
                        onImportPdf = { title, pdf ->
                            lifecycleScope.launch {
                                val created = withContext(Dispatchers.IO) {
                                    try {
                                        runCatching { pdf.inputStream().use { store.createFromPdf(title.ifBlank { "Imported document" }, it) } }
                                            .getOrNull()
                                    } finally {
                                        pdf.delete()
                                    }
                                }
                                if (created == null) {
                                    KToast.makeText(this@MainActivity, "Couldn't import the PDF", Toast.LENGTH_SHORT).show()
                                    return@launch
                                }
                                incomingViewerRequest = null
                                pickedDocument = null
                                openNote = created
                            }
                        },
                    )
                } else if (settingsOpen) {
                    BackHandler { settingsOpen = false }
                    SkinSettingsScreen(
                        settings = look,
                        onChange = {
                            look = it
                            lookStore.save(it)
                        },
                        onBack = { settingsOpen = false },
                    )
                } else if (vault != null) {
                    val file = vaultFile
                    if (file != null) {
                        key(file.uri) {
                            MarkdownNoteScreen(
                                source = remember(file.uri) {
                                    VaultMarkdownSource(vault, file) { next -> vaultBack += file; vaultFile = next }
                                },
                                // A file opened from the library goes back there, not into the vault.
                                onBack = {
                                    val previous = vaultBack.removeLastOrNull()
                                    if (previous == null && vaultFromHome) {
                                        vaultFromHome = false
                                        vaultFile = null
                                        vaultTree = null
                                    } else vaultFile = previous
                                },
                                onPdf = { text -> pickedDocument = markdownPdfRequest(this@MainActivity, file.name, text) },
                            )
                        }
                    } else {
                        MarkdownVaultScreen(
                            vault = vault,
                            onOpen = { vaultBack.clear(); vaultFromHome = false; vaultFile = it },
                            onChangeFolder = { pickVault.launch(null) },
                            onBack = { vaultTree = null },
                        )
                    }
                } else {
                // The library stays under a note growing out of its card, at
                // the same place in the composition, so it is not built again.
                if (note == null || NoteFlights.growing(note.id)) {
                    HomeLookTheme {
                    HomeScreen(
                        store = store,
                        libraryGrid = libraryGrid,
                        onSettings = { settingsOpen = true },
                        onOpenDocument = { pickedDocument = it },
                        onOpen = { incomingImportedNote = null; markdownBack.clear(); requestOpen(it) },
                        noteLock = noteLock,
                        initialFolder = libraryFolder,
                        onFolder = { libraryFolder = it },
                        onOpenVault = ::openVault,
                        vaultTree = remember(vaultTree) { vaultTree ?: MarkdownVault.last(this@MainActivity) },
                        onOpenVaultFile = { tree, file ->
                            vaultBack.clear()
                            vaultFromHome = true
                            vaultTree = tree
                            vaultFile = file
                        },
                    )
                    }
                }
                if (note != null) Box(Modifier.fillMaxSize().grownOutOfCard(note.id).followingBack()) {
                if (note.kind == NoteKind.MARKDOWN) {
                    key(note.id) {
                        // On screen: the note commands change it through its editor (LiveNotes), and the sidebar names it.
                        HoldOpenNotes(setOf(note.id))
                        AgentChatNote(note)
                        MarkdownNoteScreen(
                            source = remember(note.id) {
                                StoreMarkdownSource(store, note) { next -> markdownBack += note; requestOpen(next) }
                            },
                            // Back along the links followed, then to the library.
                            onBack = {
                                val previous = markdownBack.removeLastOrNull()
                                if (previous != null) requestOpen(previous) else closeNote(note)
                            },
                            onPdf = { text -> pickedDocument = markdownPdfRequest(this@MainActivity, note.title, text) },
                        )
                    }
                } else {
                    // Keyed, so jumping straight to another note builds a
                    // fresh screen instead of showing the old document until
                    // the new one finishes loading into state that was kept.
                    key(note.id) {
                    // The smaller bars and their buttons at the size set in the toolbar's settings.
                    CompositionLocalProvider(LocalChromeScale provides ToolbarScale.scale) {
                    NoteScreen(
                        store = store,
                        note = note,
                        onOpenNote = { requestOpen(it) },
                        onLookChange = { look = it; lookStore.save(it) },
                        onBack = { closeNote(note) },
                        onNoteChanged = { fresh -> if (openNote?.id == fresh.id) openNote = fresh },
                    )
                    }
                    }
                }
                }
                }
                // The library and the ink note float the clock on their own
                // glass; anywhere else, a finished timer or a ringing alarm
                // still has to be seen.
                val clockHosted = viewedDocument == null && !settingsOpen && vault == null &&
                    (note == null || note.kind != NoteKind.MARKDOWN)
                if (!clockHosted) ClockOverlay()
                // Over everything: a note's picture between its card and the
                // screen, and the notices.
                NoteFlightLayer(if (look.themeMode == AppThemeMode.DARK) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFFDFCF8))
                // The terminal, from the library's menu or a note's quick actions, over whatever is open.
                TerminalHost(store)
                // The agent sidebar: asking an agent in Termux from here, beside the note it changes.
                AgentSidebarHost()
                AgentPanelHost()
                // An agent's change waiting for the owner's word comes over whatever is open.
                ChangeApprovalHost()
                NoticeHost()
                }
            }
            }
        }
        }
    }

    // Every touch and every hovering pen counts as being at work, for the
    // study clock. Seen here, before any view takes it, and cheap: one write.
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        StudyClock.touched()
        PerfRecorder.touched()
        // Samsung sends a touch made with the S Pen's side button held as
        // its own actions (211-214) rather than DOWN/MOVE/UP. Compose does not
        // know them and drops them before any view inside it is asked, so the
        // canvas never saw the barrel-button eraser. Turned into the standard
        // actions here, with the gesture marked as the button's.
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) PenPopupAnchor.touchedScreen(ev.rawX, ev.rawY)
        val side = samsungSidePenAction(ev.actionMasked)
        if (side == null) {
            if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) SamsungSidePen.gesture = false
            return super.dispatchTouchEvent(ev)
        }
        if (side == android.view.MotionEvent.ACTION_DOWN) SamsungSidePen.gesture = true
        val normal = android.view.MotionEvent.obtain(ev)
        normal.action = side
        return try { super.dispatchTouchEvent(normal) } finally { normal.recycle() }
    }

    override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent): Boolean {
        StudyClock.touched()
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun onResume() {
        super.onResume()
        StudyClock.foreground = true
        StudyClock.touched()
        DisplayRate.apply(this)
        JankWatch.start(this)
        RenderLoad.start(this)
        // Not Activity.display: that is Android 11's, and this runs on every resume.
        MotionPrefs.refreshHz = DisplayRate.refreshRate(this)
        LabGuard.entered(this)
    }

    override fun onPause() {
        LabGuard.left(this)
        JankWatch.stop(this)
        RenderLoad.stop(this)
        MotionStats.stop(this)
        // The widget shows the library as it is now.
        NotesWidget.refresh(this)
        StudyClock.foreground = false
        StudyClock.save()
        super.onPause()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        MemoryTrim.trim(level)
    }

    private fun acceptWidgetIntent(intent: android.content.Intent?) {
        // Android's "new note" (the default notes app, a stylus button or the
        // taskbar, Android 14 on) is the widget's new note by another name.
        val action = intent?.action?.let { if (it == ACTION_CREATE_NOTE) NotesWidget.ACTION_NEW else it } ?: return
        if (action != NotesWidget.ACTION_NEW && action != NotesWidget.ACTION_OPEN) return
        // Taken once: a rotation must not make another new note.
        intent.action = android.content.Intent.ACTION_MAIN
        lifecycleScope.launch {
            val note = withContext(Dispatchers.IO) { widgetNote(android.content.Intent(action).putExtras(intent), noteStore) }
            if (note != null) {
                incomingViewerRequest = null
                incomingImportedNote = note
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptDocumentIntent(intent)
    }

    private fun acceptDocumentIntent(intent: android.content.Intent?) {
        acceptWidgetIntent(intent)
        // Opened, or handed over to be written on (the pen button of Chrome's PDF viewer, "Edit" elsewhere).
        val annotate = intent?.action == ACTION_ANNOTATE || intent?.action == android.content.Intent.ACTION_EDIT
        if (intent?.action != android.content.Intent.ACTION_VIEW && !annotate) return
        val uri = intent.data ?: return
        val request = viewerRequest(this, uri)
        if (annotate || request.name.endsWith(".pdf", true) ||
            contentResolver.getType(uri) == "application/pdf" || intent.type == "application/pdf"
        ) {
            // Handed over to be written on, with leave to write: the note can save back into this file.
            val writable = annotate && intent.flags and android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0
            if (writable) runCatching {
                contentResolver.takePersistableUriPermission(uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            lifecycleScope.launch {
                val imported = withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)?.use { stream ->
                        noteStore.createFromPdf(importedTitle(request.name), stream)
                    }
                }
                if (imported != null && writable) PdfOrigins.remember(this@MainActivity, imported.id, uri)
                if (imported != null) {
                    incomingViewerRequest = null
                    incomingImportedNote = imported
                } else incomingViewerRequest = request
            }
        } else if (isSupportedDocumentName(request.name)) incomingViewerRequest = request
    }
}

/** The intent Android's PDF viewer (Chrome's, among others) sends to have a PDF annotated; a constant from API 36 on. */
internal const val ACTION_ANNOTATE = "android.intent.action.ANNOTATE"
/** Intent.ACTION_CREATE_NOTE (Android 14), spelt out so older versions read it as just another action. */
internal const val ACTION_CREATE_NOTE = "android.intent.action.CREATE_NOTE"

internal val dateFormat = SimpleDateFormat("MMM d, HH:mm", Locale.ENGLISH)

/** The widget's two buttons: a new note opened at once, or one of the last notes. */
internal fun MainActivity.widgetNote(intent: android.content.Intent?, store: NoteStore): NoteMeta? = when (intent?.action) {
    NotesWidget.ACTION_NEW -> runCatching { store.create(L10n.tr("Untitled")) }.getOrNull()
    NotesWidget.ACTION_OPEN -> intent.getStringExtra(NotesWidget.EXTRA_NOTE)
        ?.let { id -> store.list().firstOrNull { it.id == id && !it.locked } }
    else -> null
}


/**
 * Keeps a crash where it can be read later. The system drop box holds a handful
 * of records for the whole device and rolls them off within the hour, which is
 * how a report of "it closes sometimes" arrives with nothing behind it. This
 * file survives, and the real handler still runs after it.
 */
internal fun android.content.Context.recordCrashes() {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, error ->
        runCatching {
            // The app is not debuggable, so run-as cannot reach its private
            // directory; the external one is where adb can actually pull it.
            val log = java.io.File(getExternalFilesDir(null) ?: filesDir, CRASH_LOG)
            // Bounded: a crash loop must not fill the disk with its own story.
            if (log.length() > CRASH_LOG_MAX) log.delete()
            java.io.PrintWriter(java.io.FileWriter(log, true)).use { out ->
                out.println("---- " + java.util.Date() + " on " + thread.name)
                error.printStackTrace(out)
            }
        }
        previous?.uncaughtException(thread, error)
    }
}


internal const val PLAYBACK_WINDOW_MS = 2500L
internal const val PLAYBACK_TICK_MS = 120L
internal const val LIBRARY_SORT_MODIFIED = 0
/** Between one choice of the + menu and the next, so the whole menu is out in little more than one motion. */
internal const val DIAL_STAGGER_MS = 12
/** How long the way back stays offered after a jump. */
internal const val BACK_OFFER_MS = 8_000L
/** How long a capture waits for the chat to load and offer somewhere to put it. */
internal const val AI_ATTACH_WAIT_MS = 12_000L
/** The most the pages for the chat may weigh to be put in its message box from here; larger ones wait for "+ › Files". */
internal const val CHAT_INLINE_BYTES = 6L * 1024 * 1024
internal const val AI_ATTACH_RETRY_MS = 600L
/** A capture sent to the chat is no bigger than this on its long side: sharp to read, quick to send. */
internal const val AI_CAPTURE_MAX_PX = 2048f
/** How far a note's page sits in from its card's edge. */
internal val NOTE_CARD_INSET = 8.dp
/** Narrower than this, the whole bar (1/4) is shown as the one-row bar (2/4). */
internal const val FULL_BAR_MIN_WIDTH_DP = 600
/** How far the home bar's glass overshoots when opened by hand: below 1, a little past and back. */
internal const val HOME_GLASS_STRETCH_DAMPING = 0.6f
internal const val LIBRARY_SORT_TITLE = 1
internal const val LIBRARY_SORT_PAGES = 2
internal const val MAX_HITS_PER_NOTE = 5


/** "Fast" writing latency: the longest prediction lead offered. */
internal const val FAST_LEAD_MS = 9
internal const val WIDTH_STEP = 0.5f
/** The width sliders' stops: a tenth, fine enough to land between the − and + steps. */
internal const val WIDTH_SLIDER_STEP = 0.1f

internal val NOTE_LABELS = listOf(
    0xFFE53935.toInt(), 0xFFFB8C00.toInt(), 0xFFFDD835.toInt(), 0xFF43A047.toInt(),
    0xFF1E88E5.toInt(), 0xFF8E24AA.toInt(), 0xFF6D4C41.toInt(), 0xFF546E7A.toInt(),
)


/**
 * safeDrawing minus the keyboard. safeDrawing counts the IME, so every bar and
 * the canvas itself jumped whenever a text field took focus. In split screen
 * and pop-up view the bars count even when reported hidden - the system draws
 * them there regardless - and so does a pop-up window's caption.
 */
internal val ChromeInsets: WindowInsets
    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
    @Composable get() {
        // Read so a change of window (into or out of split screen) reads this again.
        LocalConfiguration.current
        val shared = (LocalContext.current as? ComponentActivity)?.isInMultiWindowMode == true
        val bars = if (shared) WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.captionBar)
            else WindowInsets.systemBars
        return bars.union(WindowInsets.displayCutout)
    }


internal val SCRUBBER_PREVIEW_WIDTH = 120.dp
internal const val SCRUBBER_THUMBNAIL_PX = 240
/** About the widest a note's card in the list is drawn, in pixels. */
internal const val NOTE_CARD_PICTURE_PX = 480
/** How long the library waits after loading, or while it scrolls, before warming the cards' pictures. */
internal const val LIBRARY_WARM_DELAY_MS = 400L
/** The page panel's pictures: sharp at two to a row on a wide panel, small enough to keep many. */
/**
 * How wide, in pixels, a page's picture is drawn for a grid of [columns]
 * across a panel [panelDp] wide: as wide as a card, rounded up to a step of
 * [PAGE_THUMB_STEP_PX] so neighbouring panel widths share pictures, and kept
 * between [PAGE_THUMB_MIN_PX] and [PAGE_THUMB_MAX_PX].
 */
internal fun pageThumbnailWidthPx(panelDp: Float, columns: Int, density: Float): Int {
    // The grid's padding each side, the gaps between cards and each card's own padding.
    val card = (panelDp - 2 * 12f - (columns - 1) * 8f) / columns.coerceAtLeast(1) - 2 * 4f
    val px = (card * density).coerceAtLeast(1f)
    val stepped = ((px + PAGE_THUMB_STEP_PX - 1) / PAGE_THUMB_STEP_PX).toInt() * PAGE_THUMB_STEP_PX
    return stepped.coerceIn(PAGE_THUMB_MIN_PX, PAGE_THUMB_MAX_PX)
}

internal const val PAGE_THUMB_STEP_PX = 64
internal const val PAGE_THUMB_MIN_PX = 192
internal const val PAGE_THUMB_MAX_PX = 768
internal const val THUMBNAIL_ATTEMPTS = 40
internal const val THUMBNAIL_RETRY_MS = 80L

/** Within this many degrees of a quarter turn, a turned note settles onto it. */
internal const val ROTATION_SNAP_DEGREES = 4f

/** The body of a chip in a panel: the accent's container when chosen, else the lowest surface. */
@Composable
internal fun chipFill(selected: Boolean): Color =
    if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest

/** Whether the app is in its dark theme. */
@Composable
internal fun isDarkTheme(): Boolean = LocalSkinSettings.current.themeMode == AppThemeMode.DARK

/**
 * The desk the pages lie on. Paper stays paper in the dark theme, but the
 * ground round it goes dark, so the screen is not a light frame around a note.
 */
@Composable
internal fun deskColor(): Color = if (isDarkTheme()) Color(0xFF1C1D20) else Color(0xFFE9E7E2)

/** Which side of the note a note dropped at [fx], [fy] (fractions of the area) opens on: the nearest edge. */
internal fun noteDropZone(fx: Float, fy: Float): Int =
    listOf(fx to DROP_LEFT, 1f - fx to DROP_RIGHT, fy to DROP_TOP, 1f - fy to DROP_BOTTOM).minByOrNull { it.first }!!.second

internal const val DROP_LEFT = 0
internal const val DROP_RIGHT = 1
internal const val DROP_TOP = 2
internal const val DROP_BOTTOM = 3

/** How many of the vault's files the library shows, newest first; the rest are in the vault. */
internal const val HOME_VAULT_FILES = 12
/** A smart folder's colour in the library, so it reads as unlike the folders notes are filed in. */
internal const val SMART_FOLDER_TINT = 0xFF8E24AA.toInt()
/** How many of the vault's files a library search shows. */
internal const val HOME_VAULT_SEARCH = 30


/** The colours a folder can take in the library; 0 is the accent. */
internal val FOLDER_COLORS = listOf(
    0, 0xFFE53935.toInt(), 0xFFFB8C00.toInt(), 0xFFFDD835.toInt(), 0xFF43A047.toInt(),
    0xFF00ACC1.toInt(), 0xFF1E88E5.toInt(), 0xFF8E24AA.toInt(), 0xFF6D4C41.toInt(), 0xFF546E7A.toInt(),
)

/** The library header's top row: four fifths of the bar it had before. */
internal val HOME_BAR_HEIGHT = 44.dp
/** Between the header's row of buttons and its search. */
internal val HOME_ROW_GAP = 6.dp
/** The empty stretch at the head of the library; past half of it the header folds. */
internal val HOME_FOLD_DISTANCE = 72.dp
/** How long the header takes to fold or open, eased in and out. */
internal const val HOME_FOLD_MS = 300

/** The whiteboard's own white, a touch warmer than the page so the page's edge still shows. */
internal const val WHITEBOARD_WHITE = 0xFFF7F7F4.toInt()

/** The colours the whiteboard can take; 0 is [WHITEBOARD_WHITE]. */
internal val WHITEBOARD_COLORS = listOf(
    0 to "White",
    0xFFFFF8E7.toInt() to "Cream",
    0xFFE9E7E2.toInt() to "Light grey",
    0xFFDCEBF7.toInt() to "Pale blue",
    0xFF2E3A33.toInt() to "Chalkboard",
    0xFF1C1D20.toInt() to "Dark",
)

/**
 * Paper sizes as other apps count them - pixels at 300 dpi - so a size typed
 * from one of them comes out the same. Pages here are kept at half that.
 */
internal val PAGE_SIZES = listOf(
    "A4" to (2480 to 3508), "A3" to (3508 to 4960), "A5" to (1748 to 2480), "Letter" to (2550 to 3300),
)
internal const val PX_300_PER_UNIT = 2f
internal val PAGE_PX_RANGE = 100..9999


internal const val LIBRARY_SEARCH_DEBOUNCE_MS = 220L

internal const val PEN_SAVE_DELAY_MS = 400L
/** How long a note is open before its first tour starts: the bar is laid out by then. */
internal const val NOTE_TOUR_DELAY_MS = 900L

/** 페이지 이동이 끝난 뒤 스크러버가 화면에 남아 있는 시간입니다. */
internal const val PAGE_SCRUBBER_IDLE_MS = 1600L

internal const val CRASH_LOG = "crash.log"
internal const val CRASH_LOG_MAX = 256L * 1024

internal const val IMAGE_CACHE_BYTES = 48 * 1024 * 1024

/** What the tool row needs. Past it a floating bar is empty space. */
internal val FLOATING_BAR_MAX = 940.dp
/** Near the reference file's 6.7:1, so the filled part is not lost in the cap. */
internal val SLIDER_TRACK = 170.dp
internal val WEB_PANEL_WIDTH = 460.dp
internal const val WEB_LOG_MAX = 40
internal const val WEB_LOG_LINE = 300
internal val WEB_PANEL_MIN = 280.dp
internal val WEB_PANEL_MAX = 1100.dp
/** The floating web window is never smaller than this either way. */
internal val WEB_POPUP_MIN = 280.dp

/** Below this the reference panel is too small to hold a readable page. */
internal val REFERENCE_MIN_SIZE = 220.dp
/** The bar drawn at the top of the panel, saying it can be picked up there. */
internal val REFERENCE_GRAB_WIDTH = 32.dp
internal val REFERENCE_GRAB_THICKNESS = 4.dp
internal val REFERENCE_GRAB_TOP = 4.dp


internal const val SEARCH_HOME = "https://www.google.com/"

/** The AI sites the app comes with, then the ones added in Web & AI. Read in composition, it follows changes. */
internal fun aiSites(): List<Pair<String, String>> = AI_SITES + WebSites.added.map { it.name to it.url }

/** Whether [url] is on one of [sites]' hosts, "www." aside. */
internal fun isAiAddress(url: String, sites: List<Pair<String, String>>): Boolean {
    val host = siteHost(url) ?: return false
    return sites.any { siteHost(it.second) == host }
}

/** [url]'s host in lower case without a leading "www.", or null when it has none. */
internal fun siteHost(url: String): String? {
    val rest = url.substringAfter("://", url)
    val host = rest.substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@').substringBefore(':')
    return host.lowercase().removePrefix("www.").takeIf { it.isNotEmpty() }
}

internal fun lastAiSite(context: android.content.Context): String? =
    context.getSharedPreferences("pens", android.content.Context.MODE_PRIVATE).getString("lastAiSite", null)

/** How long a note is open, and the pen still, before the AI panel's browser engine is started ahead of it. */
internal const val WEB_WARM_AFTER_MS = 4_000L
internal const val WEB_WARM_QUIET_MS = 1_500L

internal fun rememberAiSite(context: android.content.Context, url: String) {
    context.getSharedPreferences("pens", android.content.Context.MODE_PRIVATE).edit().putString("lastAiSite", url).apply()
}

internal val AI_SITES = listOf(
    "Gemini" to "https://gemini.google.com/",
    "Claude" to "https://claude.ai/",
    "ChatGPT" to "https://chatgpt.com/",
    "Grok" to "https://grok.com/",
    "Perplexity" to "https://www.perplexity.ai/",
    "Cerebras" to "https://inference.cerebras.ai/",
)

internal val COLOR_TEMPLATES = listOf(
    "Basic" to listOf(0xFF000000, 0xFFD32F2F, 0xFF1976D2, 0xFF388E3C, 0xFFF9A825),
    "Pastel" to listOf(0xFF6D6875, 0xFFE5989B, 0xFF9AC1D9, 0xFFA8D5BA, 0xFFF6D186),
    "Neon" to listOf(0x66FFEB3B, 0x6676FF03, 0x6600E5FF, 0x66FF4081, 0x66FF9100),
    "Ink" to listOf(0xFF000000, 0xFF3A3A3A, 0xFF6B6B6B, 0xFF9E9E9E, 0xFFCFCFCF),
    "Study" to listOf(0xFF000000, 0xFFD32F2F, 0xFF1565C0, 0xFF2E7D32, 0xFF6A1B9A, 0xFFEF6C00),
    "Highlight" to listOf(0x66FFF176, 0x66A5D6A7, 0x6690CAF9, 0x66F48FB1, 0x66CE93D8, 0x66FFCC80),
    "Earth" to listOf(0xFF5D4037, 0xFF8D6E63, 0xFFA1887F, 0xFF827717, 0xFFBF360C, 0xFF3E2723),
    "Ocean" to listOf(0xFF01579B, 0xFF0277BD, 0xFF0097A7, 0xFF00838F, 0xFF26A69A, 0xFF4DD0E1),
    "Forest" to listOf(0xFF1B5E20, 0xFF2E7D32, 0xFF558B2F, 0xFF33691E, 0xFF827717, 0xFF4E342E),
    "Sunset" to listOf(0xFFE65100, 0xFFF57C00, 0xFFEF5350, 0xFFD81B60, 0xFF8E24AA, 0xFF5E35B1),
    "Muted" to listOf(0xFF546E7A, 0xFF78909C, 0xFF8D8A85, 0xFFA1887F, 0xFF7986CB, 0xFF80A39D),
    "Vintage" to listOf(0xFF6B4226, 0xFFA0522D, 0xFFB8860B, 0xFF556B2F, 0xFF2F4F4F, 0xFF8B0000),
).map { (name, colors) -> name to colors.map { it.toInt() } }

