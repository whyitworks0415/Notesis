package com.notesis

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/*
 * Interactive Compose Studio Sheets & Floating Overlays surfacing all new
 * collaboration, agent, domain (Construction, Dev, Planning, Design), and
 * common (Graph, Unified Search, Decisions, Minimap, Presentation, Templates,
 * Automations/Plugins) capabilities inside Notesis's native ToolPanel / Skin UI.
 */

internal enum class NoteStudioTab(val label: String) {
    COLLAB("Collab"),
    AGENTS("Agents"),
    DOMAIN("Domains"),
    NAVIGATE("Navigate"),
}

internal enum class LibraryHubTab(val label: String) {
    GRAPH("Note graph"),
    SEARCH("Unified search"),
    DECISIONS("Decisions"),
    TEMPLATES("Templates"),
    AUTOMATIONS("Plugins & rules"),
}

@Composable
internal fun NoteStudioSheet(
    note: NoteMeta,
    page: Page?,
    pageIndex: Int,
    canvas: InkCanvasView?,
    session: NoteWorkspaceSession,
    onDismiss: () -> Unit,
    onEdited: () -> Unit,
) {
    val state = rememberToolPanelState()
    val close = { state.close(onDismiss) }
    var tab by remember { mutableStateOf(NoteStudioTab.COLLAB) }
    val pageId = page?.id ?: "page-1"
    // Read revision so UI refreshes immediately on every action.
    session.revision
    AgentProposalStore.shared.version
    AgentProvenanceHub.version
    session.agentWorkBoard.version

    ToolPanel(
        title = "Workspace studio",
        state = state,
        onOutside = close,
        maxWidth = 640.dp,
        actions = { IconButton(onClick = close) { Icon(Reicons.Close, contentDescription = "Close") } },
    ) {
        SegmentedControl(
            NoteStudioTab.entries.map { it.label },
            tab.ordinal,
            { tab = NoteStudioTab.entries[it] },
            Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Ui.Space.s))
        when (tab) {
            NoteStudioTab.COLLAB -> CollabStudioTab(note, pageId, canvas, session)
            NoteStudioTab.AGENTS -> AgentStudioTab(note, pageId, pageIndex, session)
            NoteStudioTab.DOMAIN -> DomainStudioTab(note, page, pageId, canvas, session, onEdited)
            NoteStudioTab.NAVIGATE -> NavigateStudioTab(page, pageIndex, canvas, session, onDismiss = close)
        }
    }
}

