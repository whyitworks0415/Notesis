package com.notesis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The layout candidates: what they place, and how the menu's search finds things. */
class DesignChoicesTest {
    @Test
    fun `every candidate names a different action only once`() {
        val named = FUNCTION_GROUPS.flatMap { it.ids } + FUNCTION_HEADER + FUNCTION_FOOT
        assertEquals(named.size, named.toSet().size)
        assertTrue(FUNCTION_BIG_FOUR.all { id -> FUNCTION_GROUPS.any { id in it.ids } })
    }

    @Test
    fun `an action no candidate names is still shown`() {
        val given = listOf(Fn.PICTURE, "newThing", Fn.UNDO)
        assertEquals(listOf("newThing"), unplacedFunctions(given, FUNCTION_GROUPS.flatMap { it.ids } + FUNCTION_HEADER))
    }

    @Test
    fun `recent keeps the newest four, each once`() {
        var recent = emptyList<String>()
        for (id in listOf("a", "b", "c", "a", "d", "e")) recent = pushRecent(recent, id)
        assertEquals(listOf("e", "d", "a", "c"), recent)
    }

    @Test
    fun `search finds by either name and by first consonants`() {
        assertTrue(matchesQuery("pict", "Picture", "사진"))
        assertTrue(matchesQuery("사", "Picture", "사진"))
        assertTrue(matchesQuery("ㄱㅅ", "Text", "글상자"))
        assertFalse(matchesQuery("ㅅㄱ", "Text", "글상자"))
        assertTrue(matchesQuery("  ", "Text", "글상자"))
    }

    @Test
    fun `every settings section has a group`() {
        val grouped = SETTINGS_GROUPS.flatMap { it.second }
        assertTrue(SettingsPage.entries.filter { it != SettingsPage.ROOT }.all { it in grouped })
    }

    @Test
    fun `every area has a name for each candidate`() {
        for (area in DesignArea.entries) for (v in DesignVariant.entries) assertTrue(area.nameOf(v).isNotBlank())
    }

    @Test
    fun `a part drawn anew opens in the new design, and keeps a layout picked before`() {
        assertEquals(DesignVariant.FRESH, savedVariant(DesignArea.HOME, null, null))
        // The old default, saved or not, was not a choice against the new one.
        assertEquals(DesignVariant.FRESH, savedVariant(DesignArea.HOME, null, "CURRENT"))
        assertEquals(DesignVariant.B, savedVariant(DesignArea.HOME, null, "B"))
        // Chosen since, "as it was" stays as it was.
        assertEquals(DesignVariant.CURRENT, savedVariant(DesignArea.HOME, "CURRENT", "B"))
        assertEquals(DesignVariant.CURRENT, savedVariant(DesignArea.SETTINGS, null, null))
        assertFalse(DesignVariant.FRESH in DesignArea.SETTINGS.offered)
        assertEquals(DesignVariant.CURRENT, savedVariant(DesignArea.SETTINGS, "FRESH", null))
        assertEquals(DesignArea.HOME.offered.size, DesignArea.HOME.offered.toSet().size)
    }

    @Test
    fun `a note falls under the day it last changed`() {
        val utc = java.util.TimeZone.getTimeZone("UTC")
        val day = 86_400_000L
        val now = 100 * day + 10 * 3_600_000L
        assertEquals(0, timeBucket(now - 3_600_000L, now, utc))
        assertEquals(1, timeBucket(100 * day - 1, now, utc))
        assertEquals(2, timeBucket(now - 3 * day, now, utc))
        assertEquals(3, timeBucket(now - 20 * day, now, utc))
        assertEquals(4, timeBucket(now - 90 * day, now, utc))
        assertEquals(TIME_BUCKETS.size, 5)
    }
}
