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

// ---- lasso --------------------------------------------------------------

/** The one stroke selected, when it is a shape with few enough corners to drag. */
internal fun InkCanvasView.editableShape(): Stroke? =
    lassoStrokes.singleOrNull()?.takeIf { lassoImages.isEmpty() && it.inputs.size in 2..MAX_EDITABLE_INPUTS }


internal fun InkCanvasView.beginLasso(event: MotionEvent, index: Int) {
    pageLocalInto(event.x, event.y, index, shapeStart)
    val shape = editableShape()
    if (shape != null && index == lassoPage) {
        val reach = VERTEX_HANDLE_PX * 1.6f / currentScale()
        val sample = StrokeInput()
        var hit = -1
        for (i in 0 until shape.inputs.size) {
            shape.inputs.populate(i, sample)
            if (hypot(sample.x - shapeStart[0], sample.y - shapeStart[1]) <= reach) { hit = i; break }
        }
        if (hit >= 0) {
            shape.inputs.populate(hit, sample)
            val hx = sample.x
            val hy = sample.y
            // Every input sitting on this corner moves with it: a closed shape's
            // first and last, an arrow's tip and its barbs' return.
            vertexInputs = (0 until shape.inputs.size).filter { i ->
                shape.inputs.populate(i, sample)
                abs(sample.x - hx) < 0.01f && abs(sample.y - hy) < 0.01f
            }.toIntArray()
            vertexOriginal = shape
            vertexCurrent = shape
            return
        }
    }
    // Inside an existing selection the gesture is a drag, not a new loop.
    if (hasLassoSelection() && index == lassoPage &&
        lassoBounds.contains(shapeStart[0], shapeStart[1])
    ) {
        movingLasso = true
        liftedLassoStrokes = Collections.newSetFromMap(IdentityHashMap<Stroke, Boolean>()).apply {
            addAll(lassoStrokes)
        }
        lassoGrab[0] = shapeStart[0]
        lassoGrab[1] = shapeStart[1]
        lassoDx = 0f
        lassoDy = 0f
        return
    }
    clearLassoSelection()
    lassoPage = index
    drawingLasso = true
    lassoPath.clear()
    clearLassoPreview()
    lassoPath.add(shapeStart[0], shapeStart[1])
    lassoCorner[0] = shapeStart[0]
    lassoCorner[1] = shapeStart[1]
    dry.invalidate()
}


/**
 * AndroidX Ink consumes every historical sample from the original event.
 * Lasso is app-owned, so retain its useful history here as primitive points
 * while dropping samples closer than two screen pixels.
 */
internal fun InkCanvasView.appendLassoSamples(event: MotionEvent, pointerIndex: Int, invalidate: Boolean = true) {
    if (lassoRect && drawingLasso) {
        // Corner to corner: the loop is the rectangle's four sides.
        pageLocalInto(event.getX(pointerIndex), event.getY(pointerIndex), lassoPage, shapeEnd)
        val x0 = lassoCorner[0]
        val y0 = lassoCorner[1]
        val x1 = shapeEnd[0]
        val y1 = shapeEnd[1]
        lassoPath.clear()
        lassoPath.add(x0, y0)
        lassoPath.add(x1, y0)
        lassoPath.add(x1, y1)
        lassoPath.add(x0, y1)
        lassoPath.add(x0, y0)
        // A new rectangle, not the old one grown: nothing the preview kept applies.
        lassoPreviewHits.reset()
        if (invalidate) {
            refreshLassoPreview(event.eventTime)
            dry.postInvalidateOnAnimation()
        }
        return
    }
    val minimumDistance = LASSO_SAMPLE_DISTANCE_PX / currentScale().coerceAtLeast(0.01f)
    var changed = false
    for (historyIndex in 0 until event.historySize) {
        pageLocalInto(
            event.getHistoricalX(pointerIndex, historyIndex),
            event.getHistoricalY(pointerIndex, historyIndex),
            lassoPage,
            shapeEnd,
        )
        changed = lassoPath.addIfFarEnough(
            shapeEnd[0], shapeEnd[1], minimumDistance,
        ) || changed
    }
    pageLocalInto(event.getX(pointerIndex), event.getY(pointerIndex), lassoPage, shapeEnd)
    changed = lassoPath.addIfFarEnough(
        shapeEnd[0], shapeEnd[1], minimumDistance,
    ) || changed
    if (changed && invalidate && drawingLasso) refreshLassoPreview(event.eventTime)
    if (changed && invalidate) dry.postInvalidateOnAnimation()
}


/** Re-collects [lassoPreviewStrokes] at most every [LASSO_PREVIEW_MS], or at once when [force]. */
internal fun InkCanvasView.refreshLassoPreview(time: Long, force: Boolean = false) {
    if (!force && time - lassoPreviewAt < LASSO_PREVIEW_MS) return
    lassoPreviewAt = time
    val page = pageOf(lassoPage) ?: return
    if (lassoPath.size < LASSO_MIN_POINTS) {
        lassoPreviewStrokes.clear()
        lassoPreviewImages.clear()
        return
    }
    collectInsideLasso(page, lassoPreviewStrokes, lassoPreviewImages, lassoPreviewHits)
}


