package com.notesis

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class DomainToolsTest {

    // ---- Construction Tests ----

    @Test
    fun `construction scale calibration measures linear polyline area trade layers defects diff and reports`() {
        val dir = Files.createTempDirectory("notesis-const").toFile()
        try {
            // 200 page units == 4000 mm (4 m)
            val scale = DrawingScale("p1", 0f, 0f, 200f, 0f, knownRealLength = 4000.0, unit = DimensionUnit.MM)
            assertEquals(2000.0, scale.measureDistance(10f, 10f, 110f, 10f), 0.1)
            val poly = listOf(0f to 0f, 100f to 0f, 100f to 100f)
            assertEquals(4000.0, scale.measurePolyline(poly), 0.1)
            val square = listOf(0f to 0f, 100f to 0f, 100f to 100f, 0f to 100f)
            // 2000mm x 2000mm = 4,000,000 mm^2 = 4.00 m^2
            assertEquals("4.00 m²", scale.unit.formatArea(scale.measurePolygonArea(square)))

            // Trade layers populate NoteLayers cleanly.
            val noteLayers = NoteLayers()
            val mapped = ConstructionTrade.applyTradeLayers(noteLayers)
            assertEquals(ConstructionTrade.entries.size, mapped.size)
            assertTrue(noteLayers.list.any { it.name == "Structural" })

            // Store persistence + Field inspection report export.
            val store = ConstructionStore(dir)
            store.setScale(scale)
            store.addDimension(DimensionCallout(pageId = "p1", kind = DimensionKind.LINEAR, points = listOf(0f to 0f, 100f to 0f)))
            val defect = DefectPin(
                pageId = "p1", x = 150f, y = 200f, code = "STR-01", title = "Hairline crack",
                trade = ConstructionTrade.STRUCTURAL, location = "B2 Column C4",
                severity = DefectSeverity.HIGH, photoIds = listOf("img-1"),
                checklist = listOf(DefectChecklistItem(label = "Measure width", checked = true), DefectChecklistItem(label = "Epoxy inject", checked = false)),
            )
            val snap = store.upsertDefect(defect)
            val md = FieldReportExporter.exportMarkdown("Tower A", "Kim", snap)
            assertTrue(md.contains("STR-01"))
            assertTrue(md.contains("2000 mm"))
            assertTrue(md.contains("[x] Measure width"))
            val html = FieldReportExporter.exportHtml("Tower A", "Kim", snap)
            assertTrue(html.contains("<!doctype html>"))
            assertTrue(html.contains("Hairline crack"))

            // Revision overlay comparison distinguishes removed (red), added (blue), unchanged (grey).
            val white = 0xFFFFFFFF.toInt()
            val black = 0xFF000000.toInt()
            val base = intArrayOf(black, black, white, white)
            val rev = intArrayOf(black, white, black, white)
            val diff = composeRevisionDiff(base, rev, 2, 2)
            assertEquals(1, diff.unchangedPixelCount)
            assertEquals(1, diff.removedPixelCount)
            assertEquals(1, diff.addedPixelCount)
            assertEquals(0xFF94A3B8.toInt(), diff.diffPixels[0])
            assertEquals(0xFFDC2626.toInt(), diff.diffPixels[1])
            assertEquals(0xFF2563EB.toInt(), diff.diffPixels[2])
        } finally {
            dir.deleteRecursively()
        }
    }

    // ---- Dev Tests ----

    @Test
    fun `syntax highlighter tokenizes kotlin python and sql accurately`() {
        val kt = SyntaxHighlighter.tokenizeLine("fun greet(name: String) = \"hi\" // ok", CodeLanguage.KOTLIN)
        assertTrue(kt.any { it.text == "fun" && it.kind == HighlightTokenKind.KEYWORD })
        assertTrue(kt.any { it.text == "greet" && it.kind == HighlightTokenKind.FUNCTION })
        assertTrue(kt.any { it.text == "String" && it.kind == HighlightTokenKind.TYPE })
        assertTrue(kt.any { it.text == "\"hi\"" && it.kind == HighlightTokenKind.STRING })
        assertTrue(kt.any { it.kind == HighlightTokenKind.COMMENT })

        val sql = SyntaxHighlighter.tokenizeLine("SELECT id FROM notes -- all", CodeLanguage.SQL)
        assertTrue(sql.any { it.text == "SELECT" && it.kind == HighlightTokenKind.KEYWORD })
        assertTrue(sql.any { it.kind == HighlightTokenKind.COMMENT })
    }

    @Test
    fun `sketch to diagram converts geometric shapes into er and sequence diagrams without ocr`() {
        fun rectStroke(x: Float, y: Float, w: Float, h: Float): List<FloatArray> {
            val pts = ArrayList<FloatArray>()
            fun seg(x1: Float, y1: Float, x2: Float, y2: Float) {
                for (i in 0..12) {
                    val t = i / 12f
                    pts += floatArrayOf(x1 + (x2 - x1) * t, y1 + (y2 - y1) * t)
                }
            }
            seg(x, y, x + w, y)
            seg(x + w, y, x + w, y + h)
            seg(x + w, y + h, x, y + h)
            seg(x, y + h, x, y)
            return pts
        }
        fun lineStroke(x1: Float, y1: Float, x2: Float, y2: Float): List<FloatArray> =
            (0..15).map { i -> val t = i / 15f; floatArrayOf(x1 + (x2 - x1) * t, y1 + (y2 - y1) * t) }

        val box1 = rectStroke(50f, 50f, 140f, 80f)
        val box2 = rectStroke(340f, 50f, 140f, 80f)
        val link = lineStroke(195f, 90f, 335f, 90f)
        val labels = listOf(
            LabeledRegionHint(60f, 60f, 180f, 120f, "User"),
            LabeledRegionHint(350f, 60f, 470f, 120f, "Order"),
        )

        val er = SketchToDiagram.toErDiagram(listOf(box1, box2, link), labels)
        assertEquals(2, er.entities.size)
        assertEquals(1, er.relations.size)
        assertTrue(er.toMermaid().contains("User ||--o{ Order"))

        // Sequence diagram: 2 participant boxes + 2 horizontal messages.
        val msg1 = lineStroke(120f, 200f, 410f, 200f)
        val msg2 = lineStroke(410f, 260f, 120f, 260f)
        val seq = SketchToDiagram.toSequenceDiagram(listOf(box1, box2, msg1, msg2), labels)
        assertEquals(2, seq.participants.size)
        assertEquals(2, seq.messages.size)
        assertFalse(seq.messages[0].isReturn)
        assertTrue(seq.messages[1].isReturn)
        assertTrue(seq.toMermaid().contains("User->>Order"))
        assertTrue(seq.toMermaid().contains("Order-->>User"))
    }

    @Test
    fun `github card parser and terminal context macros work`() {
        val ref1 = GitHubCard.parseReference("https://github.com/octocat/hello-world/pull/42")!!
        assertEquals("octocat", ref1.owner)
        assertEquals("hello-world", ref1.repo)
        assertEquals(42, ref1.number)
        assertEquals(GitHubItemKind.PR, ref1.kindHint)

        val ref2 = GitHubCard.parseReference("notesis/app#108")!!
        assertEquals(GitHubItemKind.ISSUE, ref2.kindHint)
        val apiJson = JSONObject()
            .put("number", 108)
            .put("title", "Fix CRDT offline merge")
            .put("state", "open")
            .put("labels", JSONArray().put(JSONObject().put("name", "bug")))
        val card = GitHubCard.fromGitHubApiJson(ref2, apiJson, "p1")
        assertEquals("Fix CRDT offline merge", card.title)
        assertEquals(listOf("bug"), card.labels)

        val expanded = TerminalEnhancements.expandContextVars(
            "ink erase @current @page --rect @selection",
            TerminalContextVars("note-abc", 3, AllowedRegion("p3", 10f, 20f, 110f, 220f)),
        )
        assertEquals("ink erase note-abc 3 --rect 10,20,100,200", expanded)

        val macroFile = Files.createTempFile("notesis-macros", ".json").toFile()
        try {
            val macros = TerminalMacroStore(macroFile)
            macros.define("quicknote", "note new $1 --paper grid")
            assertEquals("note new \"Design Spec\" --paper grid", macros.expand("quicknote \"Design Spec\""))
        } finally {
            macroFile.delete()
        }
    }

    // ---- Planning Tests ----

    @Test
    fun `kanban gantt mindmap dot voting and decision aggregator work`() {
        var kb = KanbanBoardObject(pageId = "p1")
        val card = KanbanCard(id = "c1", title = "Build sync")
        kb = kb.addCard(kb.columns[0].id, card)
        kb = kb.moveCard("c1", kb.columns[2].id)
        assertEquals(0, kb.columns[0].cards.size)
        assertEquals(1, kb.columns[2].cards.size)

        val gantt = TimelineGanttObject(
            pageId = "p1",
            items = listOf(
                GanttItem("t1", "Design", startDay = 0, durationDays = 4),
                GanttItem("t2", "Build", startDay = 2, durationDays = 5, dependsOn = listOf("t1")),
            ),
        )
        assertFalse(gantt.hasDependencyCycle())
        assertEquals(listOf("t2"), gantt.dependencyViolations())

        val mm = MindMapObject(
            pageId = "p1",
            root = MindMapNode("r", "Launch", children = listOf(
                MindMapNode("a", "Marketing"),
                MindMapNode("b", "Engineering", children = listOf(MindMapNode("b1", "Android"), MindMapNode("b2", "PC"))),
            )),
        )
        val laidOut = mm.layout()
        assertEquals(5, laidOut.size)
        assertTrue(mm.root.toMarkdownOutline().contains("    - Android"))

        var vote = DotVotingSession(maxVotesPerUser = 2)
        vote = vote.castVote("idea-A", "u1", "Minji")!!
        vote = vote.castVote("idea-A", "u1", "Minji")!!
        assertNull(vote.castVote("idea-B", "u1", "Minji")) // budget exhausted
        vote = vote.castVote("idea-B", "u2", "Alex")!!
        assertEquals(listOf("idea-A" to 2, "idea-B" to 1), vote.rankedTally())

        val extracted = DecisionAggregator.extractFromText(
            "n1", "Weekly Sync",
            "- [DECISION] Use AES-256-GCM for all rooms @alex\n- [ ] @minji Ship PC client\n- [x] Fix Windows tests\n- [RISK] High relay traffic",
        )
        assertEquals(4, extracted.size)
        assertEquals(DecisionKind.DECISION, extracted[0].kind)
        assertEquals("alex", extracted[0].owner)
        assertEquals(DecisionKind.ACTION, extracted[1].kind)
        assertFalse(extracted[1].completed)
        assertTrue(extracted[2].completed)
        assertEquals(DecisionKind.RISK, extracted[3].kind)
    }

    // ---- Design Tests ----

    @Test
    fun `design vector shapes symbols snapping color harmony svg and figma export work`() {
        val poly = VectorShapeObject(id = "s1", pageId = "p1", kind = VectorShapeKind.STAR, x = 100f, y = 100f, width = 80f, height = 80f, sides = 5)
        assertEquals(10, poly.computedPolygonVertices().size)
        assertTrue(poly.toSvgPathData().endsWith("Z"))

        // Symbol master propagation to instances.
        val master = SymbolMaster(id = "btn", name = "Primary Button", width = 120f, height = 44f, shapes = listOf(
            VectorShapeObject(id = "bg", pageId = "sym", kind = VectorShapeKind.ROUNDED_RECT, x = 0f, y = 0f, width = 120f, height = 44f, fillColor = 0xFF2563EB.toInt()),
        ))
        val inst = SymbolInstance(id = "i1", pageId = "p1", masterId = "btn", x = 200f, y = 300f, scaleX = 2f, scaleY = 1f)
        val resolved = resolveSymbolInstance(inst, mapOf(master.id to master))
        assertEquals(1, resolved.size)
        assertEquals(240f, resolved[0].width, 0.01f)
        assertEquals(200f, resolved[0].x, 0.01f)

        // Smart snap to sibling edge + alignment guide.
        val snap = GridSnapEngine.snap(
            SnapBox(104f, 50f, 204f, 150f),
            others = listOf(SnapBox(100f, 220f, 200f, 320f)),
            config = GridSnapConfig(gridStep = 20f, snapThreshold = 8f),
        )
        assertEquals(100f, snap.x, 0.01f)
        assertTrue(snap.guides.any { !it.horizontal && it.position == 100f })

        // Color harmony generates 3 distinct triadic colors.
        val triadic = ColorHarmony.triadic(0xFF2563EB.toInt())
        assertEquals(3, triadic.distinct().size)

        // SVG & Figma export contain artboards, symbols, instances, and vector geometry.
        val ab = ArtboardFrame(id = "ab1", pageId = "p1", name = "Home Frame", x = 0f, y = 0f, width = 800f, height = 600f)
        val svg = DesignExporter.exportToSvg(800f, 600f, listOf(ab), listOf(poly), listOf(master), listOf(inst))
        assertTrue(svg.contains("<symbol id=\"sym-btn\""))
        assertTrue(svg.contains("<use href=\"#sym-btn\""))
        assertTrue(svg.contains("data-name=\"Home Frame\""))

        val figma = DesignExporter.exportToFigmaJson("Notesis Design", listOf(ab), listOf(poly), listOf(master), listOf(inst))
        assertEquals("notesis-figma-v1", figma.getString("schemaVersion"))
        val canvasChildren = figma.getJSONObject("document").getJSONArray("children").getJSONObject(0).getJSONArray("children")
        assertTrue(canvasChildren.length() >= 3)
        assertNotNull(canvasChildren.getJSONObject(0).getString("type"))
    }
}
