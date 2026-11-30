package com.notesis

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/*
 * Developer domain toolkit (Section D - Development):
 * 1) Multi-language Syntax-Highlighted Code Blocks (real lexer + canvas painter).
 * 2) Pure-geometric Hand-Drawn Sketch -> ER & Sequence Diagram converter using
 *    [recognizeShape] (strictly NO handwriting OCR!).
 * 3) GitHub Issue & PR linked cards (reference parser, GitHub REST JSON parser,
 *    and canvas card renderer).
 * 4) Tighter Terminal + NoteCommands integration: context variables (@current,
 *    @page, @selection), user-saved command macros, and tabular output formatter.
 */

internal enum class CodeLanguage(val label: String, val aliases: Set<String>) {
    KOTLIN("Kotlin", setOf("kt", "kts", "kotlin")),
    JAVA("Java", setOf("java")),
    PYTHON("Python", setOf("py", "python")),
    TYPESCRIPT("TypeScript", setOf("ts", "tsx", "typescript")),
    JAVASCRIPT("JavaScript", setOf("js", "jsx", "mjs", "javascript")),
    RUST("Rust", setOf("rs", "rust")),
    GO("Go", setOf("go", "golang")),
    C_CPP("C/C++", setOf("c", "cc", "cpp", "cxx", "h", "hpp")),
    SQL("SQL", setOf("sql")),
    JSON("JSON", setOf("json")),
    YAML("YAML", setOf("yml", "yaml")),
    BASH("Bash", setOf("sh", "bash", "zsh", "shell")),
    PLAIN("Plain", setOf("txt", "text", "plain"));

    companion object {
        fun of(name: String?): CodeLanguage {
            val key = name?.trim()?.lowercase().orEmpty()
            return entries.firstOrNull { key in it.aliases || it.name.equals(key, ignoreCase = true) } ?: PLAIN
        }
    }
}

internal enum class HighlightTokenKind {
    PLAIN, KEYWORD, TYPE, STRING, NUMBER, COMMENT, ANNOTATION, FUNCTION, OPERATOR
}

internal data class HighlightToken(val text: String, val kind: HighlightTokenKind)

/** Pure multi-language lexer producing color-coded tokens for code blocks. */
internal object SyntaxHighlighter {
    private val KEYWORDS: Map<CodeLanguage, Set<String>> = mapOf(
        CodeLanguage.KOTLIN to setOf("package", "import", "class", "interface", "object", "data", "sealed", "enum", "fun", "val", "var", "if", "else", "when", "for", "while", "do", "return", "break", "continue", "try", "catch", "finally", "throw", "in", "is", "as", "null", "true", "false", "this", "super", "private", "internal", "public", "protected", "override", "open", "abstract", "suspend", "inline", "companion", "by", "init"),
        CodeLanguage.JAVA to setOf("package", "import", "class", "interface", "enum", "record", "public", "private", "protected", "static", "final", "abstract", "void", "return", "if", "else", "switch", "case", "for", "while", "do", "try", "catch", "finally", "throw", "throws", "new", "this", "super", "null", "true", "false", "extends", "implements", "synchronized"),
        CodeLanguage.PYTHON to setOf("def", "class", "import", "from", "as", "if", "elif", "else", "for", "while", "return", "yield", "try", "except", "finally", "raise", "with", "pass", "break", "continue", "lambda", "and", "or", "not", "in", "is", "None", "True", "False", "async", "await", "global", "nonlocal"),
        CodeLanguage.TYPESCRIPT to setOf("import", "export", "from", "const", "let", "var", "function", "class", "interface", "type", "enum", "extends", "implements", "return", "if", "else", "switch", "case", "for", "while", "try", "catch", "finally", "throw", "new", "this", "super", "null", "undefined", "true", "false", "async", "await", "readonly", "public", "private"),
        CodeLanguage.JAVASCRIPT to setOf("import", "export", "from", "const", "let", "var", "function", "class", "extends", "return", "if", "else", "switch", "case", "for", "while", "try", "catch", "finally", "throw", "new", "this", "super", "null", "undefined", "true", "false", "async", "await"),
        CodeLanguage.RUST to setOf("fn", "let", "mut", "const", "struct", "enum", "trait", "impl", "pub", "mod", "use", "crate", "match", "if", "else", "for", "while", "loop", "return", "break", "continue", "true", "false", "async", "await", "move", "ref", "where", "type", "unsafe"),
        CodeLanguage.GO to setOf("package", "import", "func", "type", "struct", "interface", "var", "const", "return", "if", "else", "switch", "case", "for", "range", "go", "defer", "chan", "select", "map", "nil", "true", "false", "break", "continue"),
        CodeLanguage.C_CPP to setOf("include", "define", "struct", "class", "enum", "union", "namespace", "template", "typename", "public", "private", "protected", "virtual", "override", "const", "constexpr", "static", "inline", "return", "if", "else", "switch", "case", "for", "while", "do", "try", "catch", "throw", "new", "delete", "nullptr", "true", "false", "auto", "void"),
        CodeLanguage.SQL to setOf("SELECT", "FROM", "WHERE", "JOIN", "LEFT", "RIGHT", "INNER", "OUTER", "ON", "GROUP", "BY", "ORDER", "HAVING", "INSERT", "INTO", "VALUES", "UPDATE", "SET", "DELETE", "CREATE", "TABLE", "INDEX", "ALTER", "DROP", "AS", "AND", "OR", "NOT", "NULL", "PRIMARY", "KEY", "FOREIGN", "REFERENCES", "LIMIT", "DISTINCT"),
        CodeLanguage.BASH to setOf("if", "then", "else", "elif", "fi", "for", "in", "do", "done", "while", "case", "esac", "function", "local", "export", "return", "exit", "echo", "set", "true", "false"),
        CodeLanguage.JSON to setOf("true", "false", "null"),
        CodeLanguage.YAML to setOf("true", "false", "null", "yes", "no"),
    )