internal fun InkCanvasView.clearLassoPreview() {
    lassoPreviewStrokes.clear()
    lassoPreviewImages.clear()
    lassoPreviewAt = 0L
    lassoPreviewHits.reset()
    lassoGroupMembers = null
}


internal fun InkCanvasView.groupMembers(page: Page): HashMap<Int, ArrayList<Stroke>> {
    lassoGroupMembers?.takeIf {
        lassoGroupPage === page && lassoGroupRevision == page.revision && lassoGroupCount == page.strokes.size
    }?.let { return it }
    val members = HashMap<Int, ArrayList<Stroke>>()
    for (stroke in page.strokes) {
        val group = StrokeTags.group(stroke)
        if (group != 0) members.getOrPut(group) { ArrayList() } += stroke
    }
    lassoGroupMembers = members
    lassoGroupPage = page
    lassoGroupRevision = page.revision
    lassoGroupCount = page.strokes.size
    return members
}


/** Keeps the pen's path for circle to lasso; never redraws, the wet ink is the picture. */
internal fun InkCanvasView.trackCircle(event: MotionEvent, pointerIndex: Int) {
    appendLassoSamples(event, pointerIndex, invalidate = false)
    trackHold(event.getX(pointerIndex), event.getY(pointerIndex), event.eventTime)
}


/** Where the pen last came to rest, and since when. */
internal fun InkCanvasView.trackHold(x: Float, y: Float, time: Long) {
    if (hypot(x - holdX, y - holdY) > touchSlop * HOLD_SLOP_FRACTION) {
        holdX = x
        holdY = y
        holdSince = time
    }
}


/**
 * The pen came to rest at the end of a loop: if the loop closes and has
 * something in it, the ink being written is dropped and what it went round
 * is selected, still under the pen, so carrying on moving drags it away.
 * A loop round nothing stays ink.
 */
internal fun InkCanvasView.convertCircleToLasso() {
    val strokeId = activeStrokeId ?: return
    if (pageOf(lassoPage) == null || lassoPath.size < LASSO_MIN_POINTS * 2) return
    var left = lassoPath[0]
    var right = left
    var top = lassoPath[1]
    var bottom = top
    for (i in 2 until lassoPath.size step 2) {
        left = min(left, lassoPath[i]); right = max(right, lassoPath[i])
        top = min(top, lassoPath[i + 1]); bottom = max(bottom, lassoPath[i + 1])
    }
    val endX = lassoPath[lassoPath.size - 2]
    val endY = lassoPath[lassoPath.size - 1]
    val gap = hypot(endX - lassoPath[0], endY - lassoPath[1])
    if (!isLassoLoop(gap, right - left, bottom - top, CIRCLE_MIN_EXTENT_PX / currentScale())) return
    if (!selectInsideLasso()) return
    circleTracking = false
    lassoPath.clear()
    wet.cancelStroke(strokeId)
    cancelCompatWet(strokeId)
    activeStrokeId = null
    predictionHead.clear(); subframe.clear(); subframeTrack.reset()
    movingLasso = true
    liftedLassoStrokes = Collections.newSetFromMap(IdentityHashMap<Stroke, Boolean>()).apply {
        addAll(lassoStrokes)
    }
    lassoGrab[0] = endX
    lassoGrab[1] = endY
    lassoDx = 0f
    lassoDy = 0f
    dry.invalidate()
    onLassoSelected?.invoke(lassoSelectionSize())
}


internal fun InkCanvasView.finishLasso() {
    drawingLasso = false
    clearLassoPreview()
    val index = lassoPage
    // The whiteboard is BOARD_INDEX, below 0: a loop off the pages is kept too.
    if (pageOf(index) == null || lassoPath.size < LASSO_MIN_POINTS) {
        lassoPath.clear()
        dry.invalidate()
        return
    }
    selectInsideLasso()
    lassoPath.clear()
    dry.invalidate()
    onLassoSelected?.invoke(lassoSelectionSize())
}


/** Selects what [lassoPath] goes round on [lassoPage], leaving the path. True when that is anything. */
internal fun InkCanvasView.selectInsideLasso(): Boolean {
    val page = pageOf(lassoPage)!!
    lassoBounds.setEmpty()
    collectInsideLasso(page, lassoStrokes, lassoImages)
    for (container in lassoImages.filter { it.box != PageImage.BOX_NONE }) addContainedBy(page, container)
    recomputeLassoBounds()
    return hasLassoSelection()
}