@Composable
private fun CollabStudioTab(
    note: NoteMeta,
    pageId: String,
    canvas: InkCanvasView?,
    session: NoteWorkspaceSession,
) {
    val context = LocalContext.current
    var endpoint by remember { mutableStateOf("ws://127.0.0.1:47890/ws") }
    var branchName by remember { mutableStateOf("") }
    var commentDraft by remember { mutableStateOf("") }
    var guestName by remember { mutableStateOf("Guest") }
    var selectedRole by remember { mutableStateOf(ShareRole.EDIT) }
    var generatedToken by remember { mutableStateOf<String?>(null) }

    PanelSectionHeader("Encrypted sync")
    Text(
        when (session.transportMode) {
            TransportMode.OFFLINE -> "Offline mode · edits queue locally and merge on reconnect"
            TransportMode.LAN_DIRECT -> "Same Wi-Fi direct P2P (AES-256-GCM)" + if (session.hostedLanPort > 0) " · port ${session.hostedLanPort}" else ""
            TransportMode.RELAY_ENCRYPTED -> "Encrypted relay connected (AES-256-GCM)"
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.s)) {
        OutlinedTextField(session.roomId, { session.roomId = it }, label = { Text("Room ID") }, singleLine = true, modifier = Modifier.weight(1f))
        OutlinedTextField(session.passphrase, { session.passphrase = it }, label = { Text("Passphrase") }, singleLine = true, modifier = Modifier.weight(1f))
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
        Button(onClick = { session.startLanHost() }) { Text("Host Wi-Fi room") }
        OutlinedButton(onClick = { session.connectEndpoint(endpoint, isLan = endpoint.contains("192.168.") || endpoint.contains("127.0.0.1")) }) { Text("Join relay / peer") }
        if (session.transportMode != TransportMode.OFFLINE) {
            TextButton(onClick = { session.stopCollab() }) { Text("Disconnect") }
        }
    }
    OutlinedTextField(endpoint, { endpoint = it }, label = { Text("LAN or Relay WebSocket URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())

    PanelSectionHeader("Participants & Follow mode")
    val peers = session.presenceHub.active(excludePeerId = session.localPeerId)
    if (peers.isEmpty()) {
        Text("No other participants connected yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        for (p in peers) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(Color(p.colorArgb)))
                    Spacer(Modifier.width(8.dp))
                    Text(if (p.isAgent) "[AI] ${p.displayName}" else p.displayName, style = MaterialTheme.typography.bodyMedium)
                }
                val following = session.followController.followingPeerId == p.peerId
                TextButton(onClick = {
                    if (following) session.followController.stopFollowing()
                    else {
                        session.followController.startFollowing(p.peerId)
                        p.viewport?.let { vp ->
                            val idx = canvas?.document?.pages?.indexOfFirst { it.id == vp.pageId }?.takeIf { it >= 0 } ?: 0
                            canvas?.jumpToViewport(idx, vp.left, vp.top, vp.right, vp.bottom)
                        }
                    }
                    session.notifyChanged()
                }) { Text(if (following) "Unfollow" else "Follow") }
            }
        }
    }

    PanelSectionHeader("In-note voice chat & multi-tablet wall")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
        Button(enabled = session.transportMode != TransportMode.OFFLINE, onClick = { session.toggleVoiceChat() }) {
            Text(if (session.voiceChatActive) "Leave voice chat" else "Start voice chat")
        }
        if (session.voiceChatActive) {
            OutlinedButton(onClick = { session.toggleVoiceMute() }) {
                Text(if (session.voiceMuted) "Unmute" else "Mute")
            }
        }
        OutlinedButton(onClick = {
            val wall = MultiTabletWallLayout(
                tiles = listOf(
                    WallTile(session.localPeerId, session.displayName, 0, 0),
                    WallTile("tablet-right", "Right Tablet", 1, 0),
                ),
            )
            session.wallLayout = wall
            session.transport?.send(wall.toWireMessage())
            KToast.makeText(context, "Stitched 2-tablet whiteboard ready", android.widget.Toast.LENGTH_SHORT).show()
            session.notifyChanged()
        }) { Text("Stitch tablets") }
    }

    PanelSectionHeader("Versions & draft branches")
    val branches = session.versionStore.listBranches()
    val currentBranch = session.versionStore.currentBranch()
    Text("Current branch: $currentBranch (${branches.size} total)", style = MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(branchName, { branchName = it }, label = { Text("New branch name") }, singleLine = true, modifier = Modifier.weight(1f))
        Button(onClick = {
            session.versionStore.commit(session.objectStore.all(), "Checkpoint", author = session.displayName)
            if (branchName.isNotBlank()) {
                runCatching { session.versionStore.createBranch(branchName.trim(), currentBranch) }
                branchName = ""
            }
            session.notifyChanged()
        }) { Text("Snapshot / Branch") }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
        for (b in branches) {
            SettingsChoiceChip(selected = b.name == currentBranch, onClick = {
                session.versionStore.switchBranch(b.name)?.let { commit ->
                    session.objectStore.replaceAll(commit.objects)
                }
                session.notifyChanged()
            }, label = b.name)
            if (b.name != currentBranch) {
                TextButton(onClick = {
                    val merged = session.versionStore.mergeBranch(b.name, currentBranch, ConflictResolution.KEEP_BOTH)
                    session.objectStore.replaceAll(merged.mergedObjects)
                    KToast.makeText(context, "Merged ${b.name} (${merged.conflicts.size} conflicts kept side-by-side)", android.widget.Toast.LENGTH_SHORT).show()
                    session.notifyChanged()
                }) { Text("Merge") }
            }
        }
    }

    PanelSectionHeader("Sharing permissions")
    SegmentedControl(ShareRole.entries.map { it.label }, selectedRole.ordinal, { selectedRole = ShareRole.entries[it] }, Modifier.fillMaxWidth())
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(guestName, { guestName = it }, label = { Text("Collaborator") }, singleLine = true, modifier = Modifier.weight(1f))
        Button(onClick = {
            val regions = if (selectedRole == ShareRole.REGION_EDIT) listOf(AllowedRegion(pageId, 80f, 80f, 520f, 520f, "Editable zone")) else emptyList()
            val grant = PermissionGrant(noteId = note.id, subjectId = guestName.lowercase().replace(' ', '-'), subjectName = guestName, role = selectedRole, regions = regions)
            session.permissionStore.put(grant)
            generatedToken = ShareInviteToken.encode(grant, CollabCrypto.deriveRoomKey(session.roomId, session.passphrase))
            session.notifyChanged()
        }) { Text("Create invite") }
    }
    generatedToken?.let { tok ->
        Text(AnnotatedString(tok.take(56) + "…"), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
    }

    PanelSectionHeader("Anchored comments")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(commentDraft, { commentDraft = it }, label = { Text("Add comment with @mention") }, singleLine = true, modifier = Modifier.weight(1f))
        Button(enabled = commentDraft.isNotBlank(), onClick = {
            val thread = session.commentStore.addThread(pageId, 160f, 160f, session.localPeerId, session.displayName, commentDraft)
            session.transport?.send(CollabWireMessage(CollabWireMessage.TYPE_COMMENT, payload = thread.toJson()))
            commentDraft = ""
            session.notifyChanged()
        }) { Text("Pin") }
    }
    for (t in session.commentStore.all(pageId = pageId)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("${t.authorName}: ${t.body}", style = MaterialTheme.typography.bodySmall)
                if (t.mentions.isNotEmpty()) {
                    Text(t.mentions.joinToString(" ") { "@$it" }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            TextButton(onClick = {
                session.commentStore.setResolved(t.id, !t.resolved, session.displayName)
                session.notifyChanged()
            }) { Text(if (t.resolved) "Reopen" else "Resolve") }
        }
    }
}

