package com.notesis

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.min

/*
 * Infinite-canvas minimap coordinate transform & named location bookmarks
 * (Section E - Common).
 */

internal data class CanvasBookmark(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val pageIndex: Int = 0,
    val pageId: String = "page-1",
    val centerX: Float,
    val centerY: Float,
    val zoom: Float = 1f,
    val colorArgb: Int = 0xFF2563EB.toInt(),
    val createdAt: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("pageIndex", pageIndex)
        .put("pageId", pageId)
        .put("centerX", centerX.toDouble())
        .put("centerY", centerY.toDouble())
        .put("zoom", zoom.toDouble())
        .put("colorArgb", colorArgb)
        .put("createdAt", createdAt)

    companion object {
        fun fromJson(json: JSONObject): CanvasBookmark = CanvasBookmark(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = json.optString("name", "Bookmark"),
            pageIndex = json.optInt("pageIndex", 0),
            pageId = json.optString("pageId", "page-1"),
            centerX = json.optDouble("centerX", 0.0).toFloat(),
            centerY = json.optDouble("centerY", 0.0).toFloat(),
            zoom = json.optDouble("zoom", 1.0).toFloat().coerceAtLeast(0.1f),
            colorArgb = json.optInt("colorArgb", 0xFF2563EB.toInt()),
            createdAt = json.optLong("createdAt", 0L),
        )
    }
}

/** Disk-backed per-note canvas location bookmarks (`<noteDir>/bookmarks.json`). */
internal class CanvasBookmarkStore(private val noteDir: File) {
    private val file = File(noteDir, "bookmarks.json")
    private val lock = Any()

    fun list(): List<CanvasBookmark> = synchronized(lock) {
        if (!file.isFile) return@synchronized emptyList()
        runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { CanvasBookmark.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun add(bookmark: CanvasBookmark): CanvasBookmark = synchronized(lock) {
        saveLocked(list() + bookmark)
        bookmark
    }

    fun rename(id: String, name: String): Boolean = synchronized(lock) {
        val clean = name.trim()
        if (clean.isEmpty()) return@synchronized false
        val all = list()
        val next = all.map { if (it.id == id) it.copy(name = clean) else it }
        if (next == all) return@synchronized false
        saveLocked(next)
        true
    }

    fun remove(id: String): Boolean = synchronized(lock) {
        val all = list()
        val next = all.filterNot { it.id == id }
        if (next.size == all.size) return@synchronized false
        saveLocked(next)
        true
    }

    private fun saveLocked(items: List<CanvasBookmark>) {
        noteDir.mkdirs()
        val tmp = File(noteDir, "bookmarks.json.tmp")
        tmp.writeText(JSONArray(items.map { it.toJson() }).toString())
        replaceFileAtomically(tmp, file)
    }
}

internal data class ContentRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = (right - left).coerceAtLeast(1f)
    val height: Float get() = (bottom - top).coerceAtLeast(1f)
}

/**
 * Pure affine projection between infinite-canvas document coordinates and the
 * corner minimap widget pixels.
 */
internal class MinimapTransform(
    val content: ContentRect,
    val miniWidth: Float,
    val miniHeight: Float,
    val padding: Float = 8f,
) {
    val scale: Float
    val offsetX: Float
    val offsetY: Float

    init {
        val availW = (miniWidth - padding * 2f).coerceAtLeast(1f)
        val availH = (miniHeight - padding * 2f).coerceAtLeast(1f)
        scale = min(availW / content.width, availH / content.height)
        offsetX = padding + (availW - content.width * scale) * 0.5f
        offsetY = padding + (availH - content.height * scale) * 0.5f
    }

    fun docToMini(docX: Float, docY: Float): Pair<Float, Float> =
        (offsetX + (docX - content.left) * scale) to (offsetY + (docY - content.top) * scale)

    fun miniToDoc(miniX: Float, miniY: Float): Pair<Float, Float> =
        (content.left + (miniX - offsetX) / scale) to (content.top + (miniY - offsetY) / scale)

    fun mapRect(left: Float, top: Float, right: Float, bottom: Float): ContentRect {
        val (l, t) = docToMini(left, top)
        val (r, b) = docToMini(right, bottom)
        return ContentRect(l, t, r, b)
    }
}
