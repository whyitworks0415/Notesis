package com.notesis

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

/*
 * Agent collaboration layer (Section C):
 * 1) Live agent participant presence: cursor, working region, role, and
 *    progress bar published into [CollabPresenceHub].
 * 2) Proposal Mode: queues every agent mutation as an inspectable
 *    [AgentProposal] rendered as a translucent ghost overlay on the page for
 *    1-by-1 human accept or reject.
 * 3) Region-targeted task delegation: delegates a selected page area with its
 *    structured objects (text, tables, vector shapes — never handwriting OCR)
 *    to an agent with preset or custom instructions.
 * 4) Multi-agent Role Work Board: assigns tasks across Research, Organize,
 *    Review, Design and Custom agents with live status tracking.
 * 5) Full Provenance: every agent-created item records actor, role, timestamp,
 *    source command and undo step so users can inspect attribution and undo.
 */

internal enum class AgentRole(val label: String, val colorArgb: Int) {
    RESEARCH("Research", 0xFF7C3AED.toInt()),
    ORGANIZE("Organize", 0xFF0284C7.toInt()),
    REVIEW("Review", 0xFFD97706.toInt()),
    DESIGN("Design", 0xFFDB2777.toInt()),
    CUSTOM("Agent", 0xFF0D9488.toInt());

    companion object {
        fun of(name: String?): AgentRole =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) || it.label.equals(name, ignoreCase = true) } ?: CUSTOM
    }
}

internal enum class ProposalStatus { PENDING, ACCEPTED, REJECTED }

internal data class AgentProposal(
    val id: String = UUID.randomUUID().toString(),
    val client: String,
    val role: AgentRole = AgentRole.CUSTOM,
    val noteId: String = "",
    val pageId: String = "",
    val commandLine: String,
    val description: String,
    val targetRegion: AllowedRegion? = null,
    val previewText: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val status: ProposalStatus = ProposalStatus.PENDING,
    val appliedStep: Long = 0L,
    val error: String? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("client", client)
        .put("role", role.name)
        .put("noteId", noteId)
        .put("pageId", pageId)
        .put("commandLine", commandLine)
        .put("description", description)
        .put("previewText", previewText)
        .put("createdAt", createdAt)
        .put("status", status.name)
        .put("appliedStep", appliedStep)
        .apply {
            targetRegion?.let { put("targetRegion", it.toJson()) }
            error?.let { put("error", it) }
        }

    companion object {
        fun fromJson(json: JSONObject): AgentProposal = AgentProposal(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            client = json.optString("client", "Agent"),
            role = AgentRole.of(json.optString("role")),
            noteId = json.optString("noteId"),
            pageId = json.optString("pageId"),
            commandLine = json.getString("commandLine"),
            description = json.optString("description"),
            targetRegion = json.optJSONObject("targetRegion")?.let(AllowedRegion::fromJson),
            previewText = json.optString("previewText"),
            createdAt = json.optLong("createdAt", 0L),
            status = runCatching { ProposalStatus.valueOf(json.optString("status", "PENDING")) }.getOrDefault(ProposalStatus.PENDING),
            appliedStep = json.optLong("appliedStep", 0L),
            error = json.optString("error").takeIf { it.isNotBlank() },
        )
    }
}

/**
 * Store for queued agent proposals waiting for human 1-by-1 acceptance or rejection.
 */
internal class AgentProposalStore {
    private val lock = Any()
    private val items = ArrayList<AgentProposal>()

    var version by mutableIntStateOf(0)
        private set

    fun enqueue(
        client: String,
        commandLine: String,
        description: String,
        role: AgentRole = AgentRole.CUSTOM,
        noteId: String = "",
        pageId: String = "",
        targetRegion: AllowedRegion? = null,
        previewText: String = "",
        createdAt: Long = System.currentTimeMillis(),
    ): AgentProposal {
        val proposal = AgentProposal(
            client = client,
            role = role,
            noteId = noteId,
            pageId = pageId,
            commandLine = commandLine,
            description = description,
            targetRegion = targetRegion,
            previewText = previewText.ifBlank { description },
            createdAt = createdAt,
        )
        synchronized(lock) { items += proposal }
        version++
        return proposal
    }

