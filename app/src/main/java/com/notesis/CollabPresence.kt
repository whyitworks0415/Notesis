package com.notesis

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import kotlin.math.abs

/*
 * Real-time participant presence (human collaborators AND AI agents) plus
 * presenter Follow Mode:
 * - Shows each participant's name, pen/cursor position, active tool, speaking
 *   state, and visible viewport box in real time.
 * - Shows agent participants with role badge, working region highlight, and
 *   live progress bar.
 * - Follow Mode smoothly locks the local viewport to a chosen presenter and
 *   automatically yields when the local user manually pans or zooms.
 */

internal data class ViewportRect(
    val pageId: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val zoom: Float = 1f,
) {
    val width: Float get() = (right - left).coerceAtLeast(1f)
    val height: Float get() = (bottom - top).coerceAtLeast(1f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun toJson(): JSONObject = JSONObject()
        .put("pageId", pageId)
        .put("left", left.toDouble())
        .put("top", top.toDouble())
        .put("right", right.toDouble())
        .put("bottom", bottom.toDouble())
        .put("zoom", zoom.toDouble())

    companion object {
        fun fromJson(json: JSONObject): ViewportRect = ViewportRect(
            pageId = json.optString("pageId", "page-1"),
            left = json.optDouble("left", 0.0).toFloat(),
            top = json.optDouble("top", 0.0).toFloat(),
            right = json.optDouble("right", 0.0).toFloat(),
            bottom = json.optDouble("bottom", 0.0).toFloat(),
            zoom = json.optDouble("zoom", 1.0).toFloat().coerceAtLeast(0.1f),
        )
    }
}

internal data class ParticipantPresence(
    val peerId: String,
    val displayName: String,
    val colorArgb: Int,
    val pageId: String = "page-1",
    val cursorX: Float = -1f,
    val cursorY: Float = -1f,
    val penDown: Boolean = false,
    val toolName: String = "pen",
    val viewport: ViewportRect? = null,
    val speaking: Boolean = false,
    val isAgent: Boolean = false,
    val agentRole: String = "",
    val agentStatus: String = "",
    /** 0f..1f for agents with active tasks; negative when indeterminate. */
    val agentProgress: Float = -1f,
    val workingRegion: AllowedRegion? = null,
    val updatedAt: Long = System.currentTimeMillis(),
) {
    val hasCursor: Boolean get() = cursorX >= 0f && cursorY >= 0f

    fun toJson(): JSONObject = JSONObject()
        .put("peerId", peerId)
        .put("displayName", displayName)
        .put("color", colorArgb)
        .put("pageId", pageId)
        .put("cursorX", cursorX.toDouble())
        .put("cursorY", cursorY.toDouble())
        .put("penDown", penDown)
        .put("tool", toolName)
        .put("speaking", speaking)
        .put("isAgent", isAgent)
        .put("agentRole", agentRole)
        .put("agentStatus", agentStatus)
        .put("agentProgress", agentProgress.toDouble())
        .put("updatedAt", updatedAt)
        .apply {
            viewport?.let { put("viewport", it.toJson()) }
            workingRegion?.let { put("workingRegion", it.toJson()) }
        }

    companion object {
        val PALETTE = intArrayOf(
            0xFF2563EB.toInt(),
            0xFF16A34A.toInt(),
            0xFFEA580C.toInt(),
            0xFF9333EA.toInt(),
            0xFF0891B2.toInt(),
            0xFFDB2777.toInt(),
            0xFFCA8A04.toInt(),
            0xFF4F46E5.toInt(),
        )

        fun colorForPeer(peerId: String): Int = PALETTE[abs(peerId.hashCode()) % PALETTE.size]

        fun fromJson(json: JSONObject): ParticipantPresence = ParticipantPresence(
            peerId = json.getString("peerId"),
            displayName = json.optString("displayName", json.getString("peerId")),
            colorArgb = json.optInt("color", colorForPeer(json.getString("peerId"))),
            pageId = json.optString("pageId", "page-1"),
            cursorX = json.optDouble("cursorX", -1.0).toFloat(),
            cursorY = json.optDouble("cursorY", -1.0).toFloat(),
            penDown = json.optBoolean("penDown", false),
            toolName = json.optString("tool", "pen"),
            viewport = json.optJSONObject("viewport")?.let(ViewportRect::fromJson),
            speaking = json.optBoolean("speaking", false),
            isAgent = json.optBoolean("isAgent", false),
            agentRole = json.optString("agentRole"),
            agentStatus = json.optString("agentStatus"),
            agentProgress = json.optDouble("agentProgress", -1.0).toFloat(),
            workingRegion = json.optJSONObject("workingRegion")?.let(AllowedRegion::fromJson),
            updatedAt = json.optLong("updatedAt", System.currentTimeMillis()),
        )
    }
}

/**
 * Live registry of all remote human collaborators and AI agents active on a note.
 */
internal class CollabPresenceHub(private val ttlMs: Long = 15_000L) {
    private val lock = Any()
    private val map = LinkedHashMap<String, ParticipantPresence>()

    var version by mutableIntStateOf(0)
        private set

    fun update(presence: ParticipantPresence) {
        synchronized(lock) { map[presence.peerId] = presence }
        version++
    }

    fun remove(peerId: String) {
        val removed = synchronized(lock) { map.remove(peerId) != null }
        if (removed) version++
    }

    fun ingestWireMessage(message: CollabWireMessage): ParticipantPresence? {
        if (message.type != CollabWireMessage.TYPE_PRESENCE && message.type != CollabWireMessage.TYPE_AGENT_STATUS) {
            return null
        }
        val presence = runCatching { ParticipantPresence.fromJson(message.payload) }.getOrNull() ?: return null
        update(presence)
        return presence
    }

    fun active(nowMs: Long = System.currentTimeMillis(), excludePeerId: String? = null): List<ParticipantPresence> {
        val pruned = ArrayList<ParticipantPresence>()
        var changed = false
        synchronized(lock) {
            val iter = map.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next()
                if (nowMs - entry.value.updatedAt > ttlMs) {
                    iter.remove()
                    changed = true
                } else if (entry.key != excludePeerId) {
                    pruned += entry.value
                }
            }
        }
        if (changed) version++
        return pruned
    }

    fun onPage(pageId: String, nowMs: Long = System.currentTimeMillis(), excludePeerId: String? = null): List<ParticipantPresence> =
        active(nowMs, excludePeerId).filter { it.pageId == pageId || it.viewport?.pageId == pageId || it.workingRegion?.pageId == pageId }

    fun get(peerId: String): ParticipantPresence? = synchronized(lock) { map[peerId] }

    fun clear() {
        synchronized(lock) { map.clear() }
        version++
    }
}