/** Puts what [lassoPath] goes round on [page] into [strokes] and [images], whole groups included. */
internal fun InkCanvasView.collectInsideLasso(
    page: Page,
    strokes: MutableSet<Stroke>,
    images: MutableList<PageImage>,
    /** For the live preview: answers kept from the last time round; see [LassoHitCache]. */
    hits: LassoHitCache? = null,
) {
    strokes.clear()
    images.clear()
    var left = Float.POSITIVE_INFINITY
    var top = Float.POSITIVE_INFINITY
    var right = Float.NEGATIVE_INFINITY
    var bottom = Float.NEGATIVE_INFINITY
    for (point in 0 until lassoPath.size step 2) {
        left = minOf(left, lassoPath[point])
        right = maxOf(right, lassoPath[point])
        top = minOf(top, lassoPath[point + 1])
        bottom = maxOf(bottom, lassoPath[point + 1])
    }
    val sample = StrokeInput()
    val groups = HashSet<Int>()
    for (stroke in dry.strokesIn(page, left, top, right, bottom)) {
        if (!selectable(stroke)) continue
        // A stroke the preview has seen is asked again where it was asked
        // before; its box is only worked out the first time.
        var inside = hits?.containsAgain(stroke, lassoPath)
        if (inside == null) {
            val box = stroke.shape.computeBoundingBox() ?: continue
            // The centre decides by default. Requiring every corner inside makes
            // a lasso that is hard to satisfy; the centre is what people aim at.
            val cx = (box.xMin + box.xMax) / 2f
            val cy = (box.yMin + box.yMax) / 2f
            inside = hits?.contains(stroke, cx, cy, lassoPath) ?: lassoPath.contains(cx, cy)
        }
        if (!inside) continue
        if (lassoWholeOnly && !wholeInsideLasso(stroke, sample)) continue
        strokes += stroke
        StrokeTags.group(stroke).let { if (it != 0) groups += it }
    }
    for (image in page.images) {
        if (!selectable(image)) continue
        val inside = if (lassoWholeOnly) {
            lassoPath.contains(image.x, image.y) && lassoPath.contains(image.x + image.width, image.y) &&
                lassoPath.contains(image.x, image.y + image.height) &&
                lassoPath.contains(image.x + image.width, image.y + image.height)
        } else lassoPath.contains(image.x + image.width / 2f, image.y + image.height / 2f)
        if (!inside) continue
        images += image
        if (image.group != 0) groups += image.group
    }
    // A group comes whole, wherever the loop happened to cut it.
    if (groups.isNotEmpty()) {
        if (hits != null) {
            // The same strokes as the scan below, found by group rather than by page.
            val members = groupMembers(page)
            for (group in groups) {
                val grouped = members[group] ?: continue
                for (stroke in grouped) {
                    if (onActiveLayer(stroke) && stroke !in strokes) strokes += stroke
                }
            }
        } else for (stroke in page.strokes) {
            if (StrokeTags.group(stroke) in groups && onActiveLayer(stroke) && stroke !in strokes) strokes += stroke
        }
        for (image in page.images) {
            if (image.group in groups && images.none { it === image }) images += image
        }
    }
}


internal fun InkCanvasView.selectable(stroke: Stroke): Boolean {
    if (!selectLocked && StrokeTags.locked(stroke)) return false
    if (!onActiveLayer(stroke)) return false
    return if (isHighlighter(stroke)) lassoHighlighter else lassoInk
}


internal fun InkCanvasView.selectable(image: PageImage): Boolean {
    if (!selectLocked && image.locked) return false
    return if (image.textContent != null) lassoText else lassoPictures
}


internal fun InkCanvasView.hasLassoSelection(): Boolean = lassoStrokes.isNotEmpty() || lassoImages.isNotEmpty()


internal fun InkCanvasView.lassoSelectionSize(): Int = lassoStrokes.size + lassoImages.size


internal fun InkCanvasView.recomputeLassoBounds() {
    lassoBounds.setEmpty()
    for (stroke in lassoStrokes) {
        val box = stroke.shape.computeBoundingBox() ?: continue
        if (lassoBounds.isEmpty) lassoBounds.set(box.xMin, box.yMin, box.xMax, box.yMax)
        else lassoBounds.union(box.xMin, box.yMin, box.xMax, box.yMax)
    }
    for (image in lassoImages) {
        if (lassoBounds.isEmpty) lassoBounds.set(image.x, image.y, image.x + image.width, image.y + image.height)
        else lassoBounds.union(image.x, image.y, image.x + image.width, image.y + image.height)
    }
    onLassoScreenMoved?.invoke()
}


/** The selection's box in this view's pixels, rotation included as its bounding box; null with nothing selected. */
fun InkCanvasView.lassoScreenBounds(): RectF? {
    if (!hasLassoSelection() || lassoBounds.isEmpty || pageOf(lassoPage) == null) return null
    val left = document.leftOf(lassoPage)
    val top = document.topOf(lassoPage)
    val box = RectF(lassoBounds.left + left, lassoBounds.top + top, lassoBounds.right + left, lassoBounds.bottom + top)
    documentToScreen.mapRect(box)
    return box
}


/**
 * Swaps each selected picture for [change]'s copy of it, as part of edit
 * [group], and keeps the selection pointing at the copies.
 */
internal fun InkCanvasView.replaceLassoImages(page: Page, group: Long, change: (PageImage) -> PageImage) {
    for (i in lassoImages.indices) {
        val before = lassoImages[i]
        val at = page.images.indexOfFirst { it === before }
        if (at < 0) continue
        val after = change(before)
        page.images[at] = after
        undoStack += Edit.ImageReplaced(page, before, after, at, group)
        lassoImages[i] = after
    }
}


/** Locks or unlocks everything selected, then lets go of it: locked objects are not selectable. */
fun InkCanvasView.lockLassoSelection(locked: Boolean) {
    val page = pageOf(lassoPage) ?: return
    if (!hasLassoSelection()) return
    for (stroke in lassoStrokes) StrokeTags.set(stroke, StrokeTags.tag(locked, StrokeTags.group(stroke)))
    for (image in lassoImages) image.locked = locked
    // Same strokes, new tags: the file has to be rewritten, not appended to.
    page.savedOnDisk = 0
    clearLassoSelection()
    afterEdit(page)
}