@Composable
private fun AgentStudioTab(
    note: NoteMeta,
    pageId: String,
    pageIndex: Int,
    session: NoteWorkspaceSession,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var taskTitle by remember { mutableStateOf("") }
    var taskInstruction by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf(AgentRole.RESEARCH) }
    var regionPreset by remember { mutableStateOf(RegionTaskPreset.ORGANIZE_TABLE) }

    PanelSectionHeader("Proposals (review 1 by 1)")
    val pending = AgentProposalStore.shared.pending(note.id)
    if (pending.isEmpty()) {
        Text("No pending proposals. Switch Agent connection to 'Propose first' to review every agent edit here.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
            Button(onClick = {
                scope.launch(Dispatchers.IO) {
                    AgentProposalStore.shared.acceptAll { line -> TerminalSession.commands(context).run(line) }
                    withContext(Dispatchers.Main) { session.notifyChanged(); LibraryChanges.changed() }
                }
            }) { Text("Accept all (${pending.size})") }
            OutlinedButton(onClick = { AgentProposalStore.shared.rejectAll(); session.notifyChanged() }) { Text("Reject all") }
        }
        for (p in pending) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text("${p.client} · ${p.description}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                    TextButton(onClick = {
                        scope.launch(Dispatchers.IO) {
                            AgentProposalStore.shared.accept(p.id, { line -> TerminalSession.commands(context).run(line) })
                            withContext(Dispatchers.Main) { session.notifyChanged(); LibraryChanges.changed() }
                        }
                    }) { Text("Accept") }
                    TextButton(onClick = { AgentProposalStore.shared.reject(p.id); session.notifyChanged() }) { Text("Reject") }
                }
            }
        }
    }

    PanelSectionHeader("Delegate region to agent")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
        for (preset in RegionTaskPreset.entries) {
            SettingsChoiceChip(selected = regionPreset == preset, onClick = { regionPreset = preset }, label = preset.label)
        }
    }
    Button(onClick = {
        val region = AllowedRegion(pageId, 60f, 60f, 740f, 540f, "Selected area")
        val objs = collectObjectsInRegion(session.objectStore.onPage(pageId), region)
        val req = RegionTaskRequest(noteId = note.id, noteTitle = note.title, pageIndex = pageIndex, pageId = pageId, region = region, preset = regionPreset, objectsInRegion = objs)
        session.agentWorkBoard.assign(
            title = regionPreset.label,
            instruction = req.buildPrompt(),
            role = regionPreset.defaultRole,
            noteId = note.id,
            pageId = pageId,
            region = region,
        )
        AgentChat.show(context)
        session.notifyChanged()
    }) { Text("Assign region task") }

    PanelSectionHeader("Multi-agent role work board")
    SegmentedControl(AgentRole.entries.take(4).map { it.label }, selectedRole.ordinal.coerceAtMost(3), { selectedRole = AgentRole.entries[it] }, Modifier.fillMaxWidth())
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(taskTitle, { taskTitle = it }, label = { Text("Task title") }, singleLine = true, modifier = Modifier.weight(1f))
        Button(enabled = taskTitle.isNotBlank(), onClick = {
            session.agentWorkBoard.assign(taskTitle, taskInstruction.ifBlank { taskTitle }, selectedRole, noteId = note.id, pageId = pageId)
            taskTitle = ""; taskInstruction = ""
            session.notifyChanged()
        }) { Text("Assign") }
    }
    for (task in session.agentWorkBoard.all().take(8)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("[${task.role.label}] ${task.title}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                Text("${task.assignedAgent} · ${task.status.label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val nextStatus = when (task.status) {
                AgentTaskStatus.TODO -> AgentTaskStatus.IN_PROGRESS
                AgentTaskStatus.IN_PROGRESS -> AgentTaskStatus.DONE
                else -> AgentTaskStatus.TODO
            }
            TextButton(onClick = {
                session.agentWorkBoard.updateStatus(task.id, nextStatus, presenceBridge = session.agentPresenceBridge)
                session.notifyChanged()
            }) { Text(nextStatus.label) }
        }
    }

    PanelSectionHeader("Agent provenance & undo")
    val provs = AgentProvenanceHub.all(note.id).take(6)
    if (provs.isEmpty()) {
        Text("No agent-authored items recorded yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        for (prov in provs) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("${prov.actorName} (${prov.actorRole}) · ${prov.formattedTime()}", style = MaterialTheme.typography.labelMedium)
                    Text(prov.summary.ifBlank { prov.sourceCommand }, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!prov.reverted && prov.undoStep > 0L) {
                    TextButton(onClick = {
                        scope.launch(Dispatchers.IO) {
                            TerminalSession.commands(context).undoIfLast(prov.undoStep)
                            AgentProvenanceHub.markReverted(prov.id)
                            withContext(Dispatchers.Main) { session.notifyChanged() }
                        }
                    }) { Text("Undo") }
                }
            }
        }
    }
}

