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


/** What fingers do on the page, apart from the pen. */
@Composable
internal fun InputSettingsDialog(gestures: CanvasGestures, onGestures: (CanvasGestures) -> Unit, onDismiss: () -> Unit) {
    @Composable
    fun choices(title: String, options: List<Pair<Int, String>>, selected: Int, onPick: (Int) -> Unit) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            options.forEach { (value, label) ->
                SettingsChoiceChip(selected = selected == value, onClick = { onPick(value) }, label = label,
                    modifier = Modifier.padding(end = Ui.Space.s))
            }
        }
    }
    val taps = listOf(TAP_NONE to "None", TAP_UNDO to "Undo", TAP_REDO to "Redo")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fingers & gestures") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                choices("One finger", listOf(FINGER_SCROLL to "Scroll", FINGER_IGNORED to "Ignore", FINGER_DRAW to "Draw"),
                    gestures.oneFinger) { onGestures(gestures.copy(oneFinger = it)) }
                choices("Two fingers", listOf(TWO_ZOOM_PAN to "Zoom & pan", TWO_SCROLL to "Scroll", TWO_IGNORED to "Ignore"),
                    gestures.twoFingers) { onGestures(gestures.copy(twoFingers = it)) }
                choices("Two-finger double tap", taps, gestures.twoFingerTap) { onGestures(gestures.copy(twoFingerTap = it)) }
                choices("Three-finger double tap", taps, gestures.threeFingerTap) { onGestures(gestures.copy(threeFingerTap = it)) }
                @Composable
                fun toggle(label: String, on: Boolean, set: (Boolean) -> Unit) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        SkinSwitch(checked = on, onCheckedChange = set)
                        Spacer(Modifier.width(10.dp))
                        Text(label)
                    }
                }
                toggle("Lock zoom", gestures.zoomLocked) { onGestures(gestures.copy(zoomLocked = it)) }
                toggle("Double-tap with one finger to zoom", gestures.oneFingerDoubleTap == DOUBLE_TAP_ZOOM) {
                    onGestures(gestures.copy(oneFingerDoubleTap = if (it) DOUBLE_TAP_ZOOM else EDGE_HIDE_CHROME))
                }
                toggle("Long-press to open the menu", gestures.longPressMenu) { onGestures(gestures.copy(longPressMenu = it)) }
                toggle("Mark linked objects in blue", gestures.linkOverlay) { onGestures(gestures.copy(linkOverlay = it)) }
                toggle("Back to the previous tool after erasing", gestures.eraserReturns) { onGestures(gestures.copy(eraserReturns = it)) }
                choices("Writing with the pen button held", listOf(PEN_BUTTON_ERASE to "Eraser",
                    PEN_BUTTON_LASSO to "Lasso"),
                    gestures.penButton.takeIf { it == PEN_BUTTON_LASSO } ?: PEN_BUTTON_ERASE) { onGestures(gestures.copy(penButton = it)) }
                Text("If your palm touches the screen, set one finger to 'Ignore' and two fingers to 'Scroll'. In Draw mode, two fingers move the page.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/**
 * Where a selection's link goes: a page of this note, a page of another note,
 * or a web address. Saving blank removes the link.
 */
@Composable
internal fun LinkDialog(
    current: String?,
    pageCount: Int,
    notes: List<NoteMeta>,
    pageId: (Int) -> String?,
    onSave: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var kind by remember { mutableIntStateOf(when {
        current == null || current.startsWith("page:") -> 0
        current.startsWith("note:") -> 1
        else -> 2
    }) }
    var page by remember { mutableStateOf("1") }
    var url by remember { mutableStateOf(current?.takeIf { kind == 2 }.orEmpty()) }
    var other by remember { mutableStateOf(notes.firstOrNull { current?.startsWith("note:${it.id}") == true }) }
    val pageNumber = page.toIntOrNull()
    val target = when (kind) {
        0 -> pageNumber?.takeIf { it in 1..pageCount }?.let { pageId(it - 1) }?.let { "page:$it" }
        1 -> other?.let { "note:${it.id}#${((pageNumber ?: 1) - 1).coerceAtLeast(0)}" }
        else -> url.trim().takeIf { it.startsWith("http://") || it.startsWith("https://") }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Link") },
        text = {
            Column {
                if (current != null) Text("Current: $current", style = MaterialTheme.typography.bodySmall)
                Row {
                    listOf("Page in this note", "Another note", "Web address").forEachIndexed { i, label ->
                        SettingsChoiceChip(selected = kind == i, onClick = { kind = i }, label = label,
                            modifier = Modifier.padding(end = Ui.Space.s))
                    }
                }
                when (kind) {
                    2 -> OutlinedTextField(url, { url = it }, label = { Text("https://…") }, singleLine = true)
                    else -> {
                        if (kind == 1) LazyColumn(Modifier.heightIn(max = 200.dp)) {
                            items(notes, key = { it.id }) { n ->
                                Text(n.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    color = if (other?.id == n.id) MaterialTheme.colorScheme.primary else Color.Unspecified,
                                    modifier = Modifier.fillMaxWidth().clickable { other = n }.padding(8.dp))
                            }
                        }
                        OutlinedTextField(page, { page = it.filter(Char::isDigit).take(5) },
                            label = { Text(if (kind == 0) "Page (1–$pageCount)" else "Page") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(target) }, enabled = target != null) { Text("Link") } },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onSave(null) }) { Text("Remove link") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** Objects kept for reuse: tap to paste, hold to tag or remove; tags filter the list. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryDialog(store: NoteStore, onPaste: (InkClipboard.Clip) -> Unit, onDismiss: () -> Unit) {
    var revision by remember { mutableIntStateOf(0) }
    val items = remember(revision) { store.library() }
    var filter by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<NoteStore.LibraryItem?>(null) }
    val tags = items.flatMap { it.tags }.distinct().sorted()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Library") },
        text = {
            Column {
                if (tags.isNotEmpty()) Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Ui.Space.s),
                ) {
                    tags.forEach { tag ->
                        FilterChip(selected = filter == tag, onClick = { filter = if (filter == tag) null else tag },
                            label = { Text("#$tag") })
                    }
                }
                if (items.isEmpty()) Text("Select with the lasso and tap 'Add to library' to keep it here.",
                    style = MaterialTheme.typography.bodySmall)
                LazyVerticalGrid(GridCells.Adaptive(96.dp), Modifier.heightIn(max = Ui.Size.dialogBody)) {
                    items(items.filter { filter == null || filter in it.tags }, key = { it.id }) { item ->
                        val preview = remember(item.id) {
                            runCatching { android.graphics.BitmapFactory.decodeFile(item.preview.path) }.getOrNull()
                        }
                        Column(
                            Modifier
                                .padding(4.dp)
                                .combinedClickable(
                                    onClick = { store.libraryClip(item.id)?.let(onPaste) },
                                    onLongClick = { editing = item },
                                ),
                        ) {
                            Box(Modifier.size(88.dp).clip(Ui.Shape.preview).background(Color.White), contentAlignment = Alignment.Center) {
                                if (preview != null) Image(preview.asImageBitmap(), null, contentScale = ContentScale.Fit)
                            }
                            if (item.tags.isNotEmpty()) Text(item.tags.joinToString(" ") { "#$it" },
                                style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
    editing?.let { item ->
        var text by remember(item.id) { mutableStateOf(item.tags.joinToString(", ")) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Library item") },
            text = { OutlinedTextField(text, { text = it }, label = { Text("Tags (comma-separated)") }, singleLine = true) },
            confirmButton = { TextButton(onClick = {
                store.setLibraryTags(item.id, text.split(','))
                editing = null
                revision++
            }) { Text("Save") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { store.deleteLibraryItem(item.id); editing = null; revision++ }) { Text("Delete") }
                    TextButton(onClick = { editing = null }) { Text("Cancel") }
                }
            },
        )
    }
}

/** The master password, typed twice, and a hint for the day it is forgotten. */
@Composable
internal fun SetPasswordDialog(onSet: (String, String) -> Unit, onDismiss: () -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf("") }
    val ok = first.length >= 4 && first == second
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create a note password") },
        text = {
            Column {
                Text("All locked notes share this one password. It is stored only on this device and can't be recovered if you forget it.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(first, { first = it }, label = { Text("Password (4+ characters)") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                OutlinedTextField(second, { second = it }, label = { Text("Confirm password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = second.isNotEmpty() && second != first)
                OutlinedTextField(hint, { hint = it }, label = { Text("Hint (optional)") }, singleLine = true)
            }
        },
        confirmButton = { TextButton(onClick = { onSet(first, hint.trim()) }, enabled = ok) { Text("Lock") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Asks for the master password, or the device's fingerprint or face first where there is one. */
@Composable
internal fun UnlockDialog(lock: NoteLock, title: String, onUnlocked: () -> Unit, onDismiss: () -> Unit) {
    val activity = LocalActivity.current
    var password by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (activity != null) lock.askBiometric(activity, "Open \"$title\"") { passed -> if (passed) onUnlocked() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Locked note") },
        text = {
            Column {
                Text(title, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(password, { password = it; wrong = false }, label = { Text("Password") },
                    singleLine = true, isError = wrong,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
                if (wrong && lock.hint.isNotBlank()) Text("Hint: ${lock.hint}", style = MaterialTheme.typography.bodySmall)
                else if (wrong) Text("Wrong password", color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (lock.check(password)) onUnlocked() else wrong = true },
                enabled = password.isNotEmpty()) { Text("Open") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The picked pictures in the order they will become pages; ▲▼ to change it. */
@Composable
internal fun ImageOrderDialog(uris: List<Uri>, onDismiss: () -> Unit, onConfirm: (List<Uri>) -> Unit) {
    val context = LocalContext.current
    val order = remember { mutableStateListOf<Uri>().apply { addAll(uris) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Order of ${countNoun(order.size, "image")}") },
        text = {
            LazyColumn(Modifier.heightIn(max = Ui.Size.dialogBody)) {
                items(order.toList(), key = { it.toString() }) { uri ->
                    val at = order.indexOf(uri)
                    val thumb = remember(uri) {
                        runCatching {
                            context.contentResolver.loadThumbnail(uri, android.util.Size(160, 160), null)
                        }.getOrNull()
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${at + 1}", Modifier.width(28.dp))
                        if (thumb != null) Image(thumb.asImageBitmap(), null, Modifier.size(56.dp), contentScale = ContentScale.Crop)
                        Spacer(Modifier.weight(1f))
                        TextButton(enabled = at > 0, onClick = { order.add(at - 1, order.removeAt(at)) }) { Text("▲") }
                        TextButton(enabled = at < order.lastIndex, onClick = { order.add(at + 1, order.removeAt(at)) }) { Text("▼") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(order.toList()) }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Deleted notes, restorable until they age out after [NoteStore.TRASH_DAYS] days. */
@Composable
internal fun TrashDialog(store: NoteStore, onChanged: () -> Unit, onDismiss: () -> Unit) {
    var revision by remember { mutableIntStateOf(0) }
    val trashed = remember(revision) { store.trashed() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Trash") },
        text = {
            if (trashed.isEmpty()) {
                Text("Trash is empty", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else LazyColumn(Modifier.heightIn(max = Ui.Size.dialogBody)) {
                items(trashed, key = { it.id }) { note ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(note.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "Deleted ${dateFormat.format(Date(note.trashedAt))} · ${countNoun(note.pageCount, "page")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = {
                            store.restoreFromTrash(note.id)
                            revision++
                            onChanged()
                        }) { Text("Restore") }
                        TextButton(onClick = {
                            store.delete(note.id)
                            revision++
                        }) { Text("Delete forever") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        // Emptying cannot be undone, so it still asks - in place, the button
        // itself opening into the question (Todo.md, A5), not a second dialog.
        dismissButton = if (trashed.isNotEmpty()) {
            { ConfirmInPlace("Empty", "Delete ${countNoun(trashed.size, "note")} for good") {
                store.emptyTrash()
                revision++
            } }
        } else null,
    )
}

/** The picked file's own name, so an imported PDF is not called "제목 없음". */
internal fun uriDisplayName(context: android.content.Context, uri: Uri): String {
    val name = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull()
    return importedTitle(name ?: "Imported PDF")
}


/**
 * Hands selected text to other apps: ACTION_PROCESS_TEXT reaches translators
 * and dictionaries, ACTION_SEND the share sheet. Nothing installed, nothing happens.
 */
internal fun sendSelectedText(context: android.content.Context, text: String, action: String) {
    val intent = android.content.Intent(action).apply {
        type = "text/plain"
        if (action == android.content.Intent.ACTION_PROCESS_TEXT) {
            putExtra(android.content.Intent.EXTRA_PROCESS_TEXT, text)
            putExtra(android.content.Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        } else putExtra(android.content.Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(android.content.Intent.createChooser(intent, null)) }
        .onFailure { KToast.makeText(context, "No app can open this", Toast.LENGTH_SHORT).show() }
}

/**
 * The size [region] will come out at for [size]: the selection's aspect ratio,
 * held within the bitmap budget and, on a PDF page, within what the PDF renders.
 */
internal fun captureOutputPlan(region: CaptureRegion, size: CaptureSize): CapturePlan = planCapture(
    region.rect.width(), region.rect.height(), size, region.screenScale,
    BitmapBudget.bytes(), BitmapBudget.MAX_SIDE,
    if (region.onPdf) PdfSource.cropSideLimit() else null,
)

/**
 * What came back from a capture: how big and in what format it is kept, and
 * what to do with it. [bitmap] is only the preview; every action gets the
 * capture rendered again at the size picked here.
 */
@Composable
internal fun CaptureDialog(
    bitmap: Bitmap,
    region: CaptureRegion?,
    options: CaptureOptions,
    onOptions: (CaptureOptions) -> Unit,
    /** True while the chosen size is being rendered. */
    busy: Boolean,
    onPaste: () -> Unit,
    onCarryLinked: (() -> Unit)? = null,
    onAttach: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
) {
    val plan = remember(region, options.size) { region?.let { captureOutputPlan(it, options.size) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Capture") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .clip(Ui.Shape.preview),
                )
                // Each option group is a label and a row of chips, a section
                // gap apart, the same rhythm as the tool settings.
                if (region != null) {
                    Spacer(Modifier.height(Ui.Space.m))
                    Text("Size", style = MaterialTheme.typography.labelMedium)
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(Ui.Space.s),
                    ) {
                        for (size in CaptureSize.entries) {
                            SettingsChoiceChip(
                                selected = options.size == size,
                                onClick = { onOptions(options.copy(size = size)) },
                                label = size.label,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(Ui.Space.s))
                Text("Format", style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(Ui.Space.s),
                ) {
                    for (format in CaptureFormat.entries) {
                        SettingsChoiceChip(
                            selected = options.format == format,
                            onClick = { onOptions(options.copy(format = format)) },
                            label = format.label,
                        )
                    }
                    if (options.format == CaptureFormat.JPEG) {
                        for (quality in CaptureOptions.JPEG_QUALITIES) {
                            SettingsChoiceChip(
                                selected = options.jpegQuality == quality,
                                onClick = { onOptions(options.copy(jpegQuality = quality)) },
                                label = "Quality $quality",
                            )
                        }
                    }
                }
                plan?.let {
                    Text(
                        "${it.width} × ${it.height} px",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = Ui.Space.s),
                    )
                    captureLimitMessage(it.limit, BitmapBudget.MAX_SIDE, PdfSource.cropSideLimit())?.let { note ->
                        Text(note, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (busy) {
                    androidx.compose.material3.LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().padding(top = Ui.Space.s),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onPaste, enabled = !busy) { Text("Paste on this page") } },
        dismissButton = {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                if (onCarryLinked != null) {
                    TextButton(onClick = onCarryLinked, enabled = !busy) { Text("Carry as link") }
                }
                TextButton(onClick = onAttach, enabled = !busy) { Text("Attach to AI") }
                TextButton(onClick = onSave, enabled = !busy) { Text("Save") }
                TextButton(onClick = onShare, enabled = !busy) { Text("Share") }
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        },
    )
}

@Composable
internal fun PageExportDialog(
    pageCount: Int,
    onDismiss: () -> Unit,
    onExport: (Boolean, PageExportOptions) -> Unit,
) {
    var first by remember { mutableStateOf("1") }
    var last by remember(pageCount) { mutableStateOf(pageCount.toString()) }
    var png by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(ExportPageSize.ORIGINAL) }
    var rotation by remember { mutableIntStateOf(0) }
    var raster by remember { mutableStateOf(false) }
    var invert by remember { mutableStateOf(false) }
    val from = first.toIntOrNull()
    val to = last.toIntOrNull()
    val valid = from != null && to != null && from >= 1 && to >= from && to <= pageCount
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export pages") },
        text = { Column {
            Text("Format")
            Row(horizontalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                FilterChip(selected = !png, onClick = { png = false }, label = { Text("PDF") })
                FilterChip(selected = png, onClick = { png = true }, label = { Text("PNG") })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                OutlinedTextField(first, { first = it.filter(Char::isDigit) },
                    label = { Text("From page") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(last, { last = it.filter(Char::isDigit) },
                    label = { Text("To page") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(Ui.Space.s))
            Text("Size")
            Row(horizontalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                listOf(
                    ExportPageSize.ORIGINAL to "Original", ExportPageSize.A4 to "A4",
                    ExportPageSize.LETTER to "Letter",
                ).forEach { (value, label) ->
                    FilterChip(selected = size == value, onClick = { size = value },
                        label = { Text(label) })
                }
            }
            Text("Rotation")
            Row(horizontalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                listOf(0, 90, 180, 270).forEach { value ->
                    FilterChip(selected = rotation == value, onClick = { rotation = value },
                        label = { Text("${value}°") })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                if (!png) FilterChip(selected = raster, onClick = { raster = !raster }, label = { Text("Image PDF") })
                FilterChip(selected = invert, onClick = { invert = !invert }, label = { Text("Invert colors") })
            }
            if (png) Text("PNGs go to the Gallery (Pictures/Notesis), one per page.",
                style = MaterialTheme.typography.bodySmall)
        } },
        confirmButton = { TextButton(enabled = valid, onClick = {
            onExport(png, PageExportOptions(from!!, to!!, size, rotation, raster = raster && !png, invert = invert))
        }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun NameDialog(
    userTemplates: List<UserPageTemplate>,
    onAddTemplate: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (String, NoteKind, PageBackground, String?) -> Unit,
    templateFile: (String) -> java.io.File,
    onRenameTemplate: (String, String) -> Boolean,
    onDeleteTemplate: (String) -> Boolean,
    onMoveTemplate: (String, Int) -> Boolean,
    onAddPdfTemplate: () -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(NoteKind.INK) }
    var background by remember { mutableStateOf(PageBackground.BLANK) }
    var templateId by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New note") },
        text = {
            Column(Modifier.heightIn(max = Ui.Size.dialogBody).verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text("Name") },
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(selected = kind == NoteKind.INK, onClick = { kind = NoteKind.INK }, label = { Text("Handwritten note") })
                    Spacer(Modifier.width(8.dp))
                    FilterChip(selected = kind == NoteKind.MARKDOWN, onClick = { kind = NoteKind.MARKDOWN }, label = { Text("Markdown (.md)") })
                }
                Text(
                    if (kind == NoteKind.MARKDOWN) "Saved as a note.md file that Obsidian can open." else "A paper notebook for pens and text boxes.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (kind == NoteKind.INK) {
                    Spacer(Modifier.height(12.dp))
                    Text("First page template", style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(Ui.Space.xs))
                    PaperPicker(
                        selectedPlain = background,
                        selectedTemplate = templateId,
                        userTemplates = userTemplates,
                        templateFile = templateFile,
                        onPlain = { background = it; templateId = null },
                        onTemplate = { templateId = it; background = PageBackground.CUSTOM },
                        onRenameTemplate = onRenameTemplate,
                        onDeleteTemplate = { id -> onDeleteTemplate(id).also { if (it && templateId == id) { templateId = null; background = PageBackground.BLANK } } },
                        onMoveTemplate = onMoveTemplate,
                    )
                    Row {
                        TextButton(onClick = onAddTemplate) { Text("+ Add image template") }
                        TextButton(onClick = onAddPdfTemplate) { Text("Add a PDF page as a template") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(title, kind, background, templateId) }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}


/**
 * Writes [bitmap] into the shared Pictures/Notesis album, where the gallery
 * finds it. Scoped storage (minSdk 29) needs no permission for this.
 */
internal fun saveToGallery(
    context: android.content.Context,
    name: String,
    bitmap: Bitmap,
    format: CaptureFormat = CaptureFormat.PNG,
    jpegQuality: Int = 90,
): Boolean {
    val resolver = context.contentResolver
    val values = android.content.ContentValues().apply {
        put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
        put(android.provider.MediaStore.Images.Media.MIME_TYPE, format.mime)
        put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Notesis")
        put(android.provider.MediaStore.Images.Media.IS_PENDING, 1)
    }
    val uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
    val ok = runCatching {
        resolver.openOutputStream(uri)?.use { compressCapture(bitmap, format, jpegQuality, it) } == true
    }.getOrDefault(false)
    // A half-written picture would sit in the gallery as a broken tile.
    if (!ok) { resolver.delete(uri, null, null); return false }
    values.clear()
    values.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0)
    resolver.update(uri, values, null, null)
    return true
}

/** [bitmap] into [out] as [format]; PNG ignores [jpegQuality]. */
internal fun compressCapture(bitmap: Bitmap, format: CaptureFormat, jpegQuality: Int, out: java.io.OutputStream): Boolean =
    when (format) {
        CaptureFormat.PNG -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        CaptureFormat.JPEG -> bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality.coerceIn(1, 100), out)
    }

/** A capture written where another app is allowed to read it. */
internal fun captureUri(
    context: android.content.Context,
    bitmap: Bitmap,
    format: CaptureFormat = CaptureFormat.PNG,
    jpegQuality: Int = 90,
): Uri? {
    val shared = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
    val file = java.io.File(shared, "capture.${format.extension}")
    val written = runCatching {
        file.outputStream().use { compressCapture(bitmap, format, jpegQuality, it) }
    }.getOrDefault(false)
    if (!written) return null
    return androidx.core.content.FileProvider.getUriForFile(
        context,
        context.packageName + ".files",
        file,
    )
}

/** Copies [file] where the share sheet may read it and offers it to other apps. */
internal fun shareFile(context: android.content.Context, file: java.io.File, mime: String) {
    val shared = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
    val copy = java.io.File(shared, file.name)
    if (runCatching { file.copyTo(copy, overwrite = true) }.isFailure) return
    val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", copy)
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = mime
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(android.content.Intent.createChooser(intent, null))
}

/** Hands the captured region to whatever the user picks in the share sheet. */
internal fun shareBitmap(
    context: android.content.Context,
    bitmap: Bitmap,
    format: CaptureFormat = CaptureFormat.PNG,
    jpegQuality: Int = 90,
) {
    val uri = captureUri(context, bitmap, format, jpegQuality) ?: return
    val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = format.mime
        putExtra(android.content.Intent.EXTRA_STREAM, uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(android.content.Intent.createChooser(intent, "Share capture"))
}


@Composable
internal fun PageSizeDialog(width: Float, height: Float, onDismiss: () -> Unit, onSize: (Float, Float, Boolean) -> Unit) {
    var w by remember { mutableStateOf((width * PX_300_PER_UNIT).roundToInt().toString()) }
    var h by remember { mutableStateOf((height * PX_300_PER_UNIT).roundToInt().toString()) }
    var all by remember { mutableStateOf(false) }
    val pw = w.toIntOrNull()?.takeIf { it in PAGE_PX_RANGE }
    val ph = h.toIntOrNull()?.takeIf { it in PAGE_PX_RANGE }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Page size") },
        text = {
            Column {
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    PAGE_SIZES.forEach { (name, size) ->
                        TextButton(onClick = { w = size.first.toString(); h = size.second.toString() }) { Text(name) }
                    }
                    TextButton(onClick = { val t = w; w = h; h = t }) { Text("Swap ↔") }
                }
                Row {
                    OutlinedTextField(w, { w = it.filter(Char::isDigit).take(4) }, label = { Text("Width px") },
                        singleLine = true, isError = pw == null, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(h, { h = it.filter(Char::isDigit).take(4) }, label = { Text("Height px") },
                        singleLine = true, isError = ph == null, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                Text("At 300 dpi, 100–9,999 px", style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = all, onCheckedChange = { all = it })
                    Text("Apply to all non-PDF pages")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = pw != null && ph != null, onClick = {
                onSize(pw!! / PX_300_PER_UNIT, ph!! / PX_300_PER_UNIT, all)
            }) { Text("Apply") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Page number in, page index out. Shared by the page panel and the Ctrl+Alt+G shortcut. */
@Composable
internal fun PageRangeDialog(pageCount: Int, onDismiss: () -> Unit, onChoose: (Int, Int) -> Unit) {
    var from by remember { mutableStateOf("1") }
    var to by remember { mutableStateOf("$pageCount") }
    val a = from.toIntOrNull()?.takeIf { it in 1..pageCount }
    val b = to.toIntOrNull()?.takeIf { it in 1..pageCount }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select pages") },
        text = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
                OutlinedTextField(from, { from = it.filter(Char::isDigit).take(6) }, label = { Text("From") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f))
                Text("–")
                OutlinedTextField(to, { to = it.filter(Char::isDigit).take(6) }, label = { Text("To") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f))
            }
        },
        confirmButton = {
            TextButton(onClick = { if (a != null && b != null) onChoose(a, b) }, enabled = a != null && b != null) {
                Text("Select")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun GoToPageDialog(pageCount: Int, onGo: (Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val target = text.toIntOrNull()?.takeIf { it in 1..pageCount }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Go to page") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.filter(Char::isDigit).take(6) },
                label = { Text("1–$pageCount") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = {
            TextButton(onClick = { target?.let { onGo(it - 1) }; onDismiss() }, enabled = target != null) {
                Text("Go")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}


/** A floating panel's card, or for a pane of a split, only the desk its page lies on. */
@Composable
internal fun PaneFrame(pinned: Boolean, ground: Color, border: Brush, shape: Shape, content: @Composable () -> Unit) {
    if (pinned) {
        Box(Modifier.fillMaxSize().background(ground)) { content() }
    } else {
        SkinSurface(
            modifier = Modifier.fillMaxSize()
                // 유리 표면이 밝은 페이지와 겹쳐도 팝업 외곽을 잃지 않도록 밝은 림과
                // 테마 윤곽색을 함께 사용합니다.
                .border(1.5.dp, border, shape),
            corner = Ui.Corner.card,
        ) { content() }
    }
}