fun InkCanvasView.lassoSelectionLocked(): Boolean =
    lassoStrokes.any { StrokeTags.locked(it) } || lassoImages.any { it.locked }


/** Puts everything selected in one group, or takes the selection's groups apart. */
fun InkCanvasView.groupLassoSelection(grouped: Boolean) {
    val page = pageOf(lassoPage) ?: return
    if (!hasLassoSelection()) return
    val group = if (grouped) StrokeTags.newGroup() else 0
    for (stroke in lassoStrokes) StrokeTags.set(stroke, StrokeTags.tag(StrokeTags.locked(stroke), group))
    for (image in lassoImages) image.group = group
    page.savedOnDisk = 0
    afterEdit(page)
    onLassoSelected?.invoke(lassoSelectionSize())
}


/** The link on the selection's group, if it has one. */
fun InkCanvasView.lassoLink(): String? {
    val page = pageOf(lassoPage) ?: return null
    return sharedLassoGroup()?.let { page.links[it] }
}


internal fun InkCanvasView.sharedLassoGroup(): Int? {
    val groups = lassoStrokes.map { StrokeTags.group(it) } + lassoImages.map { it.group }
    val first = groups.firstOrNull() ?: return null
    return first.takeIf { it != 0 && groups.all { g -> g == it } }
}


/**
 * Links the selection to [target], or removes its link when null. The
 * selection is grouped first, so the link stays with the objects wherever
 * they are moved.
 */
fun InkCanvasView.setLassoLink(target: String?) {
    val page = pageOf(lassoPage) ?: return
    if (!hasLassoSelection()) return
    val group = sharedLassoGroup() ?: run {
        groupLassoSelection(true)
        sharedLassoGroup()
    } ?: return
    if (target.isNullOrBlank()) page.links.remove(group) else page.links[group] = target.trim()
    afterEdit(page)
}


/** Pages are found by id, so a link still finds its page after reordering. */
fun InkCanvasView.pageIdAt(index: Int): String? = document.pages.getOrNull(index)?.id


/** Goes to page [index], remembering where from so [goBack] can return. */
fun InkCanvasView.jumpToPage(index: Int) {
    if (index !in document.pages.indices || index == currentPage) return
    // The same place twice in a row is one way back, and only the last few are kept:
    // every jump used to add one, and each had to be gone back through.
    if (linkBackStack.lastOrNull() != currentPage) linkBackStack += currentPage
    while (linkBackStack.size > MAX_BACK_STEPS) linkBackStack.removeAt(0)
    scrollToPage(index)
    onLinkBackChanged?.invoke(true)
}


/** Lets go of the way back: the button's own close, or the time it was offered running out. */
fun InkCanvasView.dismissBack() {
    if (linkBackStack.isEmpty()) return
    linkBackStack.clear()
    onLinkBackChanged?.invoke(false)
}


/** The page [goBack] would return to, or null with nowhere to go back to. */
fun InkCanvasView.backTarget(): Int? = linkBackStack.lastOrNull()


fun InkCanvasView.goBack(): Boolean {
    val back = linkBackStack.removeLastOrNull() ?: return false
    scrollToPage(back.coerceIn(document.pages.indices))
    onLinkBackChanged?.invoke(linkBackStack.isNotEmpty())
    return true
}


/** Box round every object in [group] on [page], or empty. */
internal fun InkCanvasView.groupBounds(page: Page, group: Int, out: RectF) {
    out.setEmpty()
    for (stroke in page.strokes) {
        if (StrokeTags.group(stroke) != group) continue
        val b = stroke.shape.computeBoundingBox() ?: continue
        if (out.isEmpty) out.set(b.xMin, b.yMin, b.xMax, b.yMax) else out.union(b.xMin, b.yMin, b.xMax, b.yMax)
    }
    for (image in page.images) {
        if (image.group != group) continue
        if (out.isEmpty) out.set(image.x, image.y, image.x + image.width, image.y + image.height)
        else out.union(image.x, image.y, image.x + image.width, image.y + image.height)
    }
}


/** The link of the linked object under a screen point, if there is one. */
internal fun InkCanvasView.objectLinkAt(screenX: Float, screenY: Float): String? {
    scratch[0] = screenX
    scratch[1] = screenY
    screenToDocument.mapPoints(scratch)
    val index = document.pageAt(scratch[0], scratch[1])
    val page = document.pages.getOrNull(index) ?: return null
    if (page.links.isEmpty() || !page.loaded) return null
    pageLocalInto(screenX, screenY, index, pageProbe)
    val reach = touchSlop / currentScale().coerceAtLeast(0.001f)
    for ((group, target) in page.links) {
        groupBounds(page, group, linkBox)
        linkBox.inset(-reach, -reach)
        if (linkBox.contains(pageProbe[0], pageProbe[1])) return target
    }
    return null
}


