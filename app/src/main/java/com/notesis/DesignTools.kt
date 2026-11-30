package com.notesis

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/*
 * Design domain toolkit (Section D - Design):
 * 1) Editable Vector Shapes (Rect, RoundedRect, Ellipse, Polygon, Star, Line,
 *    Arrow, Cubic Bezier paths with live vertex editing).
 * 2) Artboards / Frames with device/slide/print presets & presenter notes.
 * 3) Reusable Symbols / Components (Master -> live Instances with overrides).
 * 4) Configurable Grid & Magnetic Smart Snapping with alignment guide lines.
 * 5) Color Palettes & HSL color harmony generator.
 * 6) Crisp SVG 1.1 export (`<defs><symbol>`, `<use>`, vector paths) AND
 *    Figma-compatible JSON node-tree bundle export.
 */

internal enum class VectorShapeKind { RECTANGLE, ROUNDED_RECT, ELLIPSE, POLYGON, STAR, LINE, ARROW, BEZIER_PATH }

internal data class VectorPoint(
    val x: Float,
    val y: Float,
    val handleInX: Float = x,
    val handleInY: Float = y,
    val handleOutX: Float = x,
    val handleOutY: Float = y,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("x", x.toDouble()).put("y", y.toDouble())
        .put("ix", handleInX.toDouble()).put("iy", handleInY.toDouble())
        .put("ox", handleOutX.toDouble()).put("oy", handleOutY.toDouble())

    companion object {
        fun fromJson(json: JSONObject): VectorPoint {
            val x = json.optDouble("x", 0.0).toFloat()
            val y = json.optDouble("y", 0.0).toFloat()
            return VectorPoint(
                x = x, y = y,
                handleInX = json.optDouble("ix", x.toDouble()).toFloat(),
                handleInY = json.optDouble("iy", y.toDouble()).toFloat(),
                handleOutX = json.optDouble("ox", x.toDouble()).toFloat(),
                handleOutY = json.optDouble("oy", y.toDouble()).toFloat(),
            )
        }
    }
}