@Composable
private fun DomainStudioTab(
    note: NoteMeta,
    page: Page?,
    pageId: String,
    canvas: InkCanvasView?,
    session: NoteWorkspaceSession,
    onEdited: () -> Unit,
) {
    val context = LocalContext.current
    var domain by remember { mutableIntStateOf(0) }
    SegmentedControl(listOf("Construction", "Dev", "Planning", "Design"), domain, { domain = it }, Modifier.fillMaxWidth())
    Spacer(Modifier.height(Ui.Space.xs))

    when (domain) {
        0 -> { // Construction (NO ruler tool — calibrated CAD dimension callouts only!)
            var knownMm by remember { mutableStateOf("4000") }
            var defectTitle by remember { mutableStateOf("") }
            var reportPreview by remember { mutableStateOf<String?>(null) }
            val snap = session.constructionStore.load()

            PanelSectionHeader("Drawing scale & CAD dimensions")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(knownMm, { knownMm = it }, label = { Text("Reference length (mm)") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = {
                    val mm = knownMm.toDoubleOrNull()?.coerceAtLeast(1.0) ?: 4000.0
                    session.constructionStore.setScale(DrawingScale(pageId, 100f, 100f, 300f, 100f, mm, DimensionUnit.MM))
                    session.notifyChanged()
                }) { Text("Calibrate scale") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                OutlinedButton(onClick = {
                    session.constructionStore.addDimension(DimensionCallout(pageId = pageId, kind = DimensionKind.LINEAR, points = listOf(120f to 220f, 420f to 220f)))
                    session.notifyChanged()
                }) { Text("+ Linear dimension") }
                OutlinedButton(onClick = {
                    session.constructionStore.addDimension(DimensionCallout(pageId = pageId, kind = DimensionKind.AREA, points = listOf(140f to 280f, 360f to 280f, 360f to 460f, 140f to 460f)))
                    session.notifyChanged()
                }) { Text("+ Area callout") }
                OutlinedButton(onClick = {
                    canvas?.document?.layers?.let {
                        ConstructionTrade.applyTradeLayers(it)
                        onEdited()
                        KToast.makeText(context, "Added 6 construction trade layers", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Apply trade layers") }
            }

            PanelSectionHeader("Defect punch list & field report")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(defectTitle, { defectTitle = it }, label = { Text("Defect title") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(enabled = defectTitle.isNotBlank(), onClick = {
                    val code = "DEF-${(snap.defects.size + 1).toString().padStart(3, '0')}"
                    session.constructionStore.upsertDefect(DefectPin(pageId = pageId, x = 220f, y = 320f, code = code, title = defectTitle.trim()))
                    defectTitle = ""
                    session.notifyChanged()
                }) { Text("Pin defect") }
            }
            OutlinedButton(onClick = {
                val md = FieldReportExporter.exportMarkdown(note.title, session.displayName, session.constructionStore.load())
                val outFile = File(session.noteDir, "field-report.md")
                outFile.writeText(md)
                File(session.noteDir, "field-report.html").writeText(FieldReportExporter.exportHtml(note.title, session.displayName, session.constructionStore.load()))
                reportPreview = md.take(360)
                KToast.makeText(context, "Saved field-report.md & .html", android.widget.Toast.LENGTH_SHORT).show()
            }) { Text("Export field report") }
            reportPreview?.let { Text(AnnotatedString(it), fontFamily = FontFamily.Monospace, fontSize = 11.sp) }
        }
        1 -> { // Development
            var codeDraft by remember { mutableStateOf("fun hello(name: String) {\n    println(\"Hello, \$name\")\n}") }
            var lang by remember { mutableStateOf(CodeLanguage.KOTLIN) }
            var ghRef by remember { mutableStateOf("") }
            var mermaidOut by remember { mutableStateOf<String?>(null) }

            PanelSectionHeader("Syntax-highlighted code block")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                for (l in listOf(CodeLanguage.KOTLIN, CodeLanguage.PYTHON, CodeLanguage.TYPESCRIPT, CodeLanguage.SQL, CodeLanguage.RUST, CodeLanguage.GO)) {
                    SettingsChoiceChip(selected = lang == l, onClick = { lang = l }, label = l.label)
                }
            }
            OutlinedTextField(codeDraft, { codeDraft = it }, label = { Text("Code") }, minLines = 3, maxLines = 5, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                val blk = CodeBlockObject(pageId = pageId, language = lang, title = "Snippet", code = codeDraft)
                val rec = NoteObjectRecord(id = blk.id, pageId = pageId, kind = NoteObjectKind.CODE_BLOCK, x = blk.x, y = blk.y, width = blk.width, height = blk.height, data = blk.toJson())
                session.objectStore.add(rec)
                session.notifyChanged()
            }) { Text("+ Add code block") }

            PanelSectionHeader("Sketch to ER / Sequence diagram")
            Row(horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                OutlinedButton(onClick = {
                    val strokes = page?.strokes.orEmpty().map { s ->
                        val inp = androidx.ink.strokes.StrokeInput()
                        (0 until s.inputs.size).map { idx -> s.inputs.populate(idx, inp); floatArrayOf(inp.x, inp.y) }
                    }
                    val hints = page?.images.orEmpty().mapNotNull { img ->
                        img.textContent?.text?.let { LabeledRegionHint(img.x, img.y, img.x + img.width, img.y + img.height, it) }
                    }
                    mermaidOut = SketchToDiagram.toErDiagram(strokes, hints).toMermaid()
                }) { Text("Convert to ER") }
                OutlinedButton(onClick = {
                    val strokes = page?.strokes.orEmpty().map { s ->
                        val inp = androidx.ink.strokes.StrokeInput()
                        (0 until s.inputs.size).map { idx -> s.inputs.populate(idx, inp); floatArrayOf(inp.x, inp.y) }
                    }
                    val hints = page?.images.orEmpty().mapNotNull { img ->
                        img.textContent?.text?.let { LabeledRegionHint(img.x, img.y, img.x + img.width, img.y + img.height, it) }
                    }
                    mermaidOut = SketchToDiagram.toSequenceDiagram(strokes, hints).toMermaid()
                }) { Text("Convert to Sequence") }
            }
            mermaidOut?.let { Text(AnnotatedString(it), fontFamily = FontFamily.Monospace, fontSize = 11.sp) }

            PanelSectionHeader("GitHub issue / PR card")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(ghRef, { ghRef = it }, label = { Text("owner/repo#123 or URL") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = {
                    val parsed = GitHubCard.parseReference(ghRef)
                    if (parsed != null) {
                        val card = GitHubCard(pageId = pageId, owner = parsed.owner, repo = parsed.repo, number = parsed.number, kind = parsed.kindHint, title = parsed.shortKey, url = parsed.webUrl)
                        session.objectStore.add(NoteObjectRecord(id = card.id, pageId = pageId, kind = NoteObjectKind.GITHUB_CARD, x = card.x, y = card.y, width = card.width, height = card.height, data = card.toJson()))
                        ghRef = ""
                        session.notifyChanged()
                    }
                }) { Text("Link card") }
            }
        }
        2 -> { // Planning
            val snap = session.planningStore.load()
            PanelSectionHeader("Planning boards & widgets")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                Button(onClick = {
                    val kb = KanbanBoardObject(pageId = pageId).let { b -> b.addCard(b.columns[0].id, KanbanCard(title = "New task")) }
                    session.planningStore.save(snap.copy(kanbans = snap.kanbans + kb))
                    session.notifyChanged()
                }) { Text("+ Kanban") }
                Button(onClick = {
                    val tl = TimelineGanttObject(pageId = pageId, items = listOf(GanttItem(title = "Phase 1", startDay = 0, durationDays = 5, progress = 0.6f), GanttItem(title = "Phase 2", startDay = 5, durationDays = 7, progress = 0.2f)))
                    session.planningStore.save(snap.copy(timelines = snap.timelines + tl))
                    session.notifyChanged()
                }) { Text("+ Timeline") }
                Button(onClick = {
                    val mm = MindMapObject(pageId = pageId, root = MindMapNode(text = note.title, children = listOf(MindMapNode(text = "Idea 1"), MindMapNode(text = "Idea 2"))))
                    session.planningStore.save(snap.copy(mindMaps = snap.mindMaps + mm))
                    session.notifyChanged()
                }) { Text("+ Mind map") }
                OutlinedButton(onClick = {
                    session.objectStore.add(StickyNotePresets.createSticky(pageId, 120f, 140f, "Sticky note"))
                    session.notifyChanged()
                }) { Text("+ Sticky") }
            }
            PanelSectionHeader("Dot voting")
            val activeVote = snap.votingSessions.firstOrNull()
            if (activeVote == null) {
                OutlinedButton(onClick = {
                    session.planningStore.save(snap.copy(votingSessions = listOf(DotVotingSession(title = "Prioritize ideas", maxVotesPerUser = 3))))
                    session.notifyChanged()
                }) { Text("Start dot voting (3 votes each)") }
            } else {
                Text("${activeVote.title} · Remaining: ${activeVote.remainingVotes(session.localPeerId)}", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                    Button(enabled = activeVote.remainingVotes(session.localPeerId) > 0, onClick = {
                        val updated = activeVote.castVote("item-1", session.localPeerId, session.displayName, 200f + activeVote.votes.size * 22f, 200f) ?: return@Button
                        session.planningStore.save(snap.copy(votingSessions = listOf(updated)))
                        session.notifyChanged()
                    }) { Text("+ Place vote dot") }
                    TextButton(onClick = {
                        session.planningStore.save(snap.copy(votingSessions = listOf(activeVote.copy(revealed = !activeVote.revealed))))
                        session.notifyChanged()
                    }) { Text(if (activeVote.revealed) "Hide votes" else "Reveal tally") }
                }
            }
        }
        else -> { // Design
            val snap = session.designStore.load()
            PanelSectionHeader("Vector shapes & artboards")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                Button(onClick = {
                    val s = VectorShapeObject(pageId = pageId, kind = VectorShapeKind.ROUNDED_RECT, x = 140f, y = 140f, width = 200f, height = 120f)
                    session.designStore.save(snap.copy(shapes = snap.shapes + s))
                    session.notifyChanged()
                }) { Text("+ Rounded rect") }
                Button(onClick = {
                    val s = VectorShapeObject(pageId = pageId, kind = VectorShapeKind.ELLIPSE, x = 380f, y = 140f, width = 140f, height = 140f)
                    session.designStore.save(snap.copy(shapes = snap.shapes + s))
                    session.notifyChanged()
                }) { Text("+ Ellipse") }
                Button(onClick = {
                    val idx = snap.artboards.size
                    val ab = ArtboardFrame(pageId = pageId, name = "Frame ${idx + 1}", orderIndex = idx, x = 60f + idx * 420f, y = 80f, width = 380f, height = 240f)
                    session.designStore.save(snap.copy(artboards = snap.artboards + ab))
                    session.notifyChanged()
                }) { Text("+ Artboard frame") }
                OutlinedButton(onClick = {
                    val sym = SymbolMaster(name = "Button", width = 140f, height = 44f, shapes = listOf(VectorShapeObject(pageId = "sym", kind = VectorShapeKind.ROUNDED_RECT, x = 0f, y = 0f, width = 140f, height = 44f)))
                    val inst = SymbolInstance(pageId = pageId, masterId = sym.id, x = 160f, y = 320f)
                    session.designStore.save(snap.copy(symbols = snap.symbols + sym, instances = snap.instances + inst))
                    session.notifyChanged()
                }) { Text("+ Symbol") }
            }
            PanelSectionHeader("Export SVG & Figma")
            Row(horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                Button(onClick = {
                    val svg = DesignExporter.exportToSvg(page?.width ?: Page.A4_WIDTH, page?.height ?: Page.A4_HEIGHT, snap.artboards, snap.shapes, snap.symbols, snap.instances)
                    File(session.noteDir, "export.svg").writeText(svg)
                    KToast.makeText(context, "Exported export.svg", android.widget.Toast.LENGTH_SHORT).show()
                }) { Text("Export SVG") }
                OutlinedButton(onClick = {
                    val figma = DesignExporter.exportToFigmaJson(note.title, snap.artboards, snap.shapes, snap.symbols, snap.instances)
                    File(session.noteDir, "export.figma.json").writeText(figma.toString(2))
                    KToast.makeText(context, "Exported export.figma.json", android.widget.Toast.LENGTH_SHORT).show()
                }) { Text("Export Figma JSON") }
            }
        }
    }
}

@Composable
private fun NavigateStudioTab(
    page: Page?,
    pageIndex: Int,
    canvas: InkCanvasView?,
    session: NoteWorkspaceSession,
    onDismiss: () -> Unit,
) {
    var bmName by remember { mutableStateOf("") }
    PanelSectionHeader("Infinite canvas minimap")
    PanelSwitchRow("Show minimap", session.minimapVisible) { on ->
        session.minimapVisible = on
        session.notifyChanged()
    }

    PanelSectionHeader("Location bookmarks")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(bmName, { bmName = it }, label = { Text("Bookmark name") }, singleLine = true, modifier = Modifier.weight(1f))
        Button(enabled = bmName.isNotBlank(), onClick = {
            val pid = page?.id ?: "page-1"
            val w = page?.width ?: Page.A4_WIDTH
            val h = page?.height ?: Page.A4_HEIGHT
            session.bookmarkStore.add(CanvasBookmark(name = bmName.trim(), pageIndex = pageIndex, pageId = pid, centerX = w * 0.5f, centerY = h * 0.5f))
            bmName = ""
            session.notifyChanged()
        }) { Text("Save spot") }
    }
    for (bm in session.bookmarkStore.list()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = {
                canvas?.jumpToViewport(bm.pageIndex, bm.centerX - 360f, bm.centerY - 240f, bm.centerX + 360f, bm.centerY + 240f)
                onDismiss()
            }) { Text("${bm.name} (p.${bm.pageIndex + 1})") }
            TextButton(onClick = { session.bookmarkStore.remove(bm.id); session.notifyChanged() }) { Text("Delete") }
        }
    }

    PanelSectionHeader("Presentation mode")
    Text("Step cleanly through frames, bookmarks, or pages in order.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick = {
        val deck = PresentationController.buildDeck(
            session.designStore.load().artboards,
            session.bookmarkStore.list(),
            canvas?.document?.pages.orEmpty(),
        )
        val ctrl = PresentationController(deck)
        ctrl.start()?.let { first ->
            canvas?.jumpToViewport(first.pageIndex, first.viewport.left, first.viewport.top, first.viewport.right, first.viewport.bottom)
        }
        session.presentationController = ctrl
        session.notifyChanged()
        onDismiss()
    }) { Text("Start presentation") }
}

