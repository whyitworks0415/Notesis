@file:Suppress("RestrictedApi")

package com.notesis

import android.os.Build
import android.os.Debug
import android.os.Process
import android.os.Trace
import android.os.SystemClock
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.AttributeSet
import android.util.LruCache
import android.view.Choreographer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.ink.authoring.ExperimentalLatencyDataApi
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.authoring.latency.LatencyData
import androidx.ink.authoring.latency.LatencyDataCallback
import androidx.ink.brush.Brush
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.BrushPaint
import androidx.ink.brush.ExperimentalInkCustomBrushApi
import androidx.ink.brush.SelfOverlap
import androidx.ink.brush.StockBrushes
import androidx.ink.brush.TextureBitmapStore
import androidx.ink.geometry.ImmutableAffineTransform
import androidx.ink.geometry.ImmutableBox
import androidx.ink.geometry.ImmutableSegment
import androidx.ink.geometry.ImmutableVec
import androidx.ink.geometry.MutableVec
import androidx.ink.geometry.Intersection
import androidx.ink.geometry.PartitionedMesh
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.rendering.android.view.ViewStrokeRenderer
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.StrokeInput
import androidx.ink.strokes.Stroke
import androidx.input.motionprediction.MotionEventPredictor
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.atan2


import com.notesis.InkCanvasView.Edit

/** Places a picture in the middle of the page now on screen. */
fun InkCanvasView.insertImage(imageId: String, aspect: Float) {
    val index = currentPage.coerceIn(0, document.pages.size - 1)
    val page = document.pages[index]
    val width = page.width * IMAGE_INSERT_FRACTION
    val height = if (aspect > 0f) width / aspect else width
    val image = PageImage(
        id = imageId,
        x = (page.width - width) / 2f,
        y = (page.height - height) / 2f,
        width = width,
        height = height,
    )
    page.images += image
    undoStack += Edit.ImageAdded(page, image)
    redoStack.clear()
    select(image, page)
    afterEdit(page)
}


fun InkCanvasView.selectedTextBox(): PageImage? = selectedImage?.takeIf { it.textContent != null }


/** Where point [x], [y] of page [pageIndex] is in the window, in pixels. */
fun InkCanvasView.windowPointOfPage(pageIndex: Int, x: Float, y: Float): android.graphics.PointF {
    val point = floatArrayOf(document.leftOf(pageIndex) + x, document.topOf(pageIndex) + y)
    documentToScreen.mapPoints(point)
    val at = IntArray(2)
    getLocationInWindow(at)
    return android.graphics.PointF(point[0] + at[0], point[1] + at[1])
}


/** How many screen pixels a page unit is at the zoom in use. */
fun InkCanvasView.pageScaleOnScreen(): Float = currentScale()


/** Whether a page index from this view (as [pageIndexOfImage] gives it) means off the pages, the whiteboard. */
fun InkCanvasView.isBoard(index: Int): Boolean = index == BOARD_INDEX


/** The page a picture or text box is on, [BOARD_INDEX] for one off the pages, or -1. */
fun InkCanvasView.pageIndexOfImage(image: PageImage): Int {
    if (document.board.images.any { it === image }) return BOARD_INDEX
    return document.pages.indexOfFirst { page -> page.images.any { it === image } }
}


fun InkCanvasView.putTextBox(imageId: String, bitmapWidth: Int, bitmapHeight: Int, content: TextBoxContent,
    replacing: PageImage? = null, at: Triple<Int, Float, Float>? = null, box: Int = PageImage.BOX_NONE) {
    val page = if (replacing != null) {
        (document.pages.firstOrNull { replacing in it.images } ?: document.board.takeIf { replacing in it.images }) ?: return
    } else pageOf(at?.first ?: currentPage) ?: return
    // Single source of truth: page dimensions come from measureTextBox, never from a
    // potentially downsampled archival PNG bitmap.
    val metrics = measureTextBox(content, TEXT_BOX_SCALE)
    val boxWidth = metrics.pageWidth
    val boxHeight = metrics.pageHeight
    val image = replacing?.copy(id = imageId, width = boxWidth, height = boxHeight, textContent = content)
        ?: PageImage(imageId, at?.second ?: (page.width - boxWidth).coerceAtLeast(0f) / 2f,
            at?.third ?: (page.height - boxHeight).coerceAtLeast(0f) / 2f,
            boxWidth, boxHeight, content, box = box)
    if (replacing != null) {
        val at = page.images.indexOf(replacing)
        page.images[at] = image
        undoStack += Edit.ImageReplaced(page, replacing, image, at)
    } else {
        page.images += image
        undoStack += Edit.ImageAdded(page, image)
    }
    redoStack.clear()
    select(image, page)
    afterEdit(page)
}


fun InkCanvasView.deleteSelectedImage() {
    val image = selectedImage ?: return
    val page = selectedImagePage ?: return
    val at = page.images.indexOf(image)
    if (at < 0) return
    page.images.removeAt(at)
    undoStack += Edit.ImageRemoved(page, image, at)
    redoStack.clear()
    select(null, null)
    afterEdit(page)
}