    private val HASH_COMMENT_LANGS = setOf(CodeLanguage.PYTHON, CodeLanguage.BASH, CodeLanguage.YAML)
    private val DASH_COMMENT_LANGS = setOf(CodeLanguage.SQL)

    fun tokenizeLine(line: String, language: CodeLanguage): List<HighlightToken> {
        if (line.isEmpty()) return emptyList()
        val keywords = KEYWORDS[language].orEmpty()
        val out = ArrayList<HighlightToken>()
        val n = line.length
        var i = 0
        while (i < n) {
            val c = line[i]
            // Line comments
            if (c == '/' && i + 1 < n && line[i + 1] == '/') {
                out += HighlightToken(line.substring(i), HighlightTokenKind.COMMENT)
                break
            }
            if (c == '#' && language in HASH_COMMENT_LANGS) {
                out += HighlightToken(line.substring(i), HighlightTokenKind.COMMENT)
                break
            }
            if (c == '-' && i + 1 < n && line[i + 1] == '-' && language in DASH_COMMENT_LANGS) {
                out += HighlightToken(line.substring(i), HighlightTokenKind.COMMENT)
                break
            }
            // Inline block comments /* ... */
            if (c == '/' && i + 1 < n && line[i + 1] == '*') {
                val end = line.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                out += HighlightToken(line.substring(i, end), HighlightTokenKind.COMMENT)
                i = end
                continue
            }
            // Strings ('...', "...", `...`)
            if (c == '"' || c == '\'' || c == '`') {
                val quote = c
                var j = i + 1
                while (j < n) {
                    if (line[j] == '\\' && j + 1 < n) { j += 2; continue }
                    if (line[j] == quote) { j++; break }
                    j++
                }
                out += HighlightToken(line.substring(i, j), HighlightTokenKind.STRING)
                i = j
                continue
            }
            // Annotations / decorators (@Override, @dataclass)
            if (c == '@' && i + 1 < n && (line[i + 1].isLetter() || line[i + 1] == '_')) {
                var j = i + 1
                while (j < n && (line[j].isLetterOrDigit() || line[j] == '_')) j++
                out += HighlightToken(line.substring(i, j), HighlightTokenKind.ANNOTATION)
                i = j
                continue
            }
            // Numbers
            if (c.isDigit() && (i == 0 || !line[i - 1].isLetterOrDigit())) {
                var j = i + 1
                while (j < n && (line[j].isLetterOrDigit() || line[j] == '.' || line[j] == '_')) j++
                out += HighlightToken(line.substring(i, j), HighlightTokenKind.NUMBER)
                i = j
                continue
            }
            // Identifiers / Keywords / Types / Functions
            if (c.isLetter() || c == '_') {
                var j = i + 1
                while (j < n && (line[j].isLetterOrDigit() || line[j] == '_')) j++
                val word = line.substring(i, j)
                val lookup = if (language == CodeLanguage.SQL) word.uppercase() else word
                val kind = when {
                    lookup in keywords -> HighlightTokenKind.KEYWORD
                    j < n && line[j] == '(' -> HighlightTokenKind.FUNCTION
                    word[0].isUpperCase() && word.any { it.isLowerCase() } -> HighlightTokenKind.TYPE
                    else -> HighlightTokenKind.PLAIN
                }
                out += HighlightToken(word, kind)
                i = j
                continue
            }
            // Operators / punctuation
            if (c in "+-*/%=<>!&|^~?:;,.()[]{}") {
                out += HighlightToken(c.toString(), HighlightTokenKind.OPERATOR)
                i++
                continue
            }
            // Whitespace / other
            var j = i + 1
            while (j < n && line[j].isWhitespace() && c.isWhitespace()) j++
            out += HighlightToken(line.substring(i, j), HighlightTokenKind.PLAIN)
            i = j
        }
        return out
    }

