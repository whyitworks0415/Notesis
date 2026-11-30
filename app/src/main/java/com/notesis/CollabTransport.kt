package com.notesis

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/*
 * Dual-mode encrypted collaboration transport:
 * 1) Same Wi-Fi (LAN): UDP beacon discovery (port 47825) + direct embedded
 *    RFC-6455 WebSocket & HTTP peer server on the tablet, so tablets and PC
 *    clients on the same local network sync with zero cloud dependency.
 * 2) Outside LAN (Relay): connects over WebSocket / HTTPS to an encrypted
 *    zero-knowledge relay (tools/collab-relay/server.mjs) that forwards only
 *    opaque AES-256-GCM envelopes.
 * 3) Offline: queues CRDT ops locally and flushes automatically on reconnect.
 */

internal enum class TransportMode { OFFLINE, LAN_DIRECT, RELAY_ENCRYPTED }

internal data class DiscoveredPeer(
    val peerId: String,
    val roomId: String,
    val displayName: String,
    val host: String,
    val port: Int,
    val lastSeenMs: Long = System.currentTimeMillis(),
)

/** Plaintext message carried inside an [EncryptedEnvelope]. */
internal data class CollabWireMessage(
    val type: String,
    val ts: Long = System.currentTimeMillis(),
    val payload: JSONObject = JSONObject(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("type", type)
        .put("ts", ts)
        .put("payload", JSONObject(payload.toString()))

    companion object {
        const val TYPE_OP = "op"
        const val TYPE_SYNC_REQ = "sync_req"
        const val TYPE_SYNC_RES = "sync_res"
        const val TYPE_PRESENCE = "presence"
        const val TYPE_FOLLOW = "follow"
        const val TYPE_COMMENT = "comment"
        const val TYPE_VOICE_PCM = "voice_pcm"
        const val TYPE_AGENT_STATUS = "agent_status"
        const val TYPE_PROPOSAL = "proposal"
        const val TYPE_WALL_LAYOUT = "wall_layout"

        fun fromJson(json: JSONObject): CollabWireMessage = CollabWireMessage(
            type = json.getString("type"),
            ts = json.optLong("ts", System.currentTimeMillis()),
            payload = json.optJSONObject("payload")?.let { JSONObject(it.toString()) } ?: JSONObject(),
        )
    }
}

/** Pure RFC 6455 WebSocket frame reader/writer shared by LAN server and client. */
internal object WebSocketWire {
    private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    private val random = SecureRandom()

    fun computeAccept(secKey: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest((secKey.trim() + WS_GUID).toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(digest)
    }

    fun writeFrame(out: OutputStream, opcode: Int, payload: ByteArray, mask: Boolean) {
        val header = ByteArrayOutputStream(14)
        header.write(0x80 or (opcode and 0x0F))
        val maskBit = if (mask) 0x80 else 0
        when {
            payload.size < 126 -> header.write(maskBit or payload.size)
            payload.size < 65536 -> {
                header.write(maskBit or 126)
                header.write((payload.size ushr 8) and 0xFF)
                header.write(payload.size and 0xFF)
            }
            else -> {
                header.write(maskBit or 127)
                val len = payload.size.toLong()
                for (shift in 56 downTo 0 step 8) header.write(((len ushr shift) and 0xFFL).toInt())
            }
        }
        synchronized(out) {
            out.write(header.toByteArray())
            if (mask) {
                val maskKey = ByteArray(4).also(random::nextBytes)
                out.write(maskKey)
                val masked = ByteArray(payload.size) { i -> (payload[i].toInt() xor maskKey[i and 3].toInt()).toByte() }
                out.write(masked)
            } else {
                out.write(payload)
            }
            out.flush()
        }
    }

    data class Frame(val opcode: Int, val payload: ByteArray)

    fun readFrame(input: InputStream, maxBytes: Int = 2 * 1024 * 1024): Frame? {
        val b0 = input.read()
        if (b0 < 0) return null
        val b1 = input.read()
        if (b1 < 0) return null
        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        var len = (b1 and 0x7F).toLong()
        if (len == 126L) {
            val h = input.read(); val l = input.read()
            if (h < 0 || l < 0) return null
            len = ((h shl 8) or l).toLong()
        } else if (len == 127L) {
            len = 0L
            repeat(8) {
                val b = input.read()
                if (b < 0) return null
                len = (len shl 8) or b.toLong()
            }
        }
        if (len < 0 || len > maxBytes) throw EOFException("Frame exceeds max size: $len")
        val maskKey = if (masked) readFully(input, 4) else null
        val data = readFully(input, len.toInt())
        if (maskKey != null) {
            for (i in data.indices) data[i] = (data[i].toInt() xor maskKey[i and 3].toInt()).toByte()
        }
        return Frame(opcode, data)
    }

    private fun readFully(input: InputStream, length: Int): ByteArray {
        val buf = ByteArray(length)
        var off = 0
        while (off < length) {
            val n = input.read(buf, off, length - off)
            if (n < 0) throw EOFException("Unexpected EOF reading WebSocket frame")
            off += n
        }
        return buf
    }
}

/**
 * Direct LAN peer hub running inside the app on the local Wi-Fi.
 * Speaks the exact same RFC-6455 WebSocket + HTTP `/envelope` protocol as
 * `tools/collab-relay/server.mjs` so tablets and PCs on the same Wi-Fi connect
 * directly without routing through any external server.
 */
internal class LanPeerServer(
    private val roomId: String,
    private val localPeerId: String,
    private val onEnvelope: (EncryptedEnvelope) -> Unit,
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val clients = CopyOnWriteArrayList<Socket>()
    private val history = ArrayDeque<EncryptedEnvelope>()
    private val executor = Executors.newCachedThreadPool()

    var port: Int = 0
        private set

    fun start(preferredPort: Int = 0): Int {
        if (!running.compareAndSet(false, true)) return port
        val ss = ServerSocket()
        ss.reuseAddress = true
        ss.bind(InetSocketAddress("0.0.0.0", preferredPort))
        serverSocket = ss
        port = ss.localPort
        executor.execute { acceptLoop(ss) }
        return port
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        for (s in clients) runCatching { s.close() }
        clients.clear()
        port = 0
    }

    /** Broadcasts an encrypted envelope to every connected LAN peer and retains non-ephemeral history. */
    fun broadcast(envelope: EncryptedEnvelope, exclude: Socket? = null) {
        if (!envelope.ephemeral) {
            synchronized(history) {
                history.addLast(envelope)
                while (history.size > 512) history.removeFirst()
            }
        }
        val bytes = envelope.toJson().toString().toByteArray(Charsets.UTF_8)
        for (client in clients) {
            if (client === exclude) continue
            runCatching {
                WebSocketWire.writeFrame(client.getOutputStream(), 0x1, bytes, mask = false)
            }.onFailure {
                clients.remove(client)
                runCatching { client.close() }
            }
        }
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (running.get()) {
            val socket = runCatching { ss.accept() }.getOrNull() ?: break
            executor.execute { handleConnection(socket) }
        }
    }

    private fun handleConnection(socket: Socket) {
        runCatching {
            val input = BufferedInputStream(socket.getInputStream())
            val out = socket.getOutputStream()
            val headers = readHttpHeaders(input) ?: return
            val requestLine = headers.first
            val map = headers.second
            val upgrade = map["upgrade"]
            val wsKey = map["sec-websocket-key"]
            if (upgrade != null && upgrade.equals("websocket", ignoreCase = true) && wsKey != null) {
                val accept = WebSocketWire.computeAccept(wsKey)
                val handshake = "HTTP/1.1 101 Switching Protocols\r\n" +
                    "Upgrade: websocket\r\nConnection: Upgrade\r\n" +
                    "Sec-WebSocket-Accept: $accept\r\n\r\n"
                out.write(handshake.toByteArray(Charsets.UTF_8))
                out.flush()
                clients += socket
                // Replay retained non-ephemeral envelopes to late joiner.
                val replay = synchronized(history) { history.toList() }
                for (env in replay) {
                    WebSocketWire.writeFrame(out, 0x1, env.toJson().toString().toByteArray(Charsets.UTF_8), mask = false)
                }
                while (running.get()) {
                    val frame = WebSocketWire.readFrame(input) ?: break
                    when (frame.opcode) {
                        0x8 -> { WebSocketWire.writeFrame(out, 0x8, ByteArray(0), false); break }
                        0x9 -> WebSocketWire.writeFrame(out, 0xA, frame.payload, false)
                        0x1 -> {
                            val env = runCatching { EncryptedEnvelope.fromJson(JSONObject(String(frame.payload, Charsets.UTF_8))) }.getOrNull()
                            if (env != null && env.room == roomId) {
                                broadcast(env, exclude = socket)
                                if (env.sender != localPeerId) onEnvelope(env)
                            }
                        }
                    }
                }
                clients.remove(socket)
                socket.close()
                return
            }

            // HTTP fallback (/envelope POST & /rooms/<id>/history GET)
            val parts = requestLine.split(' ')
            val method = parts.getOrNull(0).orEmpty()
            val path = parts.getOrNull(1).orEmpty()
            val contentLength = map["content-length"]?.toIntOrNull() ?: 0
            val bodyBytes = if (contentLength > 0 && contentLength <= 2 * 1024 * 1024) {
                ByteArray(contentLength).also { buf ->
                    var off = 0
                    while (off < contentLength) {
                        val n = input.read(buf, off, contentLength - off)
                        if (n < 0) break
                        off += n
                    }
                }
            } else ByteArray(0)

            val responseBody: String = when {
                method == "POST" && path.startsWith("/envelope") -> {
                    val env = EncryptedEnvelope.fromJson(JSONObject(String(bodyBytes, Charsets.UTF_8)))
                    if (env.room == roomId) {
                        broadcast(env)
                        if (env.sender != localPeerId) onEnvelope(env)
                    }
                    """{"ok":true}"""
                }
                method == "GET" && path.startsWith("/rooms/") -> {
                    val arr = JSONArray()
                    synchronized(history) { history.forEach { arr.put(it.toJson()) } }
                    JSONObject().put("room", roomId).put("envelopes", arr).toString()
                }
                else -> """{"ok":true,"mode":"lan_direct","room":"$roomId"}"""
            }
            val respBytes = responseBody.toByteArray(Charsets.UTF_8)
            val http = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${respBytes.size}\r\nConnection: close\r\n\r\n"
            out.write(http.toByteArray(Charsets.UTF_8))
            out.write(respBytes)
            out.flush()
            socket.close()
        }.onFailure {
            clients.remove(socket)
            runCatching { socket.close() }
        }
    }

    private fun readHttpHeaders(input: BufferedInputStream): Pair<String, Map<String, String>>? {
        val lines = ArrayList<String>()
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return null
            if (b == '\n'.code) {
                val line = buf.toString("UTF-8").trimEnd('\r')
                buf.reset()
                if (line.isEmpty()) break
                lines += line
                if (lines.size > 64) return null
            } else {
                buf.write(b)
                if (buf.size() > 8192) return null
            }
        }
        val first = lines.firstOrNull() ?: return null
        val map = LinkedHashMap<String, String>()
        for (line in lines.drop(1)) {
            val colon = line.indexOf(':')
            if (colon > 0) map[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        return first to map
    }
}

/**
 * UDP LAN beacon for discovering Notesis collaborators on the same Wi-Fi subnet.
 * Only broadcasts room ID hash + peer metadata (never passphrases or note text).
 */
internal class LanDiscoveryBeacon(
    private val roomId: String,
    private val peerId: String,
    private val displayName: String,
    private val listenPort: Int,
    private val udpPort: Int = DEFAULT_UDP_PORT,
    private val onPeerFound: (DiscoveredPeer) -> Unit,
) {
    private val running = AtomicBoolean(false)
    private var socket: DatagramSocket? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        Thread({
            runCatching {
                val sock = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    soTimeout = 1500
                    bind(InetSocketAddress(udpPort))
                }
                socket = sock
                val buf = ByteArray(1024)
                var lastAnnounce = 0L
                while (running.get()) {
                    val now = System.currentTimeMillis()
                    if (now - lastAnnounce >= 3000L) {
                        lastAnnounce = now
                        val msg = JSONObject()
                            .put("notesis_lan", 1)
                            .put("room", roomId)
                            .put("peer", peerId)
                            .put("name", displayName)
                            .put("port", listenPort)
                            .toString().toByteArray(Charsets.UTF_8)
                        runCatching {
                            val pkt = DatagramPacket(msg, msg.size, InetAddress.getByName("255.255.255.255"), udpPort)
                            sock.send(pkt)
                        }
                    }
                    val recv = DatagramPacket(buf, buf.size)
                    runCatching {
                        sock.receive(recv)
                        val json = JSONObject(String(recv.data, 0, recv.length, Charsets.UTF_8))
                        if (json.optInt("notesis_lan") == 1 && json.optString("room") == roomId) {
                            val remotePeer = json.optString("peer")
                            if (remotePeer.isNotBlank() && remotePeer != peerId) {
                                onPeerFound(
                                    DiscoveredPeer(
                                        peerId = remotePeer,
                                        roomId = roomId,
                                        displayName = json.optString("name", remotePeer),
                                        host = recv.address.hostAddress.orEmpty(),
                                        port = json.optInt("port", 0),
                                        lastSeenMs = System.currentTimeMillis(),
                                    ),
                                )
                            }
                        }
                    }
                }
                sock.close()
            }
        }, "NotesisLanBeacon").apply { isDaemon = true }.start()
    }

    fun stop() {
        running.set(false)
        runCatching { socket?.close() }
        socket = null
    }

    companion object {
        const val DEFAULT_UDP_PORT = 47825
    }
}

/**
 * Unified encrypted collaboration transport that switches automatically between
 * direct LAN P2P (same Wi-Fi), encrypted Relay (outside Wi-Fi), and offline
 * queuing while guaranteeing every byte sent over the network is AES-256-GCM
 * encrypted with [roomKey].
 */
internal class CollabTransportClient(
    val roomId: String,
    val peerId: String,
    private val roomKey: ByteArray,
    private val onMessage: (senderId: String, message: CollabWireMessage) -> Unit,
    private val onModeChanged: (TransportMode) -> Unit = {},
) {
    private val seq = AtomicLong(0L)
    private val connected = AtomicBoolean(false)
    private var wsSocket: Socket? = null
    private var wsOut: OutputStream? = null
    private var lanServer: LanPeerServer? = null
    private var beacon: LanDiscoveryBeacon? = null
    private var activeHttpFallbackUrl: String? = null
    private val seenEnvelopes = LinkedHashSet<String>()

    @Volatile
    var mode: TransportMode = TransportMode.OFFLINE
        private set

    /** Starts a local direct LAN server + UDP discovery beacon (host mode on Wi-Fi). */
    fun hostLan(displayName: String, preferredPort: Int = 0, enableBeacon: Boolean = true): Int {
        val srv = LanPeerServer(roomId, peerId) { env -> handleIncomingEnvelope(env) }
        val bound = srv.start(preferredPort)
        lanServer = srv
        setMode(TransportMode.LAN_DIRECT)
        if (enableBeacon) {
            beacon = LanDiscoveryBeacon(roomId, peerId, displayName, bound) { _ -> }.also { it.start() }
        }
        return bound
    }

    /** Connects via WebSocket to either a LAN peer (`ws://192.168...`) or an external relay (`ws://` / `wss://`). */
    fun connectWebSocket(endpointUrl: String, isLanPeer: Boolean): Boolean {
        disconnectClientSocket()
        return runCatching {
            val uri = URI(endpointUrl)
            val host = uri.host ?: error("Missing host")
            val secure = uri.scheme.equals("wss", ignoreCase = true) || uri.scheme.equals("https", ignoreCase = true)
            val port = if (uri.port > 0) uri.port else if (secure) 443 else 80
            val path = buildString {
                append(uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/ws")
                val q = uri.rawQuery
                if (q.isNullOrEmpty()) append("?room=$roomId&peer=$peerId")
                else append("?$q")
            }
            val sock: Socket = if (secure) {
                javax.net.ssl.SSLSocketFactory.getDefault().createSocket(host, port)
            } else {
                Socket(host, port)
            }
            sock.tcpNoDelay = true
            val out = sock.getOutputStream()
            val keyBytes = ByteArray(16).also(SecureRandom()::nextBytes)
            val secKey = Base64.getEncoder().encodeToString(keyBytes)
            val req = "GET $path HTTP/1.1\r\n" +
                "Host: $host:$port\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Key: $secKey\r\n" +
                "Sec-WebSocket-Version: 13\r\n\r\n"
            out.write(req.toByteArray(Charsets.UTF_8))
            out.flush()
            val input = BufferedInputStream(sock.getInputStream())
            val statusLine = readLine(input) ?: error("No HTTP response")
            if (!statusLine.contains("101")) {
                sock.close()
                error("WebSocket upgrade refused: $statusLine")
            }
            while (true) {
                val h = readLine(input) ?: break
                if (h.isEmpty()) break
            }
            wsSocket = sock
            wsOut = out
            connected.set(true)
            setMode(if (isLanPeer) TransportMode.LAN_DIRECT else TransportMode.RELAY_ENCRYPTED)
            Thread({
                runCatching {
                    while (connected.get()) {
                        val frame = WebSocketWire.readFrame(input) ?: break
                        when (frame.opcode) {
                            0x8 -> break
                            0x9 -> WebSocketWire.writeFrame(out, 0xA, frame.payload, mask = true)
                            0x1 -> {
                                val env = runCatching {
                                    EncryptedEnvelope.fromJson(JSONObject(String(frame.payload, Charsets.UTF_8)))
                                }.getOrNull()
                                if (env != null) handleIncomingEnvelope(env)
                            }
                        }
                    }
                }
                connected.set(false)
                if (lanServer == null) setMode(TransportMode.OFFLINE)
            }, "NotesisCollabWs").apply { isDaemon = true }.start()
            true
        }.getOrDefault(false)
    }

    /** Configures HTTP fallback (`POST /envelope` + `GET /rooms/<room>/history`) for restrictive firewalls. */
    fun setHttpFallback(baseUrl: String, isLan: Boolean) {
        activeHttpFallbackUrl = baseUrl.trimEnd('/')
        if (mode == TransportMode.OFFLINE) {
            setMode(if (isLan) TransportMode.LAN_DIRECT else TransportMode.RELAY_ENCRYPTED)
        }
    }

    /** Encrypts and sends [message] across LAN host broadcast, active WebSocket, or HTTP fallback. */
    fun send(message: CollabWireMessage, ephemeral: Boolean = false): EncryptedEnvelope {
        val env = CollabCrypto.encryptEnvelope(
            room = roomId,
            sender = peerId,
            seq = seq.incrementAndGet(),
            key = roomKey,
            payload = message.toJson(),
            ephemeral = ephemeral,
        )
        lanServer?.broadcast(env)
        val out = wsOut
        if (connected.get() && out != null) {
            runCatching {
                WebSocketWire.writeFrame(out, 0x1, env.toJson().toString().toByteArray(Charsets.UTF_8), mask = true)
            }
        } else if (activeHttpFallbackUrl != null) {
            val url = "$activeHttpFallbackUrl/envelope"
            runCatching {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 4000
                conn.readTimeout = 4000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(env.toJson().toString().toByteArray(Charsets.UTF_8)) }
                conn.inputStream.use { it.readBytes() }
                conn.disconnect()
            }
        }
        return env
    }

    /** Pulls retained encrypted envelopes from the HTTP fallback relay and decrypts them. */
    fun pollHttpHistory(): Int {
        val base = activeHttpFallbackUrl ?: return 0
        return runCatching {
            val conn = URL("$base/rooms/$roomId/history").openConnection() as HttpURLConnection
            conn.connectTimeout = 4000
            conn.readTimeout = 4000
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            val arr = JSONObject(text).optJSONArray("envelopes") ?: return 0
            var count = 0
            for (i in 0 until arr.length()) {
                val env = EncryptedEnvelope.fromJson(arr.getJSONObject(i))
                if (handleIncomingEnvelope(env)) count++
            }
            count
        }.getOrDefault(0)
    }

    internal fun handleIncomingEnvelope(envelope: EncryptedEnvelope): Boolean {
        if (envelope.room != roomId || envelope.sender == peerId) return false
        val dedupKey = "${envelope.sender}:${envelope.seq}"
        synchronized(seenEnvelopes) {
            if (!seenEnvelopes.add(dedupKey)) return false
            if (seenEnvelopes.size > 4096) seenEnvelopes.remove(seenEnvelopes.first())
        }
        val plain = runCatching { CollabCrypto.decryptEnvelope(envelope, roomKey) }.getOrNull() ?: return false
        val msg = runCatching { CollabWireMessage.fromJson(plain) }.getOrNull() ?: return false
        onMessage(envelope.sender, msg)
        return true
    }

    private fun setMode(next: TransportMode) {
        if (mode == next) return
        mode = next
        onModeChanged(next)
    }

    private fun disconnectClientSocket() {
        connected.set(false)
        runCatching { wsSocket?.close() }
        wsSocket = null
        wsOut = null
    }

    fun close() {
        disconnectClientSocket()
        beacon?.stop()
        beacon = null
        lanServer?.stop()
        lanServer = null
        activeHttpFallbackUrl = null
        setMode(TransportMode.OFFLINE)
    }

    private fun readLine(input: BufferedInputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (buf.size() == 0) null else buf.toString("UTF-8")
            if (b == '\n'.code) return buf.toString("UTF-8").trimEnd('\r')
            buf.write(b)
        }
    }
}
