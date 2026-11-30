package com.notesis

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/*
 * Hybrid Logical Clock (HLC) + Operation-based LWW/Tombstone CRDT matching
 * tools/pc-client/crdt.mjs so multiple Android tablets and PC clients can edit
 * the same note simultaneously — online or offline — and converge identically
 * with zero conflicts regardless of delivery order or duplicates.
 */

/** Monotonic Hybrid Logical Clock timestamp with deterministic total ordering. */
internal data class HlcTimestamp(
    val wall: Long,
    val counter: Int,
    val actor: String,
) : Comparable<HlcTimestamp> {
    override fun compareTo(other: HlcTimestamp): Int {
        val w = wall.compareTo(other.wall)
        if (w != 0) return w
        val c = counter.compareTo(other.counter)
        if (c != 0) return c
        return actor.compareTo(other.actor)
    }

    fun wireId(): String = "$wall:$counter:$actor"

    fun toJson(): JSONObject = JSONObject()
        .put("wall", wall)
        .put("counter", counter)
        .put("actor", actor)

    companion object {
        fun fromJson(json: JSONObject): HlcTimestamp = HlcTimestamp(
            wall = json.getLong("wall"),
            counter = json.getInt("counter"),
            actor = json.getString("actor"),
        )
    }
}

/** Local HLC clock generator; thread-safe. */
internal class HlcClock(val actor: String) {
    private var wall: Long = 0L
    private var counter: Int = 0

    @Synchronized
    fun tick(nowMs: Long = System.currentTimeMillis()): HlcTimestamp {
        if (nowMs > wall) {
            wall = nowMs
            counter = 0
        } else {
            counter += 1
        }
        return HlcTimestamp(wall, counter, actor)
    }

    @Synchronized
    fun receive(remote: HlcTimestamp, nowMs: Long = System.currentTimeMillis()): HlcTimestamp {
        val maxWall = maxOf(nowMs, wall, remote.wall)
        when {
            maxWall == wall && maxWall == remote.wall -> counter = maxOf(counter, remote.counter) + 1
            maxWall == wall -> counter += 1
            maxWall == remote.wall -> {
                wall = remote.wall
                counter = remote.counter + 1
            }
            else -> {
                wall = maxWall
                counter = 0
            }
        }
        return HlcTimestamp(wall, counter, actor)
    }
}

/** Operation types shared across Android and PC clients. */
internal enum class CrdtOpKind(val wire: String) {
    ADD("add"),
    UPDATE("update"),
    MOVE("move"),
    DELETE("delete"),
    TABLE_CELL("table_cell");

    companion object {
        fun fromWire(value: String): CrdtOpKind =
            entries.firstOrNull { it.wire == value || it.name.equals(value, ignoreCase = true) }
                ?: UPDATE
    }
}

