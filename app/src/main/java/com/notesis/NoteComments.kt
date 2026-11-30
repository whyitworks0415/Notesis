package com.notesis

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/*
 * Coordinate-anchored comment threads with @mentions and resolve/reopen status.
 * Stored per note in `<noteDir>/comments.json` and synced over collaboration
 * channels via `CollabWireMessage.TYPE_COMMENT`.
 */

internal data class CommentReply(
    val id: String = UUID.randomUUID().toString(),
    val authorId: String,
    val authorName: String,
    val body: String,
    val mentions: List<String> = extractMentions(body),
    val createdAt: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("authorId", authorId)
        .put("authorName", authorName)
        .put("body", body)
        .put("mentions", JSONArray(mentions))
        .put("createdAt", createdAt)

    companion object {
        fun fromJson(json: JSONObject): CommentReply {
            val body = json.optString("body")
            val mArr = json.optJSONArray("mentions")
            val mentions = if (mArr != null) (0 until mArr.length()).map { mArr.getString(it) } else extractMentions(body)
            return CommentReply(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                authorId = json.optString("authorId", "local"),
                authorName = json.optString("authorName", "User"),
                body = body,
                mentions = mentions,
                createdAt = json.optLong("createdAt", 0L),
            )
        }
    }
}

internal data class CommentThread(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val x: Float,
    val y: Float,
    /** Optional linked object ID (stroke, text box, code block, defect, etc.). */
    val anchorObjectId: String? = null,
    val authorId: String,
    val authorName: String,
    val body: String,
    val mentions: List<String> = extractMentions(body),
    val replies: List<CommentReply> = emptyList(),
    val resolved: Boolean = false,
    val resolvedBy: String? = null,
    val resolvedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
) {
    fun allMentions(): Set<String> = (mentions + replies.flatMap { it.mentions }).toSet()

    fun fullSearchText(): String = buildString {
        append(authorName).append(' ').append(body)
        for (r in replies) append('\n').append(r.authorName).append(' ').append(r.body)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pageId", pageId)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("anchorObjectId", anchorObjectId ?: JSONObject.NULL)
        .put("authorId", authorId)
        .put("authorName", authorName)
        .put("body", body)
        .put("mentions", JSONArray(mentions))
        .put("replies", JSONArray(replies.map { it.toJson() }))
        .put("resolved", resolved)
        .put("resolvedBy", resolvedBy ?: JSONObject.NULL)
        .put("resolvedAt", resolvedAt)
        .put("createdAt", createdAt)

    companion object {
        fun fromJson(json: JSONObject): CommentThread {
            val body = json.optString("body")
            val mArr = json.optJSONArray("mentions")
            val mentions = if (mArr != null) (0 until mArr.length()).map { mArr.getString(it) } else extractMentions(body)
            val rArr = json.optJSONArray("replies")
            val replies = if (rArr != null) (0 until rArr.length()).map { CommentReply.fromJson(rArr.getJSONObject(it)) } else emptyList()
            return CommentThread(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                pageId = json.optString("pageId", "page-1"),
                x = json.optDouble("x", 0.0).toFloat(),
                y = json.optDouble("y", 0.0).toFloat(),
                anchorObjectId = if (json.isNull("anchorObjectId")) null else json.optString("anchorObjectId").takeIf { it.isNotBlank() },
                authorId = json.optString("authorId", "local"),
                authorName = json.optString("authorName", "User"),
                body = body,
                mentions = mentions,
                replies = replies,
                resolved = json.optBoolean("resolved", false),
                resolvedBy = if (json.isNull("resolvedBy")) null else json.optString("resolvedBy").takeIf { it.isNotBlank() },
                resolvedAt = json.optLong("resolvedAt", 0L),
                createdAt = json.optLong("createdAt", 0L),
            )
        }
    }
}

private val MENTION_REGEX = Regex("(?<![\\w])@([\\p{L}\\p{N}_.-]{1,40})")

/** Extracts distinct `@mention` handles (Unicode/Korean supported) in order of appearance. */
internal fun extractMentions(text: String): List<String> =
    MENTION_REGEX.findAll(text).map { it.groupValues[1] }.distinct().toList()

/** Per-note comment thread store persisted atomically in `<noteDir>/comments.json`. */
internal class CommentStore(private val noteDir: File) {
    private val file = File(noteDir, "comments.json")
    private val lock = Any()
    private val threads = LinkedHashMap<String, CommentThread>()
    private var loaded = false

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        if (!file.isFile) return
        runCatching {
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val t = CommentThread.fromJson(arr.getJSONObject(i))
                threads[t.id] = t
            }
        }
    }

    private fun persistLocked() {
        noteDir.mkdirs()
        val tmp = File(noteDir, "comments.json.tmp")
        tmp.writeText(JSONArray(threads.values.map { it.toJson() }).toString())
        replaceFileAtomically(tmp, file)
    }

    fun all(pageId: String? = null, includeResolved: Boolean = true, mention: String? = null): List<CommentThread> =
        synchronized(lock) {
            ensureLoaded()
            threads.values.filter { t ->
                (pageId == null || t.pageId == pageId) &&
                    (includeResolved || !t.resolved) &&
                    (mention.isNullOrBlank() || t.allMentions().any { it.equals(mention, ignoreCase = true) })
            }.sortedBy { it.createdAt }
        }

    fun addThread(
        pageId: String,
        x: Float,
        y: Float,
        authorId: String,
        authorName: String,
        body: String,
        anchorObjectId: String? = null,
    ): CommentThread = synchronized(lock) {
        ensureLoaded()
        val thread = CommentThread(
            pageId = pageId,
            x = x,
            y = y,
            anchorObjectId = anchorObjectId,
            authorId = authorId,
            authorName = authorName,
            body = body.trim(),
        )
        threads[thread.id] = thread
        persistLocked()
        thread
    }

    fun addReply(threadId: String, authorId: String, authorName: String, body: String): CommentThread? =
        synchronized(lock) {
            ensureLoaded()
            val existing = threads[threadId] ?: return@synchronized null
            val reply = CommentReply(authorId = authorId, authorName = authorName, body = body.trim())
            val updated = existing.copy(replies = existing.replies + reply)
            threads[threadId] = updated
            persistLocked()
            updated
        }

    fun setResolved(threadId: String, resolved: Boolean, by: String): CommentThread? =
        synchronized(lock) {
            ensureLoaded()
            val existing = threads[threadId] ?: return@synchronized null
            val updated = existing.copy(
                resolved = resolved,
                resolvedBy = if (resolved) by else null,
                resolvedAt = if (resolved) System.currentTimeMillis() else 0L,
            )
            threads[threadId] = updated
            persistLocked()
            updated
        }

    fun deleteThread(threadId: String): Boolean = synchronized(lock) {
        ensureLoaded()
        if (threads.remove(threadId) == null) return@synchronized false
        persistLocked()
        true
    }

    /** Merges a remote thread update idempotently (union of replies by ID, newest resolve status). */
    fun mergeRemote(remote: CommentThread): CommentThread = synchronized(lock) {
        ensureLoaded()
        val local = threads[remote.id]
        val merged = if (local == null) {
            remote
        } else {
            val repliesById = LinkedHashMap<String, CommentReply>()
            for (r in local.replies) repliesById[r.id] = r
            for (r in remote.replies) repliesById[r.id] = r
            val useRemoteResolve = remote.resolvedAt >= local.resolvedAt
            local.copy(
                replies = repliesById.values.sortedBy { it.createdAt },
                resolved = if (useRemoteResolve) remote.resolved else local.resolved,
                resolvedBy = if (useRemoteResolve) remote.resolvedBy else local.resolvedBy,
                resolvedAt = maxOf(local.resolvedAt, remote.resolvedAt),
            )
        }
        threads[merged.id] = merged
        persistLocked()
        merged
    }
}

/** Draws numbered circular comment pins directly on the page canvas. */
internal class CommentPinPainter {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0xFFFFFFFF.toInt()
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    fun draw(canvas: Canvas, threads: List<CommentThread>, scale: Float) {
        if (threads.isEmpty()) return
        val inv = 1f / scale.coerceAtLeast(0.1f)
        val radius = 14f * inv
        border.strokeWidth = 2f * inv
        text.textSize = 11f * inv
        val baselineOffset = -(text.fontMetrics.ascent + text.fontMetrics.descent) * 0.5f
        threads.forEachIndexed { index, thread ->
            fill.color = if (thread.resolved) 0xFF64748B.toInt() else 0xFF2563EB.toInt()
            canvas.drawCircle(thread.x, thread.y, radius, fill)
            canvas.drawCircle(thread.x, thread.y, radius, border)
            val label = if (thread.resolved) "✓" else "${index + 1}"
            canvas.drawText(label, thread.x, thread.y + baselineOffset, text)
        }
    }
}
