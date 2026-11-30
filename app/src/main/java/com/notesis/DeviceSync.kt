package com.notesis

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Base64
import java.util.UUID

/*
 * Cross-device linking & Shared Workspace sync (Tablet <-> Phone <-> PC C++ <-> PC Web):
 * - Pairs devices via compact `notesis-link://...` invite codes or LAN discovery.
 * - Syncs Shared Notes and Shared Todos across all linked devices with HLC-based
 *   LWW CRDT over AES-256-GCM encrypted LAN direct or Relay transport.
 * - Keeps local offline changes in `<filesDir>/device-sync/workspace.json` and
 *   merges cleanly whenever devices reconnect.
 */

internal enum class DeviceKind(val label: String, val wire: String) {
    TABLET("Tablet", "tablet"),
    PHONE("Phone", "phone"),
    PC_CPP("PC App (C++)", "pc_cpp"),
    PC_WEB("PC Web App", "pc_web");

    companion object {
        fun fromWire(value: String?): DeviceKind =
            entries.firstOrNull { it.wire.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true) }
                ?: TABLET
    }
}

internal data class PairedDevice(
    val deviceId: String,
    val displayName: String,
    val kind: DeviceKind,
    val host: String = "",
    val port: Int = 0,
    val lastSeenMs: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("deviceId", deviceId)
        .put("displayName", displayName)
        .put("kind", kind.wire)
        .put("host", host)
        .put("port", port)
        .put("lastSeenMs", lastSeenMs)

    companion object {
        fun fromJson(json: JSONObject): PairedDevice = PairedDevice(
            deviceId = json.getString("deviceId"),
            displayName = json.optString("displayName", json.getString("deviceId")),
            kind = DeviceKind.fromWire(json.optString("kind")),
            host = json.optString("host"),
            port = json.optInt("port", 0),
            lastSeenMs = json.optLong("lastSeenMs", 0L),
        )
    }
}

/** Shareable device-link invite encoded as `notesis-link://<base64url-json>`. */
internal data class DevicePairingInvite(
    val roomId: String,
    val passphrase: String,
    val hostName: String,
    val hostKind: DeviceKind,
    val lanUrl: String = "",
    val relayUrl: String = "",
) {
    fun encode(): String {
        val json = JSONObject()
            .put("v", 1)
            .put("room", roomId)
            .put("pass", passphrase)
            .put("hostName", hostName)
            .put("hostKind", hostKind.wire)
            .put("lanUrl", lanUrl)
            .put("relayUrl", relayUrl)
            .toString()
        val b64 = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray(Charsets.UTF_8))
        return "$PREFIX$b64"
    }

    companion object {
        const val PREFIX = "notesis-link://"

        fun decode(code: String): DevicePairingInvite? {
            val trimmed = code.trim()
            if (!trimmed.startsWith(PREFIX)) return null
            return runCatching {
                val raw = String(Base64.getUrlDecoder().decode(trimmed.removePrefix(PREFIX)), Charsets.UTF_8)
                val json = JSONObject(raw)
                val room = json.getString("room").trim()
                val pass = json.getString("pass").trim()
                if (room.isEmpty() || pass.isEmpty()) return null
                DevicePairingInvite(
                    roomId = room,
                    passphrase = pass,
                    hostName = json.optString("hostName", "Device"),
                    hostKind = DeviceKind.fromWire(json.optString("hostKind")),
                    lanUrl = json.optString("lanUrl"),
                    relayUrl = json.optString("relayUrl"),
                )
            }.getOrNull()
        }
    }
}

/** One shared Todo item synchronized across Tablet, Phone, PC C++ App, and PC Web App. */
internal data class SharedTodoItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val done: Boolean = false,
    val assignee: String = "",
    val dueDate: String = "",
    val deleted: Boolean = false,
    val updatedAt: HlcTimestamp = HlcTimestamp(System.currentTimeMillis(), 0, "local"),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("text", text)
        .put("done", done)
        .put("assignee", assignee)
        .put("dueDate", dueDate)
        .put("deleted", deleted)
        .put("hlc", updatedAt.toJson())

    companion object {
        fun fromJson(json: JSONObject): SharedTodoItem = SharedTodoItem(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            text = json.optString("text"),
            done = json.optBoolean("done", false),
            assignee = json.optString("assignee"),
            dueDate = json.optString("dueDate"),
            deleted = json.optBoolean("deleted", false),
            updatedAt = json.optJSONObject("hlc")?.let(HlcTimestamp::fromJson)
                ?: HlcTimestamp(json.optLong("updatedAt", 0L), 0, "remote"),
        )
    }
}