/** One atomic, idempotent, commutative CRDT operation. */
internal data class CrdtOp(
    val id: String,
    val hlc: HlcTimestamp,
    val kind: CrdtOpKind,
    val objectId: String,
    val pageId: String,
    val objType: String? = null,
    val payload: JSONObject = JSONObject(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("hlc", hlc.toJson())
        .put("kind", kind.wire)
        .put("objectId", objectId)
        .put("pageId", pageId)
        .apply {
            if (objType != null) put("objType", objType) else put("objType", JSONObject.NULL)
            put("payload", JSONObject(payload.toString()))
        }

    companion object {
        fun fromJson(json: JSONObject): CrdtOp = CrdtOp(
            id = json.getString("id"),
            hlc = HlcTimestamp.fromJson(json.getJSONObject("hlc")),
            kind = CrdtOpKind.fromWire(json.getString("kind")),
            objectId = json.getString("objectId"),
            pageId = json.optString("pageId", "page-1"),
            objType = if (json.isNull("objType")) null else json.optString("objType").takeIf { it.isNotBlank() },
            payload = json.optJSONObject("payload")?.let { JSONObject(it.toString()) } ?: JSONObject(),
        )
    }
}

/** Materialized CRDT state of one object, with per-field & per-cell LWW clocks. */
internal class CrdtObjectState(
    val id: String,
    var pageId: String,
    var type: String,
    val createdAt: HlcTimestamp,
) {
    var deleted: Boolean = false
    var deletedAt: HlcTimestamp? = null
    var x: Float = 80f
    var y: Float = 80f
    var width: Float = 360f
    var height: Float = 180f
    var rotation: Float = 0f
    var transformClock: HlcTimestamp? = null

    val fields: MutableMap<String, Any?> = LinkedHashMap()
    val fieldClocks: MutableMap<String, HlcTimestamp> = HashMap()
    val cells: MutableMap<String, String> = LinkedHashMap()
    val cellClocks: MutableMap<String, HlcTimestamp> = HashMap()

    fun toRecord(): NoteObjectRecord {
        val data = JSONObject()
        for ((k, v) in fields) data.put(k, v ?: JSONObject.NULL)
        if (cells.isNotEmpty()) {
            val cObj = JSONObject()
            for ((ck, cv) in cells) cObj.put(ck, cv)
            data.put("cells", cObj)
        }
        return NoteObjectRecord(
            id = id,
            pageId = pageId,
            kind = NoteObjectKind.fromWire(type),
            x = x,
            y = y,
            width = width,
            height = height,
            rotation = rotation,
            deleted = deleted,
            updatedAt = latestTimestamp()?.wall ?: createdAt.wall,
            actorId = latestTimestamp()?.actor ?: createdAt.actor,
            data = data,
        )
    }

    fun latestTimestamp(): HlcTimestamp? {
        var best: HlcTimestamp? = createdAt
        fun take(t: HlcTimestamp?) { if (t != null && (best == null || t > best!!)) best = t }
        take(deletedAt)
        take(transformClock)
        for (t in fieldClocks.values) take(t)
        for (t in cellClocks.values) take(t)
        return best
    }
}

/**
 * Replicated CRDT document for a single note.
 * - Commutative: applying ops [A, B] yields the exact same state as [B, A].
 * - Idempotent: applying the same op twice is a no-op.
 * - Offline-first: local edits are appended to [offlineQueue] and persisted to
 *   `collab-ops.jsonl`; when peers reconnect, `opsSince` and `drainOfflineQueue`
 *   reconcile every offline change cleanly.
 */
internal class NoteCrdtDocument(
    val noteId: String,
    val actorId: String,
    private val clock: HlcClock = HlcClock(actorId),
) {
    private val lock = Any()
    private val objects = LinkedHashMap<String, CrdtObjectState>()
    private val seenOps = LinkedHashMap<String, CrdtOp>()
    private val offlineQueue = ArrayList<CrdtOp>()

    /** Optional permission gate enforced before applying remote or local ops. */
    @Volatile var permissionCheck: ((CrdtOp, CrdtObjectState?) -> Boolean)? = null

    fun createOp(
        kind: CrdtOpKind,
        objectId: String,
        pageId: String,
        payload: JSONObject = JSONObject(),
        objType: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): CrdtOp = synchronized(lock) {
        val hlc = clock.tick(nowMs)
        val op = CrdtOp(
            id = hlc.wireId(),
            hlc = hlc,
            kind = kind,
            objectId = objectId,
            pageId = pageId,
            objType = objType,
            payload = JSONObject(payload.toString()),
        )
        if (applyOpLocked(op, nowMs)) {
            offlineQueue += op
        }
        op
    }

    fun applyOp(op: CrdtOp, nowMs: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        applyOpLocked(op, nowMs)
    }

    fun mergeOps(ops: Iterable<CrdtOp>, nowMs: Long = System.currentTimeMillis()): Int = synchronized(lock) {
        var applied = 0
        for (op in ops) {
            if (applyOpLocked(op, nowMs)) applied++
        }
        applied
    }

    private fun applyOpLocked(op: CrdtOp, nowMs: Long): Boolean {
        if (op.id.isBlank() || seenOps.containsKey(op.id)) return false
        val existing = objects[op.objectId]
        val gate = permissionCheck
        if (gate != null && !gate(op, existing)) return false

        seenOps[op.id] = op
        clock.receive(op.hlc, nowMs)

        val obj = existing ?: CrdtObjectState(
            id = op.objectId,
            pageId = op.pageId.ifBlank { "page-1" },
            type = op.objType ?: "text",
            createdAt = op.hlc,
        ).also { objects[op.objectId] = it }

        when (op.kind) {
            CrdtOpKind.ADD -> {
                if (!op.objType.isNullOrBlank()) obj.type = op.objType
                if (op.pageId.isNotBlank()) obj.pageId = op.pageId
                var touchedTransform = false
                val keys = op.payload.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = op.payload.opt(k)
                    when {
                        k == "x" || k == "y" || k == "width" || k == "height" || k == "rotation" -> {
                            if (obj.transformClock == null || op.hlc > obj.transformClock!!) {
                                applyTransformField(obj, k, v)
                                touchedTransform = true
                            }
                        }
                        k == "cells" && v is JSONObject -> {
                            val cKeys = v.keys()
                            while (cKeys.hasNext()) {
                                val ck = cKeys.next()
                                val prev = obj.cellClocks[ck]
                                if (prev == null || op.hlc > prev) {
                                    obj.cells[ck] = v.optString(ck)
                                    obj.cellClocks[ck] = op.hlc
                                }
                            }
                        }
                        else -> {
                            val prev = obj.fieldClocks[k]
                            if (prev == null || op.hlc > prev) {
                                obj.fields[k] = unwrapJsonValue(v)
                                obj.fieldClocks[k] = op.hlc
                            }
                        }
                    }
                }
                if (touchedTransform && (obj.transformClock == null || op.hlc > obj.transformClock!!)) {
                    obj.transformClock = op.hlc
                }
                val delAt = obj.deletedAt
                if (delAt != null && op.hlc > delAt) {
                    obj.deleted = false
                }
            }
            CrdtOpKind.UPDATE -> {
                val keys = op.payload.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = op.payload.opt(k)
                    val prev = obj.fieldClocks[k]
                    if (prev == null || op.hlc > prev) {
                        obj.fields[k] = unwrapJsonValue(v)
                        obj.fieldClocks[k] = op.hlc
                    }
                }
            }
            CrdtOpKind.MOVE -> {
                if (obj.transformClock == null || op.hlc > obj.transformClock!!) {
                    val keys = op.payload.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        applyTransformField(obj, k, op.payload.opt(k))
                    }
                    obj.transformClock = op.hlc
                    if (op.pageId.isNotBlank()) obj.pageId = op.pageId
                }
            }
            CrdtOpKind.TABLE_CELL -> {
                val row = op.payload.optInt("row", 0)
                val col = op.payload.optInt("col", 0)
                val ck = "$row,$col"
                val prev = obj.cellClocks[ck]
                if (prev == null || op.hlc > prev) {
                    obj.cells[ck] = op.payload.optString("value")
                    obj.cellClocks[ck] = op.hlc
                }
            }
            CrdtOpKind.DELETE -> {
                val delAt = obj.deletedAt
                if (delAt == null || op.hlc > delAt) {
                    obj.deleted = true
                    obj.deletedAt = op.hlc
                }
            }
        }
        return true
    }

    private fun applyTransformField(obj: CrdtObjectState, key: String, raw: Any?) {
        val num = (raw as? Number)?.toFloat() ?: return
        if (!num.isFinite()) return
        when (key) {
            "x" -> obj.x = num
            "y" -> obj.y = num
            "width" -> obj.width = num
            "height" -> obj.height = num
            "rotation" -> obj.rotation = num
        }
    }

    private fun unwrapJsonValue(raw: Any?): Any? = if (raw == null || raw === JSONObject.NULL) null else raw

    fun getObject(objectId: String): CrdtObjectState? = synchronized(lock) { objects[objectId] }

    fun liveObjects(): List<NoteObjectRecord> = synchronized(lock) {
        objects.values.filter { !it.deleted }.map { it.toRecord() }
    }

    fun allOps(): List<CrdtOp> = synchronized(lock) { seenOps.values.toList() }

    fun knownOpIds(): Set<String> = synchronized(lock) { seenOps.keys.toSet() }

    /** Returns every op this document knows that [remoteKnownIds] does not have yet. */
    fun opsMissingFrom(remoteKnownIds: Set<String>): List<CrdtOp> = synchronized(lock) {
        seenOps.values.filter { it.id !in remoteKnownIds }
    }

    fun drainOfflineQueue(): List<CrdtOp> = synchronized(lock) {
        val copy = offlineQueue.toList()
        offlineQueue.clear()
        copy
    }

    fun pendingOfflineCount(): Int = synchronized(lock) { offlineQueue.size }

    /** Saves the operation log as JSON Lines (`<noteDir>/collab-ops.jsonl`) for offline durability. */
    fun saveLog(file: File) = synchronized(lock) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.bufferedWriter().use { out ->
            for (op in seenOps.values) {
                out.write(op.toJson().toString())
                out.newLine()
            }
        }
        replaceFileAtomically(tmp, file)
    }

    /** Loads and merges an existing JSONL op log. */
    fun loadLog(file: File): Int {
        if (!file.isFile) return 0
        val ops = ArrayList<CrdtOp>()
        runCatching {
            file.forEachLine { line ->
                val trimmed = line.trim()
                if (trimmed.isNotEmpty()) {
                    runCatching { CrdtOp.fromJson(JSONObject(trimmed)) }.getOrNull()?.let { ops += it }
                }
            }
        }
        return mergeOps(ops)
    }

    fun toSyncPayload(knownByPeer: Set<String> = emptySet()): JSONObject {
        val arr = JSONArray()
        for (op in opsMissingFrom(knownByPeer)) arr.put(op.toJson())
        return JSONObject().put("noteId", noteId).put("ops", arr)
    }
}
