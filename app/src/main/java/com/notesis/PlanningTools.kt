package com.notesis

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import kotlin.math.max

/*
 * Planning domain toolkit (Section D - Planning):
 * 1) Kanban Board objects (columns, movable cards, checklists, assignees).
 * 2) Timeline / Gantt chart objects (tasks, dependencies, milestones, progress).
 * 3) Mind Map objects with deterministic auto-layout & Bezier connectors.
 * 4) Sticky Note presets.
 * 5) Dot Voting sessions (per-user vote budget, anonymous/reveal mode, tally).
 * 6) Meeting Minutes templates + cross-note Decision & Action Aggregator.
 */

// ---- 1. Kanban Board ----

internal data class KanbanCard(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String = "",
    val assignee: String = "",
    val tag: String = "",
    val colorArgb: Int = 0xFF3B82F6.toInt(),
    val done: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("description", description)
        .put("assignee", assignee)
        .put("tag", tag)
        .put("colorArgb", colorArgb)
        .put("done", done)

    companion object {
        fun fromJson(json: JSONObject): KanbanCard = KanbanCard(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            title = json.optString("title"),
            description = json.optString("description"),
            assignee = json.optString("assignee"),
            tag = json.optString("tag"),
            colorArgb = json.optInt("colorArgb", 0xFF3B82F6.toInt()),
            done = json.optBoolean("done", false),
        )
    }
}

internal data class KanbanColumn(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val cards: List<KanbanCard> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("cards", JSONArray(cards.map { it.toJson() }))

    companion object {
        fun fromJson(json: JSONObject): KanbanColumn = KanbanColumn(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            title = json.optString("title"),
            cards = json.optJSONArray("cards")?.let { a -> (0 until a.length()).map { KanbanCard.fromJson(a.getJSONObject(it)) } }.orEmpty(),
        )
    }
}

internal data class KanbanBoardObject(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val x: Float = 60f,
    val y: Float = 80f,
    val width: Float = 720f,
    val height: Float = 360f,
    val title: String = "Kanban Board",
    val columns: List<KanbanColumn> = listOf(
        KanbanColumn(title = "To Do"),
        KanbanColumn(title = "In Progress"),
        KanbanColumn(title = "Done"),
    ),
) {
    fun addCard(columnId: String, card: KanbanCard): KanbanBoardObject =
        copy(columns = columns.map { if (it.id == columnId) it.copy(cards = it.cards + card) else it })

    fun moveCard(cardId: String, targetColumnId: String, index: Int = Int.MAX_VALUE): KanbanBoardObject {
        val found = columns.flatMap { it.cards }.firstOrNull { it.id == cardId } ?: return this
        val stripped = columns.map { it.copy(cards = it.cards.filterNot { c -> c.id == cardId }) }
        return copy(columns = stripped.map { col ->
            if (col.id != targetColumnId) col
            else {
                val list = col.cards.toMutableList()
                list.add(index.coerceIn(0, list.size), found)
                col.copy(cards = list)
            }
        })
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pageId", pageId)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("width", width.toDouble())
        .put("height", height.toDouble())
        .put("title", title)
        .put("columns", JSONArray(columns.map { it.toJson() }))

    companion object {
        fun fromJson(json: JSONObject): KanbanBoardObject = KanbanBoardObject(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            pageId = json.optString("pageId", "page-1"),
            x = json.optDouble("x", 60.0).toFloat(),
            y = json.optDouble("y", 80.0).toFloat(),
            width = json.optDouble("width", 720.0).toFloat(),
            height = json.optDouble("height", 360.0).toFloat(),
            title = json.optString("title", "Kanban Board"),
            columns = json.optJSONArray("columns")?.let { a -> (0 until a.length()).map { KanbanColumn.fromJson(a.getJSONObject(it)) } }.orEmpty(),
        )
    }
}

// ---- 2. Timeline / Gantt ----

internal data class GanttItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    /** Offset in days from timeline day 0. */
    val startDay: Int,
    val durationDays: Int = 1,
    val progress: Float = 0f,
    val milestone: Boolean = false,
    val owner: String = "",
    val dependsOn: List<String> = emptyList(),
    val colorArgb: Int = 0xFF0284C7.toInt(),
) {
    val endDay: Int get() = startDay + durationDays.coerceAtLeast(if (milestone) 0 else 1)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("startDay", startDay)
        .put("durationDays", durationDays)
        .put("progress", progress.toDouble())
        .put("milestone", milestone)
        .put("owner", owner)
        .put("dependsOn", JSONArray(dependsOn))
        .put("colorArgb", colorArgb)

    companion object {
        fun fromJson(json: JSONObject): GanttItem = GanttItem(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            title = json.optString("title"),
            startDay = json.optInt("startDay", 0),
            durationDays = json.optInt("durationDays", 1),
            progress = json.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
            milestone = json.optBoolean("milestone", false),
            owner = json.optString("owner"),
            dependsOn = json.optJSONArray("dependsOn")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
            colorArgb = json.optInt("colorArgb", 0xFF0284C7.toInt()),
        )
    }
}

