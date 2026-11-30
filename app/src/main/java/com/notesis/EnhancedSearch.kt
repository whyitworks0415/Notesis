package com.notesis

import org.json.JSONObject
import java.io.File

/*
 * Full unified search across titles, text boxes, PDF text layers, tags,
 * Markdown notes, code blocks, structured tables, comments, and defect pins
 * (Section E - Common).
 * Supports structured operators: `tag:work`, `-tag:done`, `in:pdf`, `in:textbox`,
 * `in:comment`, `in:code`, `in:defect`, `folder:School/Math`, `kind:ink|md`,
 * `is:fav`, and quoted `"exact phrases"`.
 */

internal enum class UnifiedSearchSource(val token: String, val label: String) {
    TITLE("title", "Title"),
    TAG("tag", "Tag"),
    TEXT_BOX("textbox", "Text box"),
    PDF("pdf", "PDF"),
    MARKDOWN("md", "Markdown"),
    CODE("code", "Code"),
    TABLE("table", "Table"),
    COMMENT("comment", "Comment"),
    DEFECT("defect", "Defect");

    companion object {
        fun of(token: String): UnifiedSearchSource? =
            entries.firstOrNull { it.token.equals(token, ignoreCase = true) || it.name.equals(token, ignoreCase = true) }
    }
}

internal data class ParsedSearchQuery(
    val terms: List<String> = emptyList(),
    val requiredTags: List<String> = emptyList(),
    val excludedTags: List<String> = emptyList(),
    val sources: Set<UnifiedSearchSource> = emptySet(),
    val folderPrefix: String? = null,
    val noteKind: NoteKind? = null,
    val favoritesOnly: Boolean = false,
) {
    val isEmpty: Boolean
        get() = terms.isEmpty() && requiredTags.isEmpty() && excludedTags.isEmpty() &&
            sources.isEmpty() && folderPrefix == null && noteKind == null && !favoritesOnly
}

internal data class UnifiedSearchHit(
    val noteId: String,
    val noteTitle: String,
    val pageIndex: Int,
    val source: UnifiedSearchSource,
    val snippet: String,
    val score: Int,
)

internal object EnhancedSearch {
    fun parseQuery(raw: String): ParsedSearchQuery {
        val tokens = commandWords(raw.trim()) ?: raw.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val terms = ArrayList<String>()
        val reqTags = ArrayList<String>()
        val excTags = ArrayList<String>()
        val sources = LinkedHashSet<UnifiedSearchSource>()
        var folder: String? = null
        var kind: NoteKind? = null
        var fav = false

        for (tok in tokens) {
            val lower = tok.lowercase()
            when {
                lower.startsWith("tag:") -> tok.substring(4).trimStart('#').takeIf { it.isNotEmpty() }?.let { reqTags += it }
                lower.startsWith("-tag:") -> tok.substring(5).trimStart('#').takeIf { it.isNotEmpty() }?.let { excTags += it }
                tok.startsWith("#") && tok.length > 1 -> reqTags += tok.substring(1)
                lower.startsWith("in:") -> UnifiedSearchSource.of(lower.substring(3))?.let { sources += it }
                lower.startsWith("folder:") -> normalizeFolderPath(tok.substring(7))?.let { folder = it }
                lower == "kind:ink" -> kind = NoteKind.INK
                lower == "kind:md" || lower == "kind:markdown" -> kind = NoteKind.MARKDOWN
                lower == "is:fav" || lower == "is:favorite" -> fav = true
                else -> if (tok.isNotBlank()) terms += tok
            }
        }
        return ParsedSearchQuery(terms, reqTags, excTags, sources, folder, kind, fav)
    }

    /** Represents all searchable text chunks of one note for pure unit-testable ranking. */
    data class SearchableNote(
        val meta: NoteMeta,
        val chunks: List<SearchChunk>,
    )

    data class SearchChunk(
        val pageIndex: Int,
        val source: UnifiedSearchSource,
        val text: String,
    )