internal data class VectorShapeObject(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val kind: VectorShapeKind = VectorShapeKind.RECTANGLE,
    val name: String = "",
    val x: Float = 80f,
    val y: Float = 80f,
    val width: Float = 160f,
    val height: Float = 100f,
    val rotation: Float = 0f,
    val cornerRadius: Float = 12f,
    val sides: Int = 5,
    val fillColor: Int = 0x332563EB,
    val strokeColor: Int = 0xFF2563EB.toInt(),
    val strokeWidth: Float = 2.5f,
    val dashPattern: List<Float> = emptyList(),
    val opacity: Float = 1f,
    val points: List<VectorPoint> = emptyList(),
    val closed: Boolean = true,
) {
    fun moveVertex(index: Int, newX: Float, newY: Float): VectorShapeObject {
        if (index !in points.indices) return this
        val p = points[index]
        val dx = newX - p.x
        val dy = newY - p.y
        val updated = points.toMutableList()
        updated[index] = p.copy(
            x = newX, y = newY,
            handleInX = p.handleInX + dx, handleInY = p.handleInY + dy,
            handleOutX = p.handleOutX + dx, handleOutY = p.handleOutY + dy,
        )
        return copy(points = updated)
    }

    fun insertVertex(index: Int, pt: VectorPoint): VectorShapeObject {
        val list = points.toMutableList()
        list.add(index.coerceIn(0, list.size), pt)
        return copy(points = list)
    }

    /** Generates polygon/star vertex list in page coordinates. */
    fun computedPolygonVertices(): List<Pair<Float, Float>> {
        val cx = x + width * 0.5f
        val cy = y + height * 0.5f
        val rx = width * 0.5f
        val ry = height * 0.5f
        return when (kind) {
            VectorShapeKind.POLYGON -> {
                val n = sides.coerceAtLeast(3)
                (0 until n).map { i ->
                    val a = -PI / 2.0 + 2.0 * PI * i / n
                    (cx + cos(a).toFloat() * rx) to (cy + sin(a).toFloat() * ry)
                }
            }
            VectorShapeKind.STAR -> {
                val n = sides.coerceAtLeast(4)
                (0 until n * 2).map { i ->
                    val a = -PI / 2.0 + PI * i / n
                    val rScale = if (i % 2 == 0) 1f else 0.45f
                    (cx + cos(a).toFloat() * rx * rScale) to (cy + sin(a).toFloat() * ry * rScale)
                }
            }
            else -> points.map { it.x to it.y }
        }
    }

    fun toSvgPathData(): String = buildString {
        when (kind) {
            VectorShapeKind.BEZIER_PATH -> {
                if (points.isEmpty()) return ""
                append(String.format(Locale.US, "M %.2f %.2f", points[0].x, points[0].y))
                for (i in 1 until points.size) {
                    val prev = points[i - 1]
                    val cur = points[i]
                    append(String.format(Locale.US, " C %.2f %.2f %.2f %.2f %.2f %.2f", prev.handleOutX, prev.handleOutY, cur.handleInX, cur.handleInY, cur.x, cur.y))
                }
                if (closed && points.size > 2) append(" Z")
            }
            VectorShapeKind.POLYGON, VectorShapeKind.STAR -> {
                val verts = computedPolygonVertices()
                verts.forEachIndexed { idx, (vx, vy) ->
                    append(if (idx == 0) "M " else " L ")
                    append(String.format(Locale.US, "%.2f %.2f", vx, vy))
                }
                if (verts.isNotEmpty()) append(" Z")
            }
            VectorShapeKind.LINE, VectorShapeKind.ARROW -> {
                append(String.format(Locale.US, "M %.2f %.2f L %.2f %.2f", x, y, x + width, y + height))
            }
            else -> {
                append(String.format(Locale.US, "M %.2f %.2f H %.2f V %.2f H %.2f Z", x, y, x + width, y + height, x))
            }
        }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pageId", pageId)
        .put("kind", kind.name)
        .put("name", name)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("width", width.toDouble())
        .put("height", height.toDouble())
        .put("rotation", rotation.toDouble())
        .put("cornerRadius", cornerRadius.toDouble())
        .put("sides", sides)
        .put("fillColor", fillColor)
        .put("strokeColor", strokeColor)
        .put("strokeWidth", strokeWidth.toDouble())
        .put("dashPattern", JSONArray(dashPattern.map { it.toDouble() }))
        .put("opacity", opacity.toDouble())
        .put("points", JSONArray(points.map { it.toJson() }))
        .put("closed", closed)

    companion object {
        fun fromJson(json: JSONObject): VectorShapeObject = VectorShapeObject(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            pageId = json.optString("pageId", "page-1"),
            kind = runCatching { VectorShapeKind.valueOf(json.optString("kind", "RECTANGLE")) }.getOrDefault(VectorShapeKind.RECTANGLE),
            name = json.optString("name"),
            x = json.optDouble("x", 80.0).toFloat(),
            y = json.optDouble("y", 80.0).toFloat(),
            width = json.optDouble("width", 160.0).toFloat(),
            height = json.optDouble("height", 100.0).toFloat(),
            rotation = json.optDouble("rotation", 0.0).toFloat(),
            cornerRadius = json.optDouble("cornerRadius", 12.0).toFloat(),
            sides = json.optInt("sides", 5),
            fillColor = json.optInt("fillColor", 0x332563EB),
            strokeColor = json.optInt("strokeColor", 0xFF2563EB.toInt()),
            strokeWidth = json.optDouble("strokeWidth", 2.5).toFloat(),
            dashPattern = json.optJSONArray("dashPattern")?.let { a -> (0 until a.length()).map { a.optDouble(it, 4.0).toFloat() } }.orEmpty(),
            opacity = json.optDouble("opacity", 1.0).toFloat().coerceIn(0f, 1f),
            points = json.optJSONArray("points")?.let { a -> (0 until a.length()).map { VectorPoint.fromJson(a.getJSONObject(it)) } }.orEmpty(),
            closed = json.optBoolean("closed", true),
        )
    }
}

// ---- Artboards / Frames (also shared with Presentation Mode!) ----

internal enum class ArtboardPreset(val label: String, val width: Float, val height: Float) {
    SLIDE_16_9("Slide 16:9", 1280f, 720f),
    DESKTOP("Desktop 1440", 1440f, 900f),
    TABLET("Tablet 16:10", 1024f, 640f),
    MOBILE("Mobile 390", 390f, 844f),
    A4_PORTRAIT("A4 Portrait", Page.A4_WIDTH, Page.A4_HEIGHT),
    SQUARE("Square 1:1", 800f, 800f),
}

internal data class ArtboardFrame(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val name: String,
    val orderIndex: Int = 0,
    val x: Float = 60f,
    val y: Float = 60f,
    val width: Float = ArtboardPreset.SLIDE_16_9.width,
    val height: Float = ArtboardPreset.SLIDE_16_9.height,
    val backgroundColor: Int = 0xFFFFFFFF.toInt(),
    val presenterNotes: String = "",
) {
    fun toViewportRect(): ViewportRect = ViewportRect(pageId, x, y, x + width, y + height, zoom = 1f)

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pageId", pageId)
        .put("name", name)
        .put("orderIndex", orderIndex)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("width", width.toDouble())
        .put("height", height.toDouble())
        .put("backgroundColor", backgroundColor)
        .put("presenterNotes", presenterNotes)

    companion object {
        fun fromJson(json: JSONObject): ArtboardFrame = ArtboardFrame(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            pageId = json.optString("pageId", "page-1"),
            name = json.optString("name", "Frame"),
            orderIndex = json.optInt("orderIndex", 0),
            x = json.optDouble("x", 60.0).toFloat(),
            y = json.optDouble("y", 60.0).toFloat(),
            width = json.optDouble("width", 1280.0).toFloat(),
            height = json.optDouble("height", 720.0).toFloat(),
            backgroundColor = json.optInt("backgroundColor", 0xFFFFFFFF.toInt()),
            presenterNotes = json.optString("presenterNotes"),
        )
    }
}

// ---- Reusable Symbols / Components ----

internal data class SymbolMaster(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val width: Float = 160f,
    val height: Float = 80f,
    /** Shapes in local symbol coordinates (0..width, 0..height). */
    val shapes: List<VectorShapeObject> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("width", width.toDouble())
        .put("height", height.toDouble())
        .put("shapes", JSONArray(shapes.map { it.toJson() }))

    companion object {
        fun fromJson(json: JSONObject): SymbolMaster = SymbolMaster(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = json.optString("name", "Symbol"),
            width = json.optDouble("width", 160.0).toFloat(),
            height = json.optDouble("height", 80.0).toFloat(),
            shapes = json.optJSONArray("shapes")?.let { a -> (0 until a.length()).map { VectorShapeObject.fromJson(a.getJSONObject(it)) } }.orEmpty(),
        )
    }
}

internal data class SymbolInstance(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val masterId: String,
    val x: Float,
    val y: Float,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val fillOverride: Int? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pageId", pageId)
        .put("masterId", masterId)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("scaleX", scaleX.toDouble())
        .put("scaleY", scaleY.toDouble())
        .apply { fillOverride?.let { put("fillOverride", it) } }

    companion object {
        fun fromJson(json: JSONObject): SymbolInstance = SymbolInstance(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            pageId = json.optString("pageId", "page-1"),
            masterId = json.getString("masterId"),
            x = json.optDouble("x", 0.0).toFloat(),
            y = json.optDouble("y", 0.0).toFloat(),
            scaleX = json.optDouble("scaleX", 1.0).toFloat(),
            scaleY = json.optDouble("scaleY", 1.0).toFloat(),
            fillOverride = if (json.has("fillOverride")) json.optInt("fillOverride") else null,
        )
    }
}

/** Resolves a [SymbolInstance] against its live [SymbolMaster] so master edits propagate everywhere. */
internal fun resolveSymbolInstance(instance: SymbolInstance, masters: Map<String, SymbolMaster>): List<VectorShapeObject> {
    val master = masters[instance.masterId] ?: return emptyList()
    return master.shapes.map { s ->
        s.copy(
            id = "${instance.id}:${s.id}",
            pageId = instance.pageId,
            x = instance.x + s.x * instance.scaleX,
            y = instance.y + s.y * instance.scaleY,
            width = s.width * instance.scaleX,
            height = s.height * instance.scaleY,
            fillColor = instance.fillOverride ?: s.fillColor,
        )
    }
}

// ---- Grid & Smart Snap ----

internal data class GridSnapConfig(
    val showGrid: Boolean = true,
    val gridStep: Float = 20f,
    val snapToGrid: Boolean = true,
    val snapToObjects: Boolean = true,
    val snapThreshold: Float = 8f,
)

internal data class SnapBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

internal data class SnapGuideLine(val horizontal: Boolean, val position: Float, val start: Float, val end: Float)

internal data class SnapResult(val x: Float, val y: Float, val guides: List<SnapGuideLine>)

internal object GridSnapEngine {
    fun snap(box: SnapBox, others: List<SnapBox>, config: GridSnapConfig): SnapResult {
        var x = box.left
        var y = box.top
        val guides = ArrayList<SnapGuideLine>()

        var snappedX = false
        var snappedY = false
        if (config.snapToObjects && others.isNotEmpty()) {
            var bestDx = config.snapThreshold + 1f
            var bestGuideX: SnapGuideLine? = null
            var bestDy = config.snapThreshold + 1f
            var bestGuideY: SnapGuideLine? = null

            val myXs = floatArrayOf(box.left, box.centerX, box.right)
            val myYs = floatArrayOf(box.top, box.centerY, box.bottom)
            for (o in others) {
                val otherXs = floatArrayOf(o.left, o.centerX, o.right)
                for (mx in myXs) for (ox in otherXs) {
                    val d = ox - mx
                    if (abs(d) <= config.snapThreshold && abs(d) < abs(bestDx)) {
                        bestDx = d
                        bestGuideX = SnapGuideLine(false, ox, minOf(box.top, o.top), maxOf(box.bottom, o.bottom))
                    }
                }
                val otherYs = floatArrayOf(o.top, o.centerY, o.bottom)
                for (my in myYs) for (oy in otherYs) {
                    val d = oy - my
                    if (abs(d) <= config.snapThreshold && abs(d) < abs(bestDy)) {
                        bestDy = d
                        bestGuideY = SnapGuideLine(true, oy, minOf(box.left, o.left), maxOf(box.right, o.right))
                    }
                }
            }
            if (bestGuideX != null) {
                x += bestDx
                guides += bestGuideX
                snappedX = true
            }
            if (bestGuideY != null) {
                y += bestDy
                guides += bestGuideY
                snappedY = true
            }
        }
        if (config.snapToGrid && config.gridStep > 0f) {
            if (!snappedX) {
                val gx = round(x / config.gridStep) * config.gridStep
                if (abs(gx - x) <= config.snapThreshold) x = gx
            }
            if (!snappedY) {
                val gy = round(y / config.gridStep) * config.gridStep
                if (abs(gy - y) <= config.snapThreshold) y = gy
            }
        }
        return SnapResult(x, y, guides)
    }
}

// ---- Color Palettes & HSL Harmony ----

internal data class DesignPalette(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val colors: List<Int>,
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("name", name).put("colors", JSONArray(colors))

    companion object {
        fun fromJson(json: JSONObject): DesignPalette = DesignPalette(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = json.optString("name", "Palette"),
            colors = json.optJSONArray("colors")?.let { a -> (0 until a.length()).map { a.getInt(it) } }.orEmpty(),
        )
    }
}

internal object ColorHarmony {
    /** Converts HSL (h: 0..360, s: 0..1, l: 0..1) into opaque ARGB Int without Android dependencies. */
    fun hslToArgb(h: Float, s: Float, l: Float): Int {
        val hue = ((h % 360f) + 360f) % 360f
        val sat = s.coerceIn(0f, 1f)
        val light = l.coerceIn(0f, 1f)
        val c = (1f - abs(2f * light - 1f)) * sat
        val x = c * (1f - abs((hue / 60f) % 2f - 1f))
        val m = light - c * 0.5f
        val (r1, g1, b1) = when {
            hue < 60f -> Triple(c, x, 0f)
            hue < 120f -> Triple(x, c, 0f)
            hue < 180f -> Triple(0f, c, x)
            hue < 240f -> Triple(0f, x, c)
            hue < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun argbToHsl(argb: Int): FloatArray {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val d = max - min
        val l = (max + min) * 0.5f
        val s = if (d == 0f) 0f else d / (1f - abs(2f * l - 1f))
        val h = when {
            d == 0f -> 0f
            max == r -> 60f * (((g - b) / d) % 6f)
            max == g -> 60f * (((b - r) / d) + 2f)
            else -> 60f * (((r - g) / d) + 4f)
        }
        return floatArrayOf(((h % 360f) + 360f) % 360f, s, l)
    }

    fun triadic(seedArgb: Int): List<Int> {
        val (h, s, l) = argbToHsl(seedArgb)
        return listOf(seedArgb, hslToArgb(h + 120f, s, l), hslToArgb(h + 240f, s, l))
    }

    fun analogous(seedArgb: Int): List<Int> {
        val (h, s, l) = argbToHsl(seedArgb)
        return listOf(hslToArgb(h - 30f, s, l), seedArgb, hslToArgb(h + 30f, s, l))
    }

    fun complementary(seedArgb: Int): List<Int> {
        val (h, s, l) = argbToHsl(seedArgb)
        return listOf(seedArgb, hslToArgb(h + 180f, s, l))
    }
}

// ---- SVG & Figma Bundle Export ----

internal object DesignExporter {
    private fun hexRgb(argb: Int): String = String.format(Locale.US, "#%06X", argb and 0xFFFFFF)
    private fun alphaFloat(argb: Int): Float = ((argb ushr 24) and 0xFF) / 255f
    private fun xmlEsc(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    /** Exports artboards, reusable symbols, vector shapes, and text boxes to clean SVG 1.1. */
    fun exportToSvg(
        width: Float,
        height: Float,
        artboards: List<ArtboardFrame>,
        shapes: List<VectorShapeObject>,
        symbols: List<SymbolMaster> = emptyList(),
        instances: List<SymbolInstance> = emptyList(),
        texts: List<Triple<Float, Float, String>> = emptyList(),
    ): String = buildString {
        append(String.format(Locale.US, "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"%.0f\" height=\"%.0f\" viewBox=\"0 0 %.0f %.0f\">\n", width, height, width, height))
        if (symbols.isNotEmpty()) {
            append("  <defs>\n")
            for (sym in symbols) {
                append(String.format(Locale.US, "    <symbol id=\"sym-%s\" viewBox=\"0 0 %.1f %.1f\">\n", xmlEsc(sym.id), sym.width, sym.height))
                for (s in sym.shapes) append("      ").append(shapeSvgElement(s)).append('\n')
                append("    </symbol>\n")
            }
            append("  </defs>\n")
        }
        for (ab in artboards.sortedBy { it.orderIndex }) {
            append(String.format(Locale.US, "  <g id=\"artboard-%s\" data-name=\"%s\">\n", xmlEsc(ab.id), xmlEsc(ab.name)))
            append(String.format(Locale.US, "    <rect x=\"%.2f\" y=\"%.2f\" width=\"%.2f\" height=\"%.2f\" fill=\"%s\" stroke=\"#CBD5E1\" stroke-width=\"1\"/>\n", ab.x, ab.y, ab.width, ab.height, hexRgb(ab.backgroundColor)))
            append("  </g>\n")
        }
        for (s in shapes) append("  ").append(shapeSvgElement(s)).append('\n')
        for (inst in instances) {
            val master = symbols.firstOrNull { it.id == inst.masterId }
            val w = (master?.width ?: 100f) * inst.scaleX
            val h = (master?.height ?: 100f) * inst.scaleY
            append(String.format(Locale.US, "  <use href=\"#sym-%s\" x=\"%.2f\" y=\"%.2f\" width=\"%.2f\" height=\"%.2f\"/>\n", xmlEsc(inst.masterId), inst.x, inst.y, w, h))
        }
        for ((tx, ty, str) in texts) {
            append(String.format(Locale.US, "  <text x=\"%.2f\" y=\"%.2f\" font-family=\"sans-serif\" font-size=\"16\" fill=\"#0F172A\">%s</text>\n", tx, ty, xmlEsc(str)))
        }
        append("</svg>\n")
    }

    private fun shapeSvgElement(s: VectorShapeObject): String {
        val fillHex = hexRgb(s.fillColor)
        val fillOp = alphaFloat(s.fillColor) * s.opacity
        val strokeHex = hexRgb(s.strokeColor)
        val strokeOp = alphaFloat(s.strokeColor) * s.opacity
        val dash = if (s.dashPattern.isNotEmpty()) " stroke-dasharray=\"${s.dashPattern.joinToString(",")}\"" else ""
        return when (s.kind) {
            VectorShapeKind.RECTANGLE, VectorShapeKind.ROUNDED_RECT -> {
                val r = if (s.kind == VectorShapeKind.ROUNDED_RECT) s.cornerRadius else 0f
                String.format(Locale.US, "<rect id=\"%s\" x=\"%.2f\" y=\"%.2f\" width=\"%.2f\" height=\"%.2f\" rx=\"%.2f\" fill=\"%s\" fill-opacity=\"%.2f\" stroke=\"%s\" stroke-opacity=\"%.2f\" stroke-width=\"%.2f\"%s/>", xmlEsc(s.id), s.x, s.y, s.width, s.height, r, fillHex, fillOp, strokeHex, strokeOp, s.strokeWidth, dash)
            }
            VectorShapeKind.ELLIPSE -> String.format(Locale.US, "<ellipse id=\"%s\" cx=\"%.2f\" cy=\"%.2f\" rx=\"%.2f\" ry=\"%.2f\" fill=\"%s\" fill-opacity=\"%.2f\" stroke=\"%s\" stroke-opacity=\"%.2f\" stroke-width=\"%.2f\"%s/>", xmlEsc(s.id), s.x + s.width * 0.5f, s.y + s.height * 0.5f, s.width * 0.5f, s.height * 0.5f, fillHex, fillOp, strokeHex, strokeOp, s.strokeWidth, dash)
            else -> String.format(Locale.US, "<path id=\"%s\" d=\"%s\" fill=\"%s\" fill-opacity=\"%.2f\" stroke=\"%s\" stroke-opacity=\"%.2f\" stroke-width=\"%.2f\"%s/>", xmlEsc(s.id), s.toSvgPathData(), if (s.kind == VectorShapeKind.LINE || s.kind == VectorShapeKind.ARROW) "none" else fillHex, fillOp, strokeHex, strokeOp, s.strokeWidth, dash)
        }
    }

    /**
     * Exports a Figma-compatible JSON document node tree (`DOCUMENT` -> `CANVAS` ->
     * `FRAME` artboards, `COMPONENT` symbols, `INSTANCE` refs, `RECTANGLE`/`ELLIPSE`/`VECTOR`/`TEXT`)
     * ready for Figma REST/Plugin import alongside SVG.
     */
    fun exportToFigmaJson(
        documentName: String,
        artboards: List<ArtboardFrame>,
        shapes: List<VectorShapeObject>,
        symbols: List<SymbolMaster> = emptyList(),
        instances: List<SymbolInstance> = emptyList(),
    ): JSONObject {
        fun figmaPaint(argb: Int): JSONObject = JSONObject()
            .put("type", "SOLID")
            .put("opacity", alphaFloat(argb).toDouble())
            .put("color", JSONObject()
                .put("r", (((argb ushr 16) and 0xFF) / 255.0))
                .put("g", (((argb ushr 8) and 0xFF) / 255.0))
                .put("b", ((argb and 0xFF) / 255.0))
                .put("a", 1.0))

        fun shapeNode(s: VectorShapeObject): JSONObject = JSONObject()
            .put("id", s.id)
            .put("name", s.name.ifBlank { s.kind.name })
            .put("type", when (s.kind) {
                VectorShapeKind.RECTANGLE, VectorShapeKind.ROUNDED_RECT -> "RECTANGLE"
                VectorShapeKind.ELLIPSE -> "ELLIPSE"
                VectorShapeKind.STAR -> "STAR"
                VectorShapeKind.POLYGON -> "REGULAR_POLYGON"
                VectorShapeKind.LINE -> "LINE"
                else -> "VECTOR"
            })
            .put("absoluteBoundingBox", JSONObject().put("x", s.x.toDouble()).put("y", s.y.toDouble()).put("width", s.width.toDouble()).put("height", s.height.toDouble()))
            .put("cornerRadius", if (s.kind == VectorShapeKind.ROUNDED_RECT) s.cornerRadius.toDouble() else 0.0)
            .put("fills", JSONArray().put(figmaPaint(s.fillColor)))
            .put("strokes", JSONArray().put(figmaPaint(s.strokeColor)))
            .put("strokeWeight", s.strokeWidth.toDouble())
            .put("opacity", s.opacity.toDouble())
            .put("svgPath", s.toSvgPathData())

        val canvasChildren = JSONArray()
        for (ab in artboards.sortedBy { it.orderIndex }) {
            val frameChildren = JSONArray()
            for (s in shapes) {
                if (s.x >= ab.x && s.y >= ab.y && s.x + s.width <= ab.x + ab.width && s.y + s.height <= ab.y + ab.height) {
                    frameChildren.put(shapeNode(s))
                }
            }
            canvasChildren.put(
                JSONObject()
                    .put("id", ab.id)
                    .put("name", ab.name)
                    .put("type", "FRAME")
                    .put("absoluteBoundingBox", JSONObject().put("x", ab.x.toDouble()).put("y", ab.y.toDouble()).put("width", ab.width.toDouble()).put("height", ab.height.toDouble()))
                    .put("fills", JSONArray().put(figmaPaint(ab.backgroundColor)))
                    .put("children", frameChildren),
            )
        }
        // Loose shapes outside artboards
        for (s in shapes) {
            val insideAny = artboards.any { ab -> s.x >= ab.x && s.y >= ab.y && s.x + s.width <= ab.x + ab.width && s.y + s.height <= ab.y + ab.height }
            if (!insideAny) canvasChildren.put(shapeNode(s))
        }
        for (sym in symbols) {
            canvasChildren.put(
                JSONObject()
                    .put("id", sym.id)
                    .put("name", sym.name)
                    .put("type", "COMPONENT")
                    .put("absoluteBoundingBox", JSONObject().put("x", 0.0).put("y", 0.0).put("width", sym.width.toDouble()).put("height", sym.height.toDouble()))
                    .put("children", JSONArray(sym.shapes.map(::shapeNode))),
            )
        }
        for (inst in instances) {
            canvasChildren.put(
                JSONObject()
                    .put("id", inst.id)
                    .put("name", "Instance")
                    .put("type", "INSTANCE")
                    .put("componentId", inst.masterId)
                    .put("absoluteBoundingBox", JSONObject().put("x", inst.x.toDouble()).put("y", inst.y.toDouble()).put("width", 100.0 * inst.scaleX).put("height", 100.0 * inst.scaleY)),
            )
        }
        val pageNode = JSONObject().put("id", "0:1").put("name", "Page 1").put("type", "CANVAS").put("children", canvasChildren)
        val docNode = JSONObject().put("id", "0:0").put("name", documentName).put("type", "DOCUMENT").put("children", JSONArray().put(pageNode))
        return JSONObject()
            .put("schemaVersion", "notesis-figma-v1")
            .put("name", documentName)
            .put("document", docNode)
    }
}

/** Disk-backed per-note design data (`<noteDir>/design.json`). */
internal class DesignStore(private val noteDir: File) {
    private val file = File(noteDir, "design.json")
    private val lock = Any()

    data class Snapshot(
        val shapes: List<VectorShapeObject> = emptyList(),
        val artboards: List<ArtboardFrame> = emptyList(),
        val symbols: List<SymbolMaster> = emptyList(),
        val instances: List<SymbolInstance> = emptyList(),
        val palettes: List<DesignPalette> = defaultPalettes(),
        val gridSnap: GridSnapConfig = GridSnapConfig(),
    )

    fun load(): Snapshot = synchronized(lock) {
        if (!file.isFile) return@synchronized Snapshot()
        runCatching {
            val root = JSONObject(file.readText())
            Snapshot(
                shapes = root.optJSONArray("shapes")?.let { a -> (0 until a.length()).map { VectorShapeObject.fromJson(a.getJSONObject(it)) } }.orEmpty(),
                artboards = root.optJSONArray("artboards")?.let { a -> (0 until a.length()).map { ArtboardFrame.fromJson(a.getJSONObject(it)) } }.orEmpty(),
                symbols = root.optJSONArray("symbols")?.let { a -> (0 until a.length()).map { SymbolMaster.fromJson(a.getJSONObject(it)) } }.orEmpty(),
                instances = root.optJSONArray("instances")?.let { a -> (0 until a.length()).map { SymbolInstance.fromJson(a.getJSONObject(it)) } }.orEmpty(),
                palettes = root.optJSONArray("palettes")?.let { a -> (0 until a.length()).map { DesignPalette.fromJson(a.getJSONObject(it)) } }?.ifEmpty { defaultPalettes() } ?: defaultPalettes(),
            )
        }.getOrDefault(Snapshot())
    }

    fun save(snapshot: Snapshot) = synchronized(lock) {
        noteDir.mkdirs()
        val root = JSONObject()
            .put("shapes", JSONArray(snapshot.shapes.map { it.toJson() }))
            .put("artboards", JSONArray(snapshot.artboards.map { it.toJson() }))
            .put("symbols", JSONArray(snapshot.symbols.map { it.toJson() }))
            .put("instances", JSONArray(snapshot.instances.map { it.toJson() }))
            .put("palettes", JSONArray(snapshot.palettes.map { it.toJson() }))
        val tmp = File(noteDir, "design.json.tmp")
        tmp.writeText(root.toString())
        replaceFileAtomically(tmp, file)
    }

    companion object {
        fun defaultPalettes(): List<DesignPalette> = listOf(
            DesignPalette("ui-slate", "UI Slate", listOf(0xFF0F172A.toInt(), 0xFF334155.toInt(), 0xFF64748B.toInt(), 0xFFCBD5E1.toInt(), 0xFFF8FAFC.toInt())),
            DesignPalette("vivid", "Product Vivid", listOf(0xFF2563EB.toInt(), 0xFF7C3AED.toInt(), 0xFF059669.toInt(), 0xFFEA580C.toInt(), 0xFFDB2777.toInt())),
            DesignPalette("warm-earth", "Editorial Warm", listOf(0xFF451A03.toInt(), 0xFFB45309.toInt(), 0xFFD97706.toInt(), 0xFFFDE68A.toInt(), 0xFFFFFBEB.toInt())),
        )
    }
}

/** Renders artboard frames, vector shapes, resolved symbols, and smart snap guides on canvas. */
internal class DesignOverlayPainter {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    private val path = Path()
    private val rect = RectF()

    fun draw(canvas: Canvas, pageId: String, snapshot: DesignStore.Snapshot, activeGuides: List<SnapGuideLine> = emptyList(), scale: Float = 1f) {
        val inv = 1f / scale.coerceAtLeast(0.1f)
        // 1. Artboards / Frames
        for (ab in snapshot.artboards) {
            if (ab.pageId != pageId) continue
            rect.set(ab.x, ab.y, ab.x + ab.width, ab.y + ab.height)
            fill.color = ab.backgroundColor
            canvas.drawRect(rect, fill)
            stroke.color = 0xFF64748B.toInt()
            stroke.strokeWidth = 1.5f * inv
            canvas.drawRect(rect, stroke)
            text.textSize = 12f * inv
            text.color = 0xFF475569.toInt()
            canvas.drawText("#${ab.orderIndex + 1} ${ab.name}", ab.x, ab.y - 6f * inv, text)
        }
        // 2. Vector Shapes + Symbol Instances
        val masterMap = snapshot.symbols.associateBy { it.id }
        val allShapes = snapshot.shapes.filter { it.pageId == pageId } +
            snapshot.instances.filter { it.pageId == pageId }.flatMap { resolveSymbolInstance(it, masterMap) }
        for (s in allShapes) drawShape(canvas, s)

        // 3. Smart snap alignment guides
        if (activeGuides.isNotEmpty()) {
            stroke.color = 0xFFEC4899.toInt()
            stroke.strokeWidth = 1.2f * inv
            stroke.pathEffect = DashPathEffect(floatArrayOf(6f * inv, 4f * inv), 0f)
            for (g in activeGuides) {
                if (g.horizontal) canvas.drawLine(g.start, g.position, g.end, g.position, stroke)
                else canvas.drawLine(g.position, g.start, g.position, g.end, stroke)
            }
            stroke.pathEffect = null
        }
    }

    private fun drawShape(canvas: Canvas, s: VectorShapeObject) {
        fill.color = s.fillColor
        stroke.color = s.strokeColor
        stroke.strokeWidth = s.strokeWidth
        stroke.pathEffect = if (s.dashPattern.size >= 2) DashPathEffect(s.dashPattern.toFloatArray(), 0f) else null
        rect.set(s.x, s.y, s.x + s.width, s.y + s.height)
        when (s.kind) {
            VectorShapeKind.RECTANGLE -> {
                canvas.drawRect(rect, fill); canvas.drawRect(rect, stroke)
            }
            VectorShapeKind.ROUNDED_RECT -> {
                canvas.drawRoundRect(rect, s.cornerRadius, s.cornerRadius, fill)
                canvas.drawRoundRect(rect, s.cornerRadius, s.cornerRadius, stroke)
            }
            VectorShapeKind.ELLIPSE -> {
                canvas.drawOval(rect, fill); canvas.drawOval(rect, stroke)
            }
            VectorShapeKind.POLYGON, VectorShapeKind.STAR -> {
                val verts = s.computedPolygonVertices()
                if (verts.size >= 3) {
                    path.reset()
                    path.moveTo(verts[0].first, verts[0].second)
                    for (i in 1 until verts.size) path.lineTo(verts[i].first, verts[i].second)
                    path.close()
                    canvas.drawPath(path, fill)
                    canvas.drawPath(path, stroke)
                }
            }
            VectorShapeKind.LINE, VectorShapeKind.ARROW -> {
                canvas.drawLine(s.x, s.y, s.x + s.width, s.y + s.height, stroke)
            }
            VectorShapeKind.BEZIER_PATH -> {
                if (s.points.size >= 2) {
                    path.reset()
                    path.moveTo(s.points[0].x, s.points[0].y)
                    for (i in 1 until s.points.size) {
                        val p = s.points[i - 1]; val c = s.points[i]
                        path.cubicTo(p.handleOutX, p.handleOutY, c.handleInX, c.handleInY, c.x, c.y)
                    }
                    if (s.closed) path.close()
                    if (s.closed) canvas.drawPath(path, fill)
                    canvas.drawPath(path, stroke)
                }
            }
        }
        stroke.pathEffect = null
    }
}
