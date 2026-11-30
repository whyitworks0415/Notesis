package com.notesis

import org.json.JSONObject
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Inter-note links, backlinks, and interactive Note Relationship Graph
 * (Section E - Common).
 * Unifies links from Markdown [[wiki links]], handwritten page link targets
 * (`note:<id>#<page>`), page attachments (`PageAttachment.Kind.PAGE`), and
 * handwritten text boxes containing [[wiki links]].
 */

internal enum class NoteLinkKind { WIKI, PAGE_LINK, ATTACHMENT }

internal data class NoteGraphEdge(
    val fromNoteId: String,
    val toNoteId: String,
    val kind: NoteLinkKind,
    val label: String = "",
)

internal data class NoteGraphNode(
    val noteId: String,
    val title: String,
    val folder: String,
    val kind: NoteKind,
    val tags: List<String>,
    val outgoingCount: Int,
    val incomingCount: Int,
) {
    val degree: Int get() = outgoingCount + incomingCount
}

internal data class NoteGraph(
    val nodes: List<NoteGraphNode>,
    val edges: List<NoteGraphEdge>,
) {
    fun outgoingOf(noteId: String): List<NoteGraphEdge> = edges.filter { it.fromNoteId == noteId }

    fun backlinksOf(noteId: String): List<NoteGraphEdge> = edges.filter { it.toNoteId == noteId }

    fun backlinkNotesOf(noteId: String): List<NoteGraphNode> {
        val ids = backlinksOf(noteId).map { it.fromNoteId }.toSet()
        return nodes.filter { it.noteId in ids }
    }

    fun orphans(): List<NoteGraphNode> = nodes.filter { it.degree == 0 }

    /** Deterministic Fruchterman-Reingold force-directed layout producing (x, y) coordinates in [0..width, 0..height]. */
    fun computeLayout(width: Float = 800f, height: Float = 600f, iterations: Int = 60): Map<String, Pair<Float, Float>> {
        if (nodes.isEmpty()) return emptyMap()
        if (nodes.size == 1) return mapOf(nodes[0].noteId to (width * 0.5f to height * 0.5f))
        val pad = 56f
        val w = (width - pad * 2f).coerceAtLeast(120f)
        val h = (height - pad * 2f).coerceAtLeast(120f)
        val n = nodes.size
        val indexById = nodes.withIndex().associate { (i, node) -> node.noteId to i }
        val px = FloatArray(n)
        val py = FloatArray(n)
        // Deterministic circular initialization so graph never jumps randomly across renders.
        val cx = width * 0.5f
        val cy = height * 0.5f
        val radius = min(w, h) * 0.36f
        for (i in 0 until n) {
            val angle = 2.0 * PI * i / n
            px[i] = cx + cos(angle).toFloat() * radius
            py[i] = cy + sin(angle).toFloat() * radius
        }
        val k = sqrt((w * h) / n.toFloat()).coerceAtLeast(40f)
        val dx = FloatArray(n)
        val dy = FloatArray(n)
        var temp = min(w, h) * 0.14f

        repeat(iterations) {
            dx.fill(0f); dy.fill(0f)
            // Repulsive force between every pair of nodes
            for (i in 0 until n) {
                for (j in i + 1 until n) {
                    val vx = px[i] - px[j]
                    val vy = py[i] - py[j]
                    val dist = hypot(vx, vy).coerceAtLeast(1f)
                    val force = (k * k) / dist
                    val fx = (vx / dist) * force
                    val fy = (vy / dist) * force
                    dx[i] += fx; dy[i] += fy
                    dx[j] -= fx; dy[j] -= fy
                }
            }
            // Attractive force along every link edge
            for (e in edges) {
                val u = indexById[e.fromNoteId] ?: continue
                val v = indexById[e.toNoteId] ?: continue
                if (u == v) continue
                val vx = px[u] - px[v]
                val vy = py[u] - py[v]
                val dist = hypot(vx, vy).coerceAtLeast(1f)
                val force = (dist * dist) / k
                val fx = (vx / dist) * force
                val fy = (vy / dist) * force
                dx[u] -= fx; dy[u] -= fy
                dx[v] += fx; dy[v] += fy
            }
            // Gentle gravity toward center so disconnected components stay neatly in view
            for (i in 0 until n) {
                dx[i] += (cx - px[i]) * 0.05f
                dy[i] += (cy - py[i]) * 0.05f
                val disp = hypot(dx[i], dy[i]).coerceAtLeast(1e-4f)
                val step = min(disp, temp)
                px[i] = (px[i] + (dx[i] / disp) * step).coerceIn(pad, width - pad)
                py[i] = (py[i] + (dy[i] / disp) * step).coerceIn(pad, height - pad)
            }
            temp *= 0.94f
        }
        return nodes.indices.associate { i -> nodes[i].noteId to (px[i] to py[i]) }
    }
}

internal object NoteGraphBuilder {
    private val NOTE_URL_RE = Regex("^note:([A-Za-z0-9_-]+)(?:#.*)?$")

