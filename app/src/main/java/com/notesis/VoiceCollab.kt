package com.notesis

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Base64
import java.util.TreeMap
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.sqrt

/*
 * In-note voice collaboration:
 * 1) Anchored Voice Memo Pins placed at specific coordinates on a page with
 *    waveform peak previews and local M4A recording links (`voice-memos.json`).
 * 2) Live In-Note Voice Chat over the existing encrypted collaboration channel:
 *    16 kHz mono 16-bit PCM -> G.711 mu-law compression (2:1, zero external
 *    codec dependency), RMS voice activity detection (VAD), adaptive sequence
 *    jitter buffer, and end-to-end AES-256-GCM encrypted `voice_pcm` frames.
 */

internal data class VoiceMemoPin(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val x: Float,
    val y: Float,
    val title: String,
    val audioFileName: String,
    val durationMs: Long = 0L,
    val authorName: String = "local",
    val createdAt: Long = System.currentTimeMillis(),
    val peaks: List<Float> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pageId", pageId)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("title", title)
        .put("audioFileName", audioFileName)
        .put("durationMs", durationMs)
        .put("authorName", authorName)
        .put("createdAt", createdAt)
        .put("peaks", JSONArray(peaks.map { it.toDouble() }))

    companion object {
        fun fromJson(json: JSONObject): VoiceMemoPin = VoiceMemoPin(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            pageId = json.optString("pageId", "page-1"),
            x = json.optDouble("x", 0.0).toFloat(),
            y = json.optDouble("y", 0.0).toFloat(),
            title = json.optString("title", "Voice memo"),
            audioFileName = json.optString("audioFileName"),
            durationMs = json.optLong("durationMs", 0L),
            authorName = json.optString("authorName", "local"),
            createdAt = json.optLong("createdAt", 0L),
            peaks = json.optJSONArray("peaks")?.let { arr ->
                (0 until arr.length()).map { arr.optDouble(it, 0.0).toFloat().coerceIn(0f, 1f) }
            }.orEmpty(),
        )
    }
}

/** Downsamples raw 16-bit PCM into [bars] normalized 0..1 waveform peak bars. */
internal fun computeWaveformPeaks(pcm16: ShortArray, bars: Int = 24): List<Float> {
    if (pcm16.isEmpty() || bars <= 0) return emptyList()
    val step = maxOf(1, pcm16.size / bars)
    val out = ArrayList<Float>(bars)
    var i = 0
    while (i < pcm16.size && out.size < bars) {
        val end = minOf(pcm16.size, i + step)
        var peak = 0
        for (j in i until end) {
            val v = abs(pcm16[j].toInt())
            if (v > peak) peak = v
        }
        out += (peak / 32768f).coerceIn(0f, 1f)
        i += step
    }
    return out
}

internal class VoiceMemoStore(private val noteDir: File) {
    private val file = File(noteDir, "voice-memos.json")
    private val lock = Any()

    fun list(pageId: String? = null): List<VoiceMemoPin> = synchronized(lock) {
        if (!file.isFile) return@synchronized emptyList()
        runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { VoiceMemoPin.fromJson(arr.getJSONObject(it)) }
                .filter { pageId == null || it.pageId == pageId }
        }.getOrDefault(emptyList())
    }

    fun add(pin: VoiceMemoPin): VoiceMemoPin = synchronized(lock) {
        val all = list() + pin
        saveLocked(all)
        pin
    }

    fun remove(id: String): Boolean = synchronized(lock) {
        val all = list()
        val next = all.filterNot { it.id == id }
        if (next.size == all.size) return@synchronized false
        saveLocked(next)
        true
    }

    private fun saveLocked(items: List<VoiceMemoPin>) {
        noteDir.mkdirs()
        val tmp = File(noteDir, "voice-memos.json.tmp")
        tmp.writeText(JSONArray(items.map { it.toJson() }).toString())
        replaceFileAtomically(tmp, file)
    }
}

/**
 * ITU-T G.711 mu-law codec (16-bit signed linear PCM <-> 8-bit mu-law).
 * Pure math, zero allocations beyond the output array, cuts live voice chat
 * bandwidth in half while keeping speech crisp.
 */
internal object VoiceCodec {
    private const val BIAS = 0x84
    private const val CLIP = 32635

    fun encodeSample(sample: Short): Byte {
        var pcm = sample.toInt()
        val sign = if (pcm < 0) {
            pcm = -pcm
            0x80
        } else 0
        if (pcm > CLIP) pcm = CLIP
        pcm += BIAS
        var exponent = 7
        var expMask = 0x4000
        while (exponent > 0 && (pcm and expMask) == 0) {
            exponent--
            expMask = expMask ushr 1
        }
        val mantissa = (pcm ushr (exponent + 3)) and 0x0F
        return (sign or (exponent shl 4) or mantissa).inv().toByte()
    }