internal data class TimelineGanttObject(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val x: Float = 60f,
    val y: Float = 80f,
    val width: Float = 740f,
    val height: Float = 320f,
    val title: String = "Project Timeline",
    val items: List<GanttItem> = emptyList(),
) {
    fun totalSpanDays(): Int = items.maxOfOrNull { it.endDay }?.coerceAtLeast(1) ?: 14

    /** Detects dependency cycles so broken schedules can be highlighted immediately. */
    fun hasDependencyCycle(): Boolean {
        val byId = items.associateBy { it.id }
        val state = HashMap<String, Int>() // 1 visiting, 2 done
        fun dfs(id: String): Boolean {
            when (state[id]) {
                1 -> return true
                2 -> return false
            }
            state[id] = 1
            for (dep in byId[id]?.dependsOn.orEmpty()) {
                if (dfs(dep)) return true
            }
            state[id] = 2
            return false
        }
        return items.any { dfs(it.id) }
    }

    /** Returns IDs of items whose startDay violates a predecessor's endDay. */
    fun dependencyViolations(): List<String> {
        val byId = items.associateBy { it.id }
        return items.filter { item ->
            item.dependsOn.any { depId ->
                val pred = byId[depId]
                pred != null && item.startDay < pred.endDay
            }
        }.map { it.id }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pageId", pageId)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("width", width.toDouble())
        .put("height", height.toDouble())
        .put("title", title)
        .put("items", JSONArray(items.map { it.toJson() }))

    companion object {
        fun fromJson(json: JSONObject): TimelineGanttObject = TimelineGanttObject(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            pageId = json.optString("pageId", "page-1"),
            x = json.optDouble("x", 60.0).toFloat(),
            y = json.optDouble("y", 80.0).toFloat(),
            width = json.optDouble("width", 740.0).toFloat(),
            height = json.optDouble("height", 320.0).toFloat(),
            title = json.optString("title", "Project Timeline"),
            items = json.optJSONArray("items")?.let { a -> (0 until a.length()).map { GanttItem.fromJson(a.getJSONObject(it)) } }.orEmpty(),
        )
    }
}

// ---- 3. Mind Map ----

internal data class MindMapNode(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val colorArgb: Int = 0xFF6366F1.toInt(),
    val collapsed: Boolean = false,
    val children: List<MindMapNode> = emptyList(),
) {
    fun addChild(parentId: String, child: MindMapNode): MindMapNode =
        if (id == parentId) copy(children = children + child)
        else copy(children = children.map { it.addChild(parentId, child) })

    fun toggleCollapse(nodeId: String): MindMapNode =
        if (id == nodeId) copy(collapsed = !collapsed)
        else copy(children = children.map { it.toggleCollapse(nodeId) })

    fun toMarkdownOutline(depth: Int = 0): String = buildString {
        append("  ".repeat(depth)).append("- ").append(text).append('\n')
        for (c in children) append(c.toMarkdownOutline(depth + 1))
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("text", text)
        .put("colorArgb", colorArgb)
        .put("collapsed", collapsed)
        .put("children", JSONArray(children.map { it.toJson() }))

    companion object {
        fun fromJson(json: JSONObject): MindMapNode = MindMapNode(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            text = json.optString("text", "Topic"),
            colorArgb = json.optInt("colorArgb", 0xFF6366F1.toInt()),
            collapsed = json.optBoolean("collapsed", false),
            children = json.optJSONArray("children")?.let { a -> (0 until a.length()).map { fromJson(a.getJSONObject(it)) } }.orEmpty(),
        )
    }
}

internal data class LaidOutMindNode(
    val node: MindMapNode,
    val parentId: String?,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val depth: Int,
)

internal data class MindMapObject(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val originX: Float = 100f,
    val originY: Float = 260f,
    val root: MindMapNode,
) {
    /** Deterministic horizontal tree layout with guaranteed non-overlapping vertical spacing. */
    fun layout(nodeWidth: Float = 148f, nodeHeight: Float = 42f, hGap: Float = 56f, vGap: Float = 18f): List<LaidOutMindNode> {
        val out = ArrayList<LaidOutMindNode>()
        fun subtreeHeight(node: MindMapNode): Float {
            if (node.collapsed || node.children.isEmpty()) return nodeHeight
            val sum = node.children.sumOf { subtreeHeight(it).toDouble() }.toFloat()
            return max(nodeHeight, sum + vGap * (node.children.size - 1))
        }
        fun place(node: MindMapNode, parentId: String?, depth: Int, topY: Float): Float {
            val h = subtreeHeight(node)
            val x = originX + depth * (nodeWidth + hGap)
            val y = topY + (h - nodeHeight) * 0.5f
            out += LaidOutMindNode(node, parentId, x, y, nodeWidth, nodeHeight, depth)
            if (!node.collapsed && node.children.isNotEmpty()) {
                var childY = topY
                for (child in node.children) {
                    val ch = subtreeHeight(child)
                    place(child, node.id, depth + 1, childY)
                    childY += ch + vGap
                }
            }
            return h
        }
        val totalH = subtreeHeight(root)
        place(root, null, 0, originY - totalH * 0.5f)
        return out
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pageId", pageId)
        .put("originX", originX.toDouble())
        .put("originY", originY.toDouble())
        .put("root", root.toJson())

    companion object {
        fun fromJson(json: JSONObject): MindMapObject = MindMapObject(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            pageId = json.optString("pageId", "page-1"),
            originX = json.optDouble("originX", 100.0).toFloat(),
            originY = json.optDouble("originY", 260.0).toFloat(),
            root = MindMapNode.fromJson(json.getJSONObject("root")),
        )
    }
}

// ---- 4. Sticky Note Presets ----

internal object StickyNotePresets {
    val COLORS = listOf(
        "Yellow" to 0xFFFFF59D.toInt(),
        "Mint" to 0xFFC8E6C9.toInt(),
        "Sky" to 0xFFBBDEFB.toInt(),
        "Pink" to 0xFFF8BBD0.toInt(),
        "Lavender" to 0xFFE1BEE7.toInt(),
        "Peach" to 0xFFFFE0B2.toInt(),
    )

    fun createSticky(pageId: String, x: Float, y: Float, text: String, colorArgb: Int = COLORS[0].second): NoteObjectRecord =
        NoteObjectRecord(
            pageId = pageId,
            kind = NoteObjectKind.STICKY_NOTE,
            x = x,
            y = y,
            width = 180f,
            height = 180f,
            data = JSONObject().put("text", text).put("color", colorArgb),
        )
}

// ---- 5. Dot Voting ----

internal data class DotVote(
    val id: String = UUID.randomUUID().toString(),
    val targetId: String,
    val voterId: String,
    val voterName: String,
    val colorArgb: Int = 0xFF2563EB.toInt(),
    val x: Float = 0f,
    val y: Float = 0f,
    val createdAt: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("targetId", targetId)
        .put("voterId", voterId)
        .put("voterName", voterName)
        .put("colorArgb", colorArgb)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("createdAt", createdAt)

    companion object {
        fun fromJson(json: JSONObject): DotVote = DotVote(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            targetId = json.getString("targetId"),
            voterId = json.getString("voterId"),
            voterName = json.optString("voterName"),
            colorArgb = json.optInt("colorArgb", 0xFF2563EB.toInt()),
            x = json.optDouble("x", 0.0).toFloat(),
            y = json.optDouble("y", 0.0).toFloat(),
            createdAt = json.optLong("createdAt", 0L),
        )
    }
}

internal data class DotVotingSession(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Dot Voting",
    val maxVotesPerUser: Int = 3,
    val anonymous: Boolean = false,
    val revealed: Boolean = true,
    val votes: List<DotVote> = emptyList(),
) {
    fun remainingVotes(voterId: String): Int =
        (maxVotesPerUser - votes.count { it.voterId == voterId }).coerceAtLeast(0)

    fun castVote(targetId: String, voterId: String, voterName: String, x: Float = 0f, y: Float = 0f): DotVotingSession? {
        if (remainingVotes(voterId) <= 0) return null
        val vote = DotVote(targetId = targetId, voterId = voterId, voterName = voterName, colorArgb = ParticipantPresence.colorForPeer(voterId), x = x, y = y)
        return copy(votes = votes + vote)
    }

    fun removeVote(voteId: String): DotVotingSession = copy(votes = votes.filterNot { it.id == voteId })

    /** Returns target IDs sorted by vote count descending. */
    fun rankedTally(): List<Pair<String, Int>> =
        votes.groupingBy { it.targetId }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("maxVotesPerUser", maxVotesPerUser)
        .put("anonymous", anonymous)
        .put("revealed", revealed)
        .put("votes", JSONArray(votes.map { it.toJson() }))

    companion object {
        fun fromJson(json: JSONObject): DotVotingSession = DotVotingSession(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            title = json.optString("title", "Dot Voting"),
            maxVotesPerUser = json.optInt("maxVotesPerUser", 3).coerceAtLeast(1),
            anonymous = json.optBoolean("anonymous", false),
            revealed = json.optBoolean("revealed", true),
            votes = json.optJSONArray("votes")?.let { a -> (0 until a.length()).map { DotVote.fromJson(a.getJSONObject(it)) } }.orEmpty(),
        )
    }
}

// ---- 6. Meeting Minutes Templates & Cross-Note Decision Aggregator ----

internal enum class MeetingTemplate(val title: String, val markdownBody: String) {
    WEEKLY_SYNC(
        "Weekly Team Sync",
        "# Weekly Sync\n\n- Date:\n- Attendees:\n\n## Agenda\n1. \n\n## Decisions\n- [DECISION] \n\n## Action Items\n- [ ] @owner Task description\n",
    ),
    SPRINT_PLANNING(
        "Sprint Planning",
        "# Sprint Planning\n\n## Sprint Goal\n\n## Committed Scope\n- [ ] \n\n## Decisions\n- [DECISION] \n\n## Risks\n- [RISK] \n",
    ),
    RETROSPECTIVE(
        "Retrospective",
        "# Retrospective\n\n## Went Well\n- \n\n## To Improve\n- \n\n## Decisions & Follow-ups\n- [DECISION] \n- [ ] @owner \n",
    ),
    DESIGN_REVIEW(
        "Design & Spec Review",
        "# Design Review\n\n## Context\n\n## Open Questions\n- \n\n## Decisions\n- [DECISION] \n\n## Action Items\n- [ ] @owner \n",
    ),
}

internal enum class DecisionKind { DECISION, ACTION, RISK }

internal data class AggregatedDecision(
    val noteId: String,
    val noteTitle: String,
    val kind: DecisionKind,
    val text: String,
    val owner: String = "",
    val completed: Boolean = false,
)

/**
 * Extracts decisions (`[DECISION]`, `Decision:`, `결정:`), risks (`[RISK]`, `리스크:`),
 * and action items (`- [ ]`, `- [x]`, `ACTION:`, `할 일:`) across Markdown notes,
 * text boxes, and comment threads so planners can review every team commitment in one place.
 */
internal object DecisionAggregator {
    private val DECISION_RE = Regex("^\\s*(?:[-*]\\s*)?(?:\\[DECISION]|Decision:|DECISION:|결정:|합의:)\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val RISK_RE = Regex("^\\s*(?:[-*]\\s*)?(?:\\[RISK]|Risk:|RISK:|리스크:)\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val CHECKBOX_RE = Regex("^\\s*[-*]\\s*\\[([ xX])]\\s*(.+)$")
    private val ACTION_RE = Regex("^\\s*(?:[-*]\\s*)?(?:\\[ACTION]|Action:|ACTION:|할 일:)\\s*(.+)$", RegexOption.IGNORE_CASE)

    fun extractFromText(noteId: String, noteTitle: String, text: String): List<AggregatedDecision> {
        val out = ArrayList<AggregatedDecision>()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            DECISION_RE.matchEntire(line)?.let { m ->
                val body = m.groupValues[1].trim()
                if (body.isNotEmpty()) out += AggregatedDecision(noteId, noteTitle, DecisionKind.DECISION, body, extractMentions(body).firstOrNull().orEmpty())
                continue
            }
            RISK_RE.matchEntire(line)?.let { m ->
                val body = m.groupValues[1].trim()
                if (body.isNotEmpty()) out += AggregatedDecision(noteId, noteTitle, DecisionKind.RISK, body, extractMentions(body).firstOrNull().orEmpty())
                continue
            }
            CHECKBOX_RE.matchEntire(line)?.let { m ->
                val checked = m.groupValues[1].equals("x", ignoreCase = true)
                val body = m.groupValues[2].trim()
                if (body.isNotEmpty()) out += AggregatedDecision(noteId, noteTitle, DecisionKind.ACTION, body, extractMentions(body).firstOrNull().orEmpty(), completed = checked)
                continue
            }
            ACTION_RE.matchEntire(line)?.let { m ->
                val body = m.groupValues[1].trim()
                if (body.isNotEmpty()) out += AggregatedDecision(noteId, noteTitle, DecisionKind.ACTION, body, extractMentions(body).firstOrNull().orEmpty())
            }
        }
        return out
    }
}

/** Disk-backed per-note planning state (`<noteDir>/planning.json`). */
internal class PlanningStore(private val noteDir: File) {
    private val file = File(noteDir, "planning.json")
    private val lock = Any()

    data class Snapshot(
        val kanbans: List<KanbanBoardObject> = emptyList(),
        val timelines: List<TimelineGanttObject> = emptyList(),
        val mindMaps: List<MindMapObject> = emptyList(),
        val votingSessions: List<DotVotingSession> = emptyList(),
    )

    fun load(): Snapshot = synchronized(lock) {
        if (!file.isFile) return@synchronized Snapshot()
        runCatching {
            val root = JSONObject(file.readText())
            Snapshot(
                kanbans = root.optJSONArray("kanbans")?.let { a -> (0 until a.length()).map { KanbanBoardObject.fromJson(a.getJSONObject(it)) } }.orEmpty(),
                timelines = root.optJSONArray("timelines")?.let { a -> (0 until a.length()).map { TimelineGanttObject.fromJson(a.getJSONObject(it)) } }.orEmpty(),
                mindMaps = root.optJSONArray("mindMaps")?.let { a -> (0 until a.length()).map { MindMapObject.fromJson(a.getJSONObject(it)) } }.orEmpty(),
                votingSessions = root.optJSONArray("votingSessions")?.let { a -> (0 until a.length()).map { DotVotingSession.fromJson(a.getJSONObject(it)) } }.orEmpty(),
            )
        }.getOrDefault(Snapshot())
    }

    fun save(snapshot: Snapshot) = synchronized(lock) {
        noteDir.mkdirs()
        val root = JSONObject()
            .put("kanbans", JSONArray(snapshot.kanbans.map { it.toJson() }))
            .put("timelines", JSONArray(snapshot.timelines.map { it.toJson() }))
            .put("mindMaps", JSONArray(snapshot.mindMaps.map { it.toJson() }))
            .put("votingSessions", JSONArray(snapshot.votingSessions.map { it.toJson() }))
        val tmp = File(noteDir, "planning.json.tmp")
        tmp.writeText(root.toString())
        replaceFileAtomically(tmp, file)
    }
}

/** Renders Kanban boards, Gantt timelines, Mind Maps, and dot votes on the canvas. */
internal class PlanningOverlayPainter {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    private val sub = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()

    fun draw(canvas: Canvas, pageId: String, snapshot: PlanningStore.Snapshot) {
        for (kb in snapshot.kanbans) if (kb.pageId == pageId) drawKanban(canvas, kb)
        for (tl in snapshot.timelines) if (tl.pageId == pageId) drawTimeline(canvas, tl)
        for (mm in snapshot.mindMaps) if (mm.pageId == pageId) drawMindMap(canvas, mm)
        for (vs in snapshot.votingSessions) {
            if (!vs.revealed) continue
            for (v in vs.votes) {
                if (v.x > 0f || v.y > 0f) {
                    fill.color = v.colorArgb
                    canvas.drawCircle(v.x, v.y, 7f, fill)
                    stroke.color = 0xFFFFFFFF.toInt()
                    stroke.strokeWidth = 1.5f
                    canvas.drawCircle(v.x, v.y, 7f, stroke)
                }
            }
        }
    }

    private fun drawKanban(canvas: Canvas, kb: KanbanBoardObject) {
        rect.set(kb.x, kb.y, kb.x + kb.width, kb.y + kb.height)
        fill.color = 0xFFF8FAFC.toInt()
        canvas.drawRoundRect(rect, 12f, 12f, fill)
        stroke.color = 0xFFCBD5E1.toInt()
        stroke.strokeWidth = 1.5f
        canvas.drawRoundRect(rect, 12f, 12f, stroke)
        text.textSize = 15f
        text.color = 0xFF0F172A.toInt()
        canvas.drawText(kb.title, kb.x + 14f, kb.y + 24f, text)
        val cols = kb.columns.ifEmpty { return }
        val pad = 10f
        val colW = ((kb.width - pad * (cols.size + 1)) / cols.size).coerceAtLeast(60f)
        for ((ci, col) in cols.withIndex()) {
            val cx = kb.x + pad + ci * (colW + pad)
            val cy = kb.y + 36f
            val ch = kb.height - 46f
            rect.set(cx, cy, cx + colW, cy + ch)
            fill.color = 0xFFE2E8F0.toInt()
            canvas.drawRoundRect(rect, 8f, 8f, fill)
            text.textSize = 12f
            text.color = 0xFF334155.toInt()
            canvas.drawText("${col.title} (${col.cards.size})", cx + 8f, cy + 18f, text)
            var cardY = cy + 28f
            for (card in col.cards) {
                if (cardY + 42f > cy + ch) break
                rect.set(cx + 6f, cardY, cx + colW - 6f, cardY + 38f)
                fill.color = 0xFFFFFFFF.toInt()
                canvas.drawRoundRect(rect, 6f, 6f, fill)
                fill.color = card.colorArgb
                canvas.drawRoundRect(cx + 6f, cardY, cx + 10f, cardY + 38f, 3f, 3f, fill)
                sub.textSize = 11f
                sub.color = 0xFF0F172A.toInt()
                canvas.drawText(card.title.take(24), cx + 16f, cardY + 23f, sub)
                cardY += 44f
            }
        }
    }

    private fun drawTimeline(canvas: Canvas, tl: TimelineGanttObject) {
        rect.set(tl.x, tl.y, tl.x + tl.width, tl.y + tl.height)
        fill.color = 0xFFFFFFFF.toInt()
        canvas.drawRoundRect(rect, 12f, 12f, fill)
        stroke.color = 0xFFCBD5E1.toInt()
        stroke.strokeWidth = 1.5f
        canvas.drawRoundRect(rect, 12f, 12f, stroke)
        text.textSize = 15f
        text.color = 0xFF0F172A.toInt()
        canvas.drawText(tl.title, tl.x + 14f, tl.y + 24f, text)
        val labelW = 140f
        val chartX = tl.x + labelW
        val chartW = (tl.width - labelW - 16f).coerceAtLeast(100f)
        val span = tl.totalSpanDays().toFloat()
        var rowY = tl.y + 42f
        for (item in tl.items) {
            if (rowY + 28f > tl.y + tl.height) break
            sub.textSize = 11f
            sub.color = 0xFF334155.toInt()
            canvas.drawText(item.title.take(18), tl.x + 12f, rowY + 16f, sub)
            val bx = chartX + (item.startDay / span) * chartW
            val bw = max(14f, (item.durationDays / span) * chartW)
            fill.color = (item.colorArgb and 0x00FFFFFF) or 0x44000000
            rect.set(bx, rowY + 3f, bx + bw, rowY + 22f)
            canvas.drawRoundRect(rect, 5f, 5f, fill)
            fill.color = item.colorArgb
            rect.set(bx, rowY + 3f, bx + bw * item.progress.coerceIn(0.15f, 1f), rowY + 22f)
            canvas.drawRoundRect(rect, 5f, 5f, fill)
            rowY += 30f
        }
    }

    private fun drawMindMap(canvas: Canvas, mm: MindMapObject) {
        val nodes = mm.layout()
        val byId = nodes.associateBy { it.node.id }
        stroke.strokeWidth = 2.2f
        for (n in nodes) {
            val parent = n.parentId?.let { byId[it] } ?: continue
            stroke.color = n.node.colorArgb
            path.reset()
            val sx = parent.x + parent.width
            val sy = parent.y + parent.height * 0.5f
            val ex = n.x
            val ey = n.y + n.height * 0.5f
            val midX = (sx + ex) * 0.5f
            path.moveTo(sx, sy)
            path.cubicTo(midX, sy, midX, ey, ex, ey)
            canvas.drawPath(path, stroke)
        }
        text.textSize = 12f
        for (n in nodes) {
            rect.set(n.x, n.y, n.x + n.width, n.y + n.height)
            fill.color = if (n.depth == 0) n.node.colorArgb else 0xFFFFFFFF.toInt()
            canvas.drawRoundRect(rect, 10f, 10f, fill)
            stroke.color = n.node.colorArgb
            stroke.strokeWidth = 2f
            canvas.drawRoundRect(rect, 10f, 10f, stroke)
            text.color = if (n.depth == 0) 0xFFFFFFFF.toInt() else 0xFF0F172A.toInt()
            canvas.drawText(n.node.text.take(18), n.x + 10f, n.y + n.height * 0.62f, text)
        }
    }
}
