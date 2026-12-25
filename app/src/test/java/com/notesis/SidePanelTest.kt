package com.notesis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SidePanelTest {
    private val open = linkedSetOf<SideSheetSlot>()
    private val host = SidePanelHost({ open.toList() }, { open.remove(it) }, pick = { slot -> open.clear(); open.add(slot) })

    @Test fun `the panel slides in and out but changes tab in place`() {
        open.add(SideSheetSlot.PAGES)
        host.settle()
        assertEquals(SideSheetSlot.PAGES, host.shown)
        assertFalse(host.swapped)

        host.pick(SideSheetSlot.WEB)
        host.settle()
        assertEquals(SideSheetSlot.WEB, host.shown)
        assertTrue(host.swapped)

        open.clear()
        host.settle()
        assertNull(host.shown)
        assertFalse(host.swapped)
    }

    @Test fun `a part opened from elsewhere takes the place of the one there`() {
        open.add(SideSheetSlot.WEB)
        host.settle()
        open.add(SideSheetSlot.SETTINGS)
        // Whichever part notices first, the answer is the same however often it is asked.
        repeat(3) {
            host.settle()
            assertEquals(setOf(SideSheetSlot.SETTINGS), open.toSet())
            assertTrue(host.swapped)
        }
    }

    @Test fun `the web is as wide as the other parts, with more room to give`() {
        for (wanted in listOf(10f, 300f, 380f, 720f, Float.NaN)) {
            assertEquals(settingsSidebarWidth(wanted, 1200f), webPanelWidth(wanted, 1200f))
        }
        assertEquals(1000f, webPanelWidth(1000f, 1200f))
        assertEquals(1100f, webPanelWidth(5000f, 2000f))
        assertEquals(700f - 48f, webPanelWidth(5000f, 700f))
        assertEquals(400f, webPanelWidth(380f, 400f))
    }
}
