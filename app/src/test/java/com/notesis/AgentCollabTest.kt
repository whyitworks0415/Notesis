package com.notesis

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files

class AgentCollabTest {

    @Before
    fun reset() {
        AgentProposalStore.shared.clear()
        AgentProvenanceHub.clear()
        ChangeLog.clear()
    }

    @After
    fun cleanup() {
        AgentProposalStore.shared.clear()
        AgentProvenanceHub.clear()
        ChangeLog.clear()
    }

    @Test
    fun `proposal mode queues agent changes for one-by-one accept or reject without immediate mutation`() {
        val mem = MemoryNotes().apply { add("n1", "Sprint Plan") }
        val core = NoteCommands(mem)
        val proposals = AgentProposalStore()
        val gateway = AgentGateway(
            commands = { core },
            policy = { AgentPolicy.PROPOSE },
            now = { 2_000L },
            proposals = proposals,
        )

        val response = JSONObject(gateway.run(listOf("page add \"Sprint Plan\"", "note rename \"Sprint Plan\" \"Sprint 2\""), "PlannerBot"))
        assertTrue(response.getBoolean("ok"))
        assertTrue(response.getBoolean("proposed"))
        assertEquals(2, response.getInt("count"))
        // Neither change has mutated the note yet!
        assertEquals(3, mem.pages.getValue("n1").size)
        assertEquals("Sprint Plan", mem.metas.getValue("n1").title)

        val pending = proposals.pending()
        assertEquals(2, pending.size)

        // Accept first proposal (page add), reject second proposal (rename).
        val accepted = proposals.accept(pending[0].id, execute = { line -> core.run(line) })!!
        assertEquals(ProposalStatus.ACCEPTED, accepted.status)
        assertTrue(accepted.appliedStep > 0L)
        assertEquals(4, mem.pages.getValue("n1").size)

        val rejected = proposals.reject(pending[1].id)!!
        assertEquals(ProposalStatus.REJECTED, rejected.status)
        assertEquals("Sprint Plan", mem.metas.getValue("n1").title)
        assertTrue(proposals.pending().isEmpty())

        // Provenance was recorded with undo step and can be undone cleanly.
        val prov = AgentProvenanceHub.all().firstOrNull()
        assertNotNull(prov)
        assertEquals("PlannerBot", prov!!.actorName)
        assertEquals(accepted.appliedStep, prov.undoStep)
        assertTrue(JSONObject(core.undoIfLast(prov.undoStep)).getBoolean("ok"))
        assertEquals(3, mem.pages.getValue("n1").size)
    }

    @Test
    fun `agent presence bridge publishes cursor working region and progress into presence hub`() {
        val hub = CollabPresenceHub(ttlMs = 30_000L)
        val bridge = AgentPresenceBridge(hub)
        val region = AllowedRegion("p1", 100f, 150f, 500f, 420f, "Diagram area")
        val p = bridge.reportProgress("agent-r1", "Researcher", AgentRole.RESEARCH, "p1", "Analyzing region", 0.45f, region, nowMs = 10_000L)

        assertTrue(p.isAgent)
        assertEquals("Research", p.agentRole)
        assertEquals(300f, p.cursorX, 0.01f)
        assertEquals(285f, p.cursorY, 0.01f)
        assertEquals(1, hub.onPage("p1", nowMs = 10_500L).size)

        bridge.finish("agent-r1")
        assertTrue(hub.onPage("p1", nowMs = 10_600L).isEmpty())
    }

    @Test
    fun `region task delegation packages only objects intersecting the chosen region`() {
        val region = AllowedRegion("p1", 100f, 100f, 400f, 400f, "Table zone")
        val inside = NoteObjectRecord(id = "o1", pageId = "p1", kind = NoteObjectKind.TEXT_BOX, x = 120f, y = 140f, width = 200f, height = 80f, data = JSONObject().put("text", "Q1 Revenue 120M"))
        val outside = NoteObjectRecord(id = "o2", pageId = "p1", kind = NoteObjectKind.TEXT_BOX, x = 600f, y = 600f, width = 100f, height = 60f, data = JSONObject().put("text", "Unrelated"))

        val collected = collectObjectsInRegion(listOf(inside, outside), region)
        assertEquals(listOf("o1"), collected.map { it.id })

        val req = RegionTaskRequest(
            noteId = "n1", noteTitle = "Q1 Review", pageIndex = 0, pageId = "p1",
            region = region, preset = RegionTaskPreset.ORGANIZE_TABLE, objectsInRegion = collected,
        )
        val prompt = req.buildPrompt()
        assertTrue(prompt.contains("Q1 Revenue 120M"))
        assertFalse(prompt.contains("Unrelated"))
        assertTrue(prompt.contains("x=100..400"))
    }

    @Test
    fun `multi-agent work board assigns role tasks updates presence and persists provenance`() {
        val dir = Files.createTempDirectory("notesis-agent-board").toFile()
        try {
            val hub = CollabPresenceHub(ttlMs = 30_000L)
            val bridge = AgentPresenceBridge(hub)
            val board = AgentWorkBoard(dir)

            val t1 = board.assign("Gather specs", "Summarize API requirements", AgentRole.RESEARCH, "Researcher-1", noteId = "n1", pageId = "p1")
            val t2 = board.assign("Build matrix", "Turn notes into comparison table", AgentRole.ORGANIZE, "Organizer-1", noteId = "n1", pageId = "p1")
            val t3 = board.assign("Audit edge cases", "Check missing error paths", AgentRole.REVIEW, "Reviewer-1", noteId = "n1", pageId = "p1")

            assertEquals(3, board.all().size)
            assertEquals(1, board.tasksByRole(AgentRole.REVIEW).size)

            board.updateStatus(t1.id, AgentTaskStatus.IN_PROGRESS, progress = 0.5f, presenceBridge = bridge)
            assertEquals(1, hub.active().size)
            assertEquals("Researcher-1", hub.active().single().displayName)

            board.updateStatus(t1.id, AgentTaskStatus.DONE, resultSummary = "3 endpoints summarized", presenceBridge = bridge)
            assertTrue(hub.active().isEmpty())

            // Reload from disk.
            val reloaded = AgentWorkBoard(dir)
            assertEquals(AgentTaskStatus.DONE, reloaded.all().first { it.id == t1.id }.status)
            assertEquals("3 endpoints summarized", reloaded.all().first { it.id == t1.id }.resultSummary)

            // Provenance store persistence & revert marker.
            val provStore = ProvenanceStore(dir)
            val p = provStore.record(ObjectProvenance(objectId = "tbl-9", noteId = "n1", pageId = "p1", actorName = "Organizer-1", actorRole = "Organize", sourceCommand = "text add ...", undoStep = 12L, summary = "Added matrix"))
            assertEquals(1, ProvenanceStore(dir).list("tbl-9").size)
            assertTrue(provStore.markReverted(p.id))
            assertTrue(ProvenanceStore(dir).list("tbl-9").single().reverted)
        } finally {
            dir.deleteRecursively()
        }
    }
}
