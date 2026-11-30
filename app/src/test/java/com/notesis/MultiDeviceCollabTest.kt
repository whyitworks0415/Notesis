package com.notesis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class MultiDeviceCollabTest {

    @Test
    fun `presence hub tracks remote users and agents and follow mode yields on manual gesture`() {
        val hub = CollabPresenceHub(ttlMs = 10_000L)
        val vp = ViewportRect("p1", 100f, 200f, 900f, 800f, 1.5f)
        val presenter = ParticipantPresence(
            peerId = "host-1",
            displayName = "Presenter",
            colorArgb = 0xFF2563EB.toInt(),
            pageId = "p1",
            cursorX = 320f,
            cursorY = 440f,
            penDown = true,
            viewport = vp,
            updatedAt = 5_000L,
        )
        val agent = ParticipantPresence(
            peerId = "agent-1",
            displayName = "Researcher",
            colorArgb = 0xFF9333EA.toInt(),
            pageId = "p1",
            isAgent = true,
            agentRole = "Research",
            agentStatus = "Summarizing",
            agentProgress = 0.6f,
            workingRegion = AllowedRegion("p1", 50f, 50f, 400f, 300f),
            updatedAt = 5_100L,
        )
        hub.update(presenter)
        hub.update(agent)
        assertEquals(2, hub.active(nowMs = 6_000L).size)
        // Stale participants expire past TTL.
        assertEquals(0, hub.active(nowMs = 20_000L).size)

        // Follow mode tracks presenter until local user manually pans.
        val follow = FollowController()
        follow.startFollowing("host-1")
        assertEquals(vp, follow.onPresenceUpdate(presenter))
        assertNull(follow.onPresenceUpdate(agent))

        follow.onLocalManualViewportChange()
        assertTrue(follow.pausedByManualGesture)
        assertNull(follow.onPresenceUpdate(presenter))

        follow.resumeFollowing()
        assertEquals(vp, follow.onPresenceUpdate(presenter))
    }

    @Test
    fun `multi-tablet stitched wall compensates bezels and maps coordinates bidirectionally`() {
        val leftTab = WallTile("tab-L", "Left Tab", gridCol = 0, gridRow = 0, widthUnits = 1600f, heightUnits = 1000f, bezelRightMm = 10f, unitsPerMm = 6f)
        val rightTab = WallTile("tab-R", "Right Tab", gridCol = 1, gridRow = 0, widthUnits = 1600f, heightUnits = 1000f, bezelLeftMm = 10f, unitsPerMm = 6f)
        val bottomTab = WallTile("tab-B", "Bottom Tab", gridCol = 0, gridRow = 1, widthUnits = 1600f, heightUnits = 1000f, bezelTopMm = 8f, unitsPerMm = 6f)

        val wall = MultiTabletWallLayout(tiles = listOf(leftTab, rightTab, bottomTab), compensateBezels = true)
        val boundsR = wall.boundsOf("tab-R")!!
        // Left tile width (1600) + left bezelRight (60) + right bezelLeft (60) = 1720.
        assertEquals(1720f, boundsR.left, 0.01f)
        assertEquals(0f, boundsR.top, 0.01f)

        val (wx, wy) = wall.localToWall("tab-R", 100f, 250f)!!
        assertEquals(1820f, wx, 0.01f)
        assertEquals(250f, wy, 0.01f)

        val (lx, ly) = wall.wallToLocal("tab-R", wx, wy)!!
        assertEquals(100f, lx, 0.01f)
        assertEquals(250f, ly, 0.01f)

        assertEquals("tab-R", wall.neighborAt("tab-L", WallEdge.RIGHT)?.deviceId)
        assertEquals("tab-B", wall.neighborAt("tab-L", WallEdge.BOTTOM)?.deviceId)
        assertNull(wall.neighborAt("tab-L", WallEdge.LEFT))

        // Round-trip wire serialization.
        val restored = MultiTabletWallLayout.fromJson(wall.toJson())
        assertEquals(3, restored.tiles.size)
        assertEquals(boundsR.left, restored.boundsOf("tab-R")!!.left, 0.01f)
    }

    @Test
    fun `comment store supports anchored threads mentions replies resolve and remote merge`() {
        val dir = Files.createTempDirectory("notesis-comments").toFile()
        try {
            val store = CommentStore(dir)
            val thread = store.addThread("p1", 210f, 340f, "u1", "Minji", "Please check @alex and @김철수 here")
            assertEquals(listOf("alex", "김철수"), thread.mentions)
            assertFalse(thread.resolved)

            val replied = store.addReply(thread.id, "u2", "Alex", "Looks good @minji")!!
            assertEquals(1, replied.replies.size)
            assertEquals(setOf("alex", "김철수", "minji"), replied.allMentions())

            // Mention filtering works case-insensitively.
            assertEquals(1, store.all(mention = "MINJI").size)
            assertEquals(0, store.all(mention = "nobody").size)

            val resolved = store.setResolved(thread.id, true, "Alex")!!
            assertTrue(resolved.resolved)
            assertEquals(0, store.all(includeResolved = false).size)
            assertEquals(1, store.all(includeResolved = true).size)

            // Remote merge combines independent replies without dropping local ones.
            val remoteVersion = thread.copy(
                replies = listOf(CommentReply("r-remote", "u3", "Soo", "Remote reply", createdAt = 9999L)),
                resolved = false,
            )
            val merged = store.mergeRemote(remoteVersion)
            assertEquals(2, merged.replies.size)
            assertTrue(merged.resolved)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `voice mulaw codec vad jitter buffer and anchored memo store work end-to-end`() {
        // Generate 20ms 440 Hz sine wave (speech-like amplitude) and verify mu-law round-trip fidelity.
        val sine = ShortArray(VoiceChatSession.FRAME_SAMPLES) { i ->
            (sin(2.0 * PI * 440.0 * i / VoiceChatSession.SAMPLE_RATE) * 12_000.0).toInt().toShort()
        }
        val encoded = VoiceCodec.encodeFrame(sine)
        assertEquals(sine.size, encoded.size) // 2:1 byte compression (16-bit -> 8-bit)
        val decoded = VoiceCodec.decodeFrame(encoded)
        var maxErr = 0
        for (i in sine.indices) maxErr = maxOf(maxErr, abs(sine[i].toInt() - decoded[i].toInt()))
        assertTrue("Expected mu-law error < 600, got $maxErr", maxErr < 600)

        // VAD detects sine wave as speech and silence as non-speech after hangover.
        val vad = VoiceActivityDetector(rmsThreshold = 400f, hangoverFrames = 2)
        val silence = ShortArray(VoiceChatSession.FRAME_SAMPLES)
        assertFalse(vad.isSpeech(silence))
        assertTrue(vad.isSpeech(sine))
        assertTrue(vad.isSpeech(silence)) // hangover 1
        assertTrue(vad.isSpeech(silence)) // hangover 2
        assertFalse(vad.isSpeech(silence)) // silent again

        // Jitter buffer reorders out-of-order frames cleanly.
        val jb = VoiceJitterBuffer(targetDelayFrames = 3)
        jb.push(3, shortArrayOf(30))
        jb.push(1, shortArrayOf(10))
        assertNull(jb.pop()) // not primed until 3 frames
        jb.push(2, shortArrayOf(20))
        assertEquals(10.toShort(), jb.pop()!![0])
        assertEquals(20.toShort(), jb.pop()!![0])
        assertEquals(30.toShort(), jb.pop()!![0])

        // Waveform peaks + VoiceMemoStore persistence.
        val peaks = computeWaveformPeaks(sine, bars = 16)
        assertEquals(16, peaks.size)
        assertTrue(peaks.all { it > 0.1f })

        val dir = Files.createTempDirectory("notesis-voice").toFile()
        try {
            val memoStore = VoiceMemoStore(dir)
            memoStore.add(VoiceMemoPin(pageId = "p1", x = 80f, y = 120f, title = "Kickoff", audioFileName = "1.m4a", durationMs = 15_000L, peaks = peaks))
            val loaded = VoiceMemoStore(dir).list("p1")
            assertEquals(1, loaded.size)
            assertEquals("Kickoff", loaded.single().title)
            assertEquals(16, loaded.single().peaks.size)
        } finally {
            dir.deleteRecursively()
        }
    }
}