    fun pending(noteId: String? = null): List<AgentProposal> = synchronized(lock) {
        items.filter { it.status == ProposalStatus.PENDING && (noteId.isNullOrBlank() || it.noteId.isBlank() || it.noteId == noteId) }
    }

    fun all(): List<AgentProposal> = synchronized(lock) { items.toList() }

    /** Accepts a single proposal and executes its command via [execute]. */
    fun accept(proposalId: String, execute: (String) -> String, now: () -> Long = System::currentTimeMillis): AgentProposal? {
        val target = synchronized(lock) { items.firstOrNull { it.id == proposalId && it.status == ProposalStatus.PENDING } }
            ?: return null
        val answer = runCatching { execute(target.commandLine) }.getOrElse { err ->
            JSONObject().put("ok", false).put("error", err.message ?: "Execution failed").toString()
        }
        val json = runCatching { JSONObject(answer) }.getOrNull()
        val ok = json?.optBoolean("ok") == true
        val step = json?.optLong("step", 0L) ?: 0L
        val updated = if (ok) {
            val ts = now()
            AgentProvenanceHub.recordGlobal(
                noteId = target.noteId,
                pageId = target.pageId,
                actorName = target.client,
                actorRole = target.role.label,
                sourceCommand = target.commandLine,
                createdAt = ts,
                undoStep = step,
                summary = target.description,
            )
            if (step > 0L) ChangeLog.add(target.client, ts, listOf(target.description), step)
            target.copy(status = ProposalStatus.ACCEPTED, appliedStep = step, error = null)
        } else {
            target.copy(error = json?.optString("error").orEmpty().ifBlank { "Could not apply proposal" })
        }
        synchronized(lock) {
            val idx = items.indexOfFirst { it.id == proposalId }
            if (idx >= 0) items[idx] = updated
        }
        version++
        return updated
    }

    /** Rejects a single proposal without modifying any note. */
    fun reject(proposalId: String): AgentProposal? {
        val updated = synchronized(lock) {
            val idx = items.indexOfFirst { it.id == proposalId && it.status == ProposalStatus.PENDING }
            if (idx < 0) return@synchronized null
            items[idx].copy(status = ProposalStatus.REJECTED).also { items[idx] = it }
        }
        if (updated != null) version++
        return updated
    }

    fun acceptAll(execute: (String) -> String): List<AgentProposal> =
        pending().mapNotNull { accept(it.id, execute) }

    fun rejectAll(): Int {
        var count = 0
        synchronized(lock) {
            for (i in items.indices) {
                if (items[i].status == ProposalStatus.PENDING) {
                    items[i] = items[i].copy(status = ProposalStatus.REJECTED)
                    count++
                }
            }
        }
        if (count > 0) version++
        return count
    }

    fun clear() {
        synchronized(lock) { items.clear() }
        version++
    }

    companion object {
        val shared = AgentProposalStore()
    }
}

/** Publishes live agent cursor, working region, and progress into [CollabPresenceHub]. */
internal class AgentPresenceBridge(
    private val hub: CollabPresenceHub,
    private val transport: CollabTransportClient? = null,
) {
    fun reportProgress(
        agentId: String,
        displayName: String,
        role: AgentRole,
        pageId: String,
        status: String,
        progress: Float,
        workingRegion: AllowedRegion? = null,
        cursorX: Float = workingRegion?.let { (it.left + it.right) * 0.5f } ?: -1f,
        cursorY: Float = workingRegion?.let { (it.top + it.bottom) * 0.5f } ?: -1f,
        nowMs: Long = System.currentTimeMillis(),
    ): ParticipantPresence {
        val presence = ParticipantPresence(
            peerId = agentId,
            displayName = displayName,
            colorArgb = role.colorArgb,
            pageId = pageId,
            cursorX = cursorX,
            cursorY = cursorY,
            penDown = progress in 0f..0.99f,
            toolName = "agent",
            isAgent = true,
            agentRole = role.label,
            agentStatus = status,
            agentProgress = progress.coerceIn(0f, 1f),
            workingRegion = workingRegion,
            updatedAt = nowMs,
        )
        hub.update(presence)
        transport?.send(CollabWireMessage(CollabWireMessage.TYPE_AGENT_STATUS, nowMs, presence.toJson()), ephemeral = true)
        return presence
    }

    fun finish(agentId: String) {
        hub.remove(agentId)
    }
}