/** Follows the pen hovering over linked objects; see [onLinkHover]. */
internal fun InkCanvasView.trackLinkHover(x: Float, y: Float, leaving: Boolean) {
    if (onLinkHover == null) return
    val target = if (leaving || !document.pages.any { it.links.isNotEmpty() }) null else objectLinkAt(x, y)
    hoverLinkX = x
    hoverLinkY = y
    if (target == hoverLink) return
    removeCallbacks(hoverLinkShow)
    val had = hoverLink != null
    hoverLink = target
    if (target != null) postDelayed(hoverLinkShow, LINK_PREVIEW_HOLD_MS)
    else if (had) onLinkHover?.invoke(null, 0f, 0f)
}


/** A tap on a linked object follows it. True when there was one under the tap. */
internal fun InkCanvasView.followObjectLink(screenX: Float, screenY: Float): Boolean {
    val target = objectLinkAt(screenX, screenY) ?: return false
    run {
        when {
            target.startsWith("page:") -> {
                val at = document.pages.indexOfFirst { it.id == target.removePrefix("page:") }
                if (at >= 0) jumpToPage(at)
            }
            target.startsWith("note:") -> {
                val rest = target.removePrefix("note:")
                onOpenNoteLink?.invoke(rest.substringBefore('#'), rest.substringAfter('#', "0").toIntOrNull() ?: 0)
            }
            else -> onLinkUrl?.invoke(target)
        }
        performClick()
        return true
    }
}


fun InkCanvasView.lassoSelectionGrouped(): Boolean =
    lassoStrokes.any { StrokeTags.group(it) != 0 } || lassoImages.any { it.group != 0 }

/** Whether the pen's layer allows editing [stroke]: always, on every layer at once. */

internal fun InkCanvasView.wholeInsideLasso(stroke: Stroke, sample: StrokeInput): Boolean {
    val count = stroke.inputs.size
    val step = (count / WHOLE_CHECK_SAMPLES).coerceAtLeast(1)
    var i = 0
    while (i < count) {
        stroke.inputs.populate(i, sample)
        if (!lassoPath.contains(sample.x, sample.y)) return false
        i = if (i + step >= count && i != count - 1) count - 1 else i + step
    }
    return true
}


/**
 * Nudges the drag so the selection's left, middle or right lands exactly on
 * a page edge, the page's middle, or a picture's edge when within reach.
 */
internal fun InkCanvasView.snapLassoMove() {
    val page = pageOf(lassoPage) ?: return
    val reach = SNAP_ALIGN_PX / currentScale()
    val guides = snapCache ?: snapGuidesFor(page).also { snapCache = it }
    val b = lassoBounds
    var snapX = alignOffset(floatArrayOf(b.left + lassoDx, b.centerX() + lassoDx, b.right + lassoDx), guides.xs, reach)
    var snapY = alignOffset(floatArrayOf(b.top + lassoDy, b.centerY() + lassoDy, b.bottom + lassoDy), guides.ys, reach)
    spacingX.fill(Float.NaN)
    spacingY.fill(Float.NaN)
    if (guides.boxes.isNotEmpty()) {
        val even = evenSpacing(guides.boxes, b.left + lassoDx, b.right + lassoDx, b.top + lassoDy, b.bottom + lassoDy, reach, 0)
        // An even gap wins over a line only when it is the nearer catch.
        if (even != null && (snapX == null || kotlin.math.abs(even[0]) < kotlin.math.abs(snapX.first))) {
            snapX = null; lassoDx += even[0]; spacingX[0] = even[1]; spacingX[1] = even[2]
        }
        val evenY = evenSpacing(guides.boxes, b.top + lassoDy, b.bottom + lassoDy, b.left + lassoDx, b.right + lassoDx, reach, 1)
        if (evenY != null && (snapY == null || kotlin.math.abs(evenY[0]) < kotlin.math.abs(snapY.first))) {
            snapY = null; lassoDy += evenY[0]; spacingY[0] = evenY[1]; spacingY[1] = evenY[2]
        }
    }
    guideX = snapX?.second ?: Float.NaN
    guideY = snapY?.second ?: Float.NaN
    snapX?.let { lassoDx += it.first }
    snapY?.let { lassoDy += it.first }
}


/** [evenGapShift] along x ([axis] 0) or y (1), among the boxes level with [across0]..[across1] on the other axis. */
internal fun InkCanvasView.evenSpacing(boxes: FloatArray, lo: Float, hi: Float, across0: Float, across1: Float, reach: Float, axis: Int): FloatArray? {
    val starts = ArrayList<Float>()
    val ends = ArrayList<Float>()
    for (i in boxes.indices step 4) {
        val a0 = boxes[i + 1 - axis]; val a1 = boxes[i + 3 - axis]
        if (a0 < across1 && a1 > across0) { starts += boxes[i + axis]; ends += boxes[i + 2 + axis] }
    }
    return evenGapShift(lo, hi, starts.toFloatArray(), ends.toFloatArray(), reach)
}


internal fun InkCanvasView.snapGuidesFor(page: Page): SnapGuides {
    val objects = ArrayList<Float>()
    for (image in page.images) {
        if (lassoImages.any { it === image }) continue
        objects += listOf(image.x, image.y, image.x + image.width, image.y + image.height)
    }
    val ink = if (snapTargets and SnapTo.INK == 0) FloatArray(0) else {
        val boxes = ArrayList<Float>()
        for (stroke in page.strokes) {
            if (stroke in lassoStrokes) continue
            val box = stroke.shape.computeBoundingBox() ?: continue
            boxes += listOf(box.xMin, box.yMin, box.xMax, box.yMax)
        }
        inkBlocks(boxes.toFloatArray(), INK_BLOCK_GAP)
    }
    return snapGuides(page.width, page.height, objects.toFloatArray(), ink, snapTargets)
}


