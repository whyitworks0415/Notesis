package com.notesis

import androidx.ink.strokes.Stroke
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Collections
import java.util.UUID
import java.util.WeakHashMap

/*
 * First-class addressable objects on a note page: every stroke, text box,
 * picture, structured table, code block, diagram, planning widget, design
 * vector shape, dimension callout, defect pin, comment pin and voice memo
 * carries a stable UUID so each can be added, updated, moved, deleted,
 * synced by CRDT, diffed across branches and attributed with provenance
 * independently of every other object on the page.
 */

/**
 * Stable unique IDs for immutable [Stroke] instances. Stored weakly by object
 * identity beside each stroke (exactly like [StrokeTags] and [StrokeLayers])
 * so the pen path never allocates wrapper objects per stroke, while every
 * committed stroke keeps the same UUID across moves, re-meshing and disk saves.
 */
internal object StrokeIds {
    private val ids = Collections.synchronizedMap(WeakHashMap<Stroke, String>())

    /** Returns the stroke's persistent UUID, assigning one lazily if needed. */
    fun of(stroke: Stroke): String = synchronized(ids) {
        ids[stroke] ?: UUID.randomUUID().toString().also { ids[stroke] = it }
    }

    /** Returns the already-assigned ID without allocating a new one. */
    fun peek(stroke: Stroke): String? = synchronized(ids) { ids[stroke] }

    /** Binds an explicit UUID (used when loading from disk or applying a remote CRDT stroke). */
    fun bind(stroke: Stroke, id: String) {
        if (id.isNotBlank()) synchronized(ids) { ids[stroke] = id }
    }

    /** Carries identity across move/transform/re-mesh rebuilds; called from [StrokeTags.carry]. */
    fun carry(from: Stroke, to: Stroke) {
        if (from === to) return
        synchronized(ids) {
            val existing = ids[from] ?: UUID.randomUUID().toString().also { ids[from] = it }
            ids[to] = existing
        }
    }

    /** Saves stroke IDs in page-stroke index order to a backward-compatible sidecar file. */
    fun savePage(file: File, strokes: List<Stroke>) {
        val arr = JSONArray()
        for (s in strokes) arr.put(of(s))
        val tmp = File(file.parentFile, "${file.name}.tmp")
        runCatching {
            file.parentFile?.mkdirs()
            tmp.writeText(arr.toString())
            replaceFileAtomically(tmp, file)
        }
    }

    /** Restores saved stroke IDs onto [strokes], generating fresh UUIDs for legacy files. */
    fun loadPage(file: File, strokes: List<Stroke>) {
        val saved = runCatching {
            if (!file.isFile) return@runCatching emptyList<String>()
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { arr.optString(it) }
        }.getOrDefault(emptyList())
        for (i in strokes.indices) {
            val id = saved.getOrNull(i)?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            bind(strokes[i], id)
        }
    }
}

/** What kind of object sits at an ID in [NoteObjectStore]. */
internal enum class NoteObjectKind(val wire: String) {
    STROKE("stroke"),
    TEXT_BOX("text"),
    IMAGE("image"),
    TABLE("table"),
    CODE_BLOCK("code"),
    DIAGRAM("diagram"),
    GITHUB_CARD("github_card"),
    KANBAN("kanban"),
    TIMELINE("timeline"),
    MIND_MAP("mind_map"),
    STICKY_NOTE("sticky"),
    VECTOR_SHAPE("vector_shape"),
    ARTBOARD("artboard"),
    SYMBOL_INSTANCE("symbol_instance"),
    DIMENSION("dimension"),
    DEFECT_PIN("defect_pin"),
    COMMENT_PIN("comment_pin"),
    VOICE_MEMO("voice_memo");

    companion object {
        fun fromWire(value: String?): NoteObjectKind =
            entries.firstOrNull { it.wire.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true) }
                ?: TEXT_BOX
    }
}

/**
 * First-class structured editable table on a page. Each cell is addressable by
 * (row, col) so tablet and PC users can concurrently edit different cells
 * without overwriting the whole table.
 */