/** Preset region-targeted agent delegation templates (structured objects only, NO handwriting OCR). */
internal enum class RegionTaskPreset(val label: String, val defaultRole: AgentRole, val instruction: String) {
    ORGANIZE_TABLE("Organize region as table", AgentRole.ORGANIZE, "Organize the structured notes in this region into a clean Markdown table placed inside the same region."),
    SKETCH_TO_DIAGRAM("Sketch to diagram", AgentRole.DESIGN, "Convert the geometric layout boxes and arrows in this region into a clean ER or sequence diagram without performing handwriting OCR."),
    SUMMARIZE("Summarize region", AgentRole.RESEARCH, "Summarize the text boxes and structured items in this region into concise bullet points."),
    EXTRACT_ACTIONS("Extract action items", AgentRole.ORGANIZE, "Extract decisions and action items with owners from this region."),
    REVIEW_REGION("Review & critique", AgentRole.REVIEW, "Review the content in this region for gaps, inconsistencies, or missing edge cases and leave proposals."),
    CUSTOM("Custom instruction", AgentRole.CUSTOM, "");
}

internal data class RegionTaskRequest(
    val id: String = UUID.randomUUID().toString(),
    val noteId: String,
    val noteTitle: String,
    val pageIndex: Int,
    val pageId: String,
    val region: AllowedRegion,
    val preset: RegionTaskPreset,
    val customInstruction: String = "",
    val role: AgentRole = preset.defaultRole,
    val objectsInRegion: List<NoteObjectRecord> = emptyList(),
) {
    /** Builds a self-contained structured prompt with coordinates and objects (no handwriting OCR). */
    fun buildPrompt(): String = buildString {
        val directive = customInstruction.trim().ifBlank { preset.instruction }
        append("Task [").append(role.label).append("]: ").append(directive).append("\n\n")
        append("Target note: \"").append(noteTitle).append("\" (id=").append(noteId)
        append(", page=").append(pageIndex + 1).append(", pageId=").append(pageId).append(")\n")
        append("Region (page units): x=").append(region.left.toInt()).append("..").append(region.right.toInt())
        append(", y=").append(region.top.toInt()).append("..").append(region.bottom.toInt()).append("\n")
        append("Objects inside region (").append(objectsInRegion.size).append("):\n")
        for (obj in objectsInRegion) {
            append("- [").append(obj.kind.wire).append(" id=").append(obj.id.take(8))
            append(" at ").append(obj.x.toInt()).append(',').append(obj.y.toInt())
            append(' ').append(obj.width.toInt()).append('x').append(obj.height.toInt()).append("] ")
            val preview = obj.data.optString("text")
                .ifBlank { obj.data.optJSONObject("text")?.optString("text").orEmpty() }
                .ifBlank { obj.data.optString("code") }
                .ifBlank { obj.data.optString("title") }
                .replace('\n', ' ')
                .take(120)
            append(preview.ifBlank { "(structured object)" }).append('\n')
        }
        append("\nApply changes inside this region using Notesis commands (proposals are reviewed by the owner).")
    }
}

/** Finds every object on [pageId] whose bounding box intersects [region]. */
internal fun collectObjectsInRegion(objects: List<NoteObjectRecord>, region: AllowedRegion): List<NoteObjectRecord> =
    objects.filter { obj ->
        !obj.deleted &&
            (region.pageId == "*" || obj.pageId == region.pageId) &&
            obj.x + obj.width >= region.left &&
            obj.x <= region.right &&
            obj.y + obj.height >= region.top &&
            obj.y <= region.bottom
    }