    fun tokenize(code: String, language: CodeLanguage): List<List<HighlightToken>> =
        code.split('\n').map { tokenizeLine(it, language) }

    fun colorFor(kind: HighlightTokenKind, darkTheme: Boolean): Int = if (darkTheme) {
        when (kind) {
            HighlightTokenKind.PLAIN -> 0xFFE2E8F0.toInt()
            HighlightTokenKind.KEYWORD -> 0xFFC084FC.toInt()
            HighlightTokenKind.TYPE -> 0xFF38BDF8.toInt()
            HighlightTokenKind.STRING -> 0xFF86EFAC.toInt()
            HighlightTokenKind.NUMBER -> 0xFFFDBA74.toInt()
            HighlightTokenKind.COMMENT -> 0xFF64748B.toInt()
            HighlightTokenKind.ANNOTATION -> 0xFFFDE047.toInt()
            HighlightTokenKind.FUNCTION -> 0xFF60A5FA.toInt()
            HighlightTokenKind.OPERATOR -> 0xFF94A3B8.toInt()
        }
    } else {
        when (kind) {
            HighlightTokenKind.PLAIN -> 0xFF0F172A.toInt()
            HighlightTokenKind.KEYWORD -> 0xFF7C3AED.toInt()
            HighlightTokenKind.TYPE -> 0xFF0369A1.toInt()
            HighlightTokenKind.STRING -> 0xFF15803D.toInt()
            HighlightTokenKind.NUMBER -> 0xFFC2410C.toInt()
            HighlightTokenKind.COMMENT -> 0xFF64748B.toInt()
            HighlightTokenKind.ANNOTATION -> 0xFFA16207.toInt()
            HighlightTokenKind.FUNCTION -> 0xFF1D4ED8.toInt()
            HighlightTokenKind.OPERATOR -> 0xFF475569.toInt()
        }
    }
}

internal data class CodeBlockObject(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val x: Float = 80f,
    val y: Float = 80f,
    val width: Float = 540f,
    val height: Float = 260f,
    val language: CodeLanguage = CodeLanguage.KOTLIN,
    val title: String = "",
    val code: String = "",
    val showLineNumbers: Boolean = true,
    val darkTheme: Boolean = true,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pageId", pageId)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("width", width.toDouble())
        .put("height", height.toDouble())
        .put("language", language.name)
        .put("title", title)
        .put("code", code)
        .put("showLineNumbers", showLineNumbers)
        .put("darkTheme", darkTheme)

    companion object {
        fun fromJson(json: JSONObject): CodeBlockObject = CodeBlockObject(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            pageId = json.optString("pageId", "page-1"),
            x = json.optDouble("x", 80.0).toFloat(),
            y = json.optDouble("y", 80.0).toFloat(),
            width = json.optDouble("width", 540.0).toFloat(),
            height = json.optDouble("height", 260.0).toFloat(),
            language = CodeLanguage.of(json.optString("language")),
            title = json.optString("title"),
            code = json.optString("code"),
            showLineNumbers = json.optBoolean("showLineNumbers", true),
            darkTheme = json.optBoolean("darkTheme", true),
        )
    }
}

// ---- Hand-Drawn Geometric Sketch -> ER & Sequence Diagram (NO handwriting OCR!) ----

internal data class LabeledRegionHint(val left: Float, val top: Float, val right: Float, val bottom: Float, val text: String)

internal data class ErEntity(val id: String, val name: String, val x: Float, val y: Float, val width: Float, val height: Float, val attributes: List<String> = emptyList())
internal data class ErRelation(val fromEntityId: String, val toEntityId: String, val label: String = "relates", val cardinality: String = "1..*")