/**
 * Follow Mode controller: tracks which presenter this device is following,
 * computes target viewport updates, and yields automatically if the local user
 * manually pans or zooms the canvas.
 */
internal class FollowController {
    @Volatile
    var followingPeerId: String? = null
        private set

    @Volatile
    var pausedByManualGesture: Boolean = false
        private set

    @Volatile
    var lastFollowedViewport: ViewportRect? = null
        private set

    fun startFollowing(presenterPeerId: String) {
        followingPeerId = presenterPeerId
        pausedByManualGesture = false
    }

    fun stopFollowing() {
        followingPeerId = null
        pausedByManualGesture = false
        lastFollowedViewport = null
    }

    /** Called when local user touches/pans/zooms the canvas manually. */
    fun onLocalManualViewportChange() {
        if (followingPeerId != null) pausedByManualGesture = true
    }

    /** Resumes following after a manual pause. */
    fun resumeFollowing() {
        if (followingPeerId != null) pausedByManualGesture = false
    }

    /**
     * Given an updated [presence], returns the [ViewportRect] the local canvas
     * should move to, or null when not actively following that participant.
     */
    fun onPresenceUpdate(presence: ParticipantPresence): ViewportRect? {
        if (pausedByManualGesture || followingPeerId != presence.peerId) return null
        val vp = presence.viewport ?: return null
        lastFollowedViewport = vp
        return vp
    }

    /** Builds a wire message broadcasting this presenter's current viewport to followers. */
    fun buildFollowBroadcast(presenterId: String, presenterName: String, viewport: ViewportRect): CollabWireMessage =
        CollabWireMessage(
            type = CollabWireMessage.TYPE_FOLLOW,
            payload = JSONObject()
                .put("presenterId", presenterId)
                .put("presenterName", presenterName)
                .put("viewport", viewport.toJson()),
        )
}

/**
 * Draws remote participants' viewport outlines, live pen/cursor pointers, name
 * badges, and AI agent working regions + progress directly in page coordinates.
 */