internal enum class AgentTaskStatus(val label: String) {
    TODO("Queued"),
    IN_PROGRESS("Running"),
    WAITING_REVIEW("In review"),
    DONE("Done"),
    FAILED("Failed"),
}

internal data class AgentWorkTask(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val instruction: String,
    val role: AgentRole,
    val assignedAgent: String,
    val noteId: String = "",
    val pageId: String = "",
    val region: AllowedRegion? = null,
    val status: AgentTaskStatus = AgentTaskStatus.TODO,
    val progress: Float = 0f,
    val resultSummary: String = "",
    val proposalIds: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("instruction", instruction)
        .put("role", role.name)
        .put("assignedAgent", assignedAgent)
        .put("noteId", noteId)
        .put("pageId", pageId)
        .put("status", status.name)
        .put("progress", progress.toDouble())
        .put("resultSummary", resultSummary)
        .put("proposalIds", JSONArray(proposalIds))
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)
        .apply { region?.let { put("region", it.toJson()) } }

    companion object {
        fun fromJson(json: JSONObject): AgentWorkTask = AgentWorkTask(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            title = json.optString("title"),
            instruction = json.optString("instruction"),
            role = AgentRole.of(json.optString("role")),
            assignedAgent = json.optString("assignedAgent", "Agent"),
            noteId = json.optString("noteId"),
            pageId = json.optString("pageId"),
            region = json.optJSONObject("region")?.let(AllowedRegion::fromJson),
            status = runCatching { AgentTaskStatus.valueOf(json.optString("status", "TODO")) }.getOrDefault(AgentTaskStatus.TODO),
            progress = json.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
            resultSummary = json.optString("resultSummary"),
            proposalIds = json.optJSONArray("proposalIds")?.let { arr ->
                (0 until arr.length()).map { arr.getString(it) }
            }.orEmpty(),
            createdAt = json.optLong("createdAt", 0L),
            updatedAt = json.optLong("updatedAt", 0L),
        )
    }
}

/**
 * Multi-agent role work board (`<noteDir>/agent-board.json`) tracking parallel
 * Research, Organize, Review, and Design agent tasks.
 */
internal class AgentWorkBoard(private val noteDir: File? = null) {
    private val file: File? = noteDir?.let { File(it, "agent-board.json") }
    private val lock = Any()
    private val tasks = LinkedHashMap<String, AgentWorkTask>()
    private var loaded = false