    /** Pure graph construction from metadata + per-note text snippets and raw link strings. */
    fun build(
        notes: List<NoteMeta>,
        markdownTexts: Map<String, String> = emptyMap(),
        pageLinks: Map<String, List<String>> = emptyMap(),
        pageAttachments: Map<String, List<String>> = emptyMap(),
        textBoxTexts: Map<String, List<String>> = emptyMap(),
    ): NoteGraph {
        val byId = notes.associateBy { it.id }
        val byNormalizedTitle = notes.associateBy { noteKey(it.title) }
        val edges = LinkedHashSet<NoteGraphEdge>()

        fun resolveTitleOrId(target: String): NoteMeta? {
            byId[target]?.let { return it }
            val key = noteKey(target)
            return byNormalizedTitle[key]
        }

        for (note in notes) {
            // 1. Markdown [[wiki links]]
            markdownTexts[note.id]?.let { md ->
                for (targetTitle in wikiLinks(md)) {
                    val dest = resolveTitleOrId(targetTitle)
                    if (dest != null && dest.id != note.id) {
                        edges += NoteGraphEdge(note.id, dest.id, NoteLinkKind.WIKI, targetTitle)
                    }
                }
            }
            // 2. Text boxes containing [[wiki links]]
            textBoxTexts[note.id]?.forEach { boxText ->
                for (targetTitle in wikiLinks(boxText)) {
                    val dest = resolveTitleOrId(targetTitle)
                    if (dest != null && dest.id != note.id) {
                        edges += NoteGraphEdge(note.id, dest.id, NoteLinkKind.WIKI, targetTitle)
                    }
                }
            }
            // 3. Handwritten page links (`note:<id>#<page>`)
            pageLinks[note.id]?.forEach { link ->
                NOTE_URL_RE.matchEntire(link.trim())?.let { m ->
                    val destId = m.groupValues[1]
                    if (destId in byId && destId != note.id) {
                        edges += NoteGraphEdge(note.id, destId, NoteLinkKind.PAGE_LINK, link)
                    }
                }
            }
            // 4. Attached pages of another note
            pageAttachments[note.id]?.forEach { destId ->
                if (destId in byId && destId != note.id) {
                    edges += NoteGraphEdge(note.id, destId, NoteLinkKind.ATTACHMENT)
                }
            }
        }

        val edgeList = edges.toList()
        val outCount = edgeList.groupingBy { it.fromNoteId }.eachCount()
        val inCount = edgeList.groupingBy { it.toNoteId }.eachCount()
        val nodes = notes.map { meta ->
            NoteGraphNode(
                noteId = meta.id,
                title = meta.title,
                folder = meta.folder,
                kind = meta.kind,
                tags = meta.tags,
                outgoingCount = outCount[meta.id] ?: 0,
                incomingCount = inCount[meta.id] ?: 0,
            )
        }
        return NoteGraph(nodes, edgeList)
    }

    /** Scans a live [NoteStore] without decoding stroke binaries to build the library graph quickly. */
    fun buildFromStore(store: NoteStore): NoteGraph {
        val notes = store.list()
        val mdTexts = HashMap<String, String>()
        val pageLinks = HashMap<String, MutableList<String>>()
        val pageAttachments = HashMap<String, MutableList<String>>()
        val boxTexts = HashMap<String, MutableList<String>>()

        for (meta in notes) {
            if (meta.locked) continue
            val dir = store.noteDir(meta.id)
            if (meta.kind == NoteKind.MARKDOWN) {
                runCatching { File(dir, "note.md").takeIf { it.isFile }?.readText() }
                    .getOrNull()?.let { mdTexts[meta.id] = it }
                continue
            }
            val metaFile = File(dir, "meta.json")
            if (!metaFile.isFile) continue
            runCatching {
                val json = JSONObject(metaFile.readText())
                val pages = json.optJSONArray("pages") ?: return@runCatching
                for (i in 0 until pages.length()) {
                    val p = pages.getJSONObject(i)
                    p.optJSONObject("links")?.let { linksObj ->
                        val keys = linksObj.keys()
                        while (keys.hasNext()) {
                            pageLinks.getOrPut(meta.id) { ArrayList() } += linksObj.optString(keys.next())
                        }
                    }
                    p.optJSONArray("attachments")?.let { attArr ->
                        for (a in 0 until attArr.length()) {
                            val att = attArr.optJSONObject(a) ?: continue
                            if (att.optString("kind") == "PAGE") {
                                val nid = att.optString("note")
                                if (nid.isNotBlank()) pageAttachments.getOrPut(meta.id) { ArrayList() } += nid
                            }
                        }
                    }
                    p.optJSONArray("images")?.let { imgs ->
                        for (j in 0 until imgs.length()) {
                            val txt = imgs.optJSONObject(j)?.optJSONObject("text")?.optString("text").orEmpty()
                            if (txt.contains("[[")) boxTexts.getOrPut(meta.id) { ArrayList() } += txt
                        }
                    }
                }
            }
        }
        return build(notes, mdTexts, pageLinks, pageAttachments, boxTexts)
    }
}