internal class CollabPresenceOverlayPainter {
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val rect = RectF()

    fun draw(canvas: Canvas, pageId: String, participants: List<ParticipantPresence>, scale: Float) {
        if (participants.isEmpty()) return
        val inv = 1f / scale.coerceAtLeast(0.1f)
        for (p in participants) {
            val baseColor = p.colorArgb
            // 1. Participant visible viewport rectangle
            val vp = p.viewport
            if (vp != null && vp.pageId == pageId && vp.right > vp.left && vp.bottom > vp.top) {
                strokePaint.color = (baseColor and 0x00FFFFFF) or 0x77000000
                strokePaint.strokeWidth = 2f * inv
                strokePaint.pathEffect = DashPathEffect(floatArrayOf(10f * inv, 6f * inv), 0f)
                rect.set(vp.left, vp.top, vp.right, vp.bottom)
                canvas.drawRect(rect, strokePaint)
                strokePaint.pathEffect = null
            }

            // 2. Agent working region + status/progress header
            val region = p.workingRegion
            if (region != null && (region.pageId == pageId || region.pageId == "*")) {
                fillPaint.color = (baseColor and 0x00FFFFFF) or 0x18000000
                rect.set(region.left, region.top, region.right, region.bottom)
                canvas.drawRoundRect(rect, 8f * inv, 8f * inv, fillPaint)
                strokePaint.color = baseColor
                strokePaint.strokeWidth = 2.5f * inv
                strokePaint.pathEffect = DashPathEffect(floatArrayOf(8f * inv, 5f * inv), 0f)
                canvas.drawRoundRect(rect, 8f * inv, 8f * inv, strokePaint)
                strokePaint.pathEffect = null

                val statusLabel = buildString {
                    append(p.displayName)
                    if (p.agentRole.isNotBlank()) append(" [").append(p.agentRole).append(']')
                    if (p.agentStatus.isNotBlank()) append(" · ").append(p.agentStatus)
                    if (p.agentProgress in 0f..1f) append(" ${(p.agentProgress * 100).toInt()}%")
                }
                drawBadge(canvas, region.left, (region.top - 24f * inv).coerceAtLeast(4f * inv), statusLabel, baseColor, inv)
                if (p.agentProgress in 0f..1f) {
                    val barW = (region.right - region.left).coerceAtLeast(60f * inv)
                    val barH = 4f * inv
                    fillPaint.color = (baseColor and 0x00FFFFFF) or 0x33000000
                    canvas.drawRect(region.left, region.bottom + 3f * inv, region.left + barW, region.bottom + 3f * inv + barH, fillPaint)
                    fillPaint.color = baseColor
                    canvas.drawRect(region.left, region.bottom + 3f * inv, region.left + barW * p.agentProgress, region.bottom + 3f * inv + barH, fillPaint)
                }
            }

            // 3. Live pen / cursor position + name tag
            if (p.pageId == pageId && p.hasCursor) {
                val r = (if (p.penDown) 7f else 5f) * inv
                fillPaint.color = baseColor
                canvas.drawCircle(p.cursorX, p.cursorY, r, fillPaint)
                strokePaint.color = 0xFFFFFFFF.toInt()
                strokePaint.strokeWidth = 2f * inv
                canvas.drawCircle(p.cursorX, p.cursorY, r, strokePaint)
                val tag = buildString {
                    if (p.isAgent) append("AI ")
                    append(p.displayName)
                    if (p.speaking) append(" 🔊")
                }
                drawBadge(canvas, p.cursorX + 10f * inv, p.cursorY - 12f * inv, tag, baseColor, inv)
            }
        }
    }

    private fun drawBadge(canvas: Canvas, x: Float, y: Float, label: String, color: Int, inv: Float) {
        textPaint.textSize = 12f * inv
        val padH = 6f * inv
        val padV = 3f * inv
        val tw = textPaint.measureText(label)
        val fm = textPaint.fontMetrics
        val h = (fm.descent - fm.ascent) + padV * 2f
        rect.set(x, y, x + tw + padH * 2f, y + h)
        fillPaint.color = color
        canvas.drawRoundRect(rect, 6f * inv, 6f * inv, fillPaint)
        canvas.drawText(label, x + padH, y + padV - fm.ascent, textPaint)
    }
}