internal data class ErDiagram(val entities: List<ErEntity>, val relations: List<ErRelation>) {
    fun toMermaid(): String = buildString {
        append("erDiagram\n")
        for (e in entities) {
            append("    ").append(e.name.replace(' ', '_')).append(" {\n")
            if (e.attributes.isEmpty()) append("        string id PK\n")
            else for (a in e.attributes) append("        string ").append(a.replace(' ', '_')).append('\n')
            append("    }\n")
        }
        val names = entities.associate { it.id to it.name.replace(' ', '_') }
        for (r in relations) {
            val a = names[r.fromEntityId] ?: continue
            val b = names[r.toEntityId] ?: continue
            val sym = when (r.cardinality) {
                "1..1" -> "||--||"
                "*..*" -> "}o--o{"
                else -> "||--o{"
            }
            append("    ").append(a).append(' ').append(sym).append(' ').append(b).append(" : ").append(r.label).append('\n')
        }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("diagramType", "er")
        .put("mermaid", toMermaid())
        .put("entities", JSONArray(entities.map {
            JSONObject().put("id", it.id).put("name", it.name).put("x", it.x.toDouble()).put("y", it.y.toDouble())
                .put("width", it.width.toDouble()).put("height", it.height.toDouble()).put("attributes", JSONArray(it.attributes))
        }))
        .put("relations", JSONArray(relations.map {
            JSONObject().put("from", it.fromEntityId).put("to", it.toEntityId).put("label", it.label).put("cardinality", it.cardinality)
        }))
}

internal data class SequenceParticipant(val id: String, val name: String, val centerX: Float, val topY: Float)
internal data class SequenceMessage(val fromId: String, val toId: String, val y: Float, val label: String = "call()", val isReturn: Boolean = false)

internal data class SequenceDiagram(val participants: List<SequenceParticipant>, val messages: List<SequenceMessage>) {
    fun toMermaid(): String = buildString {
        append("sequenceDiagram\n")
        for (p in participants) append("    participant ").append(p.name.replace(' ', '_')).append('\n')
        val names = participants.associate { it.id to it.name.replace(' ', '_') }
        for (m in messages.sortedBy { it.y }) {
            val a = names[m.fromId] ?: continue
            val b = names[m.toId] ?: continue
            val arrow = if (m.isReturn) "-->>" else "->>"
            append("    ").append(a).append(arrow).append(b).append(": ").append(m.label).append('\n')
        }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("diagramType", "sequence")
        .put("mermaid", toMermaid())
        .put("participants", JSONArray(participants.map {
            JSONObject().put("id", it.id).put("name", it.name).put("centerX", it.centerX.toDouble()).put("topY", it.topY.toDouble())
        }))
        .put("messages", JSONArray(messages.map {
            JSONObject().put("from", it.fromId).put("to", it.toId).put("y", it.y.toDouble()).put("label", it.label).put("isReturn", it.isReturn)
        }))
}

/**
 * Pure geometric sketch-to-diagram converter. Uses only [recognizeShape] geometry
 * (rectangles, diamonds, ovals, lines) and optional typed text box hints nearby —
 * never performs handwriting recognition or OCR.
 */
internal object SketchToDiagram {
    private fun boxCenter(s: RecognizedShape): Pair<Float, Float> =
        ((s.fromX + s.toX) * 0.5f) to ((s.fromY + s.toY) * 0.5f)

    private fun boxBounds(s: RecognizedShape): FloatArray = floatArrayOf(
        min(s.fromX, s.toX), min(s.fromY, s.toY), max(s.fromX, s.toX), max(s.fromY, s.toY),
    )

    private fun findLabelInside(b: FloatArray, labels: List<LabeledRegionHint>, fallback: String): String {
        val cx = (b[0] + b[2]) * 0.5f
        val cy = (b[1] + b[3]) * 0.5f
        val hit = labels.firstOrNull { l ->
            val lcx = (l.left + l.right) * 0.5f
            val lcy = (l.top + l.bottom) * 0.5f
            lcx in (b[0] - 24f)..(b[2] + 24f) && lcy in (b[1] - 24f)..(b[3] + 24f)
        } ?: labels.minByOrNull { l -> hypot((l.left + l.right) * 0.5f - cx, (l.top + l.bottom) * 0.5f - cy) }
            ?.takeIf { l -> hypot((l.left + l.right) * 0.5f - cx, (l.top + l.bottom) * 0.5f - cy) < 80f }
        return hit?.text?.trim()?.takeIf { it.isNotEmpty() } ?: fallback
    }