/** Compact corner minimap overlay for infinite & multi-page canvases. */
@Composable
internal fun InfiniteCanvasMinimapOverlay(
    canvas: InkCanvasView?,
    session: NoteWorkspaceSession,
    modifier: Modifier = Modifier,
) {
    if (!session.minimapVisible || canvas == null) return
    val pages = canvas.document.pages
    if (pages.isEmpty()) return
    val bookmarks = session.bookmarkStore.list()
    val maxW = pages.maxOfOrNull { it.width } ?: Page.A4_WIDTH
    val totalH = pages.sumOf { it.height.toDouble() }.toFloat().coerceAtLeast(Page.A4_HEIGHT)
    val content = ContentRect(0f, 0f, maxW, totalH)

    SkinSurface(modifier = modifier.padding(16.dp).size(width = 168.dp, height = 112.dp)) {
        Canvas(
            Modifier.size(width = 168.dp, height = 112.dp).pointerInput(pages.size) {
                detectTapGestures { offset ->
                    val tf = MinimapTransform(content, size.width.toFloat(), size.height.toFloat())
                    val (dx, dy) = tf.miniToDoc(offset.x, offset.y)
                    val targetIdx = ((dy / Page.A4_HEIGHT).toInt()).coerceIn(0, pages.lastIndex)
                    canvas.jumpToViewport(targetIdx, dx - 360f, (dy % Page.A4_HEIGHT) - 240f, dx + 360f, (dy % Page.A4_HEIGHT) + 240f)
                }
            },
        ) {
            val tf = MinimapTransform(content, size.width, size.height)
            var y = 0f
            for (p in pages) {
                val r = tf.mapRect(0f, y, p.width, y + p.height)
                drawRect(Color(0x3364748B), Offset(r.left, r.top), Size(r.width, r.height))
                drawRect(Color(0x88475569), Offset(r.left, r.top), Size(r.width, r.height), style = Stroke(1f))
                y += p.height
            }
            for (bm in bookmarks) {
                val (bx, by) = tf.docToMini(bm.centerX, bm.pageIndex * Page.A4_HEIGHT + bm.centerY)
                drawCircle(Color(bm.colorArgb), radius = 4f, center = Offset(bx, by))
            }
        }
    }
}