    fun search(notes: List<SearchableNote>, rawQuery: String, limit: Int = 80): List<UnifiedSearchHit> {
        val q = parseQuery(rawQuery)
        if (q.isEmpty) return emptyList()
        val hits = ArrayList<UnifiedSearchHit>()

        for (item in notes) {
            val meta = item.meta
            if (q.favoritesOnly && !meta.favorite) continue
            if (q.noteKind != null && meta.kind != q.noteKind) continue
            if (q.folderPrefix != null && !isInFolder(meta.folder, q.folderPrefix)) continue
            if (q.requiredTags.any { req -> meta.tags.none { it.equals(req, ignoreCase = true) } }) continue
            if (q.excludedTags.any { exc -> meta.tags.any { it.equals(exc, ignoreCase = true) } }) continue

            if (q.terms.isEmpty()) {
                // Filter-only query (e.g., `tag:work folder:Projects`)
                hits += UnifiedSearchHit(meta.id, meta.title, 0, UnifiedSearchSource.TAG, meta.tags.joinToString(" ") { "#$it" }.ifBlank { meta.folder }, 50)
                continue
            }

            // Title match
            if (q.sources.isEmpty() || UnifiedSearchSource.TITLE in q.sources) {
                if (q.terms.all { meta.title.contains(it, ignoreCase = true) }) {
                    val exactBonus = if (meta.title.equals(q.terms.joinToString(" "), ignoreCase = true)) 120 else 90
                    hits += UnifiedSearchHit(meta.id, meta.title, 0, UnifiedSearchSource.TITLE, meta.title, exactBonus)
                }
            }

            // Tag text match
            if (q.sources.isEmpty() || UnifiedSearchSource.TAG in q.sources) {
                val tagText = meta.tags.joinToString(" ")
                if (tagText.isNotBlank() && q.terms.all { tagText.contains(it, ignoreCase = true) }) {
                    hits += UnifiedSearchHit(meta.id, meta.title, 0, UnifiedSearchSource.TAG, meta.tags.joinToString(" ") { "#$it" }, 80)
                }
            }

            // Content chunks (TextBox, PDF, Markdown, Code, Table, Comment, Defect)
            for (chunk in item.chunks) {
                if (q.sources.isNotEmpty() && chunk.source !in q.sources) continue
                if (chunk.text.isBlank()) continue
                if (q.terms.all { chunk.text.contains(it, ignoreCase = true) }) {
                    val snippet = buildSnippet(chunk.text, q.terms.first())
                    val baseScore = when (chunk.source) {
                        UnifiedSearchSource.TEXT_BOX, UnifiedSearchSource.MARKDOWN -> 70
                        UnifiedSearchSource.CODE, UnifiedSearchSource.TABLE -> 65
                        UnifiedSearchSource.DEFECT, UnifiedSearchSource.COMMENT -> 60
                        UnifiedSearchSource.PDF -> 55
                        else -> 50
                    }
                    hits += UnifiedSearchHit(meta.id, meta.title, chunk.pageIndex, chunk.source, snippet, baseScore)
                }
            }
        }
        return hits.sortedWith(compareByDescending<UnifiedSearchHit> { it.score }.thenBy { it.noteTitle }).take(limit)
    }

    /** Indexes a real [NoteStore] across meta text boxes, PDF `.txt`, Markdown, objects, comments, and construction defects. */
    fun searchStore(store: NoteStore, rawQuery: String, limit: Int = 80): List<UnifiedSearchHit> {
        val searchable = store.list().map { meta ->
            if (meta.locked) return@map SearchableNote(meta, emptyList())
            val dir = store.noteDir(meta.id)
            val chunks = ArrayList<SearchChunk>()
            if (meta.kind == NoteKind.MARKDOWN) {
                runCatching { File(dir, "note.md").takeIf { it.isFile }?.readText() }
                    .getOrNull()?.let { chunks += SearchChunk(0, UnifiedSearchSource.MARKDOWN, it) }
            } else {
                val pageOrder = LinkedHashMap<String, Int>()
                val metaFile = File(dir, "meta.json")
                if (metaFile.isFile) {
                    runCatching {
                        val json = JSONObject(metaFile.readText())
                        val pages = json.optJSONArray("pages")
                        if (pages != null) {
                            for (i in 0 until pages.length()) {
                                val p = pages.getJSONObject(i)
                                val pid = p.optString("id")
                                pageOrder[pid] = i
                                p.optJSONArray("images")?.let { imgs ->
                                    for (j in 0 until imgs.length()) {
                                        val txt = imgs.optJSONObject(j)?.optJSONObject("text")?.optString("text").orEmpty()
                                        if (txt.isNotBlank()) chunks += SearchChunk(i, UnifiedSearchSource.TEXT_BOX, txt)
                                    }
                                }
                                val pdfTxt = File(dir, "pages/$pid.txt")
                                if (pdfTxt.isFile) {
                                    runCatching { pdfTxt.readText() }.getOrNull()?.takeIf { it.isNotBlank() }?.let {
                                        chunks += SearchChunk(i, UnifiedSearchSource.PDF, it)
                                    }
                                }
                            }
                        }
                    }
                }
                // Rich objects (code blocks, tables)
                for (obj in NoteObjectStore(dir).all()) {
                    val pi = pageOrder[obj.pageId] ?: 0
                    when (obj.kind) {
                        NoteObjectKind.CODE_BLOCK -> chunks += SearchChunk(pi, UnifiedSearchSource.CODE, obj.data.optString("title") + " " + obj.data.optString("code"))
                        NoteObjectKind.TABLE -> chunks += SearchChunk(pi, UnifiedSearchSource.TABLE, obj.data.optJSONObject("cells")?.toString().orEmpty())
                        else -> Unit
                    }
                }
                // Comments
                for (c in CommentStore(dir).all()) {
                    chunks += SearchChunk(pageOrder[c.pageId] ?: 0, UnifiedSearchSource.COMMENT, c.fullSearchText())
                }
                // Construction defects
                for (d in ConstructionStore(dir).load().defects) {
                    chunks += SearchChunk(pageOrder[d.pageId] ?: 0, UnifiedSearchSource.DEFECT, "${d.code} ${d.title} ${d.location} ${d.description}")
                }
            }
            SearchableNote(meta, chunks)
        }
        return search(searchable, rawQuery, limit)
    }

    private fun buildSnippet(text: String, needle: String, radius: Int = 42): String {
        val flat = text.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        val at = flat.indexOf(needle, ignoreCase = true)
        if (at < 0) return flat.take(radius * 2)
        val start = (at - radius).coerceAtLeast(0)
        val end = (at + needle.length + radius).coerceAtMost(flat.length)
        return (if (start > 0) "…" else "") + flat.substring(start, end) + (if (end < flat.length) "…" else "")
    }
}
