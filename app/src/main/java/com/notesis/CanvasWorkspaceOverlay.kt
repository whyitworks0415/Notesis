package com.notesis

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.util.UUID

/*
 * Per-note live collaboration & domain workspace session plus unified canvas
 * overlay painter. Keeps all new rich objects, collaboration overlays, agent
 * proposals, construction callouts, dev code/GitHub cards, planning boards,
 * and design vectors synchronized between Compose studio panels and
 * InkCanvasView's DryLayer with zero overhead when empty.
 */

internal class NoteWorkspaceSession(
    val noteId: String,
    val noteDir: File,
    val localPeerId: String = "tablet-${UUID.randomUUID().toString().take(6)}",
    var displayName: String = "Tablet",
) {
    val objectStore = NoteObjectStore(noteDir)
    val crdt = NoteCrdtDocument(noteId, localPeerId).also {
        it.loadLog(File(noteDir, "collab-ops.jsonl"))
    }
    val versionStore = NoteVersionStore(noteDir)
    val permissionStore = PermissionStore(noteDir)
    val presenceHub = CollabPresenceHub()
    val followController = FollowController()
    val commentStore = CommentStore(noteDir)
    val voiceMemoStore = VoiceMemoStore(noteDir)
    val agentWorkBoard = AgentWorkBoard(noteDir)
    val provenanceStore = ProvenanceStore(noteDir)
    val constructionStore = ConstructionStore(noteDir)
    val planningStore = PlanningStore(noteDir)
    val designStore = DesignStore(noteDir)
    val bookmarkStore = CanvasBookmarkStore(noteDir)

    val agentPresenceBridge = AgentPresenceBridge(presenceHub)

    var transport: CollabTransportClient? = null
        private set
    var voiceChat: VoiceChatSession? = null
        private set
    var wallLayout by mutableStateOf<MultiTabletWallLayout?>(null)
    var roomId by mutableStateOf("room-${noteId.take(8)}")
    var passphrase by mutableStateOf(CollabCrypto.generatePassphrase())
    var transportMode by mutableStateOf(TransportMode.OFFLINE)
        private set
    var hostedLanPort by mutableIntStateOf(0)
        private set
    var voiceChatActive by mutableStateOf(false)
        private set
    var voiceMuted by mutableStateOf(false)
        private set
    var minimapVisible by mutableStateOf(false)
    var presentationController by mutableStateOf<PresentationController?>(null)
    var activeSnapGuides by mutableStateOf<List<SnapGuideLine>>(emptyList())

    /** Incremented on every workspace change so Compose panels and canvas redraw. */
    var revision by mutableIntStateOf(0)
        private set

    /** Optional hook triggered on UI thread whenever canvas overlay should invalidate. */
    var onInvalidateCanvas: (() -> Unit)? = null

    fun notifyChanged() {
        revision++
        onInvalidateCanvas?.invoke()
    }

    fun startLanHost(port: Int = 0): Int {
        stopCollab()
        val key = CollabCrypto.deriveRoomKey(roomId, passphrase)
        val client = CollabTransportClient(
            roomId = roomId,
            peerId = localPeerId,
            roomKey = key,
            onMessage = { sender, msg -> handleRemoteMessage(sender, msg) },
            onModeChanged = { m -> transportMode = m; revision++ },
        )
        val bound = client.hostLan(displayName, preferredPort = port, enableBeacon = true)
        transport = client
        hostedLanPort = bound
        transportMode = client.mode
        flushOfflineOps()
        notifyChanged()
        return bound
    }

    fun connectEndpoint(url: String, isLan: Boolean): Boolean {
        stopCollab()
        val key = CollabCrypto.deriveRoomKey(roomId, passphrase)
        val client = CollabTransportClient(
            roomId = roomId,
            peerId = localPeerId,
            roomKey = key,
            onMessage = { sender, msg -> handleRemoteMessage(sender, msg) },
            onModeChanged = { m -> transportMode = m; revision++ },
        )
        val ok = client.connectWebSocket(url, isLanPeer = isLan)
        if (ok) {
            transport = client
            transportMode = client.mode
            flushOfflineOps()
        } else {
            client.close()
        }
        notifyChanged()
        return ok
    }

    fun stopCollab() {
        voiceChat?.stop()
        voiceChat = null
        voiceChatActive = false
        transport?.close()
        transport = null
        hostedLanPort = 0
        transportMode = TransportMode.OFFLINE
        presenceHub.clear()
        notifyChanged()
    }

    fun toggleVoiceChat(): Boolean {
        val activeTransport = transport ?: return false
        if (voiceChatActive) {
            voiceChat?.stop()
            voiceChat = null
            voiceChatActive = false
            notifyChanged()
            return false
        }
        val session = VoiceChatSession(localPeerId, activeTransport, presenceHub)
        val started = session.startAudioHardware()
        if (started) {
            voiceChat = session
            voiceChatActive = true
            voiceMuted = false
        }
        notifyChanged()
        return started
    }

    fun toggleVoiceMute() {
        voiceMuted = !voiceMuted
        voiceChat?.muted = voiceMuted
        revision++
    }

    fun broadcastLocalOp(op: CrdtOp) {
        crdt.saveLog(File(noteDir, "collab-ops.jsonl"))
        transport?.send(CollabWireMessage(CollabWireMessage.TYPE_OP, payload = op.toJson()))
    }

    private fun flushOfflineOps() {
        val t = transport ?: return
        for (op in crdt.drainOfflineQueue()) {
            t.send(CollabWireMessage(CollabWireMessage.TYPE_OP, payload = op.toJson()))
        }
    }

    private fun handleRemoteMessage(sender: String, msg: CollabWireMessage) {
        when (msg.type) {
            CollabWireMessage.TYPE_OP -> {
                val op = runCatching { CrdtOp.fromJson(msg.payload) }.getOrNull() ?: return
                if (crdt.applyOp(op)) {
                    crdt.saveLog(File(noteDir, "collab-ops.jsonl"))
                    crdt.getObject(op.objectId)?.toRecord()?.let { rec ->
                        if (rec.deleted) objectStore.delete(rec.id, rec.actorId) else objectStore.add(rec)
                    }
                    notifyChanged()
                }
            }
            CollabWireMessage.TYPE_PRESENCE, CollabWireMessage.TYPE_AGENT_STATUS -> {
                presenceHub.ingestWireMessage(msg)
                notifyChanged()
            }
            CollabWireMessage.TYPE_COMMENT -> {
                runCatching { CommentThread.fromJson(msg.payload) }.getOrNull()?.let {
                    commentStore.mergeRemote(it)
                    notifyChanged()
                }
            }
            CollabWireMessage.TYPE_VOICE_PCM -> {
                voiceChat?.ingestIncomingMessage(sender, msg)
            }
            CollabWireMessage.TYPE_WALL_LAYOUT -> {
                runCatching { MultiTabletWallLayout.fromJson(msg.payload) }.getOrNull()?.let {
                    wallLayout = it
                    notifyChanged()
                }
            }
        }
    }

    fun dispose() {
        stopCollab()
        onInvalidateCanvas = null
    }
}