internal fun InkCanvasView.dragVertex(event: MotionEvent, pointerIndex: Int) {
    val page = pageOf(lassoPage) ?: return
    val inputs = vertexInputs ?: return
    val current = vertexCurrent ?: return
    pageLocalInto(event.getX(pointerIndex), event.getY(pointerIndex), lassoPage, shapeEnd)
    val tx = shapeEnd[0]
    val ty = shapeEnd[1]
    var i = 0
    val moved = mapInputs(current) { x, y, out ->
        if (i in inputs) { out[0] = tx; out[1] = ty } else { out[0] = x; out[1] = y }
        i++
    }
    swapStrokes(page, listOf(current), listOf(moved))
    lassoStrokes.clear()
    lassoStrokes += moved
    vertexCurrent = moved
    recomputeLassoBounds()
    page.revision++
    page.renderState = RenderState.Dirty
    dry.postInvalidateOnAnimation()
}


internal fun InkCanvasView.finishVertexDrag() {
    val page = pageOf(lassoPage)
    val before = vertexOriginal
    val after = vertexCurrent
    vertexInputs = null
    vertexOriginal = null
    vertexCurrent = null
    if (page == null || before == null || after == null || before === after) return
    undoStack += Edit.Moved(page, listOf(before), listOf(after))
    redoStack.clear()
    afterEdit(page)
}


/** A pen tap with the polygon tool: a new corner, or the end of the shape. */
internal fun InkCanvasView.tapPolygon(event: MotionEvent, index: Int) {
    val point = FloatArray(2)
    pageLocalInto(event.x, event.y, index, point)
    if (polyPoints.isNotEmpty() && index != polyPage) finishPolygon(close = false)
    if (polyPoints.isEmpty()) polyPage = index
    val reach = VERTEX_HANDLE_PX * 2f / currentScale()
    val first = polyPoints.firstOrNull()
    val last = polyPoints.lastOrNull()
    when {
        first != null && polyPoints.size >= 3 && hypot(point[0] - first[0], point[1] - first[1]) <= reach ->
            finishPolygon(close = true)
        last != null && polyPoints.size >= 2 && hypot(point[0] - last[0], point[1] - last[1]) <= reach ->
            finishPolygon(close = false)
        else -> polyPoints += point
    }
    dry.invalidate()
}


/** Commits the polygon tapped out so far, closed back to its first corner or left open. */
fun InkCanvasView.finishPolygon(close: Boolean) {
    val page = pageOf(polyPage)
    val points = ArrayList(polyPoints)
    polyPoints.clear()
    polyPage = -1
    if (page == null || points.size < 2) { dry.invalidate(); return }
    if (close) points += points.first()
    val group = nextEditGroup++
    for (stroke in strokesThrough(points, currentBrush())) {
        page.strokes += stroke
        undoStack += Edit.Drawn(page, stroke, group)
    }
    redoStack.clear()
    afterEdit(page)
}


internal fun InkCanvasView.finishLassoMove() {
    guideX = Float.NaN
    guideY = Float.NaN
    spacingX.fill(Float.NaN)
    spacingY.fill(Float.NaN)
    snapCache = null
    movingLasso = false
    liftedLassoStrokes = null
    val page = pageOf(lassoPage) ?: return
    val dx = lassoDx
    val dy = lassoDy
    lassoDx = 0f
    lassoDy = 0f
    if (dx == 0f && dy == 0f) {
        dry.invalidate()
        return
    }
    val group = nextEditGroup++
    val before = lassoStrokes.toList()
    val after = before.map { translate(it, dx, dy) }
    swapStrokes(page, before, after)
    undoStack += Edit.Moved(page, before, after, group)
    replaceLassoImages(page, group) { it.copy(x = it.x + dx, y = it.y + dy) }
    redoStack.clear()
    lassoStrokes.clear()
    lassoStrokes += after
    lassoBounds.offset(dx, dy)
    onLassoScreenMoved?.invoke()
    afterEdit(page)
}


/**
 * A stroke is its inputs, so moving one means saying them again somewhere
 * else. Everything else about each sample is carried across untouched.
 */
internal fun InkCanvasView.translate(stroke: Stroke, dx: Float, dy: Float): Stroke {
    val inputs = MutableStrokeInputBatch()
    val scratch = StrokeInput()
    for (i in 0 until stroke.inputs.size) {
        val input = stroke.inputs.populate(i, scratch)
        inputs.add(
            type = input.toolType,
            x = input.x + dx,
            y = input.y + dy,
            elapsedTimeMillis = input.elapsedTimeMillis,
            pressure = input.pressure,
            tiltRadians = input.tiltRadians,
            orientationRadians = input.orientationRadians,
        )
    }
    return Stroke(stroke.brush, inputs.toImmutable())
}