    var version by mutableIntStateOf(0)
        private set

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val f = file ?: return
        if (!f.isFile) return
        runCatching {
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) {
                val t = AgentWorkTask.fromJson(arr.getJSONObject(i))
                tasks[t.id] = t
            }
        }
    }

    private fun persistLocked() {
        val f = file ?: return
        noteDir?.mkdirs()
        val tmp = File(f.parentFile, "${f.name}.tmp")
        tmp.writeText(JSONArray(tasks.values.map { it.toJson() }).toString())
        replaceFileAtomically(tmp, f)
    }

    fun assign(
        title: String,
        instruction: String,
        role: AgentRole,
        assignedAgent: String = "${role.label} Agent",
        noteId: String = "",
        pageId: String = "",
        region: AllowedRegion? = null,
    ): AgentWorkTask {
        val task = AgentWorkTask(
            title = title.trim(),
            instruction = instruction.trim(),
            role = role,
            assignedAgent = assignedAgent,
            noteId = noteId,
            pageId = pageId,
            region = region,
        )
        synchronized(lock) {
            ensureLoaded()
            tasks[task.id] = task
            persistLocked()
        }
        version++
        return task
    }

    fun updateStatus(
        taskId: String,
        status: AgentTaskStatus,
        progress: Float? = null,
        resultSummary: String? = null,
        addedProposalId: String? = null,
        presenceBridge: AgentPresenceBridge? = null,
    ): AgentWorkTask? {
        val updated = synchronized(lock) {
            ensureLoaded()
            val cur = tasks[taskId] ?: return@synchronized null
            val next = cur.copy(
                status = status,
                progress = progress?.coerceIn(0f, 1f) ?: when (status) {
                    AgentTaskStatus.DONE -> 1f
                    AgentTaskStatus.TODO -> 0f
                    else -> cur.progress
                },
                resultSummary = resultSummary ?: cur.resultSummary,
                proposalIds = if (addedProposalId != null && addedProposalId !in cur.proposalIds) cur.proposalIds + addedProposalId else cur.proposalIds,
                updatedAt = System.currentTimeMillis(),
            )
            tasks[taskId] = next
            persistLocked()
            next
        }
        if (updated != null) {
            version++
            if (presenceBridge != null) {
                if (status == AgentTaskStatus.IN_PROGRESS || status == AgentTaskStatus.WAITING_REVIEW) {
                    presenceBridge.reportProgress(
                        agentId = "agent-${updated.id.take(8)}",
                        displayName = updated.assignedAgent,
                        role = updated.role,
                        pageId = updated.pageId.ifBlank { "page-1" },
                        status = updated.title,
                        progress = updated.progress,
                        workingRegion = updated.region,
                    )
                } else {
                    presenceBridge.finish("agent-${updated.id.take(8)}")
                }
            }
        }
        return updated
    }

    fun tasksByStatus(status: AgentTaskStatus): List<AgentWorkTask> = synchronized(lock) {
        ensureLoaded()
        tasks.values.filter { it.status == status }.sortedByDescending { it.updatedAt }
    }

    fun tasksByRole(role: AgentRole): List<AgentWorkTask> = synchronized(lock) {
        ensureLoaded()
        tasks.values.filter { it.role == role }.sortedByDescending { it.updatedAt }
    }

    fun all(): List<AgentWorkTask> = synchronized(lock) {
        ensureLoaded()
        tasks.values.sortedByDescending { it.updatedAt }
    }

    fun remove(taskId: String): Boolean {
        val ok = synchronized(lock) {
            ensureLoaded()
            val removed = tasks.remove(taskId) != null
            if (removed) persistLocked()
            removed
        }
        if (ok) version++
        return ok
    }
}

/** Attribution record stored for every piece of agent-generated content. */
internal data class ObjectProvenance(
    val id: String = UUID.randomUUID().toString(),
    val objectId: String = "",
    val noteId: String = "",
    val pageId: String = "",
    val actorName: String,
    val actorRole: String = "Agent",
    val isAgent: Boolean = true,
    val sourceCommand: String = "",
    val summary: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val undoStep: Long = 0L,
    val reverted: Boolean = false,
) {
    fun formattedTime(): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(createdAt))

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("objectId", objectId)
        .put("noteId", noteId)
        .put("pageId", pageId)
        .put("actorName", actorName)
        .put("actorRole", actorRole)
        .put("isAgent", isAgent)
        .put("sourceCommand", sourceCommand)
        .put("summary", summary)
        .put("createdAt", createdAt)
        .put("undoStep", undoStep)
        .put("reverted", reverted)

    companion object {
        fun fromJson(json: JSONObject): ObjectProvenance = ObjectProvenance(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            objectId = json.optString("objectId"),
            noteId = json.optString("noteId"),
            pageId = json.optString("pageId"),
            actorName = json.optString("actorName", "Agent"),
            actorRole = json.optString("actorRole", "Agent"),
            isAgent = json.optBoolean("isAgent", true),
            sourceCommand = json.optString("sourceCommand"),
            summary = json.optString("summary"),
            createdAt = json.optLong("createdAt", 0L),
            undoStep = json.optLong("undoStep", 0L),
            reverted = json.optBoolean("reverted", false),
        )
    }
}

/** Disk-backed per-note provenance store (`<noteDir>/provenance.json`). */
internal class ProvenanceStore(private val noteDir: File) {
    private val file = File(noteDir, "provenance.json")
    private val lock = Any()