/** One shared note synchronized across linked devices. */
internal data class SharedNoteItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val body: String = "",
    val tags: List<String> = emptyList(),
    val deleted: Boolean = false,
    val updatedAt: HlcTimestamp = HlcTimestamp(System.currentTimeMillis(), 0, "local"),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("title", title)
        .put("body", body)
        .put("tags", JSONArray(tags))
        .put("deleted", deleted)
        .put("hlc", updatedAt.toJson())

    companion object {
        fun fromJson(json: JSONObject): SharedNoteItem = SharedNoteItem(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            title = json.optString("title", "Untitled"),
            body = json.optString("body"),
            tags = json.optJSONArray("tags")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
            deleted = json.optBoolean("deleted", false),
            updatedAt = json.optJSONObject("hlc")?.let(HlcTimestamp::fromJson)
                ?: HlcTimestamp(json.optLong("updatedAt", 0L), 0, "remote"),
        )
    }
}

/**
 * HLC-ordered LWW CRDT store for Shared Notes & Shared Todos.
 * Wire JSON format matches both `pc/native-cpp` and `pc/webapp` byte-for-byte
 * so Tablet, Phone, PC C++ app, and PC Web App converge identically.
 */
internal class SharedWorkspaceStore(
    val actorId: String,
    private val file: File? = null,
    private val clock: HlcClock = HlcClock(actorId),
) {
    private val lock = Any()
    private val todos = LinkedHashMap<String, SharedTodoItem>()
    private val notes = LinkedHashMap<String, SharedNoteItem>()
    private var loaded = false

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val f = file ?: return
        if (!f.isFile) return
        runCatching {
            val root = JSONObject(f.readText())
            root.optJSONArray("todos")?.let { a ->
                for (i in 0 until a.length()) {
                    val item = SharedTodoItem.fromJson(a.getJSONObject(i))
                    todos[item.id] = item
                }
            }
            root.optJSONArray("notes")?.let { a ->
                for (i in 0 until a.length()) {
                    val item = SharedNoteItem.fromJson(a.getJSONObject(i))
                    notes[item.id] = item
                }
            }
        }
    }

    private fun persistLocked() {
        val f = file ?: return
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, "${f.name}.tmp")
        tmp.writeText(exportStateJsonLocked().toString())
        replaceFileAtomically(tmp, f)
    }

    private fun exportStateJsonLocked(): JSONObject = JSONObject()
        .put("todos", JSONArray(todos.values.map { it.toJson() }))
        .put("notes", JSONArray(notes.values.map { it.toJson() }))

    fun liveTodos(): List<SharedTodoItem> = synchronized(lock) {
        ensureLoaded()
        todos.values.filter { !it.deleted }.sortedWith(compareBy<SharedTodoItem> { it.done }.thenByDescending { it.updatedAt.wall })
    }

    fun liveNotes(): List<SharedNoteItem> = synchronized(lock) {
        ensureLoaded()
        notes.values.filter { !it.deleted }.sortedByDescending { it.updatedAt.wall }
    }

    fun addTodo(text: String, assignee: String = "", dueDate: String = "", nowMs: Long = System.currentTimeMillis()): SharedTodoItem =
        synchronized(lock) {
            ensureLoaded()
            val item = SharedTodoItem(
                text = text.trim(),
                assignee = assignee.trim(),
                dueDate = dueDate.trim(),
                updatedAt = clock.tick(nowMs),
            )
            todos[item.id] = item
            persistLocked()
            item
        }

    fun toggleTodo(id: String, nowMs: Long = System.currentTimeMillis()): SharedTodoItem? = synchronized(lock) {
        ensureLoaded()
        val cur = todos[id] ?: return@synchronized null
        val next = cur.copy(done = !cur.done, updatedAt = clock.tick(nowMs))
        todos[id] = next
        persistLocked()
        next
    }

    fun deleteTodo(id: String, nowMs: Long = System.currentTimeMillis()): SharedTodoItem? = synchronized(lock) {
        ensureLoaded()
        val cur = todos[id] ?: return@synchronized null
        val next = cur.copy(deleted = true, updatedAt = clock.tick(nowMs))
        todos[id] = next
        persistLocked()
        next
    }

    fun upsertSharedNote(
        id: String = UUID.randomUUID().toString(),
        title: String,
        body: String,
        tags: List<String> = emptyList(),
        nowMs: Long = System.currentTimeMillis(),
    ): SharedNoteItem = synchronized(lock) {
        ensureLoaded()
        val item = SharedNoteItem(
            id = id,
            title = title.trim().ifBlank { "Shared note" },
            body = body,
            tags = tags,
            deleted = false,
            updatedAt = clock.tick(nowMs),
        )
        notes[item.id] = item
        persistLocked()
        item
    }

    fun deleteSharedNote(id: String, nowMs: Long = System.currentTimeMillis()): SharedNoteItem? = synchronized(lock) {
        ensureLoaded()
        val cur = notes[id] ?: return@synchronized null
        val next = cur.copy(deleted = true, updatedAt = clock.tick(nowMs))
        notes[id] = next
        persistLocked()
        next
    }

    /** Commutative, idempotent LWW merge for a single remote Todo item. */
    fun mergeTodo(remote: SharedTodoItem, nowMs: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        ensureLoaded()
        clock.receive(remote.updatedAt, nowMs)
        val cur = todos[remote.id]
        if (cur != null && cur.updatedAt >= remote.updatedAt) return@synchronized false
        todos[remote.id] = remote
        persistLocked()
        true
    }

    /** Commutative, idempotent LWW merge for a single remote Shared Note. */
    fun mergeNote(remote: SharedNoteItem, nowMs: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        ensureLoaded()
        clock.receive(remote.updatedAt, nowMs)
        val cur = notes[remote.id]
        if (cur != null && cur.updatedAt >= remote.updatedAt) return@synchronized false
        notes[remote.id] = remote
        persistLocked()
        true
    }

    /** Merges a full state snapshot JSON (`{todos:[...], notes:[...]}`) from PC or Phone. */
    fun mergeStateJson(json: JSONObject, nowMs: Long = System.currentTimeMillis()): Int {
        var applied = 0
        json.optJSONArray("todos")?.let { arr ->
            for (i in 0 until arr.length()) {
                if (mergeTodo(SharedTodoItem.fromJson(arr.getJSONObject(i)), nowMs)) applied++
            }
        }
        json.optJSONArray("notes")?.let { arr ->
            for (i in 0 until arr.length()) {
                if (mergeNote(SharedNoteItem.fromJson(arr.getJSONObject(i)), nowMs)) applied++
            }
        }
        return applied
    }

    fun exportStateJson(): JSONObject = synchronized(lock) {
        ensureLoaded()
        exportStateJsonLocked()
    }
}