internal data class NoteTableObject(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val x: Float = 80f,
    val y: Float = 80f,
    val width: Float = 520f,
    val height: Float = 240f,
    val rows: Int = 3,
    val cols: Int = 3,
    val hasHeaderRow: Boolean = true,
    /** Keyed as "$row,$col" -> text content. */
    val cells: Map<String, String> = emptyMap(),
    /** Optional per-column relative weights (sum normalized at draw time). */
    val columnWeights: List<Float> = emptyList(),
    /** Optional per-column alignment: "left", "center", "right". */
    val columnAlign: List<String> = emptyList(),
    val borderColor: Int = 0xFF94A3B8.toInt(),
    val headerFillColor: Int = 0xFFE2E8F0.toInt(),
) {
    fun cell(row: Int, col: Int): String = cells["$row,$col"].orEmpty()

    fun withCell(row: Int, col: Int, value: String): NoteTableObject =
        copy(
            rows = maxOf(rows, row + 1),
            cols = maxOf(cols, col + 1),
            cells = cells + ("$row,$col" to value),
        )

    fun addRow(): NoteTableObject = copy(rows = rows + 1, height = height + 44f)
    fun addCol(): NoteTableObject = copy(cols = cols + 1, width = width + 120f)

    fun removeRow(index: Int): NoteTableObject {
        if (rows <= 1 || index !in 0 until rows) return this
        val next = LinkedHashMap<String, String>()
        for ((key, value) in cells) {
            val parts = key.split(',')
            val r = parts.getOrNull(0)?.toIntOrNull() ?: continue
            val c = parts.getOrNull(1)?.toIntOrNull() ?: continue
            when {
                r < index -> next["$r,$c"] = value
                r > index -> next["${r - 1},$c"] = value
            }
        }
        return copy(rows = rows - 1, cells = next)
    }

    fun removeCol(index: Int): NoteTableObject {
        if (cols <= 1 || index !in 0 until cols) return this
        val next = LinkedHashMap<String, String>()
        for ((key, value) in cells) {
            val parts = key.split(',')
            val r = parts.getOrNull(0)?.toIntOrNull() ?: continue
            val c = parts.getOrNull(1)?.toIntOrNull() ?: continue
            when {
                c < index -> next["$r,$c"] = value
                c > index -> next["$r,${c - 1}"] = value
            }
        }
        return copy(cols = cols - 1, cells = next)
    }

    fun toJson(): JSONObject {
        val cellsObj = JSONObject()
        for ((k, v) in cells) cellsObj.put(k, v)
        return JSONObject()
            .put("id", id)
            .put("pageId", pageId)
            .put("x", x.toDouble())
            .put("y", y.toDouble())
            .put("width", width.toDouble())
            .put("height", height.toDouble())
            .put("rows", rows)
            .put("cols", cols)
            .put("hasHeaderRow", hasHeaderRow)
            .put("cells", cellsObj)
            .put("columnWeights", JSONArray(columnWeights.map { it.toDouble() }))
            .put("columnAlign", JSONArray(columnAlign))
            .put("borderColor", borderColor)
            .put("headerFillColor", headerFillColor)
    }

    companion object {
        fun fromJson(json: JSONObject): NoteTableObject {
            val cellsMap = LinkedHashMap<String, String>()
            val cObj = json.optJSONObject("cells")
            if (cObj != null) {
                val keys = cObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    cellsMap[k] = cObj.optString(k)
                }
            }
            val weights = json.optJSONArray("columnWeights")?.let { arr ->
                (0 until arr.length()).map { arr.optDouble(it, 1.0).toFloat() }
            }.orEmpty()
            val aligns = json.optJSONArray("columnAlign")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it, "left") }
            }.orEmpty()
            return NoteTableObject(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                pageId = json.optString("pageId", "page-1"),
                x = json.optDouble("x", 80.0).toFloat(),
                y = json.optDouble("y", 80.0).toFloat(),
                width = json.optDouble("width", 520.0).toFloat(),
                height = json.optDouble("height", 240.0).toFloat(),
                rows = json.optInt("rows", 3).coerceAtLeast(1),
                cols = json.optInt("cols", 3).coerceAtLeast(1),
                hasHeaderRow = json.optBoolean("hasHeaderRow", true),
                cells = cellsMap,
                columnWeights = weights,
                columnAlign = aligns,
                borderColor = json.optInt("borderColor", 0xFF94A3B8.toInt()),
                headerFillColor = json.optInt("headerFillColor", 0xFFE2E8F0.toInt()),
            )
        }
    }
}