    fun list(objectId: String? = null): List<ObjectProvenance> = synchronized(lock) {
        if (!file.isFile) return@synchronized emptyList()
        runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { ObjectProvenance.fromJson(arr.getJSONObject(it)) }
                .filter { objectId == null || it.objectId == objectId }
                .sortedByDescending { it.createdAt }
        }.getOrDefault(emptyList())
    }

    fun record(entry: ObjectProvenance): ObjectProvenance = synchronized(lock) {
        val next = (list() + entry).sortedByDescending { it.createdAt }.take(500)
        saveLocked(next)
        entry
    }

    fun markReverted(id: String): Boolean = synchronized(lock) {
        val all = list()
        val next = all.map { if (it.id == id) it.copy(reverted = true) else it }
        if (next == all) return@synchronized false
        saveLocked(next)
        true
    }

    private fun saveLocked(items: List<ObjectProvenance>) {
        noteDir.mkdirs()
        val tmp = File(noteDir, "provenance.json.tmp")
        tmp.writeText(JSONArray(items.map { it.toJson() }).toString())
        replaceFileAtomically(tmp, file)
    }
}

/** In-memory provenance log shared across active screens for immediate attribution & Undo pills. */
internal object AgentProvenanceHub {
    private val lock = Any()
    private val records = ArrayList<ObjectProvenance>()

    var version by mutableIntStateOf(0)
        private set

    fun recordGlobal(
        actorName: String,
        actorRole: String,
        sourceCommand: String,
        createdAt: Long = System.currentTimeMillis(),
        undoStep: Long = 0L,
        summary: String = "",
        noteId: String = "",
        pageId: String = "",
        objectId: String = "",
    ): ObjectProvenance {
        val entry = ObjectProvenance(
            objectId = objectId,
            noteId = noteId,
            pageId = pageId,
            actorName = actorName,
            actorRole = actorRole,
            isAgent = true,
            sourceCommand = sourceCommand,
            summary = summary,
            createdAt = createdAt,
            undoStep = undoStep,
        )
        synchronized(lock) {
            records.add(0, entry)
            while (records.size > 200) records.removeAt(records.lastIndex)
        }
        version++
        return entry
    }

    fun all(noteId: String? = null): List<ObjectProvenance> = synchronized(lock) {
        records.filter { noteId.isNullOrBlank() || it.noteId.isBlank() || it.noteId == noteId }
    }

    fun markReverted(id: String) {
        synchronized(lock) {
            val idx = records.indexOfFirst { it.id == id }
            if (idx >= 0) records[idx] = records[idx].copy(reverted = true)
        }
        version++
    }

    fun clear() {
        synchronized(lock) { records.clear() }
        version++
    }
}

/** Draws pending agent proposals as translucent ghost overlays on the canvas. */
internal class ProposalGhostPainter {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x227C3AED }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF7C3AED.toInt()
        style = Paint.Style.STROKE
    }
    private val pillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF7C3AED.toInt() }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val rect = RectF()

    fun draw(canvas: Canvas, pageId: String, proposals: List<AgentProposal>, scale: Float) {
        val visible = proposals.filter { it.status == ProposalStatus.PENDING && it.targetRegion != null && (it.targetRegion.pageId == pageId || it.targetRegion.pageId == "*") }
        if (visible.isEmpty()) return
        val inv = 1f / scale.coerceAtLeast(0.1f)
        stroke.strokeWidth = 2f * inv
        stroke.pathEffect = DashPathEffect(floatArrayOf(10f * inv, 6f * inv), 0f)
        text.textSize = 11f * inv
        for (p in visible) {
            val r = p.targetRegion ?: continue
            rect.set(r.left, r.top, r.right, r.bottom)
            canvas.drawRoundRect(rect, 8f * inv, 8f * inv, fill)
            canvas.drawRoundRect(rect, 8f * inv, 8f * inv, stroke)
            val label = "Proposal · ${p.client}: ${p.previewText.take(36)}"
            val tw = text.measureText(label)
            val h = 20f * inv
            rect.set(r.left, (r.top - h - 4f * inv).coerceAtLeast(2f * inv), r.left + tw + 12f * inv, (r.top - 4f * inv).coerceAtLeast(2f * inv + h))
            canvas.drawRoundRect(rect, 6f * inv, 6f * inv, pillBg)
            canvas.drawText(label, rect.left + 6f * inv, rect.bottom - 5f * inv, text)
        }
        stroke.pathEffect = null
    }
}