    fun decodeSample(mulaw: Byte): Short {
        val inv = mulaw.toInt().inv() and 0xFF
        val sign = inv and 0x80
        val exponent = (inv ushr 4) and 0x07
        val mantissa = inv and 0x0F
        var magnitude = ((mantissa shl 3) + BIAS) shl exponent
        magnitude -= BIAS
        return (if (sign != 0) -magnitude else magnitude).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
    }

    fun encodeFrame(pcm: ShortArray): ByteArray = ByteArray(pcm.size) { i -> encodeSample(pcm[i]) }

    fun decodeFrame(mulaw: ByteArray): ShortArray = ShortArray(mulaw.size) { i -> decodeSample(mulaw[i]) }
}

/** RMS Voice Activity Detector with short hangover so word tails are not clipped. */
internal class VoiceActivityDetector(
    private val rmsThreshold: Float = 450f,
    private val hangoverFrames: Int = 8,
) {
    private var remainingHangover = 0

    fun rms(pcm: ShortArray): Float {
        if (pcm.isEmpty()) return 0f
        var sum = 0.0
        for (s in pcm) {
            val v = s.toDouble()
            sum += v * v
        }
        return sqrt(sum / pcm.size).toFloat()
    }

    fun isSpeech(pcm: ShortArray): Boolean {
        val level = rms(pcm)
        if (level >= rmsThreshold) {
            remainingHangover = hangoverFrames
            return true
        }
        if (remainingHangover > 0) {
            remainingHangover--
            return true
        }
        return false
    }

    fun normalizedLevel(pcm: ShortArray): Float = (rms(pcm) / 10_000f).coerceIn(0f, 1f)
}

/** Sequence-ordered adaptive playout jitter buffer for incoming encrypted voice frames. */
internal class VoiceJitterBuffer(
    private val targetDelayFrames: Int = 3,
    private val maxBufferedFrames: Int = 24,
) {
    private val frames = TreeMap<Int, ShortArray>()
    private var primed = false
    private var nextSeq: Int = -1

    @Synchronized
    fun push(seq: Int, pcm: ShortArray) {
        if (nextSeq >= 0 && seq < nextSeq) return // Late packet already played past.
        frames[seq] = pcm
        while (frames.size > maxBufferedFrames) {
            frames.pollFirstEntry()
        }
        if (!primed && frames.size >= targetDelayFrames) {
            primed = true
            nextSeq = frames.firstKey()
        }
    }

    @Synchronized
    fun pop(): ShortArray? {
        if (!primed || frames.isEmpty()) return null
        val exact = frames.remove(nextSeq)
        if (exact != null) {
            nextSeq++
            return exact
        }
        // Packet loss concealment: skip ahead to earliest available sequence.
        val first = frames.pollFirstEntry() ?: return null
        nextSeq = first.key + 1
        return first.value
    }

    @Synchronized
    fun bufferedCount(): Int = frames.size

    @Synchronized
    fun clear() {
        frames.clear()
        primed = false
        nextSeq = -1
    }
}

/**
 * Live encrypted in-note voice chat session riding on [CollabTransportClient].
 * Captures 20 ms frames (320 samples @ 16 kHz), runs VAD, compresses with
 * G.711 mu-law, and transmits ephemeral AES-256-GCM envelopes.
 */
