package com.notesis

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Under this many notes the library is short enough to see whole, and a board of the same notes above it would only repeat them. */
internal const val BOARD_FROM = 4

/** The board holds one note large and two small. */
internal const val BOARD_NOTES = 3

/** Narrower than this, in dp, the board stacks rather than standing side by side. */
private const val BOARD_WIDE_FROM = 600f

/**
 * The notes to go on with, first the one left last: as they were opened, then
 * by when they were changed. Nothing for a library too short to need it.
 */
internal fun <T> boardNotes(all: List<T>, opened: List<String>, id: (T) -> String, modified: (T) -> Long): List<T> {
    if (all.size < BOARD_FROM) return emptyList()
    val byId = all.associateBy(id)
    return (opened.mapNotNull { byId[it] } + all.sortedByDescending(modified)).distinctBy(id).take(BOARD_NOTES)
}

/** The page to say a note was left on, from 1, kept inside a note that may have lost pages since. */
internal fun boardPage(lastPage: Int, pages: Int): Int = (lastPage + 1).coerceIn(1, pages.coerceAtLeast(1))

/**
 * The top of the library: the note left last, large, with where it was left
 * and its page standing up out of the card's foot, and the two before it
 * small. The sizes say which is the likelier one to open; nothing else on the
 * screen is as big.
 */
@Composable
internal fun ContinueBoard(
    notes: List<NoteMeta>,
    now: Long,
    lastPage: (String) -> Int,
    onOpen: (NoteMeta, Rect?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val first = notes.firstOrNull() ?: return
    val rest = notes.drop(1)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        if (maxWidth.value >= BOARD_WIDE_FROM) {
            Row(Modifier.fillMaxWidth().height(BOARD_HEIGHT), horizontalArrangement = Arrangement.spacedBy(Ui.Space.m)) {
                BoardHero(first, now, lastPage(first.id), Modifier.weight(1.7f).fillMaxHeight(), onOpen)
                if (rest.isNotEmpty()) Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Ui.Space.m)) {
                    rest.forEach { BoardRow(it, now, lastPage(it.id), Modifier.weight(1f).fillMaxWidth(), onOpen) }
                }
            }
        } else Column(verticalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
            BoardHero(first, now, lastPage(first.id), Modifier.fillMaxWidth().height(BOARD_HEIGHT_NARROW), onOpen, narrow = true)
            rest.forEach { BoardRow(it, now, lastPage(it.id), Modifier.fillMaxWidth().height(72.dp), onOpen) }
        }
    }
}

private val BOARD_HEIGHT = 216.dp
private val BOARD_HEIGHT_NARROW = 184.dp

@Composable
private fun BoardHero(note: NoteMeta, now: Long, lastPage: Int, modifier: Modifier,
    onOpen: (NoteMeta, Rect?) -> Unit, narrow: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    val pageWidth = if (narrow) 108.dp else 160.dp
    val contact = remember { MutableInteractionSource() }
    val hovered by contact.collectIsHoveredAsState()
    val moves = rememberMotionAllowed()
    // Under the pen the page is drawn a little way out of the card, as one is from a folder.
    val lift = animateFloatAsState(if (hovered && moves) 1f else 0f, MaterialMotion.hover(), label = "board page")
    val page = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Row(
        modifier.contactMotion(contact).clip(Ui.Shape.sheet).background(libraryCard())
            .border(0.75.dp, scheme.outlineVariant.copy(alpha = 0.55f), Ui.Shape.sheet)
            .clickable(contact, LocalIndication.current, role = Role.Button) { onOpen(note, page[0].bounds()) }
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = if (narrow) Ui.Space.l else Ui.Space.xl),
        horizontalArrangement = Arrangement.spacedBy(Ui.Space.l),
    ) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = Ui.Space.l)) {
            Text("Continue writing", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant, maxLines = 1)
            Spacer(Modifier.height(Ui.Space.xs))
            Text(note.title, style = (if (narrow) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall).copy(fontWeight = FontWeight.Bold),
                color = scheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(Ui.Space.xs))
            BoardWhere(note, now, lastPage)
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.height(Ui.Size.button).clip(Ui.Shape.pill).background(scheme.primary).padding(horizontal = Ui.Space.l),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Ui.Space.s),
            ) {
                Text("Continue", style = MaterialTheme.typography.labelLarge, color = scheme.onPrimary, maxLines = 1)
                Icon(Reicons.ChevronRight, contentDescription = null, tint = scheme.onPrimary, modifier = Modifier.size(Ui.Icon.small))
            }
        }
        // The page runs off the card's foot; what shows is its head, where the title is.
        Box(Modifier.fillMaxHeight().width(pageWidth), contentAlignment = Alignment.TopCenter) {
            BoardPicture(note, Modifier.wrapContentHeight(Alignment.Top, unbounded = true).offset(y = if (narrow) Ui.Space.xl + Ui.Space.l else Ui.Space.l)
                .graphicsLayer { translationY = -6.dp.toPx() * lift.value; rotationZ = -1.5f * lift.value }
                .onPlaced { page[0] = it }
                .size(pageWidth, pageWidth * 4f / 3f), Ui.Shape.control)
        }
    }
}

