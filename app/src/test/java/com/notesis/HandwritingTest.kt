package com.notesis

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HandwritingTest {
    private fun grid(w: Int, h: Int, fill: (Int, Int) -> Boolean) = BooleanArray(w * h) { fill(it % w, it / w) }

    @Test
    fun `a thick bar thins to one line and is traced as one stroke`() {
        val w = 40; val h = 15
        val bar = grid(w, h) { x, y -> x in 4..35 && y in 5..9 }
        thin(bar, w, h)
        // One pixel thick: no column holds more than one.
        for (x in 0 until w) assertTrue((0 until h).count { bar[it * w + x] } <= 1)
        val lines = traceSkeleton(bar, w, h)
        assertEquals(1, lines.size)
        val line = simplify(lines[0], 0.7f)
        assertEquals(2, line.size)
        assertTrue(kotlin.math.abs(line[0][1] - line[1][1]) < 1f)
    }

    @Test
    fun `a ring is traced as a loop and a cross as four arms`() {
        val w = 30; val h = 30
        val ring = grid(w, h) { x, y -> val d = kotlin.math.hypot(x - 15.0, y - 15.0); d in 8.0..11.0 }
        thin(ring, w, h)
        val loop = traceSkeleton(ring, w, h)
        assertEquals(1, loop.size)
        assertTrue(loop[0].size > 20)
        val cross = grid(w, h) { x, y -> (x == 15 && y in 3..27) || (y == 15 && x in 3..27) }
        assertEquals(4, traceSkeleton(cross, w, h).size)
    }

    @Test
    fun `text is laid out in lines that wrap between words`() {
        val square = GlyphTemplate(listOf(listOf(floatArrayOf(0f, -0.5f), floatArrayOf(0.4f, -0.5f))), 0.5f)
        val space = GlyphTemplate(emptyList(), 0.25f)
        fun glyph(c: String) = if (c.isBlank()) space else square
        val one = layOutHandwriting("ab cd", 40f, 0f, 1.5f, 0.05f, ::glyph)
        assertEquals(4, one.strokes.size)
        assertEquals((4 * 0.5f + 0.25f) * 40f, one.width, 0.01f)
        // Wrapped at 50 units: "ab" is 40 wide, "cd" goes to the next line rather than splitting.
        val two = layOutHandwriting("ab cd", 40f, 50f, 1.5f, 0.05f, ::glyph)
        val ys = two.strokes.map { it[0][1] }.distinct().sorted()
        assertEquals(2, ys.size)
        assertEquals(60f, ys[1] - ys[0], 0.01f)
        // A new line where the text says so.
        assertEquals(2, layOutHandwriting("a\nb", 40f, 0f, 1.5f, 0.05f, ::glyph).strokes.map { it[0][1] }.distinct().size)
        assertEquals(2f, one.penWidth, 0.01f)
        assertEquals(listOf("가", "é", "∫", "x"), graphemes("가é∫x"))
    }

    @Test
    fun `agents write by hand on a page and beside it, and it can be undone`() {
        val memory = MemoryNotes().apply { add("n1", "Maths") }
        val commands = NoteCommands(memory)
        val made = JSONObject(commands.run("ink write Maths 1 \"풀이\\n1. x = 2\" --font round --size 40 --x 100 --y 200"))
        assertTrue(made.toString(), made.getBoolean("ok"))
        val result = made.getJSONObject("result")
        assertEquals(2 + 5, result.getInt("strokes"))
        assertTrue(result.getDouble("nextY") > 200.0)
        assertEquals(7, memory.ink["n1-p1"])
        // Off the page's foot: refused, nothing drawn.
        assertFalse(JSONObject(commands.run("ink write Maths 1 \"x\" --y 1740 --size 60")).getBoolean("ok"))
        assertFalse(JSONObject(commands.run("ink write Maths 1 \"x\" --font comic")).getBoolean("ok"))
        assertTrue(JSONObject(commands.run("ink write Maths board \"beside\" --near 2")).getBoolean("ok"))
        commands.run("undo")
        commands.run("undo")
        assertEquals(0, memory.ink["n1-p1"] ?: 0)
        assertEquals("Write by hand on page {1} of “{0}”: “{2}”",
            describeCommand(commandWords("ink write Maths 1 \"hi\"")!!, memory.notes()).template)
    }

    @Test
    fun `the writing skill is there to read and names only commands that exist`() {
        assertTrue(JSONObject(NoteCommands(MemoryNotes()).run("help writing")).getJSONObject("result").getString("writing").contains("nextY"))
        assertTrue(agentHelp("writing").startsWith("# Writing neatly"))
        for (command in Regex("`([a-z]+(?: [a-z-]+)?)[ `]").findAll(WRITING_SKILL).map { it.groupValues[1] }) {
            assertTrue(command, COMMAND_USAGE.containsKey(command) || COMMAND_USAGE.containsKey(command.substringBefore(' ')))
        }
        assertTrue(claudeWritingSkill().startsWith("---\nname: notesis-writing\n"))
        assertEquals(HandFont.ROUND, HandFont.of("Rounded hand"))
        assertEquals("hand:pen", fontOf("pen"))
    }
}
