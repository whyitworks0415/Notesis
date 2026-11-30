package com.notesis

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class CollabCoreTest {

    @Test
    fun `object store supports individual add update move delete and restore`() {
        val dir = Files.createTempDirectory("notesis-obj").toFile()
        try {
            val store = NoteObjectStore(dir)
            val table = NoteTableObject(id = "tbl-1", pageId = "p1", x = 50f, y = 60f, rows = 2, cols = 2)
                .withCell(0, 0, "Item")
                .withCell(0, 1, "Qty")
            val added = store.add(NoteObjectRecord.fromTable(table, actorId = "tablet"))
            assertEquals("tbl-1", added.id)
            assertEquals(1, store.onPage("p1").size)

            val moved = store.move("tbl-1", 120f, 240f, actorId = "pc")
            assertNotNull(moved)
            assertEquals(120f, moved!!.x, 0.01f)
            assertEquals(240f, moved.y, 0.01f)

            assertTrue(store.delete("tbl-1", actorId = "pc"))
            assertTrue(store.onPage("p1").isEmpty())
            assertEquals(1, store.onPage("p1", includeDeleted = true).size)

            store.restore("tbl-1")
            // Reload from disk in a fresh store instance.
            val reloaded = NoteObjectStore(dir)
            val loaded = reloaded.get("tbl-1")
            assertNotNull(loaded)
            assertFalse(loaded!!.deleted)
            assertEquals(120f, loaded.x, 0.01f)
            assertEquals("Qty", NoteTableObject.fromJson(loaded.data).cell(0, 1))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `crdt converges identically under out-of-order duplicates and offline edits`() {
        val tablet = NoteCrdtDocument("note-1", "tablet-A")
        val pc = NoteCrdtDocument("note-1", "pc-B")
        val tablet2 = NoteCrdtDocument("note-1", "tablet-C")

        // Offline concurrent edits across 3 devices on same table + separate text/strokes.
        tablet.createOp(
            CrdtOpKind.ADD, "tbl-1", "p1",
            JSONObject().put("x", 100.0).put("y", 100.0).put("rows", 3).put("cols", 3),
            objType = "table", nowMs = 1000L,
        )
        tablet.createOp(CrdtOpKind.TABLE_CELL, "tbl-1", "p1", JSONObject().put("row", 0).put("col", 0).put("value", "Alpha"), nowMs = 1005L)
        pc.createOp(CrdtOpKind.TABLE_CELL, "tbl-1", "p1", JSONObject().put("row", 0).put("col", 1).put("value", "Beta"), nowMs = 1006L)
        tablet2.createOp(CrdtOpKind.MOVE, "tbl-1", "p1", JSONObject().put("x", 300.0).put("y", 220.0), nowMs = 1010L)
        tablet.createOp(CrdtOpKind.ADD, "stroke-1", "p1", JSONObject().put("color", -16777216), objType = "stroke", nowMs = 1011L)
        pc.createOp(CrdtOpKind.ADD, "code-1", "p1", JSONObject().put("language", "kotlin").put("code", "fun hi() = 1"), objType = "code", nowMs = 1012L)
        pc.createOp(CrdtOpKind.UPDATE, "code-1", "p1", JSONObject().put("code", "fun hi() = 42"), nowMs = 1020L)

        val allOps = tablet.allOps() + pc.allOps() + tablet2.allOps()
        // Shuffle in different orders + duplicate every op to verify commutativity & idempotency.
        val r1 = (allOps + allOps).shuffled(Random(11))
        val r2 = (allOps + allOps).shuffled(Random(29))
        val r3 = allOps.reversed()

        val peer1 = NoteCrdtDocument("note-1", "peer-1").apply { mergeOps(r1) }
        val peer2 = NoteCrdtDocument("note-1", "peer-2").apply { mergeOps(r2) }
        val peer3 = NoteCrdtDocument("note-1", "peer-3").apply { mergeOps(r3) }

        fun summary(doc: NoteCrdtDocument) = doc.liveObjects().sortedBy { it.id }.map {
            "${it.id}:${it.kind}:${it.x}:${it.y}:${it.data}"
        }
        assertEquals(summary(peer1), summary(peer2))
        assertEquals(summary(peer2), summary(peer3))
        val mergedTable = peer1.getObject("tbl-1")!!
        assertEquals("Alpha", mergedTable.cells["0,0"])
        assertEquals("Beta", mergedTable.cells["0,1"])
        assertEquals(300f, mergedTable.x, 0.01f)
        assertEquals("fun hi() = 42", peer1.getObject("code-1")!!.fields["code"])

        // Offline log round-trip.
        val logFile = Files.createTempFile("notesis-ops", ".jsonl").toFile()
        try {
            peer1.saveLog(logFile)
            val restored = NoteCrdtDocument("note-1", "peer-4")
            restored.loadLog(logFile)
            assertEquals(summary(peer1), summary(restored))
        } finally {
            logFile.delete()
        }
    }

    @Test
    fun `aes gcm envelope encryption rejects wrong key and header tampering and ecdh agrees`() {
        val key = CollabCrypto.deriveRoomKey("room-42", "secret-pass")
        val wrongKey = CollabCrypto.deriveRoomKey("room-42", "wrong-pass")
        val payload = JSONObject().put("type", "op").put("text", "Confidential drawing")
        val env = CollabCrypto.encryptEnvelope("room-42", "tablet-1", 7L, key, payload)

        // Ciphertext must not leak plaintext.
        assertFalse(env.ctBase64.contains("Confidential"))
        val dec = CollabCrypto.decryptEnvelope(env, key)
        assertEquals("Confidential drawing", dec.getString("text"))

        // Wrong key fails authentication.
        assertTrue(runCatching { CollabCrypto.decryptEnvelope(env, wrongKey) }.isFailure)
        // Tampering with AAD header (sender or seq) fails authentication.
        assertTrue(runCatching { CollabCrypto.decryptEnvelope(env.copy(sender = "attacker"), key) }.isFailure)
        assertTrue(runCatching { CollabCrypto.decryptEnvelope(env.copy(seq = 8L), key) }.isFailure)

        // ECDH key agreement produces identical 32-byte keys on both peers.
        val alice = CollabCrypto.generateEcdhKeyPair()
        val bob = CollabCrypto.generateEcdhKeyPair()
        val kAlice = CollabCrypto.deriveSharedKey(alice, CollabCrypto.encodePublicKey(bob), "room-42")
        val kBob = CollabCrypto.deriveSharedKey(bob, CollabCrypto.encodePublicKey(alice), "room-42")
        assertEquals(32, kAlice.size)
        assertTrue(kAlice.contentEquals(kBob))
    }

    @Test
    fun `lan direct websocket transport exchanges encrypted envelopes end-to-end`() {
        val key = CollabCrypto.deriveRoomKey("room-lan", "wifi-secret")
        val receivedByHost = CountDownLatch(1)
        val receivedByClient = CountDownLatch(1)
        var hostGot: String? = null
        var clientGot: String? = null

        val host = CollabTransportClient("room-lan", "tablet-host", key, onMessage = { _, msg ->
            hostGot = msg.payload.optString("body")
            receivedByHost.countDown()
        })
        val client = CollabTransportClient("room-lan", "pc-client", key, onMessage = { _, msg ->
            clientGot = msg.payload.optString("body")
            receivedByClient.countDown()
        })
        try {
            val port = host.hostLan("Host Tablet", preferredPort = 0, enableBeacon = false)
            assertTrue(port > 0)
            assertEquals(TransportMode.LAN_DIRECT, host.mode)

            assertTrue(client.connectWebSocket("ws://127.0.0.1:$port/ws", isLanPeer = true))
            assertEquals(TransportMode.LAN_DIRECT, client.mode)

            client.send(CollabWireMessage(CollabWireMessage.TYPE_OP, payload = JSONObject().put("body", "hello-from-pc")))
            assertTrue(receivedByHost.await(5, TimeUnit.SECONDS))
            assertEquals("hello-from-pc", hostGot)

            host.send(CollabWireMessage(CollabWireMessage.TYPE_OP, payload = JSONObject().put("body", "hello-from-tablet")))
            assertTrue(receivedByClient.await(5, TimeUnit.SECONDS))
            assertEquals("hello-from-tablet", clientGot)
        } finally {
            client.close()
            host.close()
        }
    }

    @Test
    fun `versioning supports branches diff and three-way merge with conflict strategy`() {
        val dir = Files.createTempDirectory("notesis-ver").toFile()
        try {
            val store = NoteVersionStore(dir)
            val baseObj = NoteObjectRecord(id = "box-1", pageId = "p1", kind = NoteObjectKind.TEXT_BOX, x = 10f, y = 10f, data = JSONObject().put("text", "Base"))
            store.commit(listOf(baseObj), "Initial draft")

            // Branch A edits box-1 and adds box-A.
            store.createBranch("draft-a", "main", "Layout A")
            store.switchBranch("draft-a")
            val aEdited = baseObj.copy(x = 50f, data = JSONObject().put("text", "Draft A"))
            val aAdded = NoteObjectRecord(id = "box-a", pageId = "p1", kind = NoteObjectKind.STICKY_NOTE, x = 200f, y = 100f)
            store.commit(listOf(aEdited, aAdded), "Draft A edits", branch = "draft-a")

            // Main also edits box-1 (conflict) and adds box-main (non-conflict).
            store.switchBranch("main")
            val mainEdited = baseObj.copy(data = JSONObject().put("text", "Main v2"))
            val mainAdded = NoteObjectRecord(id = "box-main", pageId = "p1", kind = NoteObjectKind.CODE_BLOCK, x = 400f, y = 100f)
            store.commit(listOf(mainEdited, mainAdded), "Main update", branch = "main")

            val diff = store.diffBranches("draft-a", "main")
            assertEquals(1, diff.addedCount)
            assertEquals(1, diff.modifiedCount)
            assertEquals(1, diff.removedCount)

            val merged = store.mergeBranch("draft-a", "main", ConflictResolution.KEEP_BOTH)
            assertEquals(1, merged.conflicts.size)
            assertEquals("box-1", merged.conflicts.single().objectId)
            // KEEP_BOTH keeps main's box-1, clones draft-a's box-1 with offset, and keeps both box-a & box-main.
            assertEquals(4, merged.mergedObjects.size)
            assertTrue(merged.mergedObjects.any { it.id == "box-a" })
            assertTrue(merged.mergedObjects.any { it.id == "box-main" })
            assertNotEquals(merged.commit.id, merged.commit.parentIds.first())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `share permissions enforce view comment edit and region-edit and signed tokens`() {
        val secret = CollabCrypto.deriveRoomKey("note-share", "owner-secret")
        val regionGrant = PermissionGrant(
            noteId = "n1",
            subjectId = "guest-1",
            subjectName = "Reviewer",
            role = ShareRole.REGION_EDIT,
            regions = listOf(AllowedRegion("p1", 100f, 100f, 400f, 400f, "Review zone")),
        )
        val token = ShareInviteToken.encode(regionGrant, secret)
        val decoded = ShareInviteToken.decodeAndVerify(token, secret)
        assertNotNull(decoded)
        assertEquals(ShareRole.REGION_EDIT, decoded!!.role)
        assertNull(ShareInviteToken.decodeAndVerify(token + "tamper", secret))

        // Inside region allowed; outside region rejected.
        assertTrue(SharePermissionEvaluator.canEditBox(regionGrant, "p1", 120f, 120f, 80f, 80f))
        assertFalse(SharePermissionEvaluator.canEditBox(regionGrant, "p1", 10f, 10f, 50f, 50f))
        assertFalse(SharePermissionEvaluator.canEditBox(regionGrant, "p2", 120f, 120f, 80f, 80f))

        // Enforce directly inside NoteCrdtDocument.
        val doc = NoteCrdtDocument("n1", "host")
        doc.permissionCheck = { op, existing -> SharePermissionEvaluator.canApplyCrdtOp(regionGrant, op, existing) }

        val insideOp = CrdtOp(
            id = "100:0:guest-1", hlc = HlcTimestamp(100, 0, "guest-1"),
            kind = CrdtOpKind.ADD, objectId = "obj-in", pageId = "p1", objType = "text",
            payload = JSONObject().put("x", 150.0).put("y", 150.0).put("width", 100.0).put("height", 60.0),
        )
        val outsideOp = CrdtOp(
            id = "101:0:guest-1", hlc = HlcTimestamp(101, 0, "guest-1"),
            kind = CrdtOpKind.ADD, objectId = "obj-out", pageId = "p1", objType = "text",
            payload = JSONObject().put("x", 500.0).put("y", 500.0).put("width", 100.0).put("height", 60.0),
        )
        assertTrue(doc.applyOp(insideOp))
        assertFalse(doc.applyOp(outsideOp))
        assertEquals(1, doc.liveObjects().size)

        val commentGrant = regionGrant.copy(role = ShareRole.COMMENT, regions = emptyList())
        assertTrue(SharePermissionEvaluator.canComment(commentGrant))
        assertFalse(SharePermissionEvaluator.canEditBox(commentGrant, "p1", 150f, 150f, 10f, 10f))
        val commentPinOp = outsideOp.copy(id = "102:0:guest-1", objType = NoteObjectKind.COMMENT_PIN.wire)
        assertTrue(SharePermissionEvaluator.canApplyCrdtOp(commentGrant, commentPinOp, null))
        assertFalse(SharePermissionEvaluator.canApplyCrdtOp(commentGrant, insideOp, null))
    }
}