/**
 * App-wide singleton managing device linking across Tablet, Phone, PC C++ App,
 * and PC Web App so Shared Notes and Shared Todos stay synced everywhere.
 */
internal object DeviceSyncHub {
    const val WIRE_TYPE_SHARED_STATE = "shared_workspace_state"
    const val WIRE_TYPE_SHARED_TODO = "shared_todo"
    const val WIRE_TYPE_SHARED_NOTE = "shared_note"
    const val WIRE_TYPE_DEVICE_HELLO = "device_hello"

    private var initialized = false
    private var syncDir: File? = null
    private var transport: CollabTransportClient? = null
    private var store: SharedWorkspaceStore? = null

    var deviceId by mutableStateOf("dev-${UUID.randomUUID().toString().take(8)}")
        private set
    var displayName by mutableStateOf("Notesis Device")
    var deviceKind by mutableStateOf(DeviceKind.TABLET)
        private set
    var roomId by mutableStateOf("notesis-home")
    var passphrase by mutableStateOf("")
    var mode by mutableStateOf(TransportMode.OFFLINE)
        private set
    var hostedPort by mutableIntStateOf(0)
        private set
    var pairedDevices by mutableStateOf<List<PairedDevice>>(emptyList())
        private set
    var version by mutableIntStateOf(0)
        private set

    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val app = context.applicationContext
        val prefs = app.getSharedPreferences("device_sync", Context.MODE_PRIVATE)
        deviceId = prefs.getString("deviceId", null) ?: "dev-${UUID.randomUUID().toString().take(8)}".also {
            prefs.edit().putString("deviceId", it).apply()
        }
        val cfg = app.resources.configuration
        deviceKind = if (cfg.smallestScreenWidthDp < 600) DeviceKind.PHONE else DeviceKind.TABLET
        displayName = prefs.getString("displayName", null) ?: "${android.os.Build.MODEL} (${deviceKind.label})"
        roomId = prefs.getString("roomId", null) ?: "notesis-home"
        passphrase = prefs.getString("passphrase", null) ?: CollabCrypto.generatePassphrase().also {
            prefs.edit().putString("passphrase", it).apply()
        }
        val dir = File(app.filesDir, "device-sync").apply { mkdirs() }
        syncDir = dir
        store = SharedWorkspaceStore(deviceId, File(dir, "workspace.json"))
        loadPairedDevices()
        version++
    }

    fun workspace(context: Context): SharedWorkspaceStore {
        init(context)
        return checkNotNull(store)
    }

    fun saveSettings(context: Context, name: String, room: String, pass: String) {
        init(context)
        displayName = name.trim().ifBlank { displayName }
        roomId = room.trim().ifBlank { roomId }
        passphrase = pass.trim().ifBlank { passphrase }
        context.applicationContext.getSharedPreferences("device_sync", Context.MODE_PRIVATE).edit()
            .putString("displayName", displayName)
            .putString("roomId", roomId)
            .putString("passphrase", passphrase)
            .apply()
        version++
    }

    fun currentInvite(relayUrl: String = ""): DevicePairingInvite {
        val hostIp = deviceAddresses().firstOrNull().orEmpty()
        val lanUrl = if (hostIp.isNotEmpty() && hostedPort > 0) "ws://$hostIp:$hostedPort/ws" else ""
        return DevicePairingInvite(
            roomId = roomId,
            passphrase = passphrase,
            hostName = displayName,
            hostKind = deviceKind,
            lanUrl = lanUrl,
            relayUrl = relayUrl,
        )
    }

    fun startLanHost(context: Context, port: Int = 47892): Int {
        init(context)
        disconnect()
        val key = CollabCrypto.deriveRoomKey(roomId, passphrase)
        val client = CollabTransportClient(
            roomId = roomId,
            peerId = deviceId,
            roomKey = key,
            onMessage = { _, msg -> handleWire(msg) },
            onModeChanged = { m -> mode = m; version++ },
        )
        val bound = runCatching { client.hostLan(displayName, preferredPort = port, enableBeacon = true) }
            .getOrElse { client.hostLan(displayName, preferredPort = 0, enableBeacon = true) }
        transport = client
        hostedPort = bound
        mode = client.mode
        broadcastHelloAndState()
        version++
        return bound
    }

    fun connectByUrl(context: Context, endpointUrl: String, isLan: Boolean): Boolean {
        init(context)
        disconnect()
        val key = CollabCrypto.deriveRoomKey(roomId, passphrase)
        val client = CollabTransportClient(
            roomId = roomId,
            peerId = deviceId,
            roomKey = key,
            onMessage = { _, msg -> handleWire(msg) },
            onModeChanged = { m -> mode = m; version++ },
        )
        val ok = client.connectWebSocket(endpointUrl, isLanPeer = isLan)
        if (ok) {
            transport = client
            mode = client.mode
            broadcastHelloAndState()
        } else {
            client.close()
        }
        version++
        return ok
    }

    fun joinWithInviteCode(context: Context, code: String): Boolean {
        val invite = DevicePairingInvite.decode(code) ?: return false
        saveSettings(context, displayName, invite.roomId, invite.passphrase)
        val endpoint = invite.lanUrl.ifBlank { invite.relayUrl }
        if (endpoint.isBlank()) return true
        val isLan = invite.lanUrl.isNotBlank()
        return connectByUrl(context, endpoint, isLan)
    }

    fun disconnect() {
        transport?.close()
        transport = null
        hostedPort = 0
        mode = TransportMode.OFFLINE
        version++
    }

    fun addSharedTodo(context: Context, text: String, assignee: String = ""): SharedTodoItem {
        val item = workspace(context).addTodo(text, assignee)
        transport?.send(CollabWireMessage(WIRE_TYPE_SHARED_TODO, payload = item.toJson()))
        version++
        return item
    }

    fun toggleSharedTodo(context: Context, id: String) {
        val item = workspace(context).toggleTodo(id) ?: return
        transport?.send(CollabWireMessage(WIRE_TYPE_SHARED_TODO, payload = item.toJson()))
        version++
    }

    fun deleteSharedTodo(context: Context, id: String) {
        val item = workspace(context).deleteTodo(id) ?: return
        transport?.send(CollabWireMessage(WIRE_TYPE_SHARED_TODO, payload = item.toJson()))
        version++
    }

    fun upsertSharedNote(context: Context, title: String, body: String, id: String = UUID.randomUUID().toString()): SharedNoteItem {
        val item = workspace(context).upsertSharedNote(id, title, body)
        transport?.send(CollabWireMessage(WIRE_TYPE_SHARED_NOTE, payload = item.toJson()))
        version++
        return item
    }

    private fun broadcastHelloAndState() {
        val t = transport ?: return
        t.send(
            CollabWireMessage(
                WIRE_TYPE_DEVICE_HELLO,
                payload = PairedDevice(deviceId, displayName, deviceKind, deviceAddresses().firstOrNull().orEmpty(), hostedPort).toJson(),
            ),
        )
        store?.let { s ->
            t.send(CollabWireMessage(WIRE_TYPE_SHARED_STATE, payload = s.exportStateJson()))
        }
    }

    private fun handleWire(msg: CollabWireMessage) {
        when (msg.type) {
            WIRE_TYPE_DEVICE_HELLO -> {
                runCatching { PairedDevice.fromJson(msg.payload) }.getOrNull()?.let { peer ->
                    if (peer.deviceId != deviceId) {
                        val next = pairedDevices.filterNot { it.deviceId == peer.deviceId } + peer
                        pairedDevices = next
                        savePairedDevices(next)
                        store?.let { s ->
                            transport?.send(CollabWireMessage(WIRE_TYPE_SHARED_STATE, payload = s.exportStateJson()))
                        }
                        version++
                    }
                }
            }
            WIRE_TYPE_SHARED_STATE -> {
                if ((store?.mergeStateJson(msg.payload) ?: 0) > 0) version++
            }
            WIRE_TYPE_SHARED_TODO -> {
                runCatching { SharedTodoItem.fromJson(msg.payload) }.getOrNull()?.let { item ->
                    if (store?.mergeTodo(item) == true) version++
                }
            }
            WIRE_TYPE_SHARED_NOTE -> {
                runCatching { SharedNoteItem.fromJson(msg.payload) }.getOrNull()?.let { item ->
                    if (store?.mergeNote(item) == true) version++
                }
            }
        }
    }

    private fun loadPairedDevices() {
        val f = syncDir?.let { File(it, "paired-devices.json") } ?: return
        if (!f.isFile) return
        pairedDevices = runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { PairedDevice.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    private fun savePairedDevices(list: List<PairedDevice>) {
        val dir = syncDir ?: return
        val tmp = File(dir, "paired-devices.json.tmp")
        tmp.writeText(JSONArray(list.map { it.toJson() }).toString())
        replaceFileAtomically(tmp, File(dir, "paired-devices.json"))
    }
}

/** Interactive Device Link + Shared Notes + Shared Todo panel usable on Tablet & Phone. */
@Composable
internal fun DeviceSyncSheet(
    initialTab: Int = 0,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    DeviceSyncHub.init(context)
    AppExperience.init(context)
    DeviceSyncHub.version
    val easyMode = AppExperience.isEasy
    val state = rememberToolPanelState()
    val close = { state.close(onDismiss) }
    var tab by remember(initialTab) { mutableIntStateOf(initialTab) }

    var room by remember { mutableStateOf(DeviceSyncHub.roomId) }
    var pass by remember { mutableStateOf(DeviceSyncHub.passphrase) }
    var endpoint by remember { mutableStateOf("ws://192.168.0.10:47892/ws") }
    var inviteInput by remember { mutableStateOf("") }
    var todoDraft by remember { mutableStateOf("") }
    var noteTitle by remember { mutableStateOf("") }
    var noteBody by remember { mutableStateOf("") }

    ToolPanel(
        title = "Device sync",
        state = state,
        onOutside = close,
        maxWidth = 600.dp,
        actions = { IconButton(onClick = close) { Icon(Reicons.Close, contentDescription = "Close") } },
    ) {
        SegmentedControl(listOf("Devices", "Shared Todo", "Shared Notes"), tab, { tab = it }, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Ui.Space.s))

        when (tab) {
            0 -> {
                val copyInvite = {
                    if (DeviceSyncHub.passphrase.isBlank()) {
                        val autoPass = UUID.randomUUID().toString().take(8)
                        pass = autoPass
                        DeviceSyncHub.saveSettings(context, DeviceSyncHub.displayName, room.ifBlank { "notesis-home" }, autoPass)
                    }
                    val code = DeviceSyncHub.currentInvite().encode()
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Notesis invite code", code))
                    KToast.makeText(context, "Invite code copied", android.widget.Toast.LENGTH_SHORT).show()
                }

                if (easyMode) {
                    PanelSectionHeader("1. Share from this device")
                    Text(
                        if (DeviceSyncHub.mode == TransportMode.OFFLINE)
                            "Turn on sharing, then copy the invite code to connect your PC or phone on the same Wi-Fi."
                        else "Sharing is on. Copy the invite code and paste it on your other device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                        if (DeviceSyncHub.mode == TransportMode.OFFLINE) {
                            Button(
                                onClick = {
                                    val safeRoom = room.ifBlank { "notesis-home" }
                                    val safePass = pass.ifBlank { UUID.randomUUID().toString().take(8) }
                                    room = safeRoom; pass = safePass
                                    DeviceSyncHub.saveSettings(context, DeviceSyncHub.displayName, safeRoom, safePass)
                                    DeviceSyncHub.startLanHost(context)
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text("Turn on sharing") }
                        } else {
                            OutlinedButton(
                                onClick = { DeviceSyncHub.disconnect() },
                                modifier = Modifier.weight(1f),
                            ) { Text("Stop sharing") }
                        }
                        OutlinedButton(onClick = copyInvite, modifier = Modifier.weight(1f)) {
                            Text("Copy invite code")
                        }
                    }

                    Spacer(Modifier.height(Ui.Space.xs))
                    PanelSectionHeader("2. Connect to another device")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(inviteInput, { inviteInput = it }, label = { Text("Paste invite code") }, singleLine = true, modifier = Modifier.weight(1f))
                        Button(enabled = inviteInput.isNotBlank(), onClick = {
                            val ok = DeviceSyncHub.joinWithInviteCode(context, inviteInput)
                            KToast.makeText(context, if (ok) "Connected to device" else "Invalid invite code", android.widget.Toast.LENGTH_SHORT).show()
                            if (ok) { room = DeviceSyncHub.roomId; pass = DeviceSyncHub.passphrase; inviteInput = "" }
                        }) { Text("Connect") }
                    }
                } else {
                    PanelSectionHeader("This device")
                    Text(
                        "${DeviceSyncHub.displayName} · ${when (DeviceSyncHub.mode) {
                            TransportMode.OFFLINE -> "Offline"
                            TransportMode.LAN_DIRECT -> "Wi-Fi P2P (port ${DeviceSyncHub.hostedPort})"
                            TransportMode.RELAY_ENCRYPTED -> "Encrypted relay"
                        }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                        OutlinedTextField(room, { room = it }, label = { Text("Room ID") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(pass, { pass = it }, label = { Text("Passphrase") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs)) {
                        Button(onClick = {
                            DeviceSyncHub.saveSettings(context, DeviceSyncHub.displayName, room, pass)
                            DeviceSyncHub.startLanHost(context)
                        }) { Text("Start Wi-Fi hub") }
                        OutlinedButton(onClick = {
                            DeviceSyncHub.saveSettings(context, DeviceSyncHub.displayName, room, pass)
                            val ok = DeviceSyncHub.connectByUrl(context, endpoint, isLan = endpoint.contains("192.168.") || endpoint.contains("127.0.0.1"))
                            KToast.makeText(context, if (ok) "Connected to device" else "Connection failed", android.widget.Toast.LENGTH_SHORT).show()
                        }) { Text("Connect PC / Phone") }
                        OutlinedButton(onClick = copyInvite) { Text("Copy invite code") }
                        if (DeviceSyncHub.mode != TransportMode.OFFLINE) {
                            TextButton(onClick = { DeviceSyncHub.disconnect() }) { Text("Disconnect") }
                        }
                    }
                    OutlinedTextField(endpoint, { endpoint = it }, label = { Text("PC or Phone WebSocket URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                    PanelSectionHeader("Pairing code")
                    val myCode = DeviceSyncHub.currentInvite().encode()
                    Text(AnnotatedString(myCode.take(54) + "…"), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(inviteInput, { inviteInput = it }, label = { Text("Paste pairing code") }, singleLine = true, modifier = Modifier.weight(1f))
                        Button(enabled = inviteInput.isNotBlank(), onClick = {
                            val ok = DeviceSyncHub.joinWithInviteCode(context, inviteInput)
                            KToast.makeText(context, if (ok) "Paired with device" else "Invalid pairing code", android.widget.Toast.LENGTH_SHORT).show()
                            if (ok) { room = DeviceSyncHub.roomId; pass = DeviceSyncHub.passphrase; inviteInput = "" }
                        }) { Text("Link") }
                    }
                }

                PanelSectionHeader("Linked devices (${DeviceSyncHub.pairedDevices.size})")
                if (DeviceSyncHub.pairedDevices.isEmpty()) {
                    Text("No other devices linked yet. Open Notesis on PC or Phone and join the same room.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    for (dev in DeviceSyncHub.pairedDevices) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(Color(0xFF16A34A)))
                            Spacer(Modifier.width(8.dp))
                            Text("${dev.displayName} · ${dev.kind.label}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            1 -> {
                PanelSectionHeader("Shared Todo across devices")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Ui.Space.xs), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(todoDraft, { todoDraft = it }, label = { Text("New shared task") }, singleLine = true, modifier = Modifier.weight(1f))
                    Button(enabled = todoDraft.isNotBlank(), onClick = {
                        DeviceSyncHub.addSharedTodo(context, todoDraft, DeviceSyncHub.displayName)
                        todoDraft = ""
                    }) { Text("Add") }
                }
                val items = DeviceSyncHub.workspace(context).liveTodos()
                if (items.isEmpty()) {
                    Text("No shared tasks yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    for (item in items) {
                        Row(Modifier.fillMaxWidth().clickable { DeviceSyncHub.toggleSharedTodo(context, item.id) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = item.done, onCheckedChange = { DeviceSyncHub.toggleSharedTodo(context, item.id) })
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.text,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        textDecoration = if (item.done) TextDecoration.LineThrough else TextDecoration.None,
                                    ),
                                )
                                if (item.assignee.isNotBlank()) {
                                    Text(item.assignee, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            TextButton(onClick = { DeviceSyncHub.deleteSharedTodo(context, item.id) }) { Text("Delete") }
                        }
                        HorizontalDivider()
                    }
                }
            }
            else -> {
                PanelSectionHeader("Shared Notes across devices")
                OutlinedTextField(noteTitle, { noteTitle = it }, label = { Text("Shared note title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(noteBody, { noteBody = it }, label = { Text("Content") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                Button(enabled = noteTitle.isNotBlank(), onClick = {
                    DeviceSyncHub.upsertSharedNote(context, noteTitle, noteBody)
                    noteTitle = ""; noteBody = ""
                }) { Text("Create shared note") }
                Spacer(Modifier.height(Ui.Space.xs))
                val notes = DeviceSyncHub.workspace(context).liveNotes()
                for (n in notes) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(n.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (n.body.isNotBlank()) {
                            Text(n.body, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