/** Compact bottom HUD while stepping through frames in Presentation Mode (NO laser pointer!). */
@Composable
internal fun PresentationHudOverlay(
    canvas: InkCanvasView?,
    session: NoteWorkspaceSession,
    modifier: Modifier = Modifier,
) {
    val ctrl = session.presentationController ?: return
    if (!ctrl.active) return
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(ctrl) {
        while (ctrl.active) {
            delay(1000L)
            tick++
        }
    }
    val slide = ctrl.currentSlide ?: return
    val secs = ctrl.elapsedMs() / 1000L

    SkinSurface(modifier = modifier.padding(16.dp)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(enabled = ctrl.hasPrevious, onClick = {
                    ctrl.previous()?.let { s ->
                        canvas?.jumpToViewport(s.pageIndex, s.viewport.left, s.viewport.top, s.viewport.right, s.viewport.bottom)
                        ctrl.broadcastCurrentSlide(session.localPeerId, session.displayName, session.followController, session.transport)
                    }
                    session.notifyChanged()
                }) { Text("Previous") }
                Text("${ctrl.currentIndex + 1} / ${ctrl.slideCount} · ${slide.title} · %d:%02d".format(secs / 60, secs % 60), style = MaterialTheme.typography.labelLarge)
                TextButton(enabled = ctrl.hasNext, onClick = {
                    ctrl.next()?.let { s ->
                        canvas?.jumpToViewport(s.pageIndex, s.viewport.left, s.viewport.top, s.viewport.right, s.viewport.bottom)
                        ctrl.broadcastCurrentSlide(session.localPeerId, session.displayName, session.followController, session.transport)
                    }
                    session.notifyChanged()
                }) { Text("Next") }
                TextButton(onClick = { ctrl.showPresenterNotes = !ctrl.showPresenterNotes; session.notifyChanged() }) {
                    Text(if (ctrl.showPresenterNotes) "Hide notes" else "Notes")
                }
                TextButton(onClick = { ctrl.stop(); session.presentationController = null; session.notifyChanged() }) { Text("Exit") }
            }
            if (ctrl.showPresenterNotes && slide.presenterNotes.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(slide.presenterNotes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Library-level hub dialog/panel for Graph, Unified Search, Decisions, Templates & Automations. */
@Composable
internal fun LibraryHubSheet(
    initialTab: LibraryHubTab,
    store: NoteStore,
    onOpenNote: (NoteMeta, Int) -> Unit,
    onNotesChanged: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = rememberToolPanelState()
    val close = { state.close(onDismiss) }
    var tab by remember(initialTab) { mutableStateOf(initialTab) }

    ToolPanel(
        title = "Library hub",
        state = state,
        onOutside = close,
        maxWidth = 660.dp,
        actions = { IconButton(onClick = close) { Icon(Reicons.Close, contentDescription = "Close") } },
    ) {
        SegmentedControl(LibraryHubTab.entries.map { it.label }, tab.ordinal, { tab = LibraryHubTab.entries[it] }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Ui.Space.s))
        when (tab) {
            LibraryHubTab.GRAPH -> {
                var graph by remember { mutableStateOf<NoteGraph?>(null) }
                var selectedNodeId by remember { mutableStateOf<String?>(null) }
                LaunchedEffect(Unit) { graph = withContext(Dispatchers.IO) { NoteGraphBuilder.buildFromStore(store) } }
                val g = graph
                if (g == null) {
                    Text("Building note graph…")
                } else {
                    val layout = remember(g) { g.computeLayout(560f, 320f) }
                    Text("${g.nodes.size} notes · ${g.edges.size} links · ${g.orphans().size} unlinked", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Canvas(
                        Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .pointerInput(layout) {
                                detectTapGestures { pt ->
                                    val sx = size.width / 560f; val sy = size.height / 320f
                                    selectedNodeId = layout.entries.minByOrNull { (_, pos) ->
                                        val dx = pos.first * sx - pt.x; val dy = pos.second * sy - pt.y
                                        dx * dx + dy * dy
                                    }?.key
                                }
                            },
                    ) {
                        val sx = size.width / 560f; val sy = size.height / 320f
                        for (e in g.edges) {
                            val a = layout[e.fromNoteId] ?: continue
                            val b = layout[e.toNoteId] ?: continue
                            drawLine(Color(0x8864748B), Offset(a.first * sx, a.second * sy), Offset(b.first * sx, b.second * sy), strokeWidth = 2f)
                        }
                        for (node in g.nodes) {
                            val pos = layout[node.noteId] ?: continue
                            val sel = node.noteId == selectedNodeId
                            val c = if (sel) Color(0xFF2563EB) else if (node.kind == NoteKind.MARKDOWN) Color(0xFF7C3AED) else Color(0xFF059669)
                            drawCircle(c, radius = if (sel) 11f else 7f + node.degree.coerceAtMost(6), center = Offset(pos.first * sx, pos.second * sy))
                        }
                    }
                    selectedNodeId?.let { nid ->
                        val node = g.nodes.firstOrNull { it.noteId == nid }
                        if (node != null) {
                            val backs = g.backlinkNotesOf(nid)
                            Text("${node.title} · ${backs.size} backlinks", style = MaterialTheme.typography.titleSmall)
                            Row(horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                                Button(onClick = {
                                    store.list().firstOrNull { it.id == nid }?.let { meta -> close(); onOpenNote(meta, 0) }
                                }) { Text("Open note") }
                            }
                            for (bl in backs) {
                                Text("← ${bl.title}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
            LibraryHubTab.SEARCH -> {
                var query by remember { mutableStateOf("") }
                var hits by remember { mutableStateOf<List<UnifiedSearchHit>>(emptyList()) }
                OutlinedTextField(
                    query, { query = it },
                    label = { Text("Search (tag: in:pdf in:textbox in:code in:comment in:defect)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LaunchedEffect(query) {
                    delay(180L)
                    hits = if (query.isBlank()) emptyList() else withContext(Dispatchers.IO) { EnhancedSearch.searchStore(store, query) }
                }
                for (hit in hits.take(20)) {
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            store.list().firstOrNull { it.id == hit.noteId }?.let { meta -> close(); onOpenNote(meta, hit.pageIndex) }
                        }.padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("${hit.noteTitle} · ${hit.source.label} · p.${hit.pageIndex + 1}", style = MaterialTheme.typography.labelMedium)
                            Text(hit.snippet, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider()
                }
            }
            LibraryHubTab.DECISIONS -> {
                var items by remember { mutableStateOf<List<AggregatedDecision>>(emptyList()) }
                LaunchedEffect(Unit) {
                    items = withContext(Dispatchers.IO) {
                        val out = ArrayList<AggregatedDecision>()
                        for (meta in store.list()) {
                            if (meta.locked) continue
                            val dir = store.noteDir(meta.id)
                            if (meta.kind == NoteKind.MARKDOWN) {
                                runCatching { File(dir, "note.md").readText() }.getOrNull()?.let {
                                    out += DecisionAggregator.extractFromText(meta.id, meta.title, it)
                                }
                            } else {
                                for (c in CommentStore(dir).all()) {
                                    out += DecisionAggregator.extractFromText(meta.id, meta.title, c.fullSearchText())
                                }
                            }
                        }
                        out
                    }
                }
                if (items.isEmpty()) {
                    Text("No [DECISION], [RISK], or action checkboxes found across your notes yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    for (d in items.take(30)) {
                        Text("[${d.kind.name}] ${d.text}", style = MaterialTheme.typography.bodyMedium)
                        Text("${d.noteTitle}" + if (d.owner.isNotBlank()) " · @${d.owner}" else "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        HorizontalDivider()
                    }
                }
            }
            LibraryHubTab.TEMPLATES -> {
                var cat by remember { mutableStateOf<TemplateCategory?>(null) }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                    SettingsChoiceChip(selected = cat == null, onClick = { cat = null }, label = "All")
                    for (c in TemplateCategory.entries) {
                        SettingsChoiceChip(selected = cat == c, onClick = { cat = c }, label = c.label)
                    }
                }
                for (tpl in TemplateGallery.byCategory(cat)) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(tpl.title, style = MaterialTheme.typography.titleSmall)
                            Text(tpl.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(onClick = {
                            scope.launch {
                                val created = withContext(Dispatchers.IO) { createNoteFromTemplate(store, tpl) }
                                onNotesChanged()
                                close()
                                onOpenNote(created, 0)
                            }
                        }) { Text("Use") }
                    }
                    HorizontalDivider()
                }
            }
            LibraryHubTab.AUTOMATIONS -> {
                val packStore = remember { PluginPackStore(File(context.filesDir, "plugins.json")) }
                var packs by remember { mutableStateOf(packStore.list()) }
                PanelSectionHeader("Plugin packs")
                for (pack in packs) {
                    PanelSwitchRow("${pack.name} (v${pack.version})", pack.enabled, hint = pack.description) { on ->
                        packStore.setEnabled(pack.id, on)
                        packs = packStore.list()
                    }
                }
            }
        }
    }
}

private fun createNoteFromTemplate(store: NoteStore, tpl: GalleryTemplate): NoteMeta {
    val meta = if (tpl.noteKind == NoteKind.MARKDOWN) {
        store.createMarkdown(tpl.title, tpl.markdownContent)
    } else {
        val m = store.create(tpl.title, tpl.background)
        val doc = store.load(m.id)
        repeat((tpl.initialPages - 1).coerceAtLeast(0)) {
            doc.pages += Page(background = tpl.background)
        }
        if (tpl.applyTradeLayers) ConstructionTrade.applyTradeLayers(doc.layers)
        store.save(m.id, m.title, doc)
        val pageId = doc.pages.first().id
        val dir = store.noteDir(m.id)
        if (tpl.initialKanban || tpl.initialTimeline || tpl.initialMindMapTopic != null) {
            val ps = PlanningStore(dir)
            val snap = ps.load()
            ps.save(
                snap.copy(
                    kanbans = if (tpl.initialKanban) snap.kanbans + KanbanBoardObject(pageId = pageId) else snap.kanbans,
                    timelines = if (tpl.initialTimeline) snap.timelines + TimelineGanttObject(pageId = pageId, items = listOf(GanttItem(title = "Kickoff", startDay = 0, durationDays = 3))) else snap.timelines,
                    mindMaps = if (tpl.initialMindMapTopic != null) snap.mindMaps + MindMapObject(pageId = pageId, root = MindMapNode(text = tpl.initialMindMapTopic)) else snap.mindMaps,
                ),
            )
        }
        if (tpl.initialArtboardPreset != null && tpl.initialArtboardCount > 0) {
            val ds = DesignStore(dir)
            val preset = tpl.initialArtboardPreset
            val frames = (0 until tpl.initialArtboardCount).map { i ->
                ArtboardFrame(pageId = pageId, name = "${preset.label} ${i + 1}", orderIndex = i, x = 80f + i * (preset.width + 80f), y = 120f, width = preset.width, height = preset.height)
            }
            ds.save(ds.load().copy(artboards = frames))
        }
        m
    }
    if (tpl.defaultTags.isNotEmpty()) store.setTags(meta.id, tpl.defaultTags)
    return store.list().firstOrNull { it.id == meta.id } ?: meta
}
