package com.notesis

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/*
 * Handwriting for agents: text turned into real ink, letter by letter, in the
 * shape of a handwriting font (HandFonts.kt). Each character's template is
 * the font's glyph drawn once, thinned to its centre line and traced into a
 * few strokes, so what an agent writes is drawn with the pen like anything
 * else on the page: erased, lassoed, recoloured and undone the same way.
 * Hangul, Latin letters, digits, symbols and maths signs all come from the
 * font, or from the system's fonts where it has no glyph.
 *
 * Everything here is pure, on boolean grids and points, so it is tested on
 * the JVM; HandFonts draws the glyphs.
 */

/** One character's template: strokes in em units (1 = the font size), the baseline at y = 0, and how far it advances. */
internal class GlyphTemplate(val strokes: List<List<FloatArray>>, val advance: Float)

/** Text laid out as ink, in page units from its own top-left corner. */
internal class HandwrittenText(val strokes: List<List<FloatArray>>, val width: Float, val height: Float, val penWidth: Float)

/**
 * Thins [grid] ([w] × [h], row by row, true = ink) to lines one pixel wide
 * (Zhang and Suen's method), in place, and returns it.
 */
internal fun thin(grid: BooleanArray, w: Int, h: Int): BooleanArray {
    fun at(x: Int, y: Int) = x in 0 until w && y in 0 until h && grid[y * w + x]
    val remove = ArrayList<Int>()
    var changed = true
    while (changed) {
        changed = false
        for (pass in 0..1) {
            remove.clear()
            for (y in 0 until h) for (x in 0 until w) {
                if (!grid[y * w + x]) continue
                val p2 = at(x, y - 1); val p3 = at(x + 1, y - 1); val p4 = at(x + 1, y); val p5 = at(x + 1, y + 1)
                val p6 = at(x, y + 1); val p7 = at(x - 1, y + 1); val p8 = at(x - 1, y); val p9 = at(x - 1, y - 1)
                val ring = booleanArrayOf(p2, p3, p4, p5, p6, p7, p8, p9, p2)
                val b = ring.take(8).count { it }
                if (b < 2 || b > 6) continue
                var a = 0
                for (i in 0 until 8) if (!ring[i] && ring[i + 1]) a++
                if (a != 1) continue
                val ok = if (pass == 0) !(p2 && p4 && p6) && !(p4 && p6 && p8) else !(p2 && p4 && p8) && !(p2 && p6 && p8)
                if (ok) remove += y * w + x
            }
            if (remove.isNotEmpty()) { changed = true; for (i in remove) grid[i] = false }
        }
    }
    return grid
}

/**
 * The thinned [grid]'s lines as polylines of pixel centres: walked from each
 * end and each fork to the next, then any loop left over. Every pixel step is
 * taken once.
 */
internal fun traceSkeleton(grid: BooleanArray, w: Int, h: Int): List<List<FloatArray>> {
    fun on(x: Int, y: Int) = x in 0 until w && y in 0 until h && grid[y * w + x]
    val dx = intArrayOf(1, 1, 0, -1, -1, -1, 0, 1)
    val dy = intArrayOf(0, 1, 1, 1, 0, -1, -1, -1)
    fun neighbours(i: Int): List<Int> {
        val x = i % w; val y = i / w
        val out = ArrayList<Int>(8)
        for (k in 0 until 8) {
            val nx = x + dx[k]; val ny = y + dy[k]
            if (!on(nx, ny)) continue
            // A diagonal step where a straight one reaches the same place is the corner of an L, not a branch.
            if (dx[k] != 0 && dy[k] != 0 && (on(x + dx[k], y) || on(x, y + dy[k]))) continue
            out += ny * w + nx
        }
        return out
    }
    val used = HashSet<Long>()
    fun key(a: Int, b: Int): Long = if (a < b) a.toLong() * w * h + b else b.toLong() * w * h + a
    fun point(i: Int) = floatArrayOf(i % w + 0.5f, i / w + 0.5f)
    val lines = ArrayList<List<FloatArray>>()
    fun walk(start: Int, first: Int) {
        val line = arrayListOf(point(start))
        var prev = start
        var cur = first
        used += key(prev, cur)
        while (true) {
            line += point(cur)
            val next = neighbours(cur).filter { it != prev && key(cur, it) !in used }
            if (neighbours(cur).size != 2 || next.isEmpty()) break
            prev = cur
            cur = next[0]
            used += key(prev, cur)
        }
        lines += line
    }
    val pixels = (0 until w * h).filter { grid[it] }
    // From the ends and forks first, so lines run between them whole.
    for (i in pixels) if (neighbours(i).size != 2) for (n in neighbours(i)) if (key(i, n) !in used) walk(i, n)
    // What is left is loops: an o, a ㅇ.
    for (i in pixels) for (n in neighbours(i)) if (key(i, n) !in used) walk(i, n)
    // A dot on its own.
    for (i in pixels) if (neighbours(i).isEmpty()) lines += listOf(point(i), floatArrayOf(i % w + 0.6f, i / w + 0.5f))
    return lines
}

