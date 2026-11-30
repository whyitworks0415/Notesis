package com.notesis

import java.util.UUID

/*
 * Frame-by-frame Presentation Mode (Section E - Common).
 * Steps cleanly through ordered Artboards/Frames, Canvas Bookmarks, or Pages
 * with presenter notes, timer, and Follow Mode broadcasting to connected
 * viewers. Strictly NO laser pointer (removed feature stays removed).
 */

internal data class PresentationSlide(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val pageIndex: Int,
    val pageId: String,
    val viewport: ViewportRect,
    val presenterNotes: String = "",
)

internal class PresentationController(
    slides: List<PresentationSlide>,
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val deck: List<PresentationSlide> = slides
    private var startedAtMs: Long = 0L

    var active: Boolean = false
        private set
    var currentIndex: Int = 0
        private set
    var showPresenterNotes: Boolean = false

    val slideCount: Int get() = deck.size
    val currentSlide: PresentationSlide? get() = deck.getOrNull(currentIndex)
    val hasNext: Boolean get() = currentIndex + 1 < deck.size
    val hasPrevious: Boolean get() = currentIndex > 0

    fun start(fromIndex: Int = 0): PresentationSlide? {
        if (deck.isEmpty()) return null
        currentIndex = fromIndex.coerceIn(0, deck.lastIndex)
        startedAtMs = clockMs()
        active = true
        return currentSlide
    }

    fun stop() {
        active = false
    }

    fun next(): PresentationSlide? {
        if (!hasNext) return currentSlide
        currentIndex++
        return currentSlide
    }

    fun previous(): PresentationSlide? {
        if (!hasPrevious) return currentSlide
        currentIndex--
        return currentSlide
    }

    fun jumpTo(index: Int): PresentationSlide? {
        if (deck.isEmpty()) return null
        currentIndex = index.coerceIn(0, deck.lastIndex)
        return currentSlide
    }

    fun elapsedMs(): Long = if (!active || startedAtMs == 0L) 0L else (clockMs() - startedAtMs).coerceAtLeast(0L)

    /** Broadcasts the active slide's viewport to all collaborators in Follow Mode. */
    fun broadcastCurrentSlide(
        presenterId: String,
        presenterName: String,
        followController: FollowController,
        transport: CollabTransportClient?,
    ): CollabWireMessage? {
        val slide = currentSlide ?: return null
        val msg = followController.buildFollowBroadcast(presenterId, presenterName, slide.viewport)
        transport?.send(msg, ephemeral = true)
        return msg
    }

    companion object {
        /** Builds an ordered presentation deck preferring Artboard frames, then Bookmarks, then Pages. */
        fun buildDeck(
            artboards: List<ArtboardFrame>,
            bookmarks: List<CanvasBookmark>,
            pages: List<Page>,
        ): List<PresentationSlide> {
            val pageIndexById = pages.withIndex().associate { (i, p) -> p.id to i }
            if (artboards.isNotEmpty()) {
                return artboards.sortedBy { it.orderIndex }.map { ab ->
                    PresentationSlide(
                        id = ab.id,
                        title = ab.name,
                        pageIndex = pageIndexById[ab.pageId] ?: 0,
                        pageId = ab.pageId,
                        viewport = ab.toViewportRect(),
                        presenterNotes = ab.presenterNotes,
                    )
                }
            }
            if (bookmarks.isNotEmpty()) {
                return bookmarks.map { bm ->
                    val halfW = 640f / bm.zoom.coerceAtLeast(0.25f)
                    val halfH = 360f / bm.zoom.coerceAtLeast(0.25f)
                    PresentationSlide(
                        id = bm.id,
                        title = bm.name,
                        pageIndex = bm.pageIndex,
                        pageId = bm.pageId,
                        viewport = ViewportRect(bm.pageId, bm.centerX - halfW, bm.centerY - halfH, bm.centerX + halfW, bm.centerY + halfH, bm.zoom),
                    )
                }
            }
            return pages.mapIndexed { idx, p ->
                PresentationSlide(
                    id = p.id,
                    title = p.tocTitle?.takeIf { it.isNotBlank() } ?: "Page ${idx + 1}",
                    pageIndex = idx,
                    pageId = p.id,
                    viewport = ViewportRect(p.id, 0f, 0f, p.width, p.height, 1f),
                )
            }
        }
    }
}