/**
 * Draws every collaborative & domain overlay for a page in page-local units.
 * Fast-exits immediately when a page has no rich workspace objects so ordinary
 * handwriting notes pay zero rendering cost.
 */
internal class WorkspaceCanvasOverlayRenderer {
    private val presencePainter = CollabPresenceOverlayPainter()
    private val commentPainter = CommentPinPainter()
    private val voiceMemoPainter = VoiceMemoPinPainter()
    private val proposalPainter = ProposalGhostPainter()
    private val constructionPainter = ConstructionOverlayPainter()
    private val devPainter = DevObjectsPainter()
    private val planningPainter = PlanningOverlayPainter()
    private val designPainter = DesignOverlayPainter()

    private val tableBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val tableHeaderBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE2E8F0.toInt() }
    private val tableLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f; color = 0xFF94A3B8.toInt() }
    private val tableText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0F172A.toInt(); textSize = 13f }
    private val tableBold = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0F172A.toInt(); textSize = 13f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    private val rect = RectF()

    fun drawPage(canvas: Canvas, page: Page, session: NoteWorkspaceSession, scale: Float) {
        val pageId = page.id
        // 1. Design vectors, artboards, symbols & snap guides
        val designSnap = session.designStore.load()
        if (designSnap.artboards.isNotEmpty() || designSnap.shapes.isNotEmpty() || designSnap.instances.isNotEmpty() || session.activeSnapGuides.isNotEmpty()) {
            designPainter.draw(canvas, pageId, designSnap, session.activeSnapGuides, scale)
        }
        // 2. Planning widgets (Kanban, Timeline, MindMap, Dot Votes)
        val planSnap = session.planningStore.load()
        if (planSnap.kanbans.isNotEmpty() || planSnap.timelines.isNotEmpty() || planSnap.mindMaps.isNotEmpty() || planSnap.votingSessions.isNotEmpty()) {
            planningPainter.draw(canvas, pageId, planSnap)
        }
        // 3. Rich objects (Tables, Code Blocks, GitHub Cards)
        val objs = session.objectStore.onPage(pageId)
        for (obj in objs) {
            when (obj.kind) {
                NoteObjectKind.TABLE -> drawTable(canvas, NoteTableObject.fromJson(obj.data))
                NoteObjectKind.CODE_BLOCK -> devPainter.drawCodeBlock(canvas, CodeBlockObject.fromJson(obj.data))
                NoteObjectKind.GITHUB_CARD -> devPainter.drawGitHubCard(canvas, GitHubCard.fromJson(obj.data))
                NoteObjectKind.STICKY_NOTE -> drawSticky(canvas, obj)
                else -> Unit
            }
        }
        // 4. Construction dimensions & defect pins
        val constSnap = session.constructionStore.load()
        if (constSnap.dimensions.isNotEmpty() || constSnap.defects.isNotEmpty()) {
            constructionPainter.draw(canvas, pageId, constSnap, scale)
        }
        // 5. Anchored Comments & Voice Memos
        val comments = session.commentStore.all(pageId = pageId)
        if (comments.isNotEmpty()) commentPainter.draw(canvas, comments, scale)
        val memos = session.voiceMemoStore.list(pageId = pageId)
        if (memos.isNotEmpty()) voiceMemoPainter.draw(canvas, memos, scale)
        // 6. Agent Proposal Ghosts & Collaborator/Agent Presence
        val pendingProposals = AgentProposalStore.shared.pending(session.noteId)
        if (pendingProposals.isNotEmpty()) proposalPainter.draw(canvas, pageId, pendingProposals, scale)
        val participants = session.presenceHub.onPage(pageId, excludePeerId = session.localPeerId)
        if (participants.isNotEmpty()) presencePainter.draw(canvas, pageId, participants, scale)
    }

    private fun drawTable(canvas: Canvas, table: NoteTableObject) {
        rect.set(table.x, table.y, table.x + table.width, table.y + table.height)
        canvas.drawRoundRect(rect, 6f, 6f, tableBg)
        val rowH = table.height / table.rows.coerceAtLeast(1)
        val colW = table.width / table.cols.coerceAtLeast(1)
        if (table.hasHeaderRow) {
            tableHeaderBg.color = table.headerFillColor
            canvas.drawRect(table.x, table.y, table.x + table.width, table.y + rowH, tableHeaderBg)
        }
        tableLine.color = table.borderColor
        canvas.drawRect(rect, tableLine)
        for (r in 1 until table.rows) {
            val y = table.y + r * rowH
            canvas.drawLine(table.x, y, table.x + table.width, y, tableLine)
        }
        for (c in 1 until table.cols) {
            val x = table.x + c * colW
            canvas.drawLine(x, table.y, x, table.y + table.height, tableLine)
        }
        for (r in 0 until table.rows) {
            val paint = if (r == 0 && table.hasHeaderRow) tableBold else tableText
            for (c in 0 until table.cols) {
                val cell = table.cell(r, c)
                if (cell.isEmpty()) continue
                val cx = table.x + c * colW + 8f
                val cy = table.y + r * rowH + rowH * 0.62f
                canvas.drawText(cell.take(28), cx, cy, paint)
            }
        }
    }

    private fun drawSticky(canvas: Canvas, obj: NoteObjectRecord) {
        val color = obj.data.optInt("color", StickyNotePresets.COLORS[0].second)
        val body = obj.data.optString("text")
        rect.set(obj.x, obj.y, obj.x + obj.width, obj.y + obj.height)
        tableHeaderBg.color = color
        canvas.drawRoundRect(rect, 8f, 8f, tableHeaderBg)
        tableLine.color = 0x33000000
        canvas.drawRoundRect(rect, 8f, 8f, tableLine)
        var y = obj.y + 24f
        for (line in body.lines().take(7)) {
            canvas.drawText(line.take(24), obj.x + 12f, y, tableText)
            y += 20f
        }
    }
}