internal class VoiceChatSession(
    private val localPeerId: String,
    private val transport: CollabTransportClient,
    private val presenceHub: CollabPresenceHub? = null,
    private val vad: VoiceActivityDetector = VoiceActivityDetector(),
) {
    private val seq = AtomicInteger(0)
    private val running = AtomicBoolean(false)
    private val peerBuffers = HashMap<String, VoiceJitterBuffer>()

    @Volatile var muted: Boolean = false
    @Volatile var localSpeaking: Boolean = false
        private set
    @Volatile var inputLevel: Float = 0f
        private set

    /** Encodes a 20 ms PCM frame and transmits it if unmuted and speech is detected. */
    fun processOutgoingPcm(pcm: ShortArray): CollabWireMessage? {
        inputLevel = vad.normalizedLevel(pcm)
        if (muted || !vad.isSpeech(pcm)) {
            localSpeaking = false
            return null
        }
        localSpeaking = true
        val encoded = VoiceCodec.encodeFrame(pcm)
        val msg = CollabWireMessage(
            type = CollabWireMessage.TYPE_VOICE_PCM,
            payload = JSONObject()
                .put("peerId", localPeerId)
                .put("seq", seq.incrementAndGet())
                .put("rate", SAMPLE_RATE)
                .put("codec", "mulaw")
                .put("data", Base64.getEncoder().encodeToString(encoded)),
        )
        transport.send(msg, ephemeral = true)
        return msg
    }

    /** Handles an incoming decrypted `voice_pcm` message and queues PCM into the sender's jitter buffer. */
    fun ingestIncomingMessage(senderId: String, message: CollabWireMessage): Boolean {
        if (message.type != CollabWireMessage.TYPE_VOICE_PCM || senderId == localPeerId) return false
        val b64 = message.payload.optString("data")
        if (b64.isEmpty()) return false
        val frameSeq = message.payload.optInt("seq", 0)
        val decoded = runCatching { VoiceCodec.decodeFrame(Base64.getDecoder().decode(b64)) }.getOrNull() ?: return false
        synchronized(peerBuffers) {
            peerBuffers.getOrPut(senderId) { VoiceJitterBuffer() }.push(frameSeq, decoded)
        }
        presenceHub?.get(senderId)?.let { p ->
            if (!p.speaking) presenceHub.update(p.copy(speaking = true, updatedAt = System.currentTimeMillis()))
        }
        return true
    }

    /** Mixes the next 20 ms playout frame across all currently speaking remote peers. */
    fun mixNextPlayoutFrame(samples: Int = FRAME_SAMPLES): ShortArray? {
        val mixed = IntArray(samples)
        var contributors = 0
        synchronized(peerBuffers) {
            for (buf in peerBuffers.values) {
                val frame = buf.pop() ?: continue
                contributors++
                val n = minOf(samples, frame.size)
                for (i in 0 until n) mixed[i] += frame[i].toInt()
            }
        }
        if (contributors == 0) return null
        return ShortArray(samples) { i -> mixed[i].coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort() }
    }

    /** Starts real Android AudioRecord / AudioTrack threads (caller must hold RECORD_AUDIO permission). */
    @SuppressLint("MissingPermission")
    fun startAudioHardware(): Boolean {
        if (!running.compareAndSet(false, true)) return true
        return runCatching {
            val recBuf = maxOf(
                FRAME_SAMPLES * 4,
                AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT),
            )
            val playBuf = maxOf(
                FRAME_SAMPLES * 4,
                AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT),
            )
            val recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                recBuf,
            )
            val player = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(playBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            recorder.startRecording()
            player.play()
            Thread({
                val frame = ShortArray(FRAME_SAMPLES)
                try {
                    while (running.get()) {
                        val read = recorder.read(frame, 0, frame.size)
                        if (read == frame.size) processOutgoingPcm(frame)
                    }
                } finally {
                    runCatching { recorder.stop(); recorder.release() }
                }
            }, "NotesisVoiceCapture").apply { isDaemon = true }.start()

            Thread({
                val silence = ShortArray(FRAME_SAMPLES)
                try {
                    while (running.get()) {
                        val out = mixNextPlayoutFrame(FRAME_SAMPLES) ?: silence
                        player.write(out, 0, out.size)
                    }
                } finally {
                    runCatching { player.stop(); player.release() }
                }
            }, "NotesisVoicePlay").apply { isDaemon = true }.start()
            true
        }.onFailure { running.set(false) }.getOrDefault(false)
    }

    fun stop() {
        running.set(false)
        localSpeaking = false
        synchronized(peerBuffers) { peerBuffers.clear() }
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val FRAME_SAMPLES = 320 // 20 ms at 16 kHz
    }
}

/** Draws anchored voice memo pills with mini waveform bars on the page canvas. */
internal class VoiceMemoPinPainter {
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0F172A.toInt() }
    private val accent = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF38BDF8.toInt() }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt() }
    private val rect = RectF()

    fun draw(canvas: Canvas, pins: List<VoiceMemoPin>, scale: Float) {
        if (pins.isEmpty()) return
        val inv = 1f / scale.coerceAtLeast(0.1f)
        val w = 132f * inv
        val h = 32f * inv
        text.textSize = 10f * inv
        for (pin in pins) {
            rect.set(pin.x, pin.y, pin.x + w, pin.y + h)
            canvas.drawRoundRect(rect, h * 0.5f, h * 0.5f, bg)
            canvas.drawCircle(pin.x + 15f * inv, pin.y + h * 0.5f, 9f * inv, accent)
            val peaks = if (pin.peaks.isNotEmpty()) pin.peaks.take(12) else listOf(0.3f, 0.7f, 0.5f, 0.9f, 0.4f, 0.6f, 0.8f, 0.3f)
            val startX = pin.x + 30f * inv
            val barStep = 4.5f * inv
            for (i in peaks.indices) {
                val bh = (4f + peaks[i] * 14f) * inv
                val bx = startX + i * barStep
                val cy = pin.y + h * 0.5f
                canvas.drawRect(bx, cy - bh * 0.5f, bx + 2.5f * inv, cy + bh * 0.5f, accent)
            }
            val secs = (pin.durationMs / 1000L).coerceAtLeast(0L)
            canvas.drawText("%d:%02d".format(secs / 60, secs % 60), pin.x + w - 34f * inv, pin.y + h * 0.64f, text)
        }
    }
}