internal fun InkCanvasView.swapStrokes(page: Page, from: List<Stroke>, to: List<Stroke>) {
    // Replaced in place, so the file's prefix no longer matches: appending
    // the next new stroke would leave these where they were on disk.
    page.savedOnDisk = 0
    for (i in from.indices) {
        StrokeTags.carry(from[i], to[i])
        val at = page.strokes.indexOfFirst { it === from[i] }
        if (at >= 0) page.strokes[at] = to[i] else page.strokes += to[i]
    }
}


/**
 * Scales the selection by [factor] and turns it by [degrees] about the
 * middle of its box. Pen widths scale with it, so a shrunk word still looks
 * like the same hand wrote it smaller.
 */
fun InkCanvasView.transformLassoSelection(factor: Float, degrees: Float) {
    val page = pageOf(lassoPage) ?: return
    if (!hasLassoSelection() || lassoBounds.isEmpty || factor <= 0f || !factor.isFinite() || !degrees.isFinite()) return
    if (factor == 1f && degrees == 0f) return
    val cx = lassoBounds.centerX()
    val cy = lassoBounds.centerY()
    val radians = Math.toRadians(degrees.toDouble())
    val cosine = (cos(radians) * factor).toFloat()
    val sine = (sin(radians) * factor).toFloat()
    val before = lassoStrokes.toList()
    val after = before.map { stroke ->
        val brush = if (factor == 1f) stroke.brush else stroke.brush.copy(size = (stroke.brush.size * factor).coerceAtLeast(0.1f))
        mapInputs(stroke, brush) { x, y, out ->
            val dx = x - cx
            val dy = y - cy
            out[0] = cx + dx * cosine - dy * sine
            out[1] = cy + dx * sine + dy * cosine
        }
    }
    val group = nextEditGroup++
    // Pictures turn about their own middles, which go round with the rest.
    replaceLassoImages(page, group) { image ->
        val dx = image.x + image.width / 2f - cx
        val dy = image.y + image.height / 2f - cy
        val mx = cx + dx * cosine - dy * sine
        val my = cy + dx * sine + dy * cosine
        val w = image.width * factor
        val h = image.height * factor
        image.copy(x = mx - w / 2f, y = my - h / 2f, width = w, height = h)
            .also { it.rotation = (image.rotation + degrees) % 360f }
    }
    replaceLassoStrokes(page, before, after, group)
}


/** Gives the selection [colorArgb], keeping each stroke's own transparency. */
fun InkCanvasView.recolorLassoSelection(colorArgb: Int) {
    val page = pageOf(lassoPage) ?: return
    if (lassoStrokes.isEmpty()) return
    val before = lassoStrokes.toList()
    val after = before.map { stroke ->
        val alpha = Color.alpha(stroke.brush.colorIntArgb)
        val color = (colorArgb and 0x00FFFFFF) or (alpha shl 24)
        // Only the colour changes, so Stroke.copy keeps the mesh.
        stroke.copy(stroke.brush.copyWithColorIntArgb(colorIntArgb = color))
    }
    replaceLassoStrokes(page, before, after)
}


/** Copies the selection a little down and right, and selects the copy. */
fun InkCanvasView.duplicateLassoSelection() {
    val page = pageOf(lassoPage) ?: return
    if (!hasLassoSelection()) return
    val offset = LASSO_DUPLICATE_OFFSET
    // Copies stay on their originals' layers, which the selection says are editable.
    val copies = lassoStrokes.map { stroke -> translate(stroke, offset, offset).also { StrokeLayers.carry(stroke, it) } }
    val group = nextEditGroup++
    for (copy in copies) {
        page.strokes += copy
        undoStack += Edit.Drawn(page, copy, group)
    }
    val imageCopies = lassoImages.map { it.copy(x = it.x + offset, y = it.y + offset).also { copy -> copy.locked = false } }
    for (copy in imageCopies) {
        page.images += copy
        undoStack += Edit.ImageAddedInGroup(page, copy, group)
    }
    redoStack.clear()
    lassoStrokes.clear()
    lassoStrokes += copies
    lassoImages.clear()
    lassoImages += imageCopies
    lassoBounds.offset(offset, offset)
    afterEdit(page)
    onLassoSelected?.invoke(lassoSelectionSize())
}


/** Puts the selection on [InkClipboard]. */
fun InkCanvasView.copyLassoSelection() {
    if (!hasLassoSelection()) return
    // Pictures go with their pixels: the file they point at belongs to this
    // note, and the paste may land in another one.
    val pictures = lassoImages.map { it.copy() to imageLoader?.invoke(it.id) }
    InkClipboard.push(lassoStrokes.toList(), lassoBounds, pictures)
}


/** The selection as a clip and a small picture of it, for keeping in the library. */
internal fun InkCanvasView.lassoClipWithPreview(): Pair<InkClipboard.Clip, Bitmap?>? {
    val page = pageOf(lassoPage) ?: return null
    if (!hasLassoSelection()) return null
    val pictures = lassoImages.map { it.copy() to imageLoader?.invoke(it.id) }
    val clip = InkClipboard.Clip(lassoStrokes.toList(), RectF(lassoBounds), pictures)
    val preview = renderRegion(RectF(lassoBounds).apply { inset(-8f, -8f) }, page.width, page.height, -1,
        lassoStrokes.toList(), pictures,
        // A library thumbnail, not a capture: about 512 px on its long edge.
        minOf(1f, LIBRARY_PREVIEW_PX / maxOf(lassoBounds.width(), lassoBounds.height(), 1f)))
    return clip to preview
}