/** [line] with points within [epsilon] of the straight line between their neighbours left out (Ramer, Douglas and Peucker). */
internal fun simplify(line: List<FloatArray>, epsilon: Float): List<FloatArray> {
    if (line.size < 3) return line
    var worst = 0f
    var at = 0
    val a = line.first(); val b = line.last()
    val len = hypot(b[0] - a[0], b[1] - a[1])
    for (i in 1 until line.lastIndex) {
        val p = line[i]
        val d = if (len < 1e-4f) hypot(p[0] - a[0], p[1] - a[1])
            else abs((b[0] - a[0]) * (a[1] - p[1]) - (a[0] - p[0]) * (b[1] - a[1])) / len
        if (d > worst) { worst = d; at = i }
    }
    if (worst <= epsilon) return listOf(a, b)
    return simplify(line.subList(0, at + 1), epsilon).dropLast(1) + simplify(line.subList(at, line.size), epsilon)
}

private fun length(line: List<FloatArray>): Float {
    var total = 0f
    for (i in 1 until line.size) total += hypot(line[i][0] - line[i - 1][0], line[i][1] - line[i - 1][1])
    return total
}

/**
 * A glyph drawn into [grid] ([w] × [h] pixels, the baseline at [baseline],
 * [em] pixels to the font size) made into a template: thinned, traced, short
 * spurs left out, simplified, and scaled to em units. Also returns how thick
 * the glyph's strokes were, in em, for the pen.
 */
internal fun glyphTemplate(grid: BooleanArray, w: Int, h: Int, baseline: Float, em: Float, advancePx: Float): Pair<GlyphTemplate, Float> {
    val ink = grid.count { it }
    thin(grid, w, h)
    val skeleton = grid.count { it }
    val thickness = if (skeleton > 0) ink.toFloat() / skeleton else 1f
    val traced = traceSkeleton(grid, w, h)
    // Thinning leaves little hairs where a stroke ends or bends; a stroke shorter than the pen is thick is one.
    // A glyph that is all small strokes (a full stop, a colon) keeps them: they are the glyph.
    val small = traced.sumOf { length(it).toDouble() } < thickness * 3
    val lines = (if (small) traced else traced.filter { length(it) >= max(1.5f, thickness * 0.9f) })
        .map { line -> simplify(line, 0.7f).map { p -> floatArrayOf(p[0] / em, (p[1] - baseline) / em) } }
    return GlyphTemplate(lines, advancePx / em) to thickness / em
}

/**
 * [text] laid out from [glyph] templates at [size] page units: words wrapped
 * at [wrapWidth] (0 for no wrapping), a new line at each \n, lines [lineSpacing]
 * times the size apart. [penEm] is the pen's width in em.
 */
internal fun layOutHandwriting(
    text: String, size: Float, wrapWidth: Float, lineSpacing: Float, penEm: Float,
    glyph: (String) -> GlyphTemplate,
): HandwrittenText {
    val strokes = ArrayList<List<FloatArray>>()
    val lineHeight = size * lineSpacing
    var y = size // the first baseline, one size down from the top
    var widest = 0f
    for (paragraph in text.split('\n')) {
        var x = 0f
        // Words, so a line breaks between them rather than inside one; Hangul breaks anywhere, as Korean does.
        val words = Regex("""\S+|\s+""").findAll(paragraph).map { it.value }.toList()
        for (word in words) {
            val chars = graphemes(word)
            val advance = chars.sumOf { glyph(it).advance.toDouble() }.toFloat() * size
            if (word.isBlank()) { if (x > 0f) x += advance; continue }
            if (wrapWidth > 0f && x > 0f && x + advance > wrapWidth) { widest = max(widest, x); x = 0f; y += lineHeight }
            for (c in chars) {
                val g = glyph(c)
                val step = g.advance * size
                if (wrapWidth > 0f && x > 0f && x + step > wrapWidth) { widest = max(widest, x); x = 0f; y += lineHeight }
                for (s in g.strokes) strokes += s.map { p -> floatArrayOf(x + p[0] * size, y + p[1] * size) }
                x += step
            }
        }
        widest = max(widest, x)
        y += lineHeight
    }
    val height = y - lineHeight + size * 0.35f
    return HandwrittenText(strokes, widest, height, (penEm * size).coerceIn(0.6f, 12f))
}

/** [text] split into what is drawn as one character: a code point with any combining marks after it. */
internal fun graphemes(text: String): List<String> {
    val out = ArrayList<String>()
    var i = 0
    while (i < text.length) {
        var end = i + Character.charCount(text.codePointAt(i))
        while (end < text.length && Character.getType(text.codePointAt(end)).let {
                it == Character.NON_SPACING_MARK.toInt() || it == Character.ENCLOSING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt()
            }) end += Character.charCount(text.codePointAt(end))
        out += text.substring(i, end)
        i = end
    }
    return out
}