/**
 * Unified addressable object record used by [NoteObjectStore], CRDT sync,
 * version branching/diffing, permission region checks and agent provenance.
 */
internal data class NoteObjectRecord(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val kind: NoteObjectKind,
    val x: Float = 0f,
    val y: Float = 0f,
    val width: Float = 0f,
    val height: Float = 0f,
    val rotation: Float = 0f,
    val zIndex: Int = 0,
    val layerId: Int = NoteLayers.BASE,
    val locked: Boolean = false,
    val deleted: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis(),
    val actorId: String = "local",
    /** Kind-specific payload (e.g. text/code/table/vector/kanban/dimension JSON). */
    val data: JSONObject = JSONObject(),
) {
    fun moved(dx: Float, dy: Float, actor: String = actorId, at: Long = System.currentTimeMillis()): NoteObjectRecord =
        copy(x = x + dx, y = y + dy, updatedAt = at, actorId = actor)

    fun resized(newWidth: Float, newHeight: Float, actor: String = actorId, at: Long = System.currentTimeMillis()): NoteObjectRecord =
        copy(width = newWidth.coerceAtLeast(1f), height = newHeight.coerceAtLeast(1f), updatedAt = at, actorId = actor)

    fun copyData(): JSONObject = JSONObject(data.toString())

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pageId", pageId)
        .put("kind", kind.wire)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("width", width.toDouble())
        .put("height", height.toDouble())
        .put("rotation", rotation.toDouble())
        .put("zIndex", zIndex)
        .put("layerId", layerId)
        .put("locked", locked)
        .put("deleted", deleted)
        .put("updatedAt", updatedAt)
        .put("actorId", actorId)
        .put("data", copyData())

    companion object {
        fun fromJson(json: JSONObject): NoteObjectRecord = NoteObjectRecord(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            pageId = json.optString("pageId", "page-1"),
            kind = NoteObjectKind.fromWire(json.optString("kind")),
            x = json.optDouble("x", 0.0).toFloat(),
            y = json.optDouble("y", 0.0).toFloat(),
            width = json.optDouble("width", 0.0).toFloat(),
            height = json.optDouble("height", 0.0).toFloat(),
            rotation = json.optDouble("rotation", 0.0).toFloat(),
            zIndex = json.optInt("zIndex", 0),
            layerId = json.optInt("layerId", NoteLayers.BASE),
            locked = json.optBoolean("locked", false),
            deleted = json.optBoolean("deleted", false),
            updatedAt = json.optLong("updatedAt", 0L),
            actorId = json.optString("actorId", "local"),
            data = json.optJSONObject("data")?.let { JSONObject(it.toString()) } ?: JSONObject(),
        )

        /** Projects a [PageImage] (image, sticky, or text box) into a unified [NoteObjectRecord]. */
        fun fromPageImage(pageId: String, image: PageImage, actorId: String = "local"): NoteObjectRecord {
            val kind = when {
                image.box == PageImage.BOX_STICKY -> NoteObjectKind.STICKY_NOTE
                image.textContent != null -> NoteObjectKind.TEXT_BOX
                image.box == PageImage.BOX_TABLE -> NoteObjectKind.TABLE
                else -> NoteObjectKind.IMAGE
            }
            val payload = JSONObject()
                .put("box", image.box)
                .put("opacity", image.opacity.toDouble())
                .put("group", image.group)
                .put("collapsed", image.collapsed)
                .put("rows", image.rows)
                .put("cols", image.cols)
                .put("checked", image.checked)
                .put("color", image.color)
            image.textContent?.let { payload.put("text", it.toJson()) }
            return NoteObjectRecord(
                id = image.id,
                pageId = pageId,
                kind = kind,
                x = image.x,
                y = image.y,
                width = image.width,
                height = image.height,
                rotation = image.rotation,
                locked = image.locked,
                actorId = actorId,
                data = payload,
            )
        }

        fun fromTable(table: NoteTableObject, actorId: String = "local"): NoteObjectRecord =
            NoteObjectRecord(
                id = table.id,
                pageId = table.pageId,
                kind = NoteObjectKind.TABLE,
                x = table.x,
                y = table.y,
                width = table.width,
                height = table.height,
                actorId = actorId,
                data = table.toJson(),
            )
    }
}