    private fun nearestEntity(x: Float, y: Float, entities: List<ErEntity>, maxDist: Float = 160f): ErEntity? =
        entities.minByOrNull { e ->
            val dx = when {
                x < e.x -> e.x - x
                x > e.x + e.width -> x - (e.x + e.width)
                else -> 0f
            }
            val dy = when {
                y < e.y -> e.y - y
                y > e.y + e.height -> y - (e.y + e.height)
                else -> 0f
            }
            hypot(dx, dy)
        }?.takeIf { e ->
            val dx = max(0f, max(e.x - x, x - (e.x + e.width)))
            val dy = max(0f, max(e.y - y, y - (e.y + e.height)))
            hypot(dx, dy) <= maxDist
        }

    /** Converts geometric sketch strokes into an ER Diagram (rectangles = entities, lines = relations). */
    fun toErDiagram(strokes: List<List<FloatArray>>, labels: List<LabeledRegionHint> = emptyList()): ErDiagram {
        val shapes = strokes.mapNotNull { recognizeShape(it, held = true) }
        val boxes = shapes.filter { it.kind == ShapeKind.RECT || it.kind == ShapeKind.PARALLELOGRAM || it.kind == ShapeKind.TRAPEZOID }
        val ovals = shapes.filter { it.kind == ShapeKind.OVAL }
        val lines = shapes.filter { it.kind == ShapeKind.LINE || it.kind == ShapeKind.ARROW || it.kind == ShapeKind.DOUBLE_ARROW }

        val entities = boxes.mapIndexed { idx, s ->
            val b = boxBounds(s)
            val name = findLabelInside(b, labels, "Entity_${idx + 1}")
            ErEntity("e${idx + 1}", name, b[0], b[1], (b[2] - b[0]).coerceAtLeast(40f), (b[3] - b[1]).coerceAtLeast(30f))
        }.toMutableList()

        // Attach nearby ovals as attributes of the closest entity.
        for ((idx, oval) in ovals.withIndex()) {
            val (ox, oy) = boxCenter(oval)
            val host = nearestEntity(ox, oy, entities, maxDist = 200f) ?: continue
            val attrName = findLabelInside(boxBounds(oval), labels, "attr_${idx + 1}")
            val pos = entities.indexOfFirst { it.id == host.id }
            if (pos >= 0) entities[pos] = host.copy(attributes = host.attributes + attrName)
        }

        val relations = ArrayList<ErRelation>()
        for ((idx, line) in lines.withIndex()) {
            val from = nearestEntity(line.fromX, line.fromY, entities)
            val to = nearestEntity(line.toX, line.toY, entities)
            if (from != null && to != null && from.id != to.id) {
                val midB = floatArrayOf(min(line.fromX, line.toX), min(line.fromY, line.toY), max(line.fromX, line.toX), max(line.fromY, line.toY))
                val label = findLabelInside(midB, labels, "rel_${idx + 1}")
                relations += ErRelation(from.id, to.id, label)
            }
        }
        return ErDiagram(entities, relations)
    }