fun InkCanvasView.clearImageSelection() = select(null, null)


fun InkCanvasView.selectedPicture(): PageImage? = selectedImage?.takeIf { it.textContent == null && it.box == PageImage.BOX_NONE }


fun InkCanvasView.selectedImageBox(): Int = selectedImage?.box ?: PageImage.BOX_NONE


/**
 * Puts picture [imageId] where the part [area] (fractions of the selected
 * picture's box) of the selected picture was: a crop keeps what it kept in place.
 */
fun InkCanvasView.replaceSelectedImage(imageId: String, area: RectF = RectF(0f, 0f, 1f, 1f)) {
    val image = selectedImage ?: return
    val page = selectedImagePage ?: return
    val at = page.images.indexOf(image)
    if (at < 0) return
    val after = image.copy(
        id = imageId,
        x = image.x + area.left * image.width,
        y = image.y + area.top * image.height,
        width = area.width() * image.width,
        height = area.height() * image.height,
    )
    page.images[at] = after
    undoStack += Edit.ImageReplaced(page, image, after, at)
    redoStack.clear()
    select(after, page)
    afterEdit(page)
}


fun InkCanvasView.setSelectedImageOpacity(opacity: Float) {
    val image = selectedImage ?: return
    image.opacity = opacity.coerceIn(0.05f, 1f)
    selectedImagePage?.let { afterEdit(it) }
}


fun InkCanvasView.rotateSelectedImage(degrees: Float) {
    val image = selectedImage ?: return
    val page = selectedImagePage ?: return
    val at = page.images.indexOf(image)
    if (at < 0) return
    val after = image.copy().also { it.rotation = (image.rotation + degrees) % 360f }
    page.images[at] = after
    undoStack += Edit.ImageReplaced(page, image, after, at)
    redoStack.clear()
    select(after, page)
    afterEdit(page)
}


internal fun InkCanvasView.select(image: PageImage?, page: Page?) {
    selectedImage = image
    selectedImagePage = page
    dry.invalidate()
    onImageSelected?.invoke(image != null)
}


internal fun InkCanvasView.beginImageGesture(event: MotionEvent, index: Int) {
    val page = pageOf(index) ?: return
    pageLocalInto(event.x, event.y, index, imageGrab)
    val x = imageGrab[0]
    val y = imageGrab[1]
    // The handle is a fixed size on screen, so it stays grabbable however
    // far the page is zoomed out.
    val grab = IMAGE_HANDLE_PX / currentScale()
    val hit = page.images.lastOrNull {
        (selectLocked || !it.locked) &&
        x >= it.x - grab && x <= it.x + it.width + grab &&
            y >= it.y - grab && y <= it.y + it.height + grab
    }
    if (hit == null) {
        select(null, null)
        // Open the editor only after the stylus lifts, so the dialog cannot
        // steal ACTION_UP and leave the canvas stuck in an active gesture.
        if (textMode) pendingTextPlacement = Triple(index, x, y)
        return
    }
    // A second tap on a text box or sticky note already in hand opens it for editing.
    if (hit === selectedImage && hit.textContent != null &&
        event.eventTime - lastImageTap < DOUBLE_TAP_MS && onEditTextBox != null) {
        lastImageTap = 0L
        pendingTextEdit = true
        return
    }
    lastImageTap = event.eventTime
    select(hit, page)
    resizingImage = hypot(x - (hit.x + hit.width), y - (hit.y + hit.height)) <= grab
    movingImage = !resizingImage
    if (movingImage && hit.box != PageImage.BOX_NONE) {
        // A container moves as a selection of itself and everything on it.
        clearLassoSelection()
        lassoPage = index
        lassoImages += hit
        addContainedBy(page, hit)
        recomputeLassoBounds()
        movingImage = false
        movingLasso = true
        liftedLassoStrokes = Collections.newSetFromMap(IdentityHashMap<Stroke, Boolean>()).apply { addAll(lassoStrokes) }
        lassoGrab[0] = x
        lassoGrab[1] = y
        lassoDx = 0f
        lassoDy = 0f
    }
}


/** Ink and pictures whose middles lie on [container], added to the lasso selection. */
internal fun InkCanvasView.addContainedBy(page: Page, container: PageImage) {
    if (container.collapsed) return
    val right = container.x + container.width
    val bottom = container.y + container.height
    for (stroke in dry.strokesIn(page, container.x, container.y, right, bottom)) {
        val b = stroke.shape.computeBoundingBox() ?: continue
        val cx = (b.xMin + b.xMax) / 2f
        val cy = (b.yMin + b.yMax) / 2f
        if (cx in container.x..right && cy in container.y..bottom && onActiveLayer(stroke) && stroke !in lassoStrokes) lassoStrokes += stroke
    }
    for (image in page.images) {
        if (image === container || lassoImages.any { it === image }) continue
        val cx = image.x + image.width / 2f
        val cy = image.y + image.height / 2f
        if (cx in container.x..right && cy in container.y..bottom) lassoImages += image
    }
}


