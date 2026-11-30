package com.notesis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class DeviceSyncTest {

    @Test
    fun `pairing invite encodes and decodes cleanly and rejects malformed codes`() {
        val invite = DevicePairingInvite(
            roomId = "room-home",
            passphrase = "pass-1234",
            hostName = "Galaxy Tab S6 Lite",
            hostKind = DeviceKind.TABLET,
            lanUrl = "ws://192.168.0.15:47892/ws",
            relayUrl = "wss://relay.example.com/ws",
        )
        val encoded = invite.encode()
        assertTrue(encoded.startsWith(DevicePairingInvite.PREFIX))
        val decoded = DevicePairingInvite.decode(encoded)
        assertNotNull(decoded)
        assertEquals(invite, decoded)
        assertNull(DevicePairingInvite.decode("not-a-valid-code"))
    }

    @Test
    fun `shared workspace crdt merges shared todos and notes across tablet phone and pc without conflict`() {
        val dir = Files.createTempDirectory("notesis-devsync").toFile()
        try {
            val tablet = SharedWorkspaceStore("tablet-1", dir.resolve("tablet.json"))
            val phone = SharedWorkspaceStore("phone-1", dir.resolve("phone.json"))
            val pc = SharedWorkspaceStore("pc-1", dir.resolve("pc.json"))

            val t1 = tablet.addTodo("Review site drawings", assignee = "Tablet", nowMs = 1_000L)
            val t2 = phone.addTodo("Buy stylus nibs", assignee = "Phone", nowMs = 1_010L)
            val n1 = pc.upsertSharedNote("note-shared-1", "Project Plan", "Draft from PC C++ app", nowMs = 1_020L)

            // Sync all three devices in different orders and verify identical convergence.
            phone.mergeStateJson(tablet.exportStateJson(), nowMs = 1_050L)
            pc.mergeStateJson(phone.exportStateJson(), nowMs = 1_060L)
            tablet.mergeStateJson(pc.exportStateJson(), nowMs = 1_070L)
            phone.mergeStateJson(tablet.exportStateJson(), nowMs = 1_080L)

            assertEquals(2, tablet.liveTodos().size)
            assertEquals(2, phone.liveTodos().size)
            assertEquals(2, pc.liveTodos().size)
            assertEquals("Project Plan", tablet.liveNotes().single().title)
            assertEquals("Draft from PC C++ app", phone.liveNotes().single().body)

            // Phone checks off t1 while PC updates shared note body.
            phone.toggleTodo(t1.id, nowMs = 2_000L)
            pc.upsertSharedNote(n1.id, "Project Plan", "Updated from PC", nowMs = 2_010L)
            tablet.mergeStateJson(phone.exportStateJson(), nowMs = 2_050L)
            tablet.mergeStateJson(pc.exportStateJson(), nowMs = 2_060L)

            assertTrue(tablet.liveTodos().first { it.id == t1.id }.done)
            assertFalse(tablet.liveTodos().first { it.id == t2.id }.done)
            assertEquals("Updated from PC", tablet.liveNotes().single().body)

            // Reload from disk verifies persistence.
            val reloaded = SharedWorkspaceStore("tablet-1", dir.resolve("tablet.json"))
            assertEquals(2, reloaded.liveTodos().size)
            assertEquals("Updated from PC", reloaded.liveNotes().single().body)
        } finally {
            dir.deleteRecursively()
        }
    }
}