    /** Converts geometric sketch strokes into a Sequence Diagram (top boxes/vertical lifelines + horizontal message lines). */
    fun toSequenceDiagram(strokes: List<List<FloatArray>>, labels: List<LabeledRegionHint> = emptyList()): SequenceDiagram {
        val shapes = strokes.mapNotNull { recognizeShape(it, held = true) }
        val boxes = shapes.filter { it.kind == ShapeKind.RECT }
        val lines = shapes.filter { it.kind == ShapeKind.LINE || it.kind == ShapeKind.ARROW || it.kind == ShapeKind.DOUBLE_ARROW }

        // Separate predominantly vertical lifelines vs predominantly horizontal message arrows.
        val verticalLines = lines.filter { abs(it.toY - it.fromY) > abs(it.toX - it.fromX) * 1.8f }
        val horizontalLines = lines.filter { abs(it.toX - it.fromX) >= abs(it.toY - it.fromY) * 1.5f }

        val participants = if (boxes.isNotEmpty()) {
            boxes.sortedBy { min(it.fromX, it.toX) }.mapIndexed { idx, box ->
                val b = boxBounds(box)
                val name = findLabelInside(b, labels, "Service_${idx + 1}")
                SequenceParticipant("p${idx + 1}", name, (b[0] + b[2]) * 0.5f, b[1])
            }
        } else {
            verticalLines.sortedBy { (it.fromX + it.toX) * 0.5f }.mapIndexed { idx, vl ->
                val cx = (vl.fromX + vl.toX) * 0.5f
                val topY = min(vl.fromY, vl.toY)
                SequenceParticipant("p${idx + 1}", "Actor_${idx + 1}", cx, topY)
            }
        }

        val messages = ArrayList<SequenceMessage>()
        if (participants.size >= 2) {
            for ((idx, hl) in horizontalLines.sortedBy { (it.fromY + it.toY) * 0.5f }.withIndex()) {
                val fromP = participants.minByOrNull { abs(it.centerX - hl.fromX) } ?: continue
                val toP = participants.minByOrNull { abs(it.centerX - hl.toX) } ?: continue
                if (fromP.id == toP.id) continue
                val y = (hl.fromY + hl.toY) * 0.5f
                val midX = (hl.fromX + hl.toX) * 0.5f
                val label = findLabelInside(floatArrayOf(midX - 40f, y - 30f, midX + 40f, y + 10f), labels, "step_${idx + 1}()")
                val isReturn = hl.toX < hl.fromX
                messages += SequenceMessage(fromP.id, toP.id, y, label, isReturn)
            }
        }
        return SequenceDiagram(participants, messages)
    }
}

// ---- GitHub Issue / PR Linked Cards ----

internal enum class GitHubItemKind { ISSUE, PR }

internal data class GitHubRef(val owner: String, val repo: String, val number: Int, val kindHint: GitHubItemKind = GitHubItemKind.ISSUE) {
    val shortKey: String get() = "$owner/$repo#$number"
    val webUrl: String get() = "https://github.com/$owner/$repo/${if (kindHint == GitHubItemKind.PR) "pull" else "issues"}/$number"
    val apiUrl: String get() = "https://api.github.com/repos/$owner/$repo/issues/$number"
}

internal data class GitHubCard(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val x: Float = 80f,
    val y: Float = 80f,
    val width: Float = 380f,
    val height: Float = 136f,
    val owner: String,
    val repo: String,
    val number: Int,
    val kind: GitHubItemKind = GitHubItemKind.ISSUE,
    val title: String,
    val state: String = "open",
    val labels: List<String> = emptyList(),
    val assignees: List<String> = emptyList(),
    val url: String = "https://github.com/$owner/$repo/issues/$number",
    val syncedAt: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pageId", pageId)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("width", width.toDouble())
        .put("height", height.toDouble())
        .put("owner", owner)
        .put("repo", repo)
        .put("number", number)
        .put("kind", kind.name)
        .put("title", title)
        .put("state", state)
        .put("labels", JSONArray(labels))
        .put("assignees", JSONArray(assignees))
        .put("url", url)
        .put("syncedAt", syncedAt)

    companion object {
        private val URL_REGEX = Regex("https?://github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)/(issues|pull)/(\\d+)")
        private val SHORT_REGEX = Regex("^([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)#(\\d+)$")

        fun parseReference(input: String): GitHubRef? {
            val clean = input.trim()
            URL_REGEX.find(clean)?.let { m ->
                val kind = if (m.groupValues[3] == "pull") GitHubItemKind.PR else GitHubItemKind.ISSUE
                return GitHubRef(m.groupValues[1], m.groupValues[2], m.groupValues[4].toInt(), kind)
            }
            SHORT_REGEX.matchEntire(clean)?.let { m ->
                return GitHubRef(m.groupValues[1], m.groupValues[2], m.groupValues[3].toInt(), GitHubItemKind.ISSUE)
            }
            return null
        }

        fun fromGitHubApiJson(ref: GitHubRef, json: JSONObject, pageId: String, x: Float = 80f, y: Float = 80f): GitHubCard {
            val isPr = json.has("pull_request")
            val lbls = json.optJSONArray("labels")?.let { a ->
                (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name")?.takeIf { s -> s.isNotBlank() } }
            }.orEmpty()
            val users = json.optJSONArray("assignees")?.let { a ->
                (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("login")?.takeIf { s -> s.isNotBlank() } }
            }.orEmpty()
            return GitHubCard(
                pageId = pageId,
                x = x,
                y = y,
                owner = ref.owner,
                repo = ref.repo,
                number = json.optInt("number", ref.number),
                kind = if (isPr) GitHubItemKind.PR else ref.kindHint,
                title = json.optString("title", ref.shortKey),
                state = json.optString("state", "open"),
                labels = lbls,
                assignees = users,
                url = json.optString("html_url", ref.webUrl),
            )
        }

        /** Fetches live issue/PR metadata from GitHub REST API (public repos work without a token). */
        fun fetchLive(ref: GitHubRef, pageId: String, x: Float = 80f, y: Float = 80f, bearerToken: String? = null): GitHubCard? =
            runCatching {
                val conn = URL(ref.apiUrl).openConnection() as HttpURLConnection
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "Notesis")
                if (!bearerToken.isNullOrBlank()) conn.setRequestProperty("Authorization", "Bearer $bearerToken")
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                fromGitHubApiJson(ref, JSONObject(body), pageId, x, y)
            }.getOrNull()

        fun fromJson(json: JSONObject): GitHubCard = GitHubCard(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            pageId = json.optString("pageId", "page-1"),
            x = json.optDouble("x", 80.0).toFloat(),
            y = json.optDouble("y", 80.0).toFloat(),
            width = json.optDouble("width", 380.0).toFloat(),
            height = json.optDouble("height", 136.0).toFloat(),
            owner = json.optString("owner"),
            repo = json.optString("repo"),
            number = json.optInt("number", 0),
            kind = runCatching { GitHubItemKind.valueOf(json.optString("kind", "ISSUE")) }.getOrDefault(GitHubItemKind.ISSUE),
            title = json.optString("title"),
            state = json.optString("state", "open"),
            labels = json.optJSONArray("labels")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
            assignees = json.optJSONArray("assignees")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
            url = json.optString("url"),
            syncedAt = json.optLong("syncedAt", 0L),
        )
    }
}

// ---- Tighter Terminal + NoteCommands Integration ----

internal data class TerminalContextVars(
    val currentNoteId: String? = null,
    val currentPageNumber: Int = 1,
    val selectionRect: AllowedRegion? = null,
)

/**
 * Expands terminal shorthand variables (`@current`, `@page`, `@selection`) and
 * user-defined macros into executable NoteCommands lines.
 */
internal object TerminalEnhancements {
    fun expandContextVars(line: String, ctx: TerminalContextVars): String {
        var out = line
        if (!ctx.currentNoteId.isNullOrBlank()) {
            out = out.replace("@current", commandQuote(ctx.currentNoteId))
        }
        out = out.replace("@page", ctx.currentPageNumber.coerceAtLeast(1).toString())
        val sel = ctx.selectionRect
        if (sel != null) {
            val w = (sel.right - sel.left).coerceAtLeast(1f).toInt()
            val h = (sel.bottom - sel.top).coerceAtLeast(1f).toInt()
            out = out.replace("@selection", "${sel.left.toInt()},${sel.top.toInt()},$w,$h")
        }
        return out
    }