/** Folds the selected sticky note to a tab, or unfolds it. */
fun InkCanvasView.toggleSelectedFolded() {
    val image = selectedImage ?: return
    val page = selectedImagePage ?: return
    foldSticky(page, image)
}


internal fun InkCanvasView.foldSticky(page: Page, image: PageImage) {
    val at = page.images.indexOf(image)
    if (at < 0 || image.box != PageImage.BOX_STICKY) return
    val after = if (image.collapsed) image.copy(width = image.expandedWidth, height = image.expandedHeight)
        .also { it.collapsed = false }
    else image.copy(width = PageImage.FOLDED_SIZE, height = PageImage.FOLDED_SIZE).also {
        it.collapsed = true
        it.expandedWidth = image.width
        it.expandedHeight = image.height
    }
    page.images[at] = after
    undoStack += Edit.ImageReplaced(page, image, after, at)
    redoStack.clear()
    select(after, page)
    afterEdit(page)
}


/** A finger tap on a folded sticky note opens it. True when there was one there. */
internal fun InkCanvasView.unfoldAt(screenX: Float, screenY: Float): Boolean {
    scratch[0] = screenX
    scratch[1] = screenY
    screenToDocument.mapPoints(scratch)
    val index = document.pageAt(scratch[0], scratch[1])
    if (index < 0) return false
    val page = document.pages[index]
    pageLocalInto(screenX, screenY, index, scratch)
    val hit = page.images.lastOrNull {
        it.collapsed && scratch[0] in it.x..(it.x + it.width) && scratch[1] in it.y..(it.y + it.height)
    } ?: return false
    foldSticky(page, hit)
    clearImageSelection()
    return true
}


internal fun InkCanvasView.dragImage(event: MotionEvent, pointerIndex: Int) {
    val image = selectedImage ?: return
    val page = selectedImagePage ?: return
    val index = if (page === document.board) BOARD_INDEX else document.pages.indexOf(page)
    if (index == -1) return
    pageLocalInto(event.getX(pointerIndex), event.getY(pointerIndex), index, imagePoint)
    if (resizingImage) {
        val aspect = if (image.height > 0f) image.width / image.height else 1f
        // Width leads and height follows, so a picture never gets squashed.
        val width = (imagePoint[0] - image.x).coerceAtLeast(IMAGE_MIN_SIZE)
        image.width = width
        image.height = if (!keepAspect) (imagePoint[1] - image.y).coerceAtLeast(IMAGE_MIN_SIZE)
            else if (aspect > 0f) width / aspect else width
    } else {
        image.x += imagePoint[0] - imageGrab[0]
        image.y += imagePoint[1] - imageGrab[1]
        imageGrab[0] = imagePoint[0]
        imageGrab[1] = imagePoint[1]
    }
    dry.postInvalidateOnAnimation()
}


internal fun InkCanvasView.updateReadButtonCapture(event: MotionEvent, pointerIndex: Int) {
    for (historyIndex in 0 until event.historySize) {
        readButtonGesture.move(event.getHistoricalX(pointerIndex, historyIndex),
            event.getHistoricalY(pointerIndex, historyIndex))
    }
    readButtonGesture.move(event.getX(pointerIndex), event.getY(pointerIndex))
    if (!readButtonGesture.dragging) return
    if (!capturing) {
        // Clear the text overlay without resetting the active button drag.
        selectionCancelledAt = ++selectionSerial
        selectionAnchor = null
        if (selection != null) applyPdfSelection(null)
    }
    capturing = true
    pageLocalInto(event.getX(pointerIndex), event.getY(pointerIndex), capturePage, shapeEnd)
    captureRect.set(min(shapeStart[0], shapeEnd[0]), min(shapeStart[1], shapeEnd[1]),
        max(shapeStart[0], shapeEnd[0]), max(shapeStart[1], shapeEnd[1]))
    dry.postInvalidateOnAnimation()
}


/**
 * Puts a picture on the current page, grouped with a link to [link] - the
 * same "page:" and "note:" targets the link dialog makes - so tapping it
 * goes where it came from.
 */
fun InkCanvasView.insertLinkedImage(imageId: String, aspect: Float, link: String) {
    insertImage(imageId, aspect)
    val image = selectedImage ?: return
    val page = document.pages.firstOrNull { p -> p.images.any { it === image } } ?: return
    val group = StrokeTags.newGroup()
    image.group = group
    page.links[group] = link
    afterEdit(page)
    // Both ways within the note: the page it was taken from keeps a tab
    // that opens the page it went to, as the copy links back to it.
    // Across notes the other note is not open here, and the link stays
    // one way.
    val sourceId = link.removePrefix("page:").takeIf { link.startsWith("page:") } ?: return
    val source = document.pages.indexOfFirst { it.id == sourceId }
    val target = document.pages.indexOf(page)
    if (noteId.isBlank() || source < 0 || target < 0 || source == target) return
    val back = PageAttachment(PageAttachment.Kind.PAGE, text = "Copied to page ${target + 1}",
        noteId = noteId, pageIndex = target)
    if (document.pages[source].attachments.none { it == back }) addPageAttachment(source, back)
}