/**
 * Disk-backed per-note store (`<noteDir>/objects.json`) providing atomic
 * individual object CRUD (add, update, move, delete, restore) for every
 * non-ink rich object and synced object index.
 */
internal class NoteObjectStore(private val noteDir: File) {
    private val file = File(noteDir, "objects.json")
    private val lock = Any()
    private val records = LinkedHashMap<String, NoteObjectRecord>()
    private var loaded = false

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        if (!file.isFile) return
        runCatching {
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val rec = NoteObjectRecord.fromJson(arr.getJSONObject(i))
                records[rec.id] = rec
            }
        }
    }

    private fun persistLocked() {
        noteDir.mkdirs()
        val arr = JSONArray()
        for (rec in records.values) arr.put(rec.toJson())
        val tmp = File(noteDir, "objects.json.tmp")
        tmp.writeText(arr.toString())
        replaceFileAtomically(tmp, file)
    }

    fun get(id: String): NoteObjectRecord? = synchronized(lock) {
        ensureLoaded()
        records[id]
    }

    fun all(includeDeleted: Boolean = false): List<NoteObjectRecord> = synchronized(lock) {
        ensureLoaded()
        records.values.filter { includeDeleted || !it.deleted }.sortedBy { it.zIndex }
    }

    fun onPage(pageId: String, includeDeleted: Boolean = false): List<NoteObjectRecord> = synchronized(lock) {
        ensureLoaded()
        records.values.filter { it.pageId == pageId && (includeDeleted || !it.deleted) }.sortedBy { it.zIndex }
    }

    fun byKind(kind: NoteObjectKind, pageId: String? = null): List<NoteObjectRecord> = synchronized(lock) {
        ensureLoaded()
        records.values.filter { !it.deleted && it.kind == kind && (pageId == null || it.pageId == pageId) }
            .sortedBy { it.zIndex }
    }

    fun add(record: NoteObjectRecord): NoteObjectRecord = synchronized(lock) {
        ensureLoaded()
        val nextZ = if (record.zIndex == 0 && records.isNotEmpty()) (records.values.maxOf { it.zIndex } + 1) else record.zIndex
        val stored = record.copy(zIndex = nextZ, deleted = false)
        records[stored.id] = stored
        persistLocked()
        stored
    }

    fun update(id: String, transform: (NoteObjectRecord) -> NoteObjectRecord): NoteObjectRecord? = synchronized(lock) {
        ensureLoaded()
        val existing = records[id] ?: return@synchronized null
        val updated = transform(existing)
        records[id] = updated
        persistLocked()
        updated
    }

    fun move(id: String, x: Float, y: Float, pageId: String? = null, actorId: String = "local"): NoteObjectRecord? =
        update(id) { rec ->
            rec.copy(
                x = x,
                y = y,
                pageId = pageId ?: rec.pageId,
                updatedAt = System.currentTimeMillis(),
                actorId = actorId,
            )
        }

    fun delete(id: String, actorId: String = "local"): Boolean = synchronized(lock) {
        ensureLoaded()
        val existing = records[id] ?: return@synchronized false
        records[id] = existing.copy(deleted = true, updatedAt = System.currentTimeMillis(), actorId = actorId)
        persistLocked()
        true
    }

    fun restore(id: String, actorId: String = "local"): NoteObjectRecord? =
        update(id) { it.copy(deleted = false, updatedAt = System.currentTimeMillis(), actorId = actorId) }

    fun replaceAll(newRecords: List<NoteObjectRecord>) = synchronized(lock) {
        ensureLoaded()
        records.clear()
        for (r in newRecords) records[r.id] = r
        persistLocked()
    }
}