    /** Formats a list of notes as a crisp monospace ASCII table for terminal inspection. */
    fun formatNotesTable(notes: List<NoteMeta>): String {
        if (notes.isEmpty()) return "(no notes)"
        val short = shortIds(notes.map { it.id })
        val header = String.format("%-10s %-28s %-6s %-14s %s", "ID", "TITLE", "PAGES", "FOLDER", "TAGS")
        val sep = "-".repeat(header.length)
        return buildString {
            append(header).append('\n').append(sep)
            for (n in notes) {
                append('\n').append(
                    String.format(
                        "%-10s %-28s %-6d %-14s %s",
                        short[n.id] ?: n.id.take(8),
                        n.title.take(27),
                        n.pageCount,
                        n.folder.ifBlank { "/" }.take(13),
                        n.tags.joinToString(",") { "#$it" },
                    ),
                )
            }
        }
    }
}

/** Disk-backed terminal command macros (`macros.json`). */
internal class TerminalMacroStore(private val file: File) {
    private val lock = Any()

    fun list(): Map<String, String> = synchronized(lock) {
        if (!file.isFile) return@synchronized emptyMap()
        runCatching {
            val json = JSONObject(file.readText())
            val out = LinkedHashMap<String, String>()
            val keys = json.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k] = json.optString(k)
            }
            out
        }.getOrDefault(emptyMap())
    }

    fun define(name: String, template: String) = synchronized(lock) {
        val clean = name.trim()
        require(clean.isNotEmpty() && !clean.any { it.isWhitespace() }) { "Macro name must be a single word" }
        val next = LinkedHashMap(list())
        next[clean] = template.trim()
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(JSONObject(next as Map<*, *>).toString())
        replaceFileAtomically(tmp, file)
    }

    fun remove(name: String): Boolean = synchronized(lock) {
        val next = LinkedHashMap(list())
        if (next.remove(name.trim()) == null) return@synchronized false
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(JSONObject(next as Map<*, *>).toString())
        replaceFileAtomically(tmp, file)
        true
    }

    /** Expands `macroName arg1 arg2` using `$1`, `$2`, `$*` placeholders. */
    fun expand(line: String): String {
        val words = commandWords(line.trim()) ?: return line
        if (words.isEmpty()) return line
        val template = list()[words[0]] ?: return line
        var expanded = template
        val args = words.drop(1)
        expanded = expanded.replace("$*", args.joinToString(" ") { commandQuote(it) })
        for (i in args.indices) {
            expanded = expanded.replace("$${i + 1}", commandQuote(args[i]))
        }
        return expanded
    }
}

