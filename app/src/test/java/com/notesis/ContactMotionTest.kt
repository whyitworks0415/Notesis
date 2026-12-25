package com.notesis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The motion every control shares, the side panel's row of tabs and the library's board. */
class ContactMotionTest {
    @Test fun `a control grows under the pen and gives under a press, by distance and not by share`() {
        assertEquals(1f, contactScale(0f, 100f, 2f))
        val button = contactScale(1f, 96f, 2f)
        val card = contactScale(1f, 1200f, 2f)
        assertEquals(1f + ContactMotion.HOVER_MOST, button, 1e-4f)
        assertEquals(10f, 1200f * (card - 1f), 0.01f)
        assertTrue(contactScale(-1f, 96f, 2f) in 0.94f..0.96f)
        assertTrue(contactScale(-1f, 1200f, 2f) in 0.98f..0.999f)
        // A size not measured yet, or a spring gone wrong, draws it as it is.
        for (bad in listOf(0f, -1f, Float.NaN)) assertEquals(1f, contactScale(1f, bad, 2f))
        assertEquals(1f, contactScale(Float.NaN, 100f, 2f))
    }

    @Test fun `a press counts before the pen above it`() {
        assertEquals(-1f, contactTarget(pressed = true, hovered = true))
        assertEquals(1f, contactTarget(pressed = false, hovered = true))
        assertEquals(0f, contactTarget(pressed = false, hovered = false))
        assertEquals(1f, contactTarget(pressed = true, hovered = false, gives = false))
    }

    @Test fun `the side tabs always fill the row, the one in hand the widest`() {
        for (at in listOf(0f, 0.5f, 2f, 3.3f, 4f)) {
            val edges = sideTabEdges(5, at, 400f, 4f)
            assertEquals(404f, edges.last(), 0.01f)
            assertTrue(edges.toList().zipWithNext().all { (a, b) -> b > a })
        }
        val widths = sideTabEdges(5, 2f, 400f, 4f).toList().zipWithNext { a, b -> b - a }
        assertEquals(2, widths.indices.maxByOrNull { widths[it] })
    }

    private data class N(val id: String, val at: Long)

    @Test fun `the board holds what was opened last, then what changed last`() {
        val all = listOf(N("a", 1), N("b", 5), N("c", 3), N("d", 4), N("e", 2))
        fun ids(opened: List<String>, of: List<N> = all) = boardNotes(of, opened, N::id, N::at).map { it.id }
        assertEquals(listOf("a", "b", "d"), ids(listOf("a")))
        // One deleted since, and one opened twice, take no place.
        assertEquals(listOf("c", "a", "b"), ids(listOf("gone", "c", "a", "c")))
        assertEquals(emptyList<String>(), ids(listOf("a"), all.take(3)))
        assertEquals(3, boardPage(2, 12))
        assertEquals(4, boardPage(11, 4))
        assertEquals(1, boardPage(0, 0))
    }

    @Test fun `a segment's name is gone before its picture is half drawn in`() {
        assertEquals(0f, segmentFade(0f))
        assertEquals(1f, segmentFade(0.5f))
        assertEquals(1f, segmentFade(1f))
    }
}
