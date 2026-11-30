package com.notesis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class CommonFeaturesTest {

    @Test
    fun `note graph builds wiki page-link and attachment edges backlinks orphans and layout`() {
        val n1 = NoteMeta("n1", "Architecture", 0, 2, 0, kind = NoteKind.MARKDOWN)
        val n2 = NoteMeta("n2", "Database Schema", 0, 1, 0, kind = NoteKind.INK)
        val n3 = NoteMeta("n3", "API Spec", 0, 1, 0, kind = NoteKind.MARKDOWN)
        val n4 = NoteMeta("n4", "Orphan Note", 0, 1, 0, kind = NoteKind.INK)

        val graph = NoteGraphBuilder.build(
            notes = listOf(n1, n2, n3, n4),
            markdownTexts = mapOf("n1" to "See [[Database Schema]] and [[API Spec|API]]"),
            pageLinks = mapOf("n2" to listOf("note:n3#0")),
            pageAttachments = mapOf("n3" to listOf("n1")),
        )
        assertEquals(4, graph.nodes.size)
        assertEquals(4, graph.edges.size)
        assertEquals(listOf("n1"), graph.backlinkNotesOf("n2").map { it.noteId })
        assertEquals(setOf("n1", "n2"), graph.backlinkNotesOf("n3").map { it.noteId }.toSet())
        assertEquals(listOf("n4"), graph.orphans().map { it.noteId })

        val layout = graph.computeLayout(800f, 600f, iterations = 40)
        assertEquals(4, layout.size)
        for ((x, y) in layout.values) {
            assertTrue(x in 0f..800f)
            assertTrue(y in 0f..600f)
        }
    }

    @Test
    fun `enhanced search parses operators ranks multi-source hits and smart folders support multi-tag and folder`() {
        val parsed = EnhancedSearch.parseQuery("tag:work -tag:archive in:pdf in:textbox folder:Projects/Q1 is:fav \"budget plan\"")
        assertEquals(listOf("work"), parsed.requiredTags)
        assertEquals(listOf("archive"), parsed.excludedTags)
        assertEquals(setOf(UnifiedSearchSource.PDF, UnifiedSearchSource.TEXT_BOX), parsed.sources)
        assertEquals("Projects/Q1", parsed.folderPrefix)
        assertTrue(parsed.favoritesOnly)
        assertEquals(listOf("budget plan"), parsed.terms)

        val meta1 = NoteMeta("n1", "Q1 Budget", 0, 3, 0, folder = "Projects/Q1", tags = listOf("work", "finance"), favorite = true)
        val meta2 = NoteMeta("n2", "Archived Budget", 0, 1, 0, folder = "Projects/Q1", tags = listOf("work", "archive"), favorite = true)
        val notes = listOf(
            EnhancedSearch.SearchableNote(meta1, listOf(
                EnhancedSearch.SearchChunk(1, UnifiedSearchSource.PDF, "Detailed Q1 budget plan for Tower A"),
                EnhancedSearch.SearchChunk(2, UnifiedSearchSource.CODE, "val budget = 100"),
            )),
            EnhancedSearch.SearchableNote(meta2, listOf(
                EnhancedSearch.SearchChunk(0, UnifiedSearchSource.PDF, "Old budget plan"),
            )),
        )
        val hits = EnhancedSearch.search(notes, "tag:work -tag:archive in:pdf \"budget plan\"")
        assertEquals(1, hits.size)
        assertEquals("n1", hits.single().noteId)
        assertEquals(UnifiedSearchSource.PDF, hits.single().source)

        // Enhanced SmartFolder backward-compatible JSON + multi-tag & folder matching.
        val smart = SmartFolder(
            id = "sf-1", name = "Work Finance",
            tags = listOf("work", "finance"), matchAllTags = true,
            folderPrefix = "Projects", query = "budget",
        )
        assertTrue(smart.matches(meta1, now = 10_000L))
        assertFalse(smart.matches(meta2, now = 10_000L))
        val roundTripped = SmartFolder.fromJson(smart.toJson())!!
        assertEquals(smart.tags, roundTripped.tags)
        assertEquals(smart.folderPrefix, roundTripped.folderPrefix)
        assertEquals(smart.query, roundTripped.query)
    }

    @Test
    fun `minimap transform and canvas bookmarks round-trip accurately`() {
        val transform = MinimapTransform(ContentRect(-1000f, -500f, 3000f, 1500f), miniWidth = 220f, miniHeight = 120f, padding = 10f)
        val (mx, my) = transform.docToMini(1000f, 500f)
        val (dx, dy) = transform.miniToDoc(mx, my)
        assertEquals(1000f, dx, 0.5f)
        assertEquals(500f, dy, 0.5f)

        val dir = Files.createTempDirectory("notesis-bm").toFile()
        try {
            val store = CanvasBookmarkStore(dir)
            val bm = store.add(CanvasBookmark(name = "Overview", pageIndex = 0, pageId = "p1", centerX = 1200f, centerY = 800f, zoom = 0.75f))
            assertTrue(store.rename(bm.id, "Architecture Overview"))
            val reloaded = CanvasBookmarkStore(dir).list()
            assertEquals(1, reloaded.size)
            assertEquals("Architecture Overview", reloaded.single().name)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `presentation mode steps through ordered artboard frames and broadcasts follow viewport`() {
        val f1 = ArtboardFrame("f1", "p1", "Intro", orderIndex = 0, x = 0f, y = 0f, width = 1280f, height = 720f, presenterNotes = "Welcome")
        val f2 = ArtboardFrame("f2", "p1", "Demo", orderIndex = 1, x = 1400f, y = 0f, width = 1280f, height = 720f, presenterNotes = "Live sketch")
        val deck = PresentationController.buildDeck(listOf(f2, f1), emptyList(), emptyList())
        assertEquals(listOf("Intro", "Demo"), deck.map { it.title })

        var now = 1_000L
        val ctrl = PresentationController(deck) { now }
        assertEquals("Intro", ctrl.start()?.title)
        now = 6_000L
        assertEquals(5_000L, ctrl.elapsedMs())
        assertEquals("Demo", ctrl.next()?.title)
        assertFalse(ctrl.hasNext)
        assertEquals("Intro", ctrl.previous()?.title)

        val follow = FollowController()
        val msg = ctrl.broadcastCurrentSlide("host", "Host", follow, null)
        assertNotNull(msg)
        assertEquals(CollabWireMessage.TYPE_FOLLOW, msg!!.type)
    }

    @Test
    fun `template gallery automation engine and plugin packs execute safe undoable actions`() {
        assertTrue(TemplateGallery.byCategory(TemplateCategory.CONSTRUCTION).isNotEmpty())
        assertTrue(TemplateGallery.byCategory(TemplateCategory.DEVELOPMENT).isNotEmpty())
        assertTrue(TemplateGallery.byCategory(TemplateCategory.PLANNING).isNotEmpty())
        assertTrue(TemplateGallery.byCategory(TemplateCategory.DESIGN).isNotEmpty())

        val mem = MemoryNotes().apply { add("n1", "Weekly Meeting") }
        val core = NoteCommands(mem)
        val dir = Files.createTempDirectory("notesis-auto").toFile()
        try {
            val packStore = PluginPackStore(dir.resolve("plugins.json"))
            packStore.setEnabled("pack-meeting-auto", true)
            val engine = AutomationEngine(dir.resolve("automations.json"))

            val event = AutomationEvent(AutomationTrigger.NOTE_CREATED, "n1", "Weekly Meeting")
            val results = engine.dispatch(event, core, extraRules = packStore.activeRules())
            assertEquals(1, results.size)
            assertTrue(results.single().ok)
            assertEquals("Meetings", mem.metas.getValue("n1").folder)
            assertTrue("meeting" in mem.metas.getValue("n1").tags)

            // Every automated change goes through NoteCommands and can be undone in one step!
            val undone = core.run("undo")
            assertTrue(undone.contains("\"ok\":true"))
            assertEquals("", mem.metas.getValue("n1").folder)
        } finally {
            dir.deleteRecursively()
        }
    }
}