/** Renders syntax-highlighted code blocks and GitHub issue/PR cards on the canvas. */
internal class DevObjectsPainter {
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val codePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }
    private val uiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    private val rect = RectF()

    fun drawCodeBlock(canvas: Canvas, block: CodeBlockObject) {
        rect.set(block.x, block.y, block.x + block.width, block.y + block.height)
        bgPaint.color = if (block.darkTheme) 0xFF0F172A.toInt() else 0xFFF8FAFC.toInt()
        canvas.drawRoundRect(rect, 10f, 10f, bgPaint)
        borderPaint.color = if (block.darkTheme) 0xFF334155.toInt() else 0xFFCBD5E1.toInt()
        borderPaint.strokeWidth = 1.5f
        canvas.drawRoundRect(rect, 10f, 10f, borderPaint)

        // Header bar
        val headerH = 28f
        bgPaint.color = if (block.darkTheme) 0xFF1E293B.toInt() else 0xFFE2E8F0.toInt()
        canvas.drawRoundRect(block.x, block.y, block.x + block.width, block.y + headerH, 10f, 10f, bgPaint)
        uiPaint.textSize = 12f
        uiPaint.color = if (block.darkTheme) 0xFF94A3B8.toInt() else 0xFF334155.toInt()
        val headerText = if (block.title.isNotBlank()) "${block.title} · ${block.language.label}" else block.language.label
        canvas.drawText(headerText, block.x + 12f, block.y + 19f, uiPaint)

        // Syntax-highlighted lines clipped cleanly inside block
        canvas.save()
        canvas.clipRect(block.x + 6f, block.y + headerH + 2f, block.x + block.width - 6f, block.y + block.height - 6f)
        codePaint.textSize = 13f
        val lineH = 18f
        val gutterW = if (block.showLineNumbers) 32f else 8f
        val lines = SyntaxHighlighter.tokenize(block.code, block.language)
        var y = block.y + headerH + 18f
        for ((idx, tokens) in lines.withIndex()) {
            if (y - lineH > block.y + block.height) break
            if (block.showLineNumbers) {
                codePaint.color = 0xFF64748B.toInt()
                canvas.drawText((idx + 1).toString().padStart(2, ' '), block.x + 8f, y, codePaint)
            }
            var x = block.x + gutterW
            for (tok in tokens) {
                codePaint.color = SyntaxHighlighter.colorFor(tok.kind, block.darkTheme)
                canvas.drawText(tok.text, x, y, codePaint)
                x += codePaint.measureText(tok.text)
            }
            y += lineH
        }
        canvas.restore()
    }

    fun drawGitHubCard(canvas: Canvas, card: GitHubCard) {
        rect.set(card.x, card.y, card.x + card.width, card.y + card.height)
        bgPaint.color = 0xFFFFFFFF.toInt()
        canvas.drawRoundRect(rect, 10f, 10f, bgPaint)
        val openColor = if (card.state.equals("open", ignoreCase = true)) {
            if (card.kind == GitHubItemKind.PR) 0xFF16A34A.toInt() else 0xFF16A34A.toInt()
        } else 0xFF7C3AED.toInt()
        borderPaint.color = 0xFFCBD5E1.toInt()
        borderPaint.strokeWidth = 1.5f
        canvas.drawRoundRect(rect, 10f, 10f, borderPaint)
        // Left status accent bar
        bgPaint.color = openColor
        canvas.drawRoundRect(card.x, card.y, card.x + 6f, card.y + card.height, 4f, 4f, bgPaint)
        uiPaint.textSize = 11f
        uiPaint.color = openColor
        val badge = "${if (card.kind == GitHubItemKind.PR) "PR" else "ISSUE"} · ${card.owner}/${card.repo}#${card.number} · ${card.state.uppercase()}"
        canvas.drawText(badge, card.x + 16f, card.y + 24f, uiPaint)
        uiPaint.textSize = 15f
        uiPaint.color = 0xFF0F172A.toInt()
        canvas.drawText(card.title.take(42), card.x + 16f, card.y + 52f, uiPaint)
        if (card.labels.isNotEmpty()) {
            uiPaint.textSize = 11f
            uiPaint.color = 0xFF475569.toInt()
            canvas.drawText(card.labels.joinToString("  •  ") { "#$it" }.take(54), card.x + 16f, card.y + 82f, uiPaint)
        }
    }
}