fun InkCanvasView.cutLassoSelection() {
    copyLassoSelection()
    deleteLassoSelection()
}


/**
 * Puts [clip] on the page in the middle of the screen, centred there, and
 * selects it so it can be dragged into place straight away.
 */
internal fun InkCanvasView.paste(clip: InkClipboard.Clip) {
    if (document.pages.isEmpty()) return
    val index = currentPage.coerceIn(document.pages.indices)
    val page = document.pages[index]
    // Ink added to a page not read in yet would be skipped by the next save.
    if (!ensureLoaded(page)) return
    // Pasted ink goes where new ink goes, which a locked layer refuses.
    if (clip.strokes.isNotEmpty() && refuseLockedTarget()) return
    pageLocalInto(width / 2f, height / 2f, index, shapeEnd)
    val dx = shapeEnd[0].coerceIn(0f, page.width) - clip.bounds.centerX()
    val dy = shapeEnd[1].coerceIn(0f, page.height) - clip.bounds.centerY()
    val target = document.layers.target
    // On the target layer, not the one it was copied from: that may be
    // locked or hidden by now, or belong to another note altogether.
    val copies = clip.strokes.map { translate(it, dx, dy).also { copy -> StrokeLayers.set(copy, target) } }
    val group = nextEditGroup++
    for (copy in copies) {
        page.strokes += copy
        undoStack += Edit.Drawn(page, copy, group)
    }
    val pictures = clip.images.mapNotNull { (image, bitmap) ->
        // Same note: the file is already here. Another note: bring the pixels in.
        val id = if (imageLoader?.invoke(image.id) != null) image.id
            else bitmap?.let { imageAdder?.invoke(it) } ?: return@mapNotNull null
        image.copy(id = id, x = image.x + dx, y = image.y + dy).also { it.locked = false }
    }
    for (picture in pictures) {
        page.images += picture
        undoStack += Edit.ImageAddedInGroup(page, picture, group)
    }
    redoStack.clear()
    clearLassoSelection()
    lassoPage = index
    lassoStrokes += copies
    lassoImages += pictures
    lassoBounds.set(clip.bounds)
    lassoBounds.offset(dx, dy)
    afterEdit(page)
    onLassoSelected?.invoke(lassoSelectionSize())
}


internal fun InkCanvasView.replaceLassoStrokes(page: Page, before: List<Stroke>, after: List<Stroke>, group: Long = 0L) {
    swapStrokes(page, before, after)
    undoStack += Edit.Moved(page, before, after, group)
    redoStack.clear()
    lassoStrokes.clear()
    lassoStrokes += after
    recomputeLassoBounds()
    afterEdit(page)
}

/** Rebuilds [stroke] with every input position passed through [map]. */
internal inline fun mapInputs(stroke: Stroke, brush: Brush = stroke.brush, map: (Float, Float, FloatArray) -> Unit): Stroke {
    val inputs = MutableStrokeInputBatch()
    val scratch = StrokeInput()
    val point = FloatArray(2)
    for (i in 0 until stroke.inputs.size) {
        val input = stroke.inputs.populate(i, scratch)
        map(input.x, input.y, point)
        inputs.add(
            type = input.toolType,
            x = point[0],
            y = point[1],
            elapsedTimeMillis = input.elapsedTimeMillis,
            pressure = input.pressure,
            tiltRadians = input.tiltRadians,
            orientationRadians = input.orientationRadians,
        )
    }
    return Stroke(brush, inputs)
}


/** Throws away what the loop caught. */
fun InkCanvasView.deleteLassoSelection() {
    val page = pageOf(lassoPage) ?: return
    if (!hasLassoSelection()) return
    val group = nextEditGroup++
    val gone = lassoStrokes.toList()
    val goneSet: MutableSet<Stroke> = Collections.newSetFromMap(IdentityHashMap())
    goneSet.addAll(gone)
    page.strokes.removeAll(goneSet::contains)
    undoStack += Edit.Erased(page, gone, group)
    for (image in lassoImages) {
        val at = page.images.indexOfFirst { it === image }
        if (at < 0) continue
        page.images.removeAt(at)
        undoStack += Edit.ImageRemoved(page, image, at, group)
    }
    redoStack.clear()
    clearLassoSelection()
    afterEdit(page)
}


fun InkCanvasView.clearLassoSelection() {
    val had = hasLassoSelection()
    movingLasso = false
    liftedLassoStrokes = null
    lassoStrokes.clear()
    lassoImages.clear()
    clearLassoPreview()
    lassoBounds.setEmpty()
    lassoDx = 0f
    lassoDy = 0f
    dry.invalidate()
    if (had) onLassoSelected?.invoke(0)
}

/** Ray cast against a closed polygon given as flat x, y pairs. */
internal fun insidePolygon(path: List<Float>, x: Float, y: Float): Boolean {
    val count = path.size / 2
    if (count < 3) return false
    var inside = false
    var j = count - 1
    for (i in 0 until count) {
        val xi = path[i * 2]
        val yi = path[i * 2 + 1]
        val xj = path[j * 2]
        val yj = path[j * 2 + 1]
        if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) {
            inside = !inside
        }
        j = i
    }
    return inside
}