@Composable
private fun BoardRow(note: NoteMeta, now: Long, lastPage: Int, modifier: Modifier, onOpen: (NoteMeta, Rect?) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val contact = remember { MutableInteractionSource() }
    val page = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Row(
        modifier.contactMotion(contact).clip(Ui.Shape.sheet).background(libraryCard())
            .border(0.75.dp, scheme.outlineVariant.copy(alpha = 0.55f), Ui.Shape.sheet)
            .clickable(contact, LocalIndication.current, role = Role.Button) { onOpen(note, page[0].bounds()) }
            .semantics(mergeDescendants = true) {}
            .padding(Ui.Space.m),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Ui.Space.m),
    ) {
        BoardPicture(note, Modifier.fillMaxHeight().aspectRatio(0.75f).onPlaced { page[0] = it }, Ui.Shape.chip)
        Column(Modifier.weight(1f)) {
            Text(note.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BoardWhere(note, now, lastPage)
        }
        Icon(Reicons.ChevronRight, contentDescription = null, tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(Ui.Icon.small).contactMotion(contact, reach = ContactMotion.ICON))
    }
}

/** Where the note was left and when: "Page 3 of 12", then "Today". */
@Composable
private fun BoardWhere(note: NoteMeta, now: Long, lastPage: Int) {
    val style = MaterialTheme.typography.bodyMedium
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
        if (note.pageCount > 1) {
            Text("Page ${boardPage(lastPage, note.pageCount)} of ${note.pageCount}", style = style, color = quiet, maxLines = 1)
            Text("·", style = style, color = quiet)
        }
        Text(TIME_BUCKETS[timeBucket(note.modified, now)], style = style, color = quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A note's page on the board: its picture, or plain paper with the note's mark where it has none or is locked. */
@Composable
private fun BoardPicture(note: NoteMeta, modifier: Modifier, shape: androidx.compose.ui.graphics.Shape) {
    val scheme = MaterialTheme.colorScheme
    val picture = rememberFileBitmap(if (note.locked) null else note.thumbnail, NOTE_CARD_PICTURE_PX)
    Box(modifier.clip(shape).background(notePaper()).border(Dp.Hairline, scheme.outlineVariant, shape),
        contentAlignment = Alignment.Center) {
        if (picture != null && !note.locked) Image(picture.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter, modifier = Modifier.fillMaxSize())
        else Icon(if (note.locked) Reicons.Lock else if (note.kind == NoteKind.MARKDOWN) Reicons.Description else Reicons.Edit,
            contentDescription = if (note.locked) "Locked note" else null, tint = scheme.outline, modifier = Modifier.size(Ui.Icon.regular))
    }
}

/** The colour of a note's paper on the library: the look's own, else a warm white, or a raised grey in the dark. */
@Composable
internal fun notePaper(): Color = HomeLooks.look.colors(isDarkTheme())?.paper
    ?: if (isDarkTheme()) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFFDFCF8)

/** What a card of the library stands on: always a step up from the ground, in the dark as in the light. */
@Composable
internal fun libraryCard(): Color = HomeLooks.look.colors(isDarkTheme())?.card
    ?: if (isDarkTheme()) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surfaceContainerLowest

private fun LayoutCoordinates?.bounds(): Rect? = this?.takeIf { it.isAttached }?.boundsInRoot()
