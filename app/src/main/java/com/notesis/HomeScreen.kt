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
import androidx.compose.foundation.interaction.collectIsPressedAsState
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


@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    store: NoteStore,
    /**
     * The library's place in its list, kept by the caller: the library leaves
     * the composition while a note is open, and its own state went with it,
     * so coming back from a note far down the list put the reader at the top
     * and the note's card, which the note shrinks back into, off screen.
     */
    libraryGrid: androidx.compose.foundation.lazy.grid.LazyGridState,
    onSettings: () -> Unit,
    onOpenDocument: (ViewerRequest) -> Unit,
    onOpen: (NoteMeta) -> Unit,
    noteLock: NoteLock? = null,
    initialFolder: String = "",
    onFolder: (String) -> Unit = {},
    /** Opens the folder of Markdown files kept as a vault, asking for one the first time. */
    onOpenVault: () -> Unit = {},
    /** The vault opened last, if the app may still read it. */
    vaultTree: Uri? = null,
    /** Opens one of the vault's files straight from the library. */
    onOpenVaultFile: (Uri, VaultFile) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Blank is the top level. Searching reaches across every folder, because
    // the point of searching is not knowing where a thing is.
    var folder by remember { mutableStateOf(initialFolder) }
    // A note made here goes into the folder that is open, not the top level.
    fun filedHere(note: NoteMeta): NoteMeta =
        if (folder.isBlank()) note else { store.setFolder(note.id, folder); note.copy(folder = folder) }
    // Re-read from disk whenever something changed it, rather than keeping a
    // second copy of the truth in memory and having to hold the two in sync.
    var revision by remember { mutableIntStateOf(0) }
    // The terminal changes notes from outside this screen; its changes are read in the same way.
    val notes = remember(revision, LibraryChanges.version) { store.list() }
    // The notes opened last, newest first, leaving out any since deleted; for smart folders.
    val opened = remember(notes) {
        val ids = notes.mapTo(HashSet()) { it.id }
        RecentlyOpened.load(context).filter { it in ids }
    }
    val selectedIds = remember { mutableStateListOf<String>() }
    var selectionMode by remember { mutableStateOf(false) }
    // Folders can be selected beside notes, by their names.
    val selectedFolders = remember { mutableStateListOf<String>() }
    val selectedCount = selectedIds.size + selectedFolders.size
    fun clearSelection() {
        selectedIds.clear(); selectedFolders.clear(); selectionMode = false
    }
    fun selectionKeys(): Set<String> = selectedFolders.map(::folderKey).toSet() + selectedIds
    fun setSelection(keys: Set<String>) {
        val names = keys.filter(::isFolderKey).map(::folderOfKey)
        val ids = keys.filterNot(::isFolderKey)
        if (selectedFolders.toSet() != names.toSet()) { selectedFolders.clear(); selectedFolders.addAll(names) }
        if (selectedIds.toSet() != ids.toSet()) { selectedIds.clear(); selectedIds.addAll(ids) }
    }
    var bulkDelete by remember { mutableStateOf(false) }
    var bulkFolder by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    // Where the + button is, for a new note to come out of (Todo.md, A3).
    val newNoteButton = remember { arrayOfNulls<androidx.compose.ui.geometry.Rect>(1) }
    var templateRevision by remember { mutableIntStateOf(0) }
    var autoBackupOpen by remember { mutableStateOf(false) }
    // A template just added, asked for its name.
    var namingTemplate by remember { mutableStateOf<UserPageTemplate?>(null) }
    val userTemplates = remember(templateRevision) { store.pageTemplates() }
    var importing by remember { mutableStateOf(false) }
    // Which note is being written out, and whether as a PDF rather than a backup.
    var exporting by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var exportDialogFor by remember { mutableStateOf<NoteMeta?>(null) }
    var exportPageOptions by remember { mutableStateOf<PageExportOptions?>(null) }
    var markdownExportId by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var report by remember { mutableStateOf<String?>(null) }
    if (autoBackupOpen) AutoBackupDialog(onDismiss = { autoBackupOpen = false }, onReport = { report = it })
    var importFailed by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<NoteMeta>?>(null) }
    var pageHits by remember { mutableStateOf<Map<String, List<PageHit>>>(emptyMap()) }
    var showTrash by remember { mutableStateOf(false) }
    val homeScreenConfig = LocalConfiguration.current
    val isPhone = isPhoneLayout(homeScreenConfig.screenWidthDp, homeScreenConfig.screenHeightDp)
    LaunchedEffect(Unit) { AppExperience.init(context) }
    var sortMenu by remember { mutableStateOf(false) }
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var showHelp by remember { mutableStateOf(false) }
    // The first run: the welcome, a choice of look, then marks on what is
    // where. Each part is remembered once it is over; About & help brings
    // the welcome and the tips back.
    val coachTargets = remember { CoachTargets() }
    var onboarding by remember { mutableStateOf(Onboarding.step(context)) }
    if (showHelp) HelpDialog(
        onDismiss = { showHelp = false },
        onGuide = {
            showHelp = false
            scope.launch {
                val guide = withContext(Dispatchers.IO) { GuideNote.create(store) }
                revision++
                guide?.let(onOpen)
            }
        },
        onWelcome = if (Onboarding.animationsOn(context)) {
            { showHelp = false; onboarding = OnboardingStep.WELCOME }
        } else null,
        onTips = {
            showHelp = false
            Onboarding.resetTips(context)
            onboarding = OnboardingStep.COACH
        },
        onTutorial = { showHelp = false; Onboarding.tutorialOpen = true },
    )
    LaunchUpdateCheck()
    // A fresh install starts with the guide among its notes - once, so a
    // deleted guide stays deleted; About & help makes a new one on request.
    LaunchedEffect(Unit) {
        if (withContext(Dispatchers.IO) { GuideNote.seedOnce(context, store) }) revision++
        // First-run mode: the guide is back on the shelf if it has gone, as on a
        // fresh install. Nothing is taken away; a guide that is there stays as it is.
        if (Onboarding.takeGuideReseed(context)) {
            val added = withContext(Dispatchers.IO) {
                if (store.list().none { it.title == GuideNote.TITLE }) GuideNote.create(store) else null
            }
            if (added != null) revision++
        }
    }
    val allTags = remember(revision) { store.allTags() }
    var taggingNote by remember { mutableStateOf<NoteMeta?>(null) }
    var labelingNote by remember { mutableStateOf<NoteMeta?>(null) }
    /** The note whose earlier versions are listed; null when the list is closed. */
    var historyNote by remember { mutableStateOf<NoteMeta?>(null) }
    var lockingNote by remember { mutableStateOf<NoteMeta?>(null) }
    // Which note the image picker, once it comes back, belongs to.
    var thumbnailFor by remember { mutableStateOf<NoteMeta?>(null) }
    val homeStore = remember { PenStore(context) }
    var librarySort by remember { mutableIntStateOf(homeStore.librarySort) }
    // Each section folds away under its heading; the bar at the bottom picks which show at all.
    var foldersHidden by remember { mutableStateOf(homeStore.foldersHidden) }
    var notesHidden by remember { mutableStateOf(homeStore.notesSectionHidden) }
    var markdownHidden by remember { mutableStateOf(homeStore.markdownSectionHidden) }
    var vaultHidden by remember { mutableStateOf(homeStore.vaultSectionHidden) }
    var vaultByFolder by remember { mutableStateOf(homeStore.vaultByFolder) }
    // The vault opened last, and its files newest first, read while its section is open.
    val homeVault = remember(vaultTree) { vaultTree?.let { MarkdownVault(context, it) } }
    val vaultFiles by produceState<List<VaultFile>?>(
        homeVault?.lastListed()?.sortedByDescending { it.modified }, homeVault, vaultHidden, markdownHidden, revision,
    ) {
        val vault = homeVault ?: run { value = null; return@produceState }
        if (vaultHidden || markdownHidden) return@produceState
        // What was found last time shows at once; the walk behind it brings it up to date.
        vault.lastListed()?.let { value = it.sortedByDescending { file -> file.modified } }
        withContext(Dispatchers.IO) { runCatching { vault.files().sortedByDescending { it.modified } }.getOrNull() }
            ?.let { value = it }
    }
    var libraryFilter by remember { mutableIntStateOf(homeStore.libraryFilter) }
    var folderLooks by remember { mutableIntStateOf(0) }
    var pickingFolderThumb by remember { mutableStateOf<String?>(null) }
    var colouringFolder by remember { mutableStateOf<String?>(null) }
    var homeRevision by remember { mutableIntStateOf(0) }
    var showHomeBackground by remember { mutableStateOf(false) }
    val homeColor = remember(homeRevision) { homeStore.homeColor }
    val homePhoto = remember(homeRevision) { homeStore.homePhoto }
    if (showHomeBackground) HomeBackgroundDialog(homeStore,
        onChanged = { homeRevision++ }, onDismiss = { showHomeBackground = false })

    val openDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        onOpenDocument(viewerRequest(context, uri))
    }

    val importMarkdown = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val imported = withContext(Dispatchers.IO) {
                runCatching {
                    val title = uriDisplayName(context, uri).removeSuffix(".md").removeSuffix(".markdown")
                    val text = context.contentResolver.openInputStream(uri)?.use {
                        it.readBytes().toString(Charsets.UTF_8)
                    } ?: error("Can't read the file")
                    filedHere(store.createMarkdown(title.ifBlank { "Markdown note" }, text))
                }.getOrNull()
            }
            if (imported == null) report = "Couldn't import the Markdown file"
            else { revision++; onOpen(imported) }
        }
    }

    // A folder's own picture, copied into the app so it stays when the original moves.
    val pickFolderThumb = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        val target = pickingFolderThumb ?: return@rememberLauncherForActivityResult
        pickingFolderThumb = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { homeStore.setFolderThumbnail(context, target, it) }
                }
            }
            folderLooks++
        }
    }
    colouringFolder?.let { name ->
        AlertDialog(
            onDismissRequest = { colouringFolder = null },
            title = { Text("Folder colour") },
            text = {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                    FOLDER_COLORS.forEach { argb ->
                        Box(Modifier.size(40.dp).clip(CircleShape)
                            .background(if (argb == 0) MaterialTheme.colorScheme.primary else Color(argb))
                            .clickable {
                                homeStore.setFolderColor(name, argb)
                                folderLooks++
                                colouringFolder = null
                            })
                    }
                }
            },
            confirmButton = { TextButton(onClick = { colouringFolder = null }) { Text("Close") } },
        )
    }
    val pickThumbnail = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        val target = thumbnailFor ?: return@rememberLauncherForActivityResult
        thumbnailFor = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use {
                        store.setThumbnail(target.id, it)
                    }
                }
            }
            revision++
        }
    }

    // Searching reads every note's text index off disk, so it runs off the main
    // thread and only after typing settles.
    LaunchedEffect(query, revision) {
        if (query.isBlank()) {
            results = null
            return@LaunchedEffect
        }
        delay(LIBRARY_SEARCH_DEBOUNCE_MS)
        val found = withContext(Dispatchers.IO) { store.searchWithPages(query) }
        results = found.map { it.first }
        // A locked note can be found by name, but what is written in it stays behind the lock.
        pageHits = found.filter { it.second.isNotEmpty() && !it.first.locked }.associate { it.first.id to it.second }
    }
    // Kept by the caller too, so closing a note comes back to this folder.
    LaunchedEffect(folder) { onFolder(folder) }
    // Back leaves the folder before it leaves the app.
    BackHandler(enabled = folder.isNotBlank()) { folder = folderParent(folder) }
    var smartOpen by remember { mutableStateOf<SmartFolder?>(null) }
    // A smart folder is left before the folder it was opened from.
    BackHandler(enabled = smartOpen != null) { smartOpen = null }
    // And selecting ends before either.
    BackHandler(enabled = selectionMode) { clearSelection() }
    var filing by remember { mutableStateOf<NoteMeta?>(null) }
    var creatingFolder by remember { mutableStateOf(false) }
    var renamingFolder by remember { mutableStateOf(false) }
    var deletingFolder by remember { mutableStateOf(false) }
    var menuFolder by remember { mutableStateOf<String?>(null) }
    var renamingNote by remember { mutableStateOf<NoteMeta?>(null) }
    val folders = remember(revision) { store.folders() }
    // Folders that fill themselves; see SmartFolders.kt.
    var smartFolders by remember { mutableStateOf(SmartFolders.load(context)) }
    var editingSmart by remember { mutableStateOf<SmartFolder?>(null) }
    var creatingSmart by remember { mutableStateOf(false) }
    var libraryHubTab by remember { mutableStateOf<LibraryHubTab?>(null) }
    // The folders in the one open, or at the top level; each counts what is in it and below.
    val subfolders = remember(folders, folder) { folderChildren(folders, folder) }
    val folderCounts = remember(notes, subfolders) {
        subfolders.associateWith { path -> notes.count { isInFolder(it.folder, path) } }
    }
    // Favourites first, then the chosen order within each group.
    val shown = (results ?: smartOpen?.let { smart ->
        val now = System.currentTimeMillis()
        notes.filter { smart.matches(it, now, opened) }
    } ?: if (tagFilter != null) notes.filter { tagFilter in it.tags }
        else notes.filter { it.folder == folder }).sortedWith(
        compareByDescending<NoteMeta> { it.favorite }.thenBy { if (it.favorite) it.favoriteOrder else 0L }.then(
            when (librarySort) {
                LIBRARY_SORT_TITLE -> compareBy { it.title.lowercase() }
                LIBRARY_SORT_PAGES -> compareByDescending { it.pageCount }
                else -> compareByDescending { it.modified }
            },
        ),
    ).let { list ->
        // A smart folder of notes opened lately lists them in the order they were opened.
        val smart = smartOpen
        if (results == null && smart != null && smart.recentlyOpened > 0) list.sortedBy { opened.indexOf(it.id) } else list
    }

    // The user picks where it goes, so a backup survives the app being removed.
    val saveArchive = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri: Uri? ->
        val target = exporting?.first
        exporting = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        busy = "Exporting"
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use {
                    store.exportArchive(listOf(target), it)
                } ?: false
            }
            busy = null
            report = if (ok) "Backup saved" else "Export failed"
        }
    }

    val saveAllArchive = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = "Backing up all notes"
        scope.launch {
            val ids = withContext(Dispatchers.IO) { store.list().map { it.id } }
            val ok = withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use {
                    store.exportArchive(ids, it)
                } ?: false
            }
            busy = null
            report = if (ok) "Backed up ${countNoun(ids.size, "note")}" else "Export failed"
        }
    }

    val saveSelectedArchive = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ids = selectedIds.toList()
        busy = "Exporting selected notes"
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use { store.exportArchive(ids, it) } ?: false
            }
            busy = null
            report = if (ok) "Exported ${countNoun(ids.size, "note")}" else "Export failed"
        }
    }

    val savePdf = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri: Uri? ->
        val target = exporting?.first
        val options = exportPageOptions
        exporting = null
        exportPageOptions = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        busy = "Rendering PDF"
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)?.use {
                    store.exportPdf(target, it, options)
                } ?: false
            }
            busy = null
            report = if (ok) "PDF saved" else "Export failed"
        }
    }

    fun writePng(note: NoteMeta, options: PageExportOptions) {
        busy = "Rendering PNG"
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                store.exportPng(note.id, options) { page, bitmap ->
                    saveToGallery(context, safeFileName(note.title) + "-$page.png", bitmap)
                }
            }
            busy = null
            report = if (ok) "PNG saved to Gallery" else "PNG export failed"
        }
    }
    val addPageTemplate = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    store.addPageTemplate(uriDisplayName(context, uri).substringBeforeLast('.'), input)
                }
            }
            if (added == null) report = "Couldn't add the template image"
            else { templateRevision++; namingTemplate = added }
        }
    }

    // The first page of a PDF, as a page template.
    val addPdfTemplate = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openFileDescriptor(uri, "r") }.getOrNull()?.use { pdf ->
                    store.addPdfPageTemplate(uriDisplayName(context, uri).substringBeforeLast('.'), pdf)
                }
            }
            if (added == null) report = "Couldn't add the PDF page"
            else { templateRevision++; namingTemplate = added }
        }
    }

    val saveMarkdown = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri: Uri? ->
        val target = markdownExportId
        markdownExportId = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                val meta = store.list().firstOrNull { it.id == target }
                context.contentResolver.openOutputStream(uri)?.use {
                    if (meta != null && meta.kind == NoteKind.INK) store.exportInkAsMarkdown(target, meta.title, it)
                    else store.exportMarkdown(target, it)
                } ?: false
            }
            report = if (ok) "Markdown file saved" else "Markdown export failed"
        }
    }

    val openArchive = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = "Restoring"
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                context.contentResolver.openInputStream(uri)?.use { store.importArchive(it) } ?: 0
            }
            busy = null
            revision++
            report = if (added > 0) {
                "Restored ${countNoun(added, "note")}"
            } else {
                "Not a Notesis backup file"
            }
        }
    }

    // Settings travel on their own, small enough to keep anywhere and to
    // carry to another tablet without the notes.
    val saveSettings = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        StudyClock.save()
        scope.launch {
            val count = withContext(Dispatchers.IO) {
                runCatching {
                    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
                    context.contentResolver.openOutputStream(uri)?.use { SettingsBackup.export(context, it, version) }
                }.getOrNull()
            }
            report = if (count != null) "Saved ${countNoun(count, "setting")}" else "Couldn't save settings"
        }
    }
    val openSettings = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        // What the clock holds in memory goes down first, so loading the
        // file over it is not then undone by the clock's next save.
        StudyClock.save()
        scope.launch {
            val count = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { SettingsBackup.import(context, it) }
                }.getOrNull()
            }
            if (count == null) {
                report = "Not a Notesis settings file"
                return@launch
            }
            StudyClock.reload(context)
            KToast.makeText(context, "Loaded ${countNoun(count, "setting")}", android.widget.Toast.LENGTH_SHORT).show()
            // Pens, skin, gestures and the bars all read their settings as
            // the screen is built, so it is built again.
            (context as? android.app.Activity)?.recreate()
        }
    }

    // Pictures for a new note: picked, put in order, then one per page.
    var orderingImages by remember { mutableStateOf<List<Uri>?>(null) }
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        if (uris.isNotEmpty()) orderingImages = uris
    }
    var askingUrl by remember { mutableStateOf(false) }
    orderingImages?.let { uris ->
        ImageOrderDialog(uris, onDismiss = { orderingImages = null }) { ordered ->
            orderingImages = null
            busy = "Making a note from images"
            scope.launch {
                val created = withContext(Dispatchers.IO) {
                    store.createFromImages("Image note", ordered.map { uri -> { context.contentResolver.openInputStream(uri) } })?.let { filedHere(it) }
                }
                busy = null
                revision++
                if (created != null) onOpen(created) else report = "Couldn't read the images"
            }
        }
    }
    if (askingUrl) {
        var address by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askingUrl = false },
            title = { Text("New note from a web page") },
            text = { OutlinedTextField(address, { address = it.trim() }, label = { Text("https://…") }, singleLine = true) },
            confirmButton = { TextButton(enabled = address.contains('.'), onClick = {
                askingUrl = false
                busy = "Reading the web page"
                scope.launch {
                    val page = withContext(Dispatchers.IO) { fetchWebPage(address) }
                    busy = null
                    if (page == null) { report = "Couldn't read the web page"; return@launch }
                    val created = withContext(Dispatchers.IO) {
                        filedHere(store.createMarkdown(page.title.take(80), "# ${page.title}\n\nSource: $address\n\n${page.text}"))
                    }
                    revision++
                    onOpen(created)
                }
            }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { askingUrl = false }) { Text("Cancel") } },
        )
    }

    val pickPdf = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            // Each picked stream is consumed serially off the UI thread. PDFBox
            // is memory hungry, so parsing a batch in parallel would make a
            // large selection less reliable rather than faster.
            val imported = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            store.createFromPdf(uriDisplayName(context, uri), input)?.let { filedHere(it) }
                        }
                    }.getOrNull()
                }
            }
            importing = false
            revision++
            when {
                imported.isEmpty() -> importFailed = true
                uris.size == 1 -> onOpen(imported.first())
                else -> report = "Imported ${countNoun(imported.size, "PDF")}" +
                    if (imported.size < uris.size) " (${uris.size - imported.size} failed)" else ""
            }
        }
    }

    val searchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    // Opened again by hand while the list is scrolled; each round button its own.
    var iconsOpen by remember { mutableStateOf(false) }
    var dialOpen by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchFocused by remember { mutableStateOf(false) }
    val gridState = libraryGrid
    // A recording must not go on counting a scroll that ended with the screen.
    DisposableEffect(Unit) { onDispose { PerfRecorder.homeScrolling = false } }
    // The cards' pictures, decoded into memory a moment after the library
    // settles - the notes in the order they are shown, as many as the cache
    // holds - so a fling draws pictures already in memory rather than starting
    // a decode for every card that comes in. Waits while the list moves.
    LaunchedEffect(notes) {
        delay(LIBRARY_WARM_DELAY_MS)
        val room = FileBitmaps.roomFor(NOTE_CARD_PICTURE_PX)
        val files = notes.asSequence().filter { !it.locked }.mapNotNull { it.thumbnail }.take(room).toList()
        for (file in files) {
            while (gridState.isScrollInProgress) delay(LIBRARY_WARM_DELAY_MS)
            withContext(FileBitmaps.decoder) { FileBitmaps.warm(file, NOTE_CARD_PICTURE_PX) }
        }
    }
    // Told to a performance recording, which sorts its frames by what was going on.
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.isScrollInProgress }.collect { PerfRecorder.homeScrolling = it }
    }
    val libraryTiles = remember { LibraryTiles() }
    // A folder opening: its notes come out of the card that was tapped,
    // going back out of the middle (see [folderZoom]).
    var folderZoomFrom by remember { mutableStateOf<Offset?>(null) }
    val folderZoom = remember { androidx.compose.animation.core.Animatable(1f) }
    val folderMoves = rememberMotionAllowed() && !InteractionGovernor.lightMode
    val shownFolder = remember { arrayOf<String?>(null) }
    LaunchedEffect(folder) {
        val before = shownFolder[0]
        shownFolder[0] = folder
        if (before == null || before == folder) return@LaunchedEffect
        if (!folderMoves) return@LaunchedEffect
        // Back up a level there is no card to come out of: from the middle.
        if (!isInFolder(folder, before)) folderZoomFrom = null
        folderZoom.snapTo(0f)
        ChromeMotion.during { folderZoom.animateTo(1f, MaterialMotion.rawContainer<Float>().paced()) }
        folderZoomFrom = null
    }
    // A note closing goes back into its card: once the grid has placed the
    // cards, the card is where its picture lands, or nowhere if it is off screen.
    LaunchedEffect(Unit) {
        val flight = NoteFlights.current?.takeIf { !it.opening } ?: return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        NoteFlights.landed(flight.noteId, libraryTiles.placed[flight.noteId]?.takeIf { it.isAttached }?.boundsInRoot())
    }
    var edgeSpeed by remember { mutableFloatStateOf(0f) }
    // Where the finger carrying selected notes is, in the grid's coordinates; null when nothing is carried.
    var carrying by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    var gridHeight by remember { mutableIntStateOf(0) }
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val narrowLibrary = LocalConfiguration.current.screenWidthDp < FULL_BAR_MIN_WIDTH_DP
    val librarySide = if (narrowLibrary) Ui.Space.m else Ui.Space.l
    val libraryTitle = when {
        smartOpen != null -> smartOpen!!.name
        tagFilter != null -> "#$tagFilter"
        // Inside a folder in a folder, the way down to it: School › Maths.
        folder.isNotBlank() -> folder.replace("/", " › ")
        else -> "Notes"
    }
    // The header is either open or folded, never left half way: past half
    // the empty stretch at the head of the list it folds, back above it it
    // opens, each in one eased move. The moving value is read only where
    // things are laid out and drawn, so it moves without composing the header.
    val foldPx = with(density) { HOME_FOLD_DISTANCE.toPx() }
    val scrolledPast by remember(foldPx) {
        derivedStateOf { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > foldPx / 2f }
    }
    val unfoldSpec: androidx.compose.animation.core.AnimationSpec<Float> =
        tween(HOME_FOLD_MS, easing = androidx.compose.animation.core.FastOutSlowInEasing)
    val scrollFold = androidx.compose.animation.core.animateFloatAsState(
        if (scrolledPast) 1f else 0f, unfoldSpec, label = "homeFold")
    LaunchedEffect(scrolledPast) { if (!scrolledPast) { iconsOpen = false; searchOpen = false } }
    val homeFocus = androidx.compose.ui.platform.LocalFocusManager.current
    // Opened by hand while scrolled, any expanded header or + menu folds back in as soon as the list moves again.
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.isScrollInProgress }.collect { moving ->
            if (moving && (iconsOpen || searchOpen || searchFocused || dialOpen)) {
                iconsOpen = false
                searchOpen = false
                dialOpen = false
                if (searchFocused) homeFocus.clearFocus()
            }
        }
    }
    val selecting = rememberUpdatedState(selectionMode)
    // Opened by hand, the glass runs a little past where it settles and comes
    // back, as a drop does: a spring that overshoots, where the fold on
    // scrolling stays a plain ease.
    val stretchSpec = Ui.Motion.spring<Float>(dampingRatio = HOME_GLASS_STRETCH_DAMPING)
    val iconsUnfold = androidx.compose.animation.core.animateFloatAsState(
        if (iconsOpen) 1f else 0f, stretchSpec, label = "homeIcons")
    val searchUnfold = androidx.compose.animation.core.animateFloatAsState(
        if (searchOpen || searchFocused) 1f else 0f, stretchSpec, label = "homeSearch")
    val iconsFold = remember(scrollFold) {
        { if (selecting.value) 0f else scrollFold.value * (1f - iconsUnfold.value) }
    }
    val searchFold = remember(scrollFold) {
        { if (selecting.value) 0f else scrollFold.value * (1f - searchUnfold.value) }
    }
    val iconsFolded by remember(iconsFold) { derivedStateOf { iconsFold() > 0.5f } }
    val searchFolded by remember(searchFold) { derivedStateOf { searchFold() > 0.5f } }
    // A finger held at an edge while selecting scrolls the notes along under it.
    LaunchedEffect(edgeSpeed != 0f) {
        while (edgeSpeed != 0f) {
            gridState.scrollBy(edgeSpeed)
            withFrameNanos { }
            libraryTiles.reselect?.invoke()
        }
    }
    fun focusSearch() {
        searchOpen = true
        runCatching { searchFocus.requestFocus() }
    }
    // The clock floats over the library too, on the same surface as its bars.
    Box(Modifier.fillMaxSize()) {
    // The bars over the library look through it: recorded only while a glass look is on and can be drawn
    // through, never in battery saver, where the panes go solid.
    val homeSkin = LocalSkin.current
    val homeLook = LocalSkinSettings.current
    val homeBackdrop = rememberBackdrop(active = homeSkin == Skin.GLASSMORPHISM && BACKDROP_DRAWABLE &&
        (homeLook.blur > 0.1f || homeLook.vibrancy > 0.01f) && !InteractionGovernor.observedPowerSave)
    val homeLiquid = if (homeSkin.isRefractive && BACKDROP_DRAWABLE && !InteractionGovernor.observedPowerSave) rememberLiquidGlassBackdrop() else null
    var homeLayerOrigin by remember { mutableStateOf(Offset.Zero) }
    val homePopupBackdrop = remember(homeLiquid) { homeLiquid?.let { GlassPopupBackdrop(it) { homeLayerOrigin } } }
    CompositionLocalProvider(
        LocalBackdrop provides homeBackdrop,
        LocalLiquidGlassBackdrop provides if (homeSkin.isRefractive) homePopupBackdrop else null,
        LocalGlassPopupBackdrop provides if (homeSkin == Skin.LIQUID_GLASS) homePopupBackdrop else null,
    ) {
    Scaffold(
        // Under the header too, the library's own ground colour, not the theme's.
        containerColor = homeColor?.let { Color(it) } ?: homeLookTop() ?: MaterialTheme.colorScheme.background,
        // Ctrl+N a note, Ctrl+Shift+N a folder, Ctrl+F the search box.
        modifier = Modifier.onPreviewKeyEvent { event ->
            val native = event.nativeKeyEvent
            if (native.action != android.view.KeyEvent.ACTION_DOWN || !(native.isCtrlPressed || native.isMetaPressed)) {
                return@onPreviewKeyEvent false
            }
            when (native.keyCode) {
                android.view.KeyEvent.KEYCODE_N -> { if (native.isShiftPressed) creatingFolder = true else naming = true; true }
                android.view.KeyEvent.KEYCODE_F -> { focusSearch(); true }
                else -> false
            }
        },
        topBar = {
            // One header, of the same height at every scroll, so the list's
            // padding never changes under it and nothing jumps. At the top the
            // title, the buttons and the search lie open over a clear page. As
            // the list goes up under them the title fades, the buttons are drawn
            // one by one into the settings button - which itself never moves or
            // changes - and the field narrows to a round button under it, each
            // by exactly how far the list has gone. A tap on either round button
            // opens its own part again; a second tap folds it back.
            var homeMore by remember { mutableStateOf(false) }
            val fade = homeColor?.let { Color(it) } ?: homeLookTop() ?: MaterialTheme.colorScheme.surface
            val capsule = RoundedCornerShape(50)
            val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
            val button = LIBRARY_SEARCH_HEIGHT
            // No layer switched on as the grid starts to move: that was a
            // header-sized texture allocated and filled on the first frame of
            // every scroll.
            Box(Modifier.fillMaxWidth()) {
                // A quarter of the header's height of fade at the very top, over the status bar.
                Box(Modifier.matchParentSize()) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(0.25f).graphicsLayer { alpha = scrollFold.value }
                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(fade.copy(alpha = 0.94f), fade.copy(alpha = 0.6f), fade.copy(alpha = 0f)))))
                }
                Column(
                    Modifier.windowInsetsPadding(TopAppBarDefaults.windowInsets).fillMaxWidth()
                        .padding(start = librarySide, end = librarySide, top = Ui.Space.xs, bottom = Ui.Space.s),
                ) {
                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides button) {
                    Row(Modifier.fillMaxWidth().height(HOME_BAR_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
                        // Only inside a folder: at the top level there is nowhere
                        // to go back to, and an arrow that does nothing is a lie.
                        if ((folder.isNotBlank() || smartOpen != null) && !selectionMode) {
                            Box(Modifier.size(button), contentAlignment = Alignment.Center) {
                                Box(Modifier.matchParentSize().skinMaterial(CircleShape))
                                LiveIconButton(onClick = { if (smartOpen != null) smartOpen = null else folder = folderParent(folder) }) {
                                    Icon(Reicons.ArrowBack, contentDescription = "Back")
                                }
                            }
                            Spacer(Modifier.width(Ui.Space.s))
                        }
                        LibraryLargeTitle(
                            title = libraryTitle,
                            subtitle = if (selectionMode) "${selectedCount} selected" else countNoun(shown.size, "note"),
                            modifier = Modifier.weight(1f).graphicsLayer {
                                alpha = if (selecting.value) 1f else (1f - scrollFold.value * 2f).coerceIn(0f, 1f)
                            },
                        )
                        Box(Modifier.height(button)) {
                            // The bar's glass, always under the buttons, gathering round
                            // them as they fold and spreading as they open: past its
                            // width it thins a little, as a drop pulled long does.
                            Box(Modifier.matchParentSize().graphicsLayer { scaleY = glassSquash(iconsFold()) }
                                .skinMaterial(capsule))
                            Row(Modifier.height(button), verticalAlignment = Alignment.CenterVertically) {
                                Row(
                                    Modifier.foldTowardsEnd(iconsFold)
                                        .graphicsLayer { alpha = (1f - iconsFold() * 1.4f).coerceIn(0f, 1f) }
                                        .padding(start = Ui.Space.xs),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (selectionMode) {
                                        TextButton(onClick = { clearSelection() }) { Text("Done", maxLines = 1) }
                                    } else {
                                        LiveIconButton(onClick = { selectionMode = true }) {
                                            Icon(Reicons.CheckBox, contentDescription = "Select")
                                        }
                                        Box {
                                            LiveIconButton(onClick = { sortMenu = true }) {
                                                Icon(LibraryIcons.Sort, contentDescription = "Sort")
                                            }
                                            GlassMenu(sortMenu, onDismissRequest = { sortMenu = false }) {
                                                listOf(
                                                    LIBRARY_SORT_MODIFIED to "Last modified",
                                                    LIBRARY_SORT_TITLE to "Name",
                                                    LIBRARY_SORT_PAGES to "Most pages",
                                                ).forEach { (mode, label) ->
                                                    GlassMenuItem(
                                                        text = { Text(label) },
                                                        leadingIcon = if (librarySort == mode) {
                                                            { Icon(Reicons.Check, contentDescription = null) }
                                                        } else null,
                                                        onClick = {
                                                            librarySort = mode
                                                            homeStore.librarySort = mode
                                                            sortMenu = false
                                                        },
                                                    )
                                                }
                                            }
                                        }
                                        // A phone keeps the bar to what is used most; the rest is in the menu.
                                        if (!narrowLibrary) {
                                            LiveIconButton(onClick = { creatingFolder = true }) {
                                                Icon(Reicons.Folder, contentDescription = "New folder")
                                            }
                                            ToolsMenuButton()
                                            AppIconButton(
                                                onClick = { Onboarding.tutorialOpen = true },
                                                icon = AppIcons.tutorial,
                                                contentDescription = "Tutorial",
                                                modifier = Modifier.coachTarget(coachTargets, CoachTarget.TUTORIAL),
                                            )
                                        }
                                    }
                                }
                                // The one button that stays: settings and everything
                                // used now and then at the top; scrolled, it opens and
                                // folds the buttons beside it, and a long press still
                                // opens the menu.
                                Box(
                                    Modifier.size(button).coachTarget(coachTargets, CoachTarget.HELP)
                                        .coachTarget(coachTargets, CoachTarget.LOOK)
                                        .clip(CircleShape)
                                        .combinedClickable(
                                            onClick = {
                                                // Scrolled, the first tap opens the buttons folded
                                                // into it and the next opens the menu: toggling the
                                                // buttons alone left the menu out of reach but for
                                                // a long press. Scrolling folds them again.
                                                when {
                                                    selectionMode || !scrolledPast || iconsOpen -> homeMore = true
                                                    else -> iconsOpen = true
                                                }
                                            },
                                            onLongClick = { homeMore = true },
                                            onClickLabel = if (iconsFolded) L10n.tr("Show the library's buttons") else null,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Reicons.Tune, contentDescription = "Settings and more")
                                    GlassMenu(homeMore, onDismissRequest = { homeMore = false }) {
                                        GlassMenuItem(
                                            text = { Text("Appearance") },
                                            leadingIcon = { Icon(Reicons.Palette, contentDescription = null) },
                                            onClick = { homeMore = false; onSettings() },
                                        )
                                        GlassMenuItem(
                                            text = { Text("Unified search") },
                                            leadingIcon = { Icon(AppIcons.search, contentDescription = null) },
                                            onClick = { homeMore = false; libraryHubTab = LibraryHubTab.SEARCH },
                                        )
                                        GlassMenuItem(
                                            text = { Text("Template gallery") },
                                            leadingIcon = { Icon(AppIcons.note, contentDescription = null) },
                                            onClick = { homeMore = false; libraryHubTab = LibraryHubTab.TEMPLATES },
                                        )
                                        if (AppExperience.isExpert) {
                                            GlassMenuItem(
                                                text = { Text("Terminal") },
                                                leadingIcon = { Icon(AppIcons.terminal, contentDescription = null) },
                                                onClick = { homeMore = false; TerminalSession.show() },
                                            )
                                            GlassMenuItem(
                                                text = { Text("Ask an agent") },
                                                leadingIcon = { Icon(AppIcons.ai, contentDescription = null) },
                                                onClick = { homeMore = false; AgentChat.show(context) },
                                            )
                                            GlassMenuItem(
                                                text = { Text("Agent connection") },
                                                leadingIcon = { Icon(AppIcons.ai, contentDescription = null) },
                                                onClick = { homeMore = false; AgentPanelState.open = true },
                                            )
                                            GlassMenuItem(
                                                text = { Text("Note graph") },
                                                leadingIcon = { Icon(Reicons.Category, contentDescription = null) },
                                                onClick = { homeMore = false; libraryHubTab = LibraryHubTab.GRAPH },
                                            )
                                            GlassMenuItem(
                                                text = { Text("Decisions") },
                                                leadingIcon = { Icon(Reicons.CheckBox, contentDescription = null) },
                                                onClick = { homeMore = false; libraryHubTab = LibraryHubTab.DECISIONS },
                                            )
                                            GlassMenuItem(
                                                text = { Text("Plugins & rules") },
                                                leadingIcon = { Icon(AppIcons.tools, contentDescription = null) },
                                                onClick = { homeMore = false; libraryHubTab = LibraryHubTab.AUTOMATIONS },
                                            )
                                        }
                                        if (AppExperience.buildCodeActive) {
                                            GlassMenuItem(
                                                text = { Text(if (AppExperience.isExpert) "Switch to Easy mode" else "Switch to Expert mode") },
                                                leadingIcon = { Icon(Reicons.Tune, contentDescription = null) },
                                                onClick = {
                                                    homeMore = false
                                                    AppExperience.setExpertMode(context, !AppExperience.isExpert)
                                                },
                                            )
                                        }
                                        if (narrowLibrary) {
                                            GlassMenuItem(
                                                text = { Text("New folder") },
                                                leadingIcon = { Icon(Reicons.Folder, contentDescription = null) },
                                                onClick = { homeMore = false; creatingFolder = true },
                                            )
                                            GlassMenuItem(
                                                text = { Text("Tools") },
                                                leadingIcon = { Icon(AppIcons.tools, contentDescription = null) },
                                                onClick = { homeMore = false; Planner.show(Planner.lastPanel) },
                                            )
                                            GlassMenuItem(
                                                text = { Text("Tutorial") },
                                                leadingIcon = { Icon(AppIcons.tutorial, contentDescription = null) },
                                                onClick = { homeMore = false; Onboarding.tutorialOpen = true },
                                            )
                                        }
                                        if (folder.isBlank()) GlassMenuItem(
                                            text = { Text("New smart folder") },
                                            leadingIcon = { Icon(Reicons.Folder, contentDescription = null) },
                                            onClick = { homeMore = false; creatingSmart = true },
                                        )
                                        if (folder.isNotBlank()) {
                                            GlassMenuItem(text = { Text("Rename folder") }, onClick = {
                                                homeMore = false; renamingFolder = true
                                            })
                                            GlassMenuItem(text = { Text("Delete folder") }, onClick = {
                                                homeMore = false; deletingFolder = true
                                            })
                                        }
                                        GlassMenuItem(
                                            text = { Text("Trash") },
                                            leadingIcon = { Icon(Reicons.Delete, contentDescription = null) },
                                            onClick = { homeMore = false; showTrash = true },
                                        )
                                        GlassMenuItem(
                                            text = { Text("Library background") },
                                            leadingIcon = { Icon(Reicons.Image, contentDescription = null) },
                                            onClick = { homeMore = false; showHomeBackground = true },
                                        )
                                        GlassMenuItem(
                                            text = { Text("About · Help") },
                                            leadingIcon = { Icon(Reicons.BugReport, contentDescription = null) },
                                            onClick = { homeMore = false; showHelp = true },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                    Spacer(Modifier.height(HOME_ROW_GAP))
                    LibrarySearchMorph(
                        query = query,
                        onQuery = { query = it },
                        fold = searchFold,
                        onIcon = {
                            when {
                                searchFolded -> {
                                    searchOpen = true
                                    runCatching { searchFocus.requestFocus() }
                                }
                                !selectionMode && scrolledPast -> {
                                    searchOpen = false
                                    focusManager.clearFocus()
                                }
                                else -> runCatching { searchFocus.requestFocus() }
                            }
                        },
                        onFocus = { searchFocused = it },
                        focusRequester = searchFocus,
                        modifier = Modifier.coachTarget(coachTargets, CoachTarget.SEARCH),
                    )
                }
            }
        },
        floatingActionButtonPosition = if (isPhone) androidx.compose.material3.FabPosition.Center else androidx.compose.material3.FabPosition.End,
        floatingActionButton = {
            // Out of the way of the selection's own bar while selecting.
            if (!selectionMode) {
                Box(
                    Modifier
                        .coachTarget(coachTargets, CoachTarget.NEW_NOTE)
                        .onGloballyPositioned { if (it.isAttached) newNoteButton[0] = it.boundsInRoot() },
                ) {
                    NewNoteDial(
                        open = dialOpen,
                        onOpenChange = { dialOpen = it },
                        phoneBar = if (isPhone) {
                            {
                                PhoneHomeBottomBar(
                                    onNewNote = { dialOpen = false; naming = true },
                                    onTemplates = { dialOpen = false; libraryHubTab = LibraryHubTab.TEMPLATES },
                                    onSettings = { dialOpen = false; onSettings() },
                                    onSearch = { dialOpen = false; libraryHubTab = LibraryHubTab.SEARCH },
                                    menuOpen = dialOpen,
                                    onMenu = { dialOpen = !dialOpen },
                                )
                            }
                        } else null,
                        options = listOf(
                            DialOption("New note", Reicons.Edit) { naming = true },
                            DialOption("New note from images", Reicons.AddPhotoAlternate) {
                                pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            DialOption("Import PDF", Reicons.PictureAsPdf) {
                                pickPdf.launch(arrayOf("application/pdf"))
                            },
                            DialOption("Import Markdown", Reicons.Description) {
                                importMarkdown.launch(arrayOf("text/markdown", "text/plain", "application/octet-stream"))
                            },
                            DialOption("New note from web page", Reicons.Language) { askingUrl = true },
                            DialOption("Open document · Drive · OneDrive", Reicons.FolderOpen) {
                                openDocument.launch(SUPPORTED_DOCUMENT_MIME_TYPES)
                            },
                            DialOption("Markdown folder (vault)", Reicons.FolderOpen) { onOpenVault() },
                        ),
                        backupOptions = listOf(
                            DialOption("Back up all notes", Reicons.Archive) { saveAllArchive.launch("Notesis-backup") },
                            DialOption("Automatic backup…", Reicons.Archive) { autoBackupOpen = true },
                            DialOption("Restore from backup", Reicons.Restore) { openArchive.launch(arrayOf("*/*")) },
                            DialOption("Save settings", Reicons.Tune) { saveSettings.launch("Notesis-settings.json") },
                            DialOption("Load settings", Reicons.Restore) { openSettings.launch(arrayOf("*/*")) },
                        ),
                    )
                }
            }
        },
    ) { padding ->
        // Nothing inside the recording may sample it; see NoBackdrop.
        CompositionLocalProvider(LocalBackdrop provides NoBackdrop, LocalLiquidGlassBackdrop provides null) {
        Box(
            Modifier
                .fillMaxSize()
                // A layer of its own, so a redraw of the bars over it is not a redraw of the list.
                .graphicsLayer()
                .recordBackdrop(homeBackdrop, paused = { ChromeMotion.busy })
                .onGloballyPositioned { homeLayerOrigin = it.positionOnScreen() }
                .then(
                    if (homeLiquid != null) {
                        // Keep live reflections aligned with scrolling cards; cadence pacing inside
                        // captureLiquidGlassBackdrop keeps GPU load cool without freezing the glass.
                        Modifier.captureLiquidGlassBackdrop(homeLiquid, paused = { ChromeMotion.busy })
                    } else Modifier,
                ),
        ) {
        val ground = homeLookColors()?.takeIf { homeColor == null }
        Box(
            Modifier
                .matchParentSize()
                // Opaque, so the frost replaces the page rather than adding to it.
                .background(homeColor?.let { Color(it) } ?: MaterialTheme.colorScheme.surface)
                // A look draws its own ground, unless a colour of the user's own replaces it.
                .then(ground?.let { look -> Modifier.drawBehind { look.drawGround(this) } } ?: Modifier),
        ) {
            HomeBackground(homePhoto)
        }
        val smartHere = results == null && folder.isBlank() && smartOpen == null && tagFilter == null &&
            smartFolders.isNotEmpty() && libraryFilter.let { it == LIBRARY_ALL || it == LIBRARY_FOLDERS }
        val emptyHere = shown.isEmpty() && (results != null || smartOpen != null || (subfolders.isEmpty() && !smartHere) ||
            libraryFilter == LIBRARY_NOTES || libraryFilter == LIBRARY_MARKDOWN)
        val foldersHere = results == null && smartOpen == null && (subfolders.isNotEmpty() || smartHere) && tagFilter == null &&
            libraryFilter.let { it == LIBRARY_ALL || it == LIBRARY_FOLDERS }
        val showFolders = foldersHere && !foldersHidden
        val inkShown = if (libraryFilter == LIBRARY_ALL || libraryFilter == LIBRARY_NOTES)
            shown.filter { it.kind != NoteKind.MARKDOWN } else emptyList()
        val mdShown = if (libraryFilter == LIBRARY_ALL || libraryFilter == LIBRARY_MARKDOWN)
            shown.filter { it.kind == NoteKind.MARKDOWN } else emptyList()
        val visibleNotes = (if (notesHidden) emptyList() else inkShown) + (if (markdownHidden) emptyList() else mdShown)
        val side = librarySide
        val homeCandidate = DesignChoices.of(DesignArea.HOME)
        val fresh = homeCandidate == DesignVariant.FRESH
        val board = remember(notes, opened) { boardNotes(notes, opened, NoteMeta::id, NoteMeta::modified) }
        LazyVerticalGrid(
            state = gridState,
            // The library stops at its ends: no stretch, no bounce, as asked.
            overscrollEffect = null,
            // Two notes across even on a small phone: at the tablet's width a
            // 360 dp screen had room for one, as wide as the screen.
            // The drawn candidates (see [DesignChoices]): B lists in wide cards, D lays big covers out.
            columns = GridCells.Adaptive(minSize = when (homeCandidate) {
                DesignVariant.B -> 300.dp
                DesignVariant.D -> 228.dp
                DesignVariant.FRESH -> if (narrowLibrary) 156.dp else 196.dp
                else -> if (narrowLibrary) 148.dp else 176.dp
            }),
            // The bar's height is padding inside the list rather than
            // around it, so the notes scroll under the glass instead of
            // stopping politely below it with nothing to frost.
            contentPadding = PaddingValues(
                start = side,
                end = side,
                // Less the empty stretch at the head, so the first row starts
                // just under the header as before.
                top = (padding.calculateTopPadding() - HOME_FOLD_DISTANCE - Ui.Space.m).coerceAtLeast(0.dp),
                // Clear of the + button, so the last row can be scrolled out from under it.
                bottom = padding.calculateBottomPadding() + 96.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(Ui.Space.m),
            verticalArrangement = Arrangement.spacedBy(if (fresh) Ui.Space.l else Ui.Space.m),
            // No motion blur on the library: a blur over the whole grid is the
            // whole screen drawn offscreen and blurred on every frame of a fling.
            modifier = Modifier.fillMaxSize().folderZoom(folderZoom, { folderZoomFrom }, { libraryTiles.origin }).dragToSelect(
                tiles = libraryTiles,
                order = { (if (showFolders) subfolders.map(::folderKey) else emptyList()) + visibleNotes.map { it.id } },
                selection = { selectionKeys() },
                onSelection = ::setSelection,
                onHold = {
                    if (!selectionMode) selectionMode = true
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                },
                edgeTop = { with(density) { padding.calculateTopPadding().toPx() } },
                edgeBottom = { gridHeight.toFloat() },
                onEdge = { edgeSpeed = it },
                onDropOnFolder = { ids, path ->
                    ids.forEach { store.setFolder(it, path) }
                    selectedIds.removeAll(ids)
                    if (selectedIds.isEmpty() && selectedFolders.isEmpty()) clearSelection()
                    revision++
                    report = "Moved to ${folderLeaf(path)}"
                },
                onCarry = { carrying = it },
            ).onSizeChanged { gridHeight = it.height },
        ) {
            // The stretch the header folds over; see scrollFold.
            item(key = "fold", span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.fillMaxWidth().height(HOME_FOLD_DISTANCE))
            }
            // Tags cut across folders, so picking one shows every note that carries it.
            if (results == null && allTags.isNotEmpty()) {
                item(key = "tags", span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        allTags.forEach { tag ->
                            FilterChip(
                                selected = tagFilter == tag,
                                onClick = { tagFilter = if (tagFilter == tag) null else tag },
                                label = { Text("#$tag") },
                                modifier = Modifier.padding(end = Ui.Space.s),
                            )
                        }
                    }
                }
            }
            // The new design: what was being written, before anything else.
            if (fresh && results == null && folder.isBlank() && smartOpen == null &&
                tagFilter == null && !selectionMode && libraryFilter == LIBRARY_ALL && board.isNotEmpty()) {
                item(key = "board", span = { GridItemSpan(maxLineSpan) }, contentType = "board") {
                    ContinueBoard(board, remember(board) { System.currentTimeMillis() }, homeStore::lastPage,
                        onOpen = { note, page ->
                            NoteFlights.tapped(note.id, page,
                                if (note.locked) null else FileBitmaps.newestCached(note.thumbnail, NOTE_CARD_PICTURE_PX))
                            onOpen(note)
                        }, modifier = itemMotion())
                }
            }
            // Folders sit above the notes rather than among them: they
            // are a place, not another note.
            if (foldersHere) {
                item(key = "folders-heading", span = { GridItemSpan(maxLineSpan) }) {
                    LibrarySectionToggle("Folders", subfolders.size + (if (smartHere) smartFolders.size else 0),
                        expanded = !foldersHidden) {
                        foldersHidden = !foldersHidden
                        homeStore.foldersHidden = foldersHidden
                    }
                }
            }
            if (showFolders) {
                items(subfolders, key = { folderKey(it) }, contentType = { "folder" }) { name ->
                    val look = remember(name, folderLooks) { homeStore.folderLook(context, name) }
                    FolderTile(
                        name = folderLeaf(name),
                        low = fresh,
                        count = folderCounts[name] ?: 0,
                        tint = look.color,
                        thumbnail = look.thumbnail,
                        onThumbnail = { pickingFolderThumb = name; pickFolderThumb.launch("image/*") },
                        onClearThumbnail = { homeStore.clearFolderThumbnail(context, name); folderLooks++ },
                        onColour = { colouringFolder = name },
                        selected = name in selectedFolders,
                        selectionMode = selectionMode,
                        onOpen = {
                            if (selectionMode) {
                                if (name in selectedFolders) selectedFolders.remove(name) else selectedFolders.add(name)
                            } else {
                                // The folder's contents open out of its card (Todo.md, A2).
                                folderZoomFrom = libraryTiles.placed[folderKey(name)]?.takeIf { it.isAttached }?.boundsInRoot()?.center
                                folder = name
                            }
                        },
                        onRename = { menuFolder = name; renamingFolder = true },
                        onDelete = { menuFolder = name; deletingFolder = true },
                        modifier = Modifier.then(itemMotion()).libraryTile(libraryTiles, folderKey(name)),
                    )
                }
                if (smartHere) items(smartFolders, key = { "smart:${it.id}" }, contentType = { "folder" }) { smart ->
                    val now = remember(notes) { System.currentTimeMillis() }
                    FolderTile(
                        name = "✦ " + smart.name,
                        count = remember(notes, smart) { notes.count { smart.matches(it, now, opened) } },
                        tint = SMART_FOLDER_TINT,
                        subtitle = "Smart folder",
                        low = fresh,
                        selected = false,
                        selectionMode = false,
                        onOpen = { if (!selectionMode) smartOpen = smart },
                        onRename = { editingSmart = smart },
                        onDelete = { SmartFolders.remove(context, smart.id); smartFolders = SmartFolders.load(context) },
                    )
                }
            }
            // Where in each note the text was found; opening one goes
            // straight to that page.
            // The vault's files found by name or folder, beside the notes found.
            val vaultFound = if (results == null || homeVault == null) emptyList()
                else (vaultFiles ?: homeVault.lastListed()).orEmpty().filter {
                    it.name.contains(query.trim(), ignoreCase = true) || it.path.contains(query.trim(), ignoreCase = true)
                }.take(HOME_VAULT_SEARCH)
            if (vaultFound.isNotEmpty()) {
                item(key = "vault-found-heading", span = { GridItemSpan(maxLineSpan) }) { LibrarySection("In the vault") }
                vaultFound.forEach { file ->
                    item(key = "vault-found:${file.uri}", span = { GridItemSpan((maxLineSpan / 2).coerceAtLeast(1)) }) {
                        VaultFileRow(file, onOpen = { homeVault?.let { onOpenVaultFile(it.tree, file) } })
                    }
                }
            }
            if (results != null && pageHits.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    LibrarySection("Matches in pages")
                }
                shown.forEach { note ->
                    pageHits[note.id]?.take(MAX_HITS_PER_NOTE)?.forEach { hit ->
                        item(key = "hit:${note.id}:${hit.pageId}", span = { GridItemSpan(maxLineSpan) }) {
                            SearchHitRow(note, hit) {
                                homeStore.setLastPage(note.id, hit.pageIndex)
                                onOpen(note)
                            }
                        }
                    }
                }
            }
            if (emptyHere) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                Box(Modifier.fillMaxWidth().padding(top = Ui.Space.xl), contentAlignment = Alignment.Center) {
                    // What is missing, and the one thing to do about it.
                    Column(
                        Modifier.widthIn(max = 420.dp).padding(Ui.Space.l),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Ui.Space.s),
                    ) {
                        // An empty library draws a line of writing once, as a pen
                        // would (Todo.md, A9); a search or a folder keeps its mark.
                        if (query.isBlank() && folder.isBlank()) EmptyLibraryStroke(Modifier.size(width = 160.dp, height = 64.dp))
                        else Icon(
                            if (query.isNotBlank()) Reicons.Search else Reicons.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp),
                        )
                        Text(
                            when {
                                query.isNotBlank() -> "No results for \"$query\""
                                folder.isNotBlank() -> "This folder is empty"
                                else -> "No notes yet"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            when {
                                query.isNotBlank() -> "Try other words, or fewer of them."
                                folder.isNotBlank() -> "Move a note here from its menu, or start a new one."
                                else -> "Start a blank note, or bring in a PDF, pictures or a web page with the + button."
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        if (query.isBlank()) Button(onClick = { naming = true },
                            modifier = Modifier.padding(top = Ui.Space.s).heightIn(min = 48.dp)) { Text("New note") }
                    }
                }
            }

            // [shelf]: a second card of a note already in the list, on the
            // continue-writing shelf; it has its own key and is not a tile
            // that drag-to-select counts.
            fun noteItems(list: List<NoteMeta>, shelf: Boolean = false) = items(list, key = { if (shelf) "shelf:" + it.id else it.id }, contentType = { it.kind }) { note ->
                // The guide's card is where the welcome folds into, and what its first mark points at.
                Box((if (note.title == GuideNote.TITLE && !shelf) Modifier.coachTarget(coachTargets, CoachTarget.GUIDE) else Modifier)
                    .then(itemMotion())
                    .then(if (shelf) Modifier else Modifier.libraryTile(libraryTiles, note.id))) {
                NoteCard(
                    note = note,
                    bare = fresh,
                    selected = note.id in selectedIds,
                    selectionMode = selectionMode,
                    hasCustomThumbnail = note.thumbnail?.name == NoteStore.CUSTOM_THUMB,
                    markdownSource = if (note.kind == NoteKind.MARKDOWN) {
                        { store.markdownCardText(note.id) }
                    } else null,
                    onOpen = {
                        if (selectionMode) {
                            if (note.id in selectedIds) selectedIds.remove(note.id)
                            else selectedIds.add(note.id)
                        } else {
                            // Where the note will come out of: this card and its picture.
                            NoteFlights.tapped(note.id,
                                libraryTiles.placed[note.id]?.takeIf { it.isAttached }?.boundsInRoot(),
                                if (note.locked) null else FileBitmaps.newestCached(note.thumbnail, NOTE_CARD_PICTURE_PX))
                            onOpen(note)
                        }
                    },
                    // Straight to the Trash, with a way back on the notice: a
                    // question before something that can be undone was a step
                    // in the way every time (Todo.md, C2).
                    onDelete = {
                        store.moveToTrash(note.id)
                        revision++
                        Notices.show("Moved to Trash", "Undo", onAction = { store.restoreFromTrash(note.id); revision++ })
                    },
                    onPickThumbnail = {
                        thumbnailFor = note
                        pickThumbnail.launch("image/*")
                    },
                    onClearThumbnail = {
                        store.clearThumbnail(note.id)
                        revision++
                    },
                    onExport = {
                        exporting = note.id to false
                        saveArchive.launch(safeFileName(note.title))
                    },
                    onExportPdf = {
                        exportDialogFor = note
                    },
                    // A Markdown note as it is; a handwritten one as the text read off its pages.
                    onExportMarkdown = if (note.locked) null else {
                        {
                            markdownExportId = note.id
                            saveMarkdown.launch(safeFileName(note.title) + ".md")
                        }
                    },
                    onFile = { filing = note },
                    onToggleFavorite = {
                        store.setFavorite(note.id, !note.favorite)
                        revision++
                    },
                    onRename = { renamingNote = note },
                    onTags = { taggingNote = note },
                    onMoveFavorite = if (note.favorite) { delta ->
                        val pinned = shown.filter { it.favorite }
                        val at = pinned.indexOfFirst { it.id == note.id }
                        val to = (at + delta).coerceIn(pinned.indices)
                        if (at >= 0 && to != at) {
                            store.setFavoriteOrder(pinned.toMutableList().apply { add(to, removeAt(at)) }.map { it.id })
                            revision++
                        }
                    } else null,
                    onLabel = { labelingNote = note },
                    onHistory = if (note.kind == NoteKind.MARKDOWN) null else ({ historyNote = note }),
                    onSaveBack = if (note.locked || PdfOrigins.of(context, note.id) == null) null else ({
                        busy = "Rendering PDF"
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { PdfOrigins.saveBack(context, store, note.id) }
                            busy = null
                            report = if (ok) "Saved into the original PDF" else "Couldn't write the original file. Use Export as PDF instead"
                        }
                    }),
                    onLock = {
                        // Locking with a password already set needs nothing more; the rest asks first.
                        if (!note.locked && noteLock?.hasPassword == true) {
                            store.setLocked(note.id, true)
                            revision++
                        } else lockingNote = note
                    },
                )
                }
            }
            // Candidate A: the notes opened last, on a shelf of their own above the rest.
            if (homeCandidate == DesignVariant.A && results == null && folder.isBlank() && smartOpen == null &&
                tagFilter == null && !selectionMode) {
                val byId = notes.associateBy { it.id }
                val shelf = opened.mapNotNull { byId[it] }.take(HOME_SHELF)
                if (shelf.isNotEmpty()) {
                    item(key = "shelf-heading", span = { GridItemSpan(maxLineSpan) }) { LibrarySection("Continue writing") }
                    noteItems(shelf, shelf = true)
                }
            }
            // Handwritten notes, then Markdown, each under a heading that folds it away.
            if (inkShown.isNotEmpty()) {
                item(key = "notes-heading", span = { GridItemSpan(maxLineSpan) }) {
                    LibrarySectionToggle("Notes", inkShown.size, expanded = !notesHidden) {
                        notesHidden = !notesHidden
                        homeStore.notesSectionHidden = notesHidden
                    }
                }
                // Candidate C: newest first under the day they were last changed.
                if (!notesHidden && homeCandidate == DesignVariant.C && librarySort == LIBRARY_SORT_MODIFIED) {
                    val now = System.currentTimeMillis()
                    inkShown.groupBy { if (it.favorite) -1 else timeBucket(it.modified, now) }.toSortedMap().forEach { (bucket, group) ->
                        item(key = "when:$bucket", span = { GridItemSpan(maxLineSpan) }) {
                            LibrarySection(if (bucket < 0) "Favourites" else TIME_BUCKETS[bucket])
                        }
                        noteItems(group)
                    }
                } else if (!notesHidden) noteItems(inkShown)
            }
            // Markdown notes are cards like the rest, and under them the vault -
            // the folder of .md files kept outside the app - folds away on its own.
            val vaultHere = results == null && folder.isBlank() && tagFilter == null &&
                (libraryFilter == LIBRARY_ALL || libraryFilter == LIBRARY_MARKDOWN)
            if (mdShown.isNotEmpty() || vaultHere) {
                item(key = "markdown-heading", span = { GridItemSpan(maxLineSpan) }) {
                    LibrarySectionToggle("Markdown", mdShown.size, expanded = !markdownHidden) {
                        markdownHidden = !markdownHidden
                        homeStore.markdownSectionHidden = markdownHidden
                    }
                }
                if (!markdownHidden) {
                    noteItems(mdShown)
                    if (vaultHere) {
                        item(key = "vault-heading", span = { GridItemSpan(maxLineSpan) }) {
                            LibrarySectionToggle(
                                if (homeVault != null) "Vault · ${homeVault.label}" else "Vault",
                                vaultFiles?.size ?: 0,
                                expanded = !vaultHidden,
                                modifier = Modifier.padding(start = Ui.Space.m),
                            ) {
                                vaultHidden = !vaultHidden
                                homeStore.vaultSectionHidden = vaultHidden
                            }
                        }
                        if (!vaultHidden) {
                            if (homeVault != null) item(key = "vault-view", span = { GridItemSpan(maxLineSpan) }) {
                                Row(Modifier.padding(start = Ui.Space.m)) {
                                    SettingsChoiceChip(selected = !vaultByFolder, label = "Newest",
                                        onClick = { vaultByFolder = false; homeStore.vaultByFolder = false },
                                        modifier = Modifier.padding(end = Ui.Space.s))
                                    SettingsChoiceChip(selected = vaultByFolder, label = "By folder",
                                        onClick = { vaultByFolder = true; homeStore.vaultByFolder = true })
                                }
                            }
                            if (vaultByFolder) {
                                // Every file, under the folder it is in, as the vault has them.
                                vaultFiles.orEmpty().groupBy { it.path.substringBeforeLast('/', "") }.toSortedMap()
                                    .forEach { (dir, files) ->
                                        item(key = "vault-dir:$dir", span = { GridItemSpan(maxLineSpan) }) {
                                            Row(Modifier.padding(start = Ui.Space.m, top = Ui.Space.s),
                                                verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Reicons.Folder, contentDescription = null, modifier = Modifier.size(18.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Spacer(Modifier.width(Ui.Space.xs))
                                                Text(if (dir.isEmpty()) homeVault?.label ?: "Vault" else dir.replace("/", " › "),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        files.sortedBy { it.name.lowercase() }.forEach { file ->
                                            item(key = "vault:${file.uri}", span = { GridItemSpan((maxLineSpan / 2).coerceAtLeast(1)) }) {
                                                VaultFileRow(file, onOpen = { homeVault?.let { onOpenVaultFile(it.tree, file) } })
                                            }
                                        }
                                    }
                            } else vaultFiles.orEmpty().take(HOME_VAULT_FILES).forEach { file ->
                                item(key = "vault:${file.uri}", span = { GridItemSpan((maxLineSpan / 2).coerceAtLeast(1)) }) {
                                    VaultFileRow(file, onOpen = { homeVault?.let { onOpenVaultFile(it.tree, file) } })
                                }
                            }
                            item(key = "vault-open", span = { GridItemSpan(maxLineSpan) }) {
                                TextButton(onClick = onOpenVault, modifier = Modifier.padding(start = Ui.Space.s)) {
                                    Icon(Reicons.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(Ui.Space.xs))
                                    Text(when {
                                        homeVault == null -> "Choose a folder of Markdown files"
                                        (vaultFiles?.size ?: 0) > HOME_VAULT_FILES -> "Open the vault for all ${vaultFiles?.size} files"
                                        else -> "Open the vault"
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }

        // What is being carried to a folder, under the finger.
        carrying?.let { at ->
            Box(
                Modifier.offset { androidx.compose.ui.unit.IntOffset(at.x.roundToInt() + 24, at.y.roundToInt() - 24) }
                    .clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = Ui.Space.m, vertical = Ui.Space.xs),
            ) {
                Text(countNoun(selectedIds.size, "note"), color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.labelLarge)
            }
        }
        // Floating bars take the chrome's own corner, the toolbar's, so every
        // bar over the page or the list is the same shape.
        // It comes out of the card that started the selection (Todo.md, A6),
        // and goes back down as the selection ends.
        val selectionMoves = rememberMotionAllowed() && !InteractionGovernor.lightMode
        val selectionBar = remember { androidx.compose.animation.core.Animatable(0f) }
        val selectionFrom = remember(selectionMode) { if (selectionMode) LastTouch.recent() else null }
        var selectionBarShown by remember { mutableStateOf(selectionMode) }
        LaunchedEffect(selectionMode, selectionMoves) {
            if (selectionMode) {
                selectionBarShown = true
                if (selectionMoves) selectionBar.animateTo(1f, MaterialMotion.rawContainer<Float>().paced()) else selectionBar.snapTo(1f)
            } else {
                if (selectionMoves) selectionBar.animateTo(0f, tween<Float>(160, easing = EmphasizedDecelerateEasing).paced())
                else selectionBar.snapTo(0f)
                selectionBarShown = false
            }
        }
        if (selectionMode || selectionBarShown) SkinSurface(
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(bottom = padding.calculateBottomPadding() + Ui.Space.l, start = Ui.Space.m, end = Ui.Space.m)
                .outOfPoint(selectionFrom) { selectionBar.value },
        ) {
            val inkSelected = selectedIds.count { id -> notes.any { it.id == id && it.kind == NoteKind.INK } }
            SelectionActions {
                RollingCount(selectedCount, Modifier.padding(horizontal = Ui.Space.m))
                val everything = (if (showFolders) subfolders.map(::folderKey) else emptyList()) + visibleNotes.map { it.id }
                val allIn = everything.isNotEmpty() && selectionKeys().containsAll(everything)
                SelectionAction(Reicons.Checklist, if (allIn) "None" else "All") {
                    setSelection(if (allIn) emptySet() else everything.toSet())
                }
                SelectionAction(Reicons.FolderOpen, "Move", enabled = selectedIds.isNotEmpty()) { bulkFolder = true }
                SelectionAction(Reicons.Edit, "Rename", enabled = selectedCount == 1) {
                    val one = selectedFolders.firstOrNull()
                    if (one != null) { menuFolder = one; renamingFolder = true }
                    else notes.firstOrNull { it.id == selectedIds.firstOrNull() }?.let { renamingNote = it }
                    clearSelection()
                }
                SelectionAction(Reicons.AutoAwesomeMosaic, "Merge", enabled = inkSelected >= 2) {
                    val ids = selectedIds.filter { id -> notes.any { it.id == id && it.kind == NoteKind.INK } }
                    busy = "Merging notes"
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            store.mergeNotes(ids, "Merged note")
                        }
                        busy = null
                        val merged = result.getOrNull()
                        if (merged == null) {
                            val why = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                            report = if (why != null) "Couldn't merge the notes: $why" else "Couldn't merge the notes"
                        } else {
                            clearSelection(); revision++
                            onOpen(merged)
                        }
                    }
                }
                SelectionAction(Reicons.Archive, "Export", enabled = selectedIds.isNotEmpty()) {
                    saveSelectedArchive.launch("Notesis-selected-backup")
                }
                SelectionAction(Reicons.Delete, "Delete", enabled = selectedCount > 0) {
                    if (selectedFolders.isEmpty()) {
                        // Notes alone go straight to the Trash, with Undo on the
                        // notice (Todo.md, C2). Folders still ask: what becomes of
                        // the notes in them is a choice to make.
                        val trashed = selectedIds.toList()
                        trashed.forEach(store::moveToTrash)
                        clearSelection(); revision++
                        Notices.show(if (trashed.size == 1) "Moved to Trash" else "Moved ${countNoun(trashed.size, "note")} to Trash", "Undo",
                            onAction = { trashed.forEach(store::restoreFromTrash); revision++ })
                    } else bulkDelete = true
                }
            }
        }
        }
    }
    // Keep the centred filter clear of the creation button on small tablets.
    if (!selectionMode && !isPhone) {
        LibraryFilterBar(
            selected = libraryFilter,
            onSelect = { libraryFilter = it; homeStore.libraryFilter = it },
            modifier = Modifier.align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 88.dp, end = 88.dp, bottom = Ui.Space.l),
        )
    }
    // The new library starts with cards where the button waits on a page; here it waits at the foot, across from New note.
    ClockOverlay(restAbove = when {
        DesignChoices.of(DesignArea.HOME) != DesignVariant.FRESH -> null
        isPhone -> 84.dp
        else -> 0.dp
    }, restAtEnd = isPhone)
    when (onboarding) {
        OnboardingStep.WELCOME -> WelcomeOverlay(
            target = { coachTargets.bounds[CoachTarget.GUIDE] },
            onDone = {
                Onboarding.finishWelcome(context)
                onboarding = Onboarding.step(context)
            },
        )
        OnboardingStep.COACH -> CoachMarks(coachTargets) {
            Onboarding.finishHomeTips(context)
            onboarding = OnboardingStep.NONE
        }
        OnboardingStep.NONE -> Unit
    }
    if (Onboarding.tutorialOpen) TutorialOverlay(
        onClose = { Onboarding.tutorialOpen = false },
        onGuide = {
            Onboarding.tutorialOpen = false
            scope.launch {
                // The guide already on the shelf, or a new copy if it has been deleted.
                val guide = notes.firstOrNull { it.title == GuideNote.TITLE }
                    ?: withContext(Dispatchers.IO) { GuideNote.create(store) }?.also { revision++ }
                guide?.let(onOpen)
            }
        },
    )
    }
    }
    }

    busy?.let { label ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(label) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(14.dp))
                    Text("Please wait")
                }
            },
            confirmButton = {},
        )
    }

    report?.let { message ->
        AlertDialog(
            onDismissRequest = { report = null },
            title = { Text(message) },
            confirmButton = { TextButton(onClick = { report = null }) { Text("OK") } },
        )
    }

    filing?.let { target ->
        FolderDialog(
            current = target.folder,
            folders = folders,
            onDismiss = { filing = null },
            onPick = { picked ->
                store.setFolder(target.id, picked)
                filing = null
                revision++
            },
        )
    }

    if (bulkFolder) FolderDialog(
        current = "", folders = folders, onDismiss = { bulkFolder = false },
        onPick = { picked ->
            selectedIds.forEach { store.setFolder(it, picked) }
            clearSelection(); bulkFolder = false; revision++
        },
    )
    if (bulkDelete) {
        val noteCount = selectedIds.size
        val folderCount = selectedFolders.size
        // Notes inside the selected folders that are not selected themselves.
        val inside = remember(selectedFolders.toList(), selectedIds.toList(), revision) {
            store.list().count { note -> selectedFolders.any { isInFolder(note.folder, it) } && note.id !in selectedIds }
        }
        fun finish(keepNotes: Boolean) {
            selectedIds.forEach(store::moveToTrash)
            selectedFolders.forEach {
                store.deleteFolder(it, keepNotes = keepNotes)
                homeStore.forgetFolderLooks(context, folders, it)
            }
            folderLooks++
            selectedFolders.firstOrNull { isInFolder(folder, it) }?.let { folder = folderParent(it) }
            clearSelection(); bulkDelete = false; revision++
        }
        AlertDialog(
            onDismissRequest = { bulkDelete = false },
            title = {
                Text(when {
                    folderCount == 0 -> "Move ${countNoun(noteCount, "selected note")} to Trash?"
                    noteCount == 0 -> "Delete ${countNoun(folderCount, "folder")}?"
                    else -> "Delete ${countNoun(folderCount, "folder")} and ${countNoun(noteCount, "note")}?"
                })
            },
            text = {
                // A sentence each, so each reads whole in either language.
                Column(verticalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                    if (noteCount > 0) Text("Selected notes go to Trash.")
                    if (inside > 0) Text("${countNoun(inside, "note")} in the folders: move them to Trash with the folders, or keep them in the library.")
                    Text("You can restore from Trash for ${NoteStore.TRASH_DAYS} days.")
                }
            },
            confirmButton = { TextButton(onClick = { finish(keepNotes = false) }) {
                Text(if (inside > 0) "Move to Trash" else "Delete")
            } },
            dismissButton = {
                Row {
                    if (inside > 0) TextButton(onClick = { finish(keepNotes = true) }) { Text("Keep notes") }
                    TextButton(onClick = { bulkDelete = false }) { Text("Cancel") }
                }
            },
        )
    }

    // The folder a tile's menu was opened on, else the one that is open.
    val folderTarget = menuFolder ?: folder
    if (creatingSmart || editingSmart != null) SmartFolderDialog(
        initial = editingSmart,
        tags = allTags,
        onDismiss = { creatingSmart = false; editingSmart = null },
        onSave = { smart ->
            SmartFolders.put(context, smart)
            smartFolders = SmartFolders.load(context)
            if (smartOpen?.id == smart.id) smartOpen = smart
            creatingSmart = false; editingSmart = null
        },
    )
    if (creatingFolder || renamingFolder) {
        val rename = renamingFolder
        FolderNameDialog(
            title = if (rename) "Rename folder" else if (folder.isBlank()) "New folder" else "New folder in ${folderLeaf(folder)}",
            initial = if (rename) folderLeaf(folderTarget) else "",
            onDismiss = { creatingFolder = false; renamingFolder = false; menuFolder = null },
            onConfirm = { name ->
                // A new folder goes in the one open; a renamed one stays where it is.
                val path = folderChild(if (rename) folderParent(folderTarget) else folder, name)
                val before = folders
                val ok = if (rename) store.renameFolder(folderTarget, path) else store.createFolder(path)
                if (ok) {
                    if (rename) { homeStore.moveFolderLooks(context, before, folderTarget, path); folderLooks++ }
                    if (rename) folder = movedFolderPath(folder, folderTarget, path)
                    revision++
                } else report = "That folder name can't be used"
                creatingFolder = false; renamingFolder = false; menuFolder = null
            },
        )
    }
    if (deletingFolder) {
        val count = remember(folderTarget, revision) { store.list().count { isInFolder(it.folder, folderTarget) } }
        fun deleted() {
            homeStore.forgetFolderLooks(context, folders, folderTarget)
            folderLooks++
            if (isInFolder(folder, folderTarget)) folder = folderParent(folderTarget)
            revision++
            deletingFolder = false
            menuFolder = null
        }
        AlertDialog(
            onDismissRequest = { deletingFolder = false; menuFolder = null },
            title = { Text("Delete folder \"${folderLeaf(folderTarget)}\"?") },
            text = { Text(if (count == 0) "The folder is empty." else
                "${countNoun(count, "note")} in it. Move them to Trash with the folder, or keep them in the library. " +
                    "Restoring a note from Trash brings the folder back.") },
            confirmButton = { TextButton(onClick = {
                store.deleteFolder(folderTarget)
                deleted()
            }) { Text(if (count == 0) "Delete" else "Move to Trash") } },
            dismissButton = {
                Row {
                    if (count > 0) TextButton(onClick = {
                        store.deleteFolder(folderTarget, keepNotes = true)
                        deleted()
                    }) { Text("Keep notes") }
                    TextButton(onClick = { deletingFolder = false; menuFolder = null }) { Text("Cancel") }
                }
            },
        )
    }
    renamingNote?.let { target ->
        var name by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renamingNote = null },
            title = { Text("Rename note") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                label = { Text("Note name") }) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = {
                if (store.renameNote(target.id, name)) revision++ else report = "The note couldn't be renamed"
                renamingNote = null
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renamingNote = null }) { Text("Cancel") } },
        )
    }

    if (importing) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x66000000)),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator() }
    }

    if (importFailed) {
        AlertDialog(
            onDismissRequest = { importFailed = false },
            title = { Text("Can't open the PDF") },
            text = { Text("The file may be damaged or password-protected.") },
            confirmButton = { TextButton(onClick = { importFailed = false }) { Text("OK") } },
        )
    }

    exportDialogFor?.let { note ->
        PageExportDialog(
            pageCount = note.pageCount,
            onDismiss = { exportDialogFor = null },
            onExport = { png, options ->
                exportDialogFor = null
                if (png) {
                    writePng(note, options)
                } else {
                    exporting = note.id to true
                    exportPageOptions = options
                    savePdf.launch(safeFileName(note.title) + ".pdf")
                }
            },
        )
    }

    namingTemplate?.let { added ->
        TemplateNameDialog(
            title = "Name the template",
            initial = added.name,
            onDismiss = { namingTemplate = null },
            onConfirm = { name ->
                if (store.renamePageTemplate(added.id, name)) templateRevision++
                namingTemplate = null
            },
        )
    }
    if (naming) {
        NameDialog(
            userTemplates = userTemplates,
            templateFile = store::templateFile,
            onRenameTemplate = { id, name -> store.renamePageTemplate(id, name).also { if (it) templateRevision++ } },
            onDeleteTemplate = { id -> store.deletePageTemplate(id).also { if (it) templateRevision++ } },
            onMoveTemplate = { id, delta -> store.movePageTemplate(id, delta).also { if (it) templateRevision++ } },
            onAddTemplate = { addPageTemplate.launch("image/*") },
            onAddPdfTemplate = { addPdfTemplate.launch(arrayOf("application/pdf")) },
            onDismiss = { naming = false },
            onConfirm = { title, kind, background, templateId ->
                naming = false
                val made = if (kind == NoteKind.MARKDOWN) {
                    filedHere(store.createMarkdown(title.ifBlank { "Untitled" }, "# ${title.ifBlank { "Untitled" }}\n\n"))
                } else {
                    filedHere(store.create(title.ifBlank { "Untitled" }, background, templateId))
                }
                // A new note comes out of the + button it was made with, as blank paper.
                NoteFlights.tapped(made.id, newNoteButton[0], null)
                onOpen(made)
            },
        )
    }

    taggingNote?.let { target ->
        var text by remember(target.id) { mutableStateOf(target.tags.joinToString(", ")) }
        AlertDialog(
            onDismissRequest = { taggingNote = null },
            title = { Text("Tags") },
            text = {
                Column {
                    OutlinedTextField(value = text, onValueChange = { text = it },
                        label = { Text("Separate with commas") }, singleLine = true)
                    if (allTags.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp)) {
                        allTags.forEach { tag ->
                            SuggestionChip(onClick = {
                                val current = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                                if (tag !in current) text = (current + tag).joinToString(", ")
                            }, label = { Text("#$tag") }, modifier = Modifier.padding(end = Ui.Space.s))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = {
                store.setTags(target.id, text.split(','))
                taggingNote = null
                revision++
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { taggingNote = null }) { Text("Cancel") } },
        )
    }

    historyNote?.let { target ->
        val history = remember { NoteHistory(context) }
        val versions = remember(target.id, revision) { history.versions(target.id) }
        var restoring by remember { mutableStateOf<Long?>(null) }
        val format = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT) }
        AlertDialog(
            onDismissRequest = { historyNote = null },
            title = { Text("Earlier versions") },
            text = {
                Column(Modifier.heightIn(max = Ui.Size.dialogBody).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                    Text("The note as it was each time it was opened, kept on this tablet. Restoring keeps the note as it is now " +
                        "as a version too, so it can be undone.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (versions.isEmpty()) Text("No earlier versions yet")
                    versions.forEach { at ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(format.format(java.util.Date(at)), modifier = Modifier.weight(1f))
                            TextButton(enabled = restoring == null, onClick = {
                                restoring = at
                                scope.launch {
                                    val ok = withContext(Dispatchers.IO) { history.restore(target.id, at) }
                                    restoring = null
                                    historyNote = null
                                    revision++
                                    report = if (ok) "Restored the version of ${format.format(java.util.Date(at))}" else "Couldn't restore that version"
                                }
                            }) { Text(if (restoring == at) "Restoring…" else "Restore") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { historyNote = null }) { Text("Close") } },
        )
    }
    labelingNote?.let { target ->
        AlertDialog(
            onDismissRequest = { labelingNote = null },
            title = { Text("Color label") },
            text = {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    (listOf(0) + NOTE_LABELS).forEach { color ->
                        Box(
                            Modifier
                                .padding(4.dp)
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (color == 0) MaterialTheme.colorScheme.surfaceVariant else Color(color))
                                .border(if (target.label == color) 3.dp else 1.dp,
                                    MaterialTheme.colorScheme.outline, CircleShape)
                                .clickable {
                                    store.setLabel(target.id, color)
                                    labelingNote = null
                                    revision++
                                },
                            contentAlignment = Alignment.Center,
                        ) { if (color == 0) Text("None", style = MaterialTheme.typography.labelSmall) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { labelingNote = null }) { Text("Close") } },
        )
    }

    lockingNote?.let { target ->
        val lock = noteLock ?: return@let
        if (target.locked) {
            // Taking a lock off asks for the password, or anyone could.
            UnlockDialog(lock, target.title, onUnlocked = {
                store.setLocked(target.id, false)
                lockingNote = null
                revision++
            }, onDismiss = { lockingNote = null })
        } else if (!lock.hasPassword) {
            SetPasswordDialog(onSet = { password, hint ->
                lock.setPassword(password, hint)
                store.setLocked(target.id, true)
                lockingNote = null
                revision++
            }, onDismiss = { lockingNote = null })
        }
    }

    if (showTrash) TrashDialog(
        store = store,
        onChanged = { revision++ },
        onDismiss = { showTrash = false },
    )

    libraryHubTab?.let { initial ->
        LibraryHubSheet(
            initialTab = initial,
            store = store,
            onOpenNote = { meta, pageIdx ->
                if (pageIdx > 0) PenStore(context).setLastPage(meta.id, pageIdx)
                onOpen(meta)
            },
            onNotesChanged = { revision++ },
            onDismiss = { libraryHubTab = null },
        )
    }

}


/** One page a search matched: which note, which page, and the words around the match. */
@Composable
internal fun SearchHitRow(note: NoteMeta, hit: PageHit, onOpen: () -> Unit) {
    SkinSurface(corner = Ui.Corner.control, modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(
            Modifier.padding(horizontal = Ui.Space.l, vertical = Ui.Space.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "${note.title} · p. ${hit.pageIndex + 1}",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 220.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                hit.snippet,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}


@Composable
internal fun NoteCard(
    note: NoteMeta,
    selected: Boolean,
    selectionMode: Boolean,
    hasCustomThumbnail: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onPickThumbnail: () -> Unit,
    onClearThumbnail: () -> Unit,
    onExport: () -> Unit,
    onExportPdf: () -> Unit,
    onExportMarkdown: (() -> Unit)?,
    onFile: () -> Unit,
    onToggleFavorite: () -> Unit,
    /** The note's earlier versions (NoteHistory), offered for restoring. */
    onHistory: (() -> Unit)? = null,
    /** Writes the note back into the PDF another app handed over (PdfOrigins); null when there is none. */
    onSaveBack: (() -> Unit)? = null,
    onRename: () -> Unit = {},
    onTags: () -> Unit = {},
    onLabel: () -> Unit = {},
    onLock: () -> Unit = {},
    onMoveFavorite: ((Int) -> Unit)? = null,
    /** A Markdown note's words, read off the main thread, to show on the card until it has a picture of its own. */
    markdownSource: (() -> String?)? = null,
    /** The new library's: the page itself is the card, its name under it on the ground, with no box round the two. */
    bare: Boolean = false,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val markdown by produceState<MdPreview?>(null, note.id, note.modified, markdownSource != null) {
        val read = markdownSource ?: return@produceState
        value = withContext(Dispatchers.Default) { read()?.let { markdownPreview(it) } }
    }
    // Read off the main thread and scaled down to the card, keyed on the file's
    // timestamp so a replaced picture is read again. Decoded whole in
    // composition, one per card as it scrolled in, it made a long list stutter.
    val preview = rememberFileBitmap(note.thumbnail, NOTE_CARD_PICTURE_PX)
    val cardShape = Ui.Shape.card
    // A selected card sits back a little inside its ring, as Photos marks a pick.
    val sink by androidx.compose.animation.core.animateFloatAsState(if (selected) 0.95f else 1f, Ui.Motion.spring(), label = "cardSelected")
    val contact = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Card(
        interactionSource = contact,
        modifier = Modifier
            // No offscreen layer per card: each one was a texture to allocate
            // and fill as the card scrolled in, a stall on every new row, for
            // a rim and a picture the GPU draws again for almost nothing.
            .graphicsLayer { scaleX = sink; scaleY = sink }
            .contactMotion(contact)
            .then(if (bare) Modifier else if (selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, cardShape)
                else Modifier.border(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), cardShape)),
        onClick = onOpen,
        shape = cardShape,
        elevation = if (bare) CardDefaults.cardElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp, 0.dp) else CardDefaults.cardElevation(defaultElevation = 1.dp),
        colors = CardDefaults.cardColors(containerColor = if (bare) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLowest,
            contentColor = MaterialTheme.colorScheme.onSurface),
    ) {
        // The page sits inset in the card, rounded as the card is, with the
        // name and date under it.
        val inset = if (bare) 0.dp else NOTE_CARD_INSET
        Column(Modifier.padding(start = inset, end = inset, top = inset)) {
            // The page's corner the card's own: inset by a concentric radius it read
            // as a square set into a round card, the two curves too far apart.
            val paper = Ui.Shape.card
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .clip(paper)
                    .background(notePaper())
                    .then(if (bare && selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, paper)
                        else Modifier.border(if (bare) 0.75.dp else Dp.Hairline, MaterialTheme.colorScheme.outlineVariant, paper)),
                contentAlignment = Alignment.Center,
            ) {
                val words = markdown
                if (words != null && !hasCustomThumbnail && !note.locked) {
                    // The note's own words, set as they read, from the top of the page.
                    val scheme = MaterialTheme.colorScheme
                    Text(
                        remember(words, scheme.primary) {
                            markdownPreviewText(words, MD_CARD_BODY, scheme.primary, scheme.onSurfaceVariant)
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = MD_CARD_BODY, lineHeight = MD_CARD_BODY * 1.35f),
                        color = scheme.onSurface,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.fillMaxSize().padding(10.dp),
                    )
                } else if (preview != null && !note.locked) {
                    Image(
                        bitmap = preview.asImageBitmap(),
                        contentDescription = null,
                        // Crop, so a page taller than the card fills it from the
                        // top rather than sitting in a letterbox.
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        Reicons.Edit,
                        contentDescription = null,
                        tint = Color(0x22000000),
                        modifier = Modifier.size(40.dp),
                    )
                }
                if (note.favorite) Icon(
                    LibraryIcons.Star,
                    contentDescription = "Favorite",
                    tint = Color(0xFFF5B400),
                    modifier = Modifier.align(Alignment.TopStart).padding(10.dp),
                )
                if (note.locked) Icon(
                    Reicons.Lock,
                    contentDescription = "Locked note",
                    tint = MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(36.dp),
                )
                if (note.label != 0) Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(6.dp)
                        .background(Color(note.label)),
                )
                if (selectionMode) SelectionMark(selected, Modifier.align(Alignment.TopEnd).padding(8.dp))
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (note.kind == NoteKind.MARKDOWN) "${note.title} · MD" else note.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${dateFormat.format(Date(note.modified))} · ${countNoun(note.pageCount, "page")}",
                        style = MaterialTheme.typography.bodySmall,
                        // Read at a glance on frost as well: the stronger of the two greys.
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (note.tags.isNotEmpty()) Text(
                        note.tags.joinToString(" ") { "#$it" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                // While selecting, the bar below holds what can be done; the card's own menu waits.
                if (!selectionMode) Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Reicons.MoreVert,
                            contentDescription = "Options for ${note.title}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    GlassMenu(menuOpen, onDismissRequest = { menuOpen = false }) {
                        GlassMenuItem(
                            text = { Text("Set thumbnail") },
                            leadingIcon = { Icon(Reicons.Image, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onPickThumbnail()
                            },
                        )
                        if (onExportMarkdown != null) {
                            GlassMenuItem(
                                text = { Text("Export as .md") },
                                leadingIcon = { Icon(Reicons.Description, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    onExportMarkdown()
                                },
                            )
                        }
                        if (hasCustomThumbnail) {
                            GlassMenuItem(
                                text = { Text("Reset to first page") },
                                onClick = {
                                    menuOpen = false
                                    onClearThumbnail()
                                },
                            )
                        }
                        HorizontalDivider()
                        GlassMenuItem(
                            text = { Text(if (note.favorite) "Remove from favorites" else "Add to favorites") },
                            leadingIcon = { Icon(LibraryIcons.Star, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onToggleFavorite()
                            },
                        )
                        if (onMoveFavorite != null) {
                            GlassMenuItem(text = { Text("Move up in favorites") }, onClick = { menuOpen = false; onMoveFavorite(-1) })
                            GlassMenuItem(text = { Text("Move down in favorites") }, onClick = { menuOpen = false; onMoveFavorite(1) })
                        }
                        GlassMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Reicons.Edit, contentDescription = null) },
                            onClick = { menuOpen = false; onRename() },
                        )
                        GlassMenuItem(
                            text = { Text("Tags") },
                            onClick = { menuOpen = false; onTags() },
                        )
                        GlassMenuItem(
                            text = { Text("Color label") },
                            leadingIcon = { Icon(Reicons.Palette, contentDescription = null) },
                            onClick = { menuOpen = false; onLabel() },
                        )
                        GlassMenuItem(
                            text = { Text(if (note.locked) "Unlock" else "Lock with password") },
                            leadingIcon = { Icon(Reicons.Lock, contentDescription = null) },
                            onClick = { menuOpen = false; onLock() },
                        )
                        GlassMenuItem(
                            text = { Text("Move to folder") },
                            leadingIcon = {
                                Icon(Reicons.FolderOpen, contentDescription = null)
                            },
                            onClick = {
                                menuOpen = false
                                onFile()
                            },
                        )
                        if (onHistory != null) GlassMenuItem(
                            text = { Text("Earlier versions") },
                            leadingIcon = { Icon(Reicons.Refresh, contentDescription = null) },
                            onClick = { menuOpen = false; onHistory() },
                        )
                        HorizontalDivider()
                        GlassMenuItem(
                            text = { Text("Export as backup file") },
                            leadingIcon = {
                                Icon(Reicons.Archive, contentDescription = null)
                            },
                            onClick = {
                                menuOpen = false
                                onExport()
                            },
                        )
                        if (onSaveBack != null) GlassMenuItem(
                            text = { Text("Save back to the original PDF") },
                            leadingIcon = { Icon(Reicons.PictureAsPdf, contentDescription = null) },
                            onClick = { menuOpen = false; onSaveBack() },
                        )
                        GlassMenuItem(
                            text = { Text("Export as PDF") },
                            leadingIcon = {
                                Icon(Reicons.PictureAsPdf, contentDescription = null)
                            },
                            onClick = {
                                menuOpen = false
                                onExportPdf()
                            },
                        )
                        HorizontalDivider()
                        GlassMenuItem(
                            text = { Text("Delete") },
                            leadingIcon = { Icon(Reicons.Delete, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Picks a folder for one note. Typing a name that does not exist makes it -
 * there is nothing to create first, because a folder is only the name its notes
 * agree on.
 */
@Composable
internal fun FolderDialog(
    current: String,
    folders: List<String>,
    onDismiss: () -> Unit,
    onPick: (String) -> Unit,
) {
    // The folders as the tree they are, each under the one it is in; a new
    // folder named below goes inside the one picked.
    var chosen by remember { mutableStateOf(current) }
    var newName by remember { mutableStateOf("") }
    val scheme = MaterialTheme.colorScheme
    @Composable
    fun row(label: String, depth: Int, path: String) {
        val picked = chosen == path
        Row(
            Modifier.fillMaxWidth().clip(Ui.Shape.chip)
                .background(if (picked) scheme.primary.copy(alpha = 0.14f) else Color.Transparent)
                .clickable { chosen = path }
                .padding(start = Ui.Space.s + Ui.Space.l * depth, end = Ui.Space.s, top = Ui.Space.m, bottom = Ui.Space.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (path.isEmpty()) Reicons.Description else Reicons.Folder, contentDescription = null,
                tint = if (picked) scheme.primary else scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(Ui.Space.s))
            Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (picked) scheme.primary else scheme.onSurface)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to folder") },
        text = {
            Column(Modifier.heightIn(max = Ui.Size.dialogBody).verticalScroll(rememberScrollState())) {
                row(L10n.tr("Top level"), 0, "")
                folders.sorted().forEach { path -> row(folderLeaf(path), path.count { it == '/' } + 1, path) }
                Spacer(Modifier.height(Ui.Space.m))
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it.replace("/", "") },
                    singleLine = true,
                    label = { Text("New folder inside the one picked") },
                    placeholder = { Text("Leave blank to move into the one picked") },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onPick(if (newName.isBlank()) chosen else folderChild(chosen, newName.trim()))
            }) { Text("Move") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * A floating button, as Material draws them.
 *
 * Material's own FAB paints its container itself, so the three buttons in the
 * corner of the note list stayed opaque slabs while every other pane on the
 * screen went to glass. Under Material this is still that FAB; under glass it
 * is a [SkinSurface] with the icon in it, frosting the list underneath the way
 * the toolbar does.
 */
@Composable
/** iOS-style circular Liquid Glass action button using ChromeRole.BUTTON. */
internal fun GlassFab(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    iconRotation: Float = 0f,
) {
    val side = if (small) 42.dp else 56.dp
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(side)
            .contactMotion(interaction, reach = 1.4f)
            .skinMaterial(CircleShape, panel = false, role = ChromeRole.BUTTON)
            .clickable(interactionSource = interaction, indication = null, onClickLabel = contentDescription, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        AppIcon(
            icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(if (small) 20.dp else 26.dp).graphicsLayer { rotationZ = iconRotation },
        )
    }
}

/** An icon button of the library's bar, answering the pen and the finger as every control does. */
@Composable
private fun LiveIconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    val contact = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    IconButton(onClick = onClick, interactionSource = contact, modifier = Modifier.contactMotion(contact, reach = 1.6f), content = content)
}

internal class DialOption(val label: String, val icon: ImageVector, val onClick: () -> Unit)

/**
 * One button for every way to start a note. Tapped, the choices rise out of
 * it one after another, each with its name beside it, the nearest first; the
 * plus turns into a cross that folds them away again. Backup & restore is the
 * last of them: tapped, its own choices rise above it the same way. The
 * buttons are the chrome's glass; scrolling the library folds it all away.
 */
@Composable
internal fun NewNoteDial(
    open: Boolean,
    onOpenChange: (Boolean) -> Unit,
    options: List<DialOption>,
    backupOptions: List<DialOption> = emptyList(),
    phoneBar: (@Composable () -> Unit)? = null,
) {
    var backupOpen by remember(open) { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = open) { if (backupOpen) backupOpen = false else onOpenChange(false) }
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 45f else 0f,
        Ui.Motion.spring(0.6f), label = "dialTurn")
    // Top to bottom as they stand: the backup choices, Backup & restore, then the
    // ways to start a note, the first of which (New note) sits nearest the button.
    val backupEntry = DialOption("Backup & restore", Reicons.Archive) { backupOpen = !backupOpen }
    val column = backupOptions.map { it to true } + (if (backupOptions.isNotEmpty()) listOf(backupEntry to false) else emptyList()) +
        options.reversed().map { it to false }
    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Ui.Space.m)) {
        // Keep the trigger reachable with the backup menu open, even in landscape.
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState(), reverseScrolling = true),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(Ui.Space.s),
        ) {
            column.forEachIndexed { index, (option, inBackup) ->
                // The nearest choice comes first and leaves last; the backup ones count from Backup & restore.
                val fromButton = if (inBackup) backupOptions.size - 1 - index else column.lastIndex - index
                androidx.compose.animation.AnimatedVisibility(
                    visible = open && (option === backupEntry || inBackup == backupOpen),
                    enter = androidx.compose.animation.fadeIn(Ui.Motion.tween(delayMillis = fromButton * DIAL_STAGGER_MS)) +
                        androidx.compose.animation.slideInVertically(Ui.Motion.tween(delayMillis = fromButton * DIAL_STAGGER_MS)) { it / 2 } +
                        androidx.compose.animation.scaleIn(Ui.Motion.tween(delayMillis = fromButton * DIAL_STAGGER_MS), initialScale = 0.7f),
                    exit = androidx.compose.animation.fadeOut(Ui.Motion.tween(delayMillis = index * DIAL_STAGGER_MS / 2)) +
                        androidx.compose.animation.slideOutVertically(Ui.Motion.tween(delayMillis = index * DIAL_STAGGER_MS / 2)) { it / 2 } +
                        androidx.compose.animation.scaleOut(Ui.Motion.tween(delayMillis = index * DIAL_STAGGER_MS / 2), targetScale = 0.7f),
                ) {
                    val choose = { if (option === backupEntry) option.onClick() else { onOpenChange(false); option.onClick() } }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.Space.m)) {
                        SkinSurface(Modifier.weight(1f, fill = false), corner = Ui.Corner.chip, role = ChromeRole.POPUP) {
                            Text(option.label, style = MaterialTheme.typography.labelLarge,
                                color = if (option === backupEntry && backupOpen) MaterialTheme.colorScheme.primary else Color.Unspecified,
                                modifier = Modifier.clickable(onClick = choose)
                                    .padding(horizontal = Ui.Space.m, vertical = Ui.Space.s))
                        }
                        GlassFab(onClick = choose, icon = option.icon, contentDescription = option.label, small = true,
                            // The two sizes of button share one centre line.
                            modifier = Modifier.padding(end = 7.dp))
                    }
                }
            }
        }
        if (phoneBar != null) phoneBar() else GlassFab(
            onClick = { onOpenChange(!open) },
            icon = Reicons.Add,
            contentDescription = if (open) "Close" else "New note · Import",
            iconRotation = turn,
        )
    }
}

/** Whole-library backup and restore, and the settings beside them: one place for keeping things safe. */
@Composable
internal fun BackupButton(
    onBackupAll: () -> Unit,
    onRestore: () -> Unit,
    onSaveSettings: () -> Unit,
    onLoadSettings: () -> Unit,
    onAutoBackup: () -> Unit = {},
) {
    var open by remember { mutableStateOf(false) }
    Box {
        GlassFab(
            onClick = { open = true },
            icon = Reicons.Archive,
            contentDescription = "Backup",
            small = true,
        )
        DropdownMenu(open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Back up all notes") },
                leadingIcon = { Icon(Reicons.Archive, contentDescription = null) },
                onClick = {
                    open = false
                    onBackupAll()
                },
            )
            DropdownMenuItem(
                text = { Text("Automatic backup…") },
                leadingIcon = { Icon(Reicons.Archive, contentDescription = null) },
                onClick = {
                    open = false
                    onAutoBackup()
                },
            )
            DropdownMenuItem(
                text = { Text("Restore from backup") },
                leadingIcon = { Icon(Reicons.Restore, contentDescription = null) },
                onClick = {
                    open = false
                    onRestore()
                },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("Save settings") },
                leadingIcon = { Icon(Reicons.Tune, contentDescription = null) },
                onClick = {
                    open = false
                    onSaveSettings()
                },
            )
            DropdownMenuItem(
                text = { Text("Load settings") },
                leadingIcon = { Icon(Reicons.Restore, contentDescription = null) },
                onClick = {
                    open = false
                    onLoadSettings()
                },
            )
        }
    }
}

/** A title is not a filename: strip what a file system will not take. */
internal fun safeFileName(title: String): String {
    val cleaned = title.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
    return cleaned.ifBlank { "note" }.take(60)
}


@Composable
internal fun FolderNameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(
            value = name,
            // A '/' would make a folder inside it; folders inside go through New folder there.
            onValueChange = { name = it.replace("/", "") },
            singleLine = true,
            label = { Text("Folder name") },
        ) },
        confirmButton = { TextButton(onClick = { onConfirm(name.trim()) }, enabled = name.isNotBlank()) {
            Text("Save")
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** What you can do with text lifted off a PDF page. */
@Composable
internal fun PdfSelectionActions(
    preview: Bitmap?,
    highlightColor: Int,
    maskColor: Int,
    onHighlightColor: () -> Unit,
    onMaskColor: () -> Unit,
    onCopy: () -> Unit,
    onHighlight: () -> Unit,
    onMask: () -> Unit,
    onDismiss: () -> Unit,
    onStrike: () -> Unit = {},
    onTranslate: () -> Unit = {},
    onSearch: () -> Unit = {},
    onShare: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    SkinSurface(
        modifier = modifier
            .windowInsetsPadding(ChromeInsets)
            .padding(Ui.Space.l),
    ) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = Ui.Space.s, vertical = Ui.Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (preview != null) Image(preview.asImageBitmap(), "Original selection",
                modifier = Modifier.width(220.dp).heightIn(max = 110.dp), contentScale = ContentScale.Fit)
            else Text("Selection", modifier = Modifier.width(100.dp))
            ToolbarDivider()
            TextButton(onClick = onHighlightColor) {
                Box(Modifier.size(22.dp).background(Color(highlightColor or 0xFF000000.toInt()), CircleShape))
                Text(" Color")
            }
            TextButton(onClick = onHighlight) {
                Icon(Reicons.Brush, contentDescription = null)
                Text(" Highlight")
            }
            TextButton(onClick = onMaskColor) {
                Box(Modifier.size(22.dp).background(Color(maskColor or 0xFF000000.toInt()), CircleShape))
                Text(" Color")
            }
            TextButton(onClick = onMask) {
                Icon(Reicons.VisibilityOff, contentDescription = null)
                Text(" Mask")
            }
            TextButton(onClick = onStrike) { Text("Strikethrough") }
            TextButton(onClick = onCopy) {
                Icon(Reicons.ContentCopy, contentDescription = null)
                Text(" Copy")
            }
            TextButton(onClick = onTranslate) { Text("Translate") }
            TextButton(onClick = onSearch) { Text("Search") }
            TextButton(onClick = onShare) { Text("Share") }
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    }
}


/** One of the vault's Markdown files in the library: its mark, name, where it is and when it changed. */
@Composable
internal fun VaultFileRow(file: VaultFile, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(Ui.Shape.card)
            .background(scheme.surface.copy(alpha = 0.72f))
            .clickable(onClick = onOpen)
            .padding(horizontal = Ui.Space.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Reicons.Description, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(Ui.Space.m))
        Column(Modifier.weight(1f)) {
            Text(file.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    file.path.substringBeforeLast('/', "").takeIf { it.isNotBlank() },
                    file.modified.takeIf { it > 0 }?.let {
                        java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(Date(it))
                    },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

