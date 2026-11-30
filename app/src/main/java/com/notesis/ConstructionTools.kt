package com.notesis

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * Construction domain toolkit (Section D - Construction):
 * 1) PDF Drawing Scale Calibration & CAD-style point-to-point / polyline / area
 *    dimension callout annotations (strictly NOT an on-screen ruler tool).
 * 2) Trade/Process layer presets (Architecture, Structural, Mechanical,
 *    Electrical, Interior, Safety/Punch) integrated with [NoteLayers].
 * 3) Drawing-anchored Defect / Punch List pins with photos & checklists.
 * 4) Drawing Revision Overlay Comparison (color-coded pixel diff + tint blend).
 * 5) Field Inspection Report export (Markdown + standalone printable HTML).
 */

internal enum class DimensionUnit(val symbol: String, val metersPerUnit: Double) {
    MM("mm", 0.001),
    CM("cm", 0.01),
    M("m", 1.0),
    INCH("in", 0.0254),
    FOOT("ft", 0.3048);

    fun formatValue(value: Double): String = when (this) {
        MM -> "${value.roundToInt()} mm"
        CM -> String.format(Locale.US, "%.1f cm", value)
        M -> String.format(Locale.US, "%.2f m", value)
        INCH -> String.format(Locale.US, "%.2f in", value)
        FOOT -> String.format(Locale.US, "%.2f ft", value)
    }

    fun formatArea(areaSquareUnits: Double): String = when (this) {
        MM -> String.format(Locale.US, "%.2f m²", areaSquareUnits * 1e-6)
        CM -> String.format(Locale.US, "%.2f m²", areaSquareUnits * 1e-4)
        M -> String.format(Locale.US, "%.2f m²", areaSquareUnits)
        INCH -> String.format(Locale.US, "%.2f ft²", areaSquareUnits / 144.0)
        FOOT -> String.format(Locale.US, "%.2f ft²", areaSquareUnits)
    }
}

/**
 * Calibration mapping page-local drawing units to real-world construction units,
 * established by picking two known reference points on a PDF blueprint.
 */
internal data class DrawingScale(
    val pageId: String,
    val refX1: Float,
    val refY1: Float,
    val refX2: Float,
    val refY2: Float,
    val knownRealLength: Double,
    val unit: DimensionUnit = DimensionUnit.MM,
    /** Physical paper scale denominator when known (e.g. 100 for 1:100), or 0 for auto. */
    val scaleDenominator: Int = 0,
) {
    val referencePageLength: Double get() = hypot((refX2 - refX1).toDouble(), (refY2 - refY1).toDouble())

    /** Real-world units per 1 page coordinate unit. */
    val realPerPageUnit: Double
        get() = if (referencePageLength > 1e-4 && knownRealLength > 0.0) knownRealLength / referencePageLength else 0.0

    fun measureDistance(x1: Float, y1: Float, x2: Float, y2: Float): Double =
        hypot((x2 - x1).toDouble(), (y2 - y1).toDouble()) * realPerPageUnit

    fun measurePolyline(points: List<Pair<Float, Float>>): Double {
        if (points.size < 2) return 0.0
        var sum = 0.0
        for (i in 1 until points.size) {
            sum += measureDistance(points[i - 1].first, points[i - 1].second, points[i].first, points[i].second)
        }
        return sum
    }

    /** Computes closed polygon area via shoelace formula scaled into real-world squared units. */
    fun measurePolygonArea(points: List<Pair<Float, Float>>): Double {
        if (points.size < 3) return 0.0
        var sum = 0.0
        for (i in points.indices) {
            val (x1, y1) = points[i]
            val (x2, y2) = points[(i + 1) % points.size]
            sum += x1.toDouble() * y2.toDouble() - x2.toDouble() * y1.toDouble()
        }
        val pageArea = abs(sum) * 0.5
        val factor = realPerPageUnit
        return pageArea * factor * factor
    }

    /** Approximate architectural scale ratio label (e.g., "1:100") assuming A4 210mm width = 1000 page units. */
    fun ratioLabel(pageWidthUnits: Float = Page.A4_WIDTH, paperWidthMm: Double = 210.0): String {
        if (scaleDenominator > 0) return "1:$scaleDenominator"
        val realPageWidthMm = pageWidthUnits * realPerPageUnit * unit.metersPerUnit * 1000.0
        if (realPageWidthMm <= 0.0 || paperWidthMm <= 0.0) return "Custom"
        val denom = (realPageWidthMm / paperWidthMm).roundToInt().coerceAtLeast(1)
        return "1:$denom"
    }

    fun toJson(): JSONObject = JSONObject()
        .put("pageId", pageId)
        .put("refX1", refX1.toDouble())
        .put("refY1", refY1.toDouble())
        .put("refX2", refX2.toDouble())
        .put("refY2", refY2.toDouble())
        .put("knownRealLength", knownRealLength)
        .put("unit", unit.name)
        .put("scaleDenominator", scaleDenominator)

    companion object {
        fun fromJson(json: JSONObject): DrawingScale = DrawingScale(
            pageId = json.optString("pageId", "page-1"),
            refX1 = json.optDouble("refX1", 0.0).toFloat(),
            refY1 = json.optDouble("refY1", 0.0).toFloat(),
            refX2 = json.optDouble("refX2", 100.0).toFloat(),
            refY2 = json.optDouble("refY2", 0.0).toFloat(),
            knownRealLength = json.optDouble("knownRealLength", 1000.0),
            unit = runCatching { DimensionUnit.valueOf(json.optString("unit", "MM")) }.getOrDefault(DimensionUnit.MM),
            scaleDenominator = json.optInt("scaleDenominator", 0),
        )
    }
}

internal enum class DimensionKind { LINEAR, POLYLINE, AREA }

/**
 * CAD-style calibrated dimension callout annotation anchored to drawing coordinates
 * (extension witness lines + ticks + numeric callout pill; NOT a ruler tool).
 */
internal data class DimensionCallout(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val kind: DimensionKind = DimensionKind.LINEAR,
    val points: List<Pair<Float, Float>>,
    /** Perpendicular witness-line offset for linear callouts. */
    val witnessOffset: Float = 26f,
    val labelOverride: String = "",
    val colorArgb: Int = 0xFFDC2626.toInt(),
    val layerId: Int = NoteLayers.BASE,
) {
    fun formattedMeasurement(scale: DrawingScale): String {
        if (labelOverride.isNotBlank()) return labelOverride
        return when (kind) {
            DimensionKind.LINEAR -> {
                if (points.size < 2) "" else scale.unit.formatValue(
                    scale.measureDistance(points[0].first, points[0].second, points[1].first, points[1].second),
                )
            }
            DimensionKind.POLYLINE -> scale.unit.formatValue(scale.measurePolyline(points))
            DimensionKind.AREA -> scale.unit.formatArea(scale.measurePolygonArea(points))
        }
    }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pageId", pageId)
        .put("kind", kind.name)
        .put("points", JSONArray(points.map { JSONArray().put(it.first.toDouble()).put(it.second.toDouble()) }))
        .put("witnessOffset", witnessOffset.toDouble())
        .put("labelOverride", labelOverride)
        .put("colorArgb", colorArgb)
        .put("layerId", layerId)

    companion object {
        fun fromJson(json: JSONObject): DimensionCallout {
            val pts = ArrayList<Pair<Float, Float>>()
            val arr = json.optJSONArray("points")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val p = arr.getJSONArray(i)
                    pts += p.optDouble(0, 0.0).toFloat() to p.optDouble(1, 0.0).toFloat()
                }
            }
            return DimensionCallout(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                pageId = json.optString("pageId", "page-1"),
                kind = runCatching { DimensionKind.valueOf(json.optString("kind", "LINEAR")) }.getOrDefault(DimensionKind.LINEAR),
                points = pts,
                witnessOffset = json.optDouble("witnessOffset", 26.0).toFloat(),
                labelOverride = json.optString("labelOverride"),
                colorArgb = json.optInt("colorArgb", 0xFFDC2626.toInt()),
                layerId = json.optInt("layerId", NoteLayers.BASE),
            )
        }
    }
}

/** Standard construction trade layers ("공정별 레이어") populated directly into [NoteLayers]. */
internal enum class ConstructionTrade(val layerName: String, val colorArgb: Int) {
    ARCHITECTURE("Architecture", 0xFF1D4ED8.toInt()),
    STRUCTURAL("Structural", 0xFFDC2626.toInt()),
    MECHANICAL("Mechanical / MEP", 0xFF059669.toInt()),
    ELECTRICAL("Electrical", 0xFFD97706.toInt()),
    INTERIOR("Interior / Finish", 0xFF7C3AED.toInt()),
    SAFETY_PUNCH("Safety & Defects", 0xFFE11D48.toInt());

    companion object {
        /** Ensures all construction trade layers exist in [layers] without removing existing layers. */
        fun applyTradeLayers(layers: NoteLayers): Map<ConstructionTrade, Int> {
            val ids = LinkedHashMap<ConstructionTrade, Int>()
            for (trade in entries) {
                val existing = layers.list.firstOrNull { it.name.equals(trade.layerName, ignoreCase = true) }
                val id = existing?.id ?: layers.addOrNull()?.also { it.name = trade.layerName }?.id ?: NoteLayers.BASE
                ids[trade] = id
            }
            return ids
        }
    }
}

internal enum class DefectSeverity(val label: String, val colorArgb: Int) {
    LOW("Low", 0xFF0284C7.toInt()),
    MEDIUM("Medium", 0xFFD97706.toInt()),
    HIGH("High", 0xFFEA580C.toInt()),
    CRITICAL("Critical", 0xFFDC2626.toInt());
}

internal enum class DefectStatus(val label: String) {
    OPEN("Open"),
    IN_PROGRESS("In progress"),
    RESOLVED("Resolved"),
    VERIFIED("Verified"),
}

internal data class DefectChecklistItem(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val checked: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("label", label).put("checked", checked)

    companion object {
        fun fromJson(json: JSONObject): DefectChecklistItem = DefectChecklistItem(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            label = json.optString("label"),
            checked = json.optBoolean("checked", false),
        )
    }
}

/** Drawing-anchored defect / punch-list item with attached site photos and checklist. */
internal data class DefectPin(
    val id: String = UUID.randomUUID().toString(),
    val pageId: String,
    val x: Float,
    val y: Float,
    val code: String,
    val title: String,
    val trade: ConstructionTrade = ConstructionTrade.ARCHITECTURE,
    val location: String = "",
    val description: String = "",
    val severity: DefectSeverity = DefectSeverity.MEDIUM,
    val status: DefectStatus = DefectStatus.OPEN,
    val photoIds: List<String> = emptyList(),
    val checklist: List<DefectChecklistItem> = emptyList(),
    val assignee: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
) {
    fun checklistProgress(): Pair<Int, Int> = checklist.count { it.checked } to checklist.size

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("pageId", pageId)
        .put("x", x.toDouble())
        .put("y", y.toDouble())
        .put("code", code)
        .put("title", title)
        .put("trade", trade.name)
        .put("location", location)
        .put("description", description)
        .put("severity", severity.name)
        .put("status", status.name)
        .put("photoIds", JSONArray(photoIds))
        .put("checklist", JSONArray(checklist.map { it.toJson() }))
        .put("assignee", assignee)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)

    companion object {
        fun fromJson(json: JSONObject): DefectPin = DefectPin(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            pageId = json.optString("pageId", "page-1"),
            x = json.optDouble("x", 0.0).toFloat(),
            y = json.optDouble("y", 0.0).toFloat(),
            code = json.optString("code", "DEF-001"),
            title = json.optString("title"),
            trade = runCatching { ConstructionTrade.valueOf(json.optString("trade", "ARCHITECTURE")) }.getOrDefault(ConstructionTrade.ARCHITECTURE),
            location = json.optString("location"),
            description = json.optString("description"),
            severity = runCatching { DefectSeverity.valueOf(json.optString("severity", "MEDIUM")) }.getOrDefault(DefectSeverity.MEDIUM),
            status = runCatching { DefectStatus.valueOf(json.optString("status", "OPEN")) }.getOrDefault(DefectStatus.OPEN),
            photoIds = json.optJSONArray("photoIds")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty(),
            checklist = json.optJSONArray("checklist")?.let { a -> (0 until a.length()).map { DefectChecklistItem.fromJson(a.getJSONObject(it)) } }.orEmpty(),
            assignee = json.optString("assignee"),
            createdAt = json.optLong("createdAt", 0L),
            updatedAt = json.optLong("updatedAt", 0L),
        )
    }
}

/** Overlay comparison settings for comparing two drawing revisions. */
internal enum class RevisionCompareMode { COLOR_DIFF, OVERLAY_BLEND, SWIPE_SPLIT }

internal data class RevisionCompareConfig(
    val enabled: Boolean = false,
    val baselinePageIndex: Int = 0,
    val revisedPageIndex: Int = 1,
    val mode: RevisionCompareMode = RevisionCompareMode.COLOR_DIFF,
    val opacity: Float = 0.7f,
    val swipeFraction: Float = 0.5f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
)

internal data class RevisionDiffSummary(
    val diffPixels: IntArray,
    val width: Int,
    val height: Int,
    val removedPixelCount: Int,
    val addedPixelCount: Int,
    val unchangedPixelCount: Int,
) {
    val changedRatio: Float
        get() {
            val total = (removedPixelCount + addedPixelCount + unchangedPixelCount).coerceAtLeast(1)
            return (removedPixelCount + addedPixelCount).toFloat() / total
        }
}

/**
 * Pure ARGB drawing revision comparator:
 * - Unchanged ink/lines appear muted neutral grey
 * - Lines present only in baseline (removed in revision) appear vivid red
 * - Lines present only in revision (added) appear vivid blue
 * - White background remains white
 */
internal fun composeRevisionDiff(
    basePixels: IntArray,
    revisedPixels: IntArray,
    width: Int,
    height: Int,
    darknessThreshold: Int = 215,
): RevisionDiffSummary {
    val total = minOf(width * height, minOf(basePixels.size, revisedPixels.size))
    val out = IntArray(width * height) { 0xFFFFFFFF.toInt() }
    var removed = 0
    var added = 0
    var unchanged = 0
    for (i in 0 until total) {
        val b = basePixels[i]
        val r = revisedPixels[i]
        val bLuma = (((b ushr 16) and 0xFF) * 299 + ((b ushr 8) and 0xFF) * 587 + (b and 0xFF) * 114) / 1000
        val rLuma = (((r ushr 16) and 0xFF) * 299 + ((r ushr 8) and 0xFF) * 587 + (r and 0xFF) * 114) / 1000
        val baseInk = bLuma < darknessThreshold
        val revInk = rLuma < darknessThreshold
        out[i] = when {
            baseInk && !revInk -> { removed++; 0xFFDC2626.toInt() } // Removed from baseline (red)
            !baseInk && revInk -> { added++; 0xFF2563EB.toInt() }   // Added in revision (blue)
            baseInk && revInk -> { unchanged++; 0xFF94A3B8.toInt() } // Unchanged geometry (neutral slate)
            else -> 0xFFFFFFFF.toInt()
        }
    }
    return RevisionDiffSummary(out, width, height, removed, added, unchanged)
}

/** Persists scales, CAD dimension callouts, and defect pins in `<noteDir>/construction.json`. */
internal class ConstructionStore(private val noteDir: File) {
    private val file = File(noteDir, "construction.json")
    private val lock = Any()

    data class Snapshot(
        val scales: Map<String, DrawingScale> = emptyMap(),
        val dimensions: List<DimensionCallout> = emptyList(),
        val defects: List<DefectPin> = emptyList(),
    )

    fun load(): Snapshot = synchronized(lock) {
        if (!file.isFile) return@synchronized Snapshot()
        runCatching {
            val root = JSONObject(file.readText())
            val scales = LinkedHashMap<String, DrawingScale>()
            root.optJSONArray("scales")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val s = DrawingScale.fromJson(arr.getJSONObject(i))
                    scales[s.pageId] = s
                }
            }
            val dims = root.optJSONArray("dimensions")?.let { arr ->
                (0 until arr.length()).map { DimensionCallout.fromJson(arr.getJSONObject(it)) }
            }.orEmpty()
            val defs = root.optJSONArray("defects")?.let { arr ->
                (0 until arr.length()).map { DefectPin.fromJson(arr.getJSONObject(it)) }
            }.orEmpty()
            Snapshot(scales, dims, defs)
        }.getOrDefault(Snapshot())
    }

    fun save(snapshot: Snapshot) = synchronized(lock) {
        noteDir.mkdirs()
        val root = JSONObject()
            .put("scales", JSONArray(snapshot.scales.values.map { it.toJson() }))
            .put("dimensions", JSONArray(snapshot.dimensions.map { it.toJson() }))
            .put("defects", JSONArray(snapshot.defects.map { it.toJson() }))
        val tmp = File(noteDir, "construction.json.tmp")
        tmp.writeText(root.toString())
        replaceFileAtomically(tmp, file)
    }

    fun setScale(scale: DrawingScale): Snapshot {
        val cur = load()
        return cur.copy(scales = cur.scales + (scale.pageId to scale)).also(::save)
    }

    fun addDimension(callout: DimensionCallout): Snapshot {
        val cur = load()
        return cur.copy(dimensions = cur.dimensions + callout).also(::save)
    }

    fun removeDimension(id: String): Snapshot {
        val cur = load()
        return cur.copy(dimensions = cur.dimensions.filterNot { it.id == id }).also(::save)
    }

    fun upsertDefect(pin: DefectPin): Snapshot {
        val cur = load()
        val next = cur.defects.filterNot { it.id == pin.id } + pin
        return cur.copy(defects = next).also(::save)
    }

    fun removeDefect(id: String): Snapshot {
        val cur = load()
        return cur.copy(defects = cur.defects.filterNot { it.id == id }).also(::save)
    }
}

/** Exports a structured Field Inspection Report in Markdown or standalone printable HTML. */
internal object FieldReportExporter {
    fun exportMarkdown(
        projectName: String,
        inspector: String,
        snapshot: ConstructionStore.Snapshot,
        generatedAt: Long = System.currentTimeMillis(),
    ): String = buildString {
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(generatedAt))
        append("# Field Inspection Report: ").append(projectName).append("\n\n")
        append("- **Inspector**: ").append(inspector).append('\n')
        append("- **Generated**: ").append(date).append('\n')
        val openCount = snapshot.defects.count { it.status == DefectStatus.OPEN || it.status == DefectStatus.IN_PROGRESS }
        val resolvedCount = snapshot.defects.count { it.status == DefectStatus.RESOLVED || it.status == DefectStatus.VERIFIED }
        append("- **Summary**: ").append(snapshot.defects.size).append(" defects (")
            .append(openCount).append(" open, ").append(resolvedCount).append(" resolved), ")
            .append(snapshot.dimensions.size).append(" calibrated dimensions\n\n")

        if (snapshot.scales.isNotEmpty()) {
            append("## Calibrated Drawing Scales\n\n")
            append("| Page | Reference Length | Scale Ratio |\n|---|---|---|\n")
            for (scale in snapshot.scales.values) {
                append("| ").append(scale.pageId).append(" | ")
                    .append(scale.unit.formatValue(scale.knownRealLength)).append(" | ")
                    .append(scale.ratioLabel()).append(" |\n")
            }
            append('\n')
        }

        if (snapshot.dimensions.isNotEmpty()) {
            append("## Dimension Schedule\n\n")
            append("| Page | Kind | Measurement |\n|---|---|---|\n")
            for (d in snapshot.dimensions) {
                val sc = snapshot.scales[d.pageId]
                val meas = if (sc != null) d.formattedMeasurement(sc) else d.labelOverride.ifBlank { "Uncalibrated" }
                append("| ").append(d.pageId).append(" | ").append(d.kind.name).append(" | ").append(meas).append(" |\n")
            }
            append('\n')
        }

        append("## Defect / Punch List\n\n")
        if (snapshot.defects.isEmpty()) {
            append("_No defects recorded._\n")
        } else {
            append("| Code | Trade | Title | Location | Severity | Status | Checklist | Photos |\n")
            append("|---|---|---|---|---|---|---|---|\n")
            for (def in snapshot.defects) {
                val (done, total) = def.checklistProgress()
                append("| ").append(def.code)
                    .append(" | ").append(def.trade.layerName)
                    .append(" | ").append(def.title)
                    .append(" | ").append(def.location.ifBlank { "-" })
                    .append(" | ").append(def.severity.label)
                    .append(" | ").append(def.status.label)
                    .append(" | ").append(done).append('/').append(total)
                    .append(" | ").append(def.photoIds.size).append(" |\n")
            }
            append('\n')
            for (def in snapshot.defects) {
                append("### ").append(def.code).append(" — ").append(def.title).append('\n')
                if (def.description.isNotBlank()) append(def.description).append("\n\n")
                for (item in def.checklist) {
                    append("- [").append(if (item.checked) 'x' else ' ').append("] ").append(item.label).append('\n')
                }
                if (def.photoIds.isNotEmpty()) {
                    append("Photos: ").append(def.photoIds.joinToString(", ")).append('\n')
                }
                append('\n')
            }
        }
    }

    fun exportHtml(
        projectName: String,
        inspector: String,
        snapshot: ConstructionStore.Snapshot,
        generatedAt: Long = System.currentTimeMillis(),
    ): String {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        val date = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(generatedAt))
        return buildString {
            append("<!doctype html><html><head><meta charset='utf-8'><title>")
            append(esc(projectName)).append("</title><style>")
            append("body{font-family:system-ui,sans-serif;max-width:920px;margin:24px auto;color:#0f172a;padding:0 16px}")
            append("table{border-collapse:collapse;width:100%;margin:12px 0}th,td{border:1px solid #cbd5e1;padding:8px;text-align:left;font-size:13px}")
            append("th{background:#f1f5f9}.sev-CRITICAL{color:#dc2626;font-weight:700}.sev-HIGH{color:#ea580c;font-weight:700}")
            append("</style></head><body>")
            append("<h1>Field Inspection Report: ").append(esc(projectName)).append("</h1>")
            append("<p><b>Inspector:</b> ").append(esc(inspector)).append(" &middot; <b>Date:</b> ").append(date).append("</p>")
            append("<h2>Defects (").append(snapshot.defects.size).append(")</h2>")
            append("<table><tr><th>Code</th><th>Trade</th><th>Title</th><th>Location</th><th>Severity</th><th>Status</th><th>Checklist</th></tr>")
            for (d in snapshot.defects) {
                val (done, total) = d.checklistProgress()
                append("<tr><td>").append(esc(d.code)).append("</td><td>").append(esc(d.trade.layerName))
                    .append("</td><td>").append(esc(d.title)).append("</td><td>").append(esc(d.location))
                    .append("</td><td class='sev-").append(d.severity.name).append("'>").append(d.severity.label)
                    .append("</td><td>").append(d.status.label)
                    .append("</td><td>").append(done).append('/').append(total).append("</td></tr>")
            }
            append("</table></body></html>")
        }
    }
}

/** Draws CAD dimension callouts (extension lines, ticks, numeric pill) and defect pins on the canvas. */
internal class ConstructionOverlayPainter {
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val path = Path()
    private val rect = RectF()

    fun draw(canvas: Canvas, pageId: String, snapshot: ConstructionStore.Snapshot, scale: Float) {
        val inv = 1f / scale.coerceAtLeast(0.1f)
        val drawingScale = snapshot.scales[pageId]
        // 1. CAD Dimension Callouts
        for (dim in snapshot.dimensions) {
            if (dim.pageId != pageId || dim.points.size < 2) continue
            linePaint.color = dim.colorArgb
            linePaint.strokeWidth = 2f * inv
            val label = if (drawingScale != null) dim.formattedMeasurement(drawingScale) else dim.labelOverride.ifBlank { "Set scale" }
            when (dim.kind) {
                DimensionKind.LINEAR -> {
                    val (x1, y1) = dim.points[0]
                    val (x2, y2) = dim.points[1]
                    val ang = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
                    val nx = -sin(ang).toFloat() * dim.witnessOffset
                    val ny = cos(ang).toFloat() * dim.witnessOffset
                    val ax = x1 + nx; val ay = y1 + ny
                    val bx = x2 + nx; val by = y2 + ny
                    // Extension witness lines + dimension line + slash ticks
                    canvas.drawLine(x1, y1, ax, ay, linePaint)
                    canvas.drawLine(x2, y2, bx, by, linePaint)
                    canvas.drawLine(ax, ay, bx, by, linePaint)
                    val tick = 6f * inv
                    val tx = cos(ang + Math.PI / 4.0).toFloat() * tick
                    val ty = sin(ang + Math.PI / 4.0).toFloat() * tick
                    canvas.drawLine(ax - tx, ay - ty, ax + tx, ay + ty, linePaint)
                    canvas.drawLine(bx - tx, by - ty, bx + tx, by + ty, linePaint)
                    drawPill(canvas, (ax + bx) * 0.5f, (ay + by) * 0.5f, label, dim.colorArgb, inv)
                }
                DimensionKind.POLYLINE -> {
                    path.reset()
                    path.moveTo(dim.points[0].first, dim.points[0].second)
                    for (i in 1 until dim.points.size) path.lineTo(dim.points[i].first, dim.points[i].second)
                    canvas.drawPath(path, linePaint)
                    val last = dim.points.last()
                    drawPill(canvas, last.first, last.second - 14f * inv, label, dim.colorArgb, inv)
                }
                DimensionKind.AREA -> {
                    path.reset()
                    path.moveTo(dim.points[0].first, dim.points[0].second)
                    for (i in 1 until dim.points.size) path.lineTo(dim.points[i].first, dim.points[i].second)
                    path.close()
                    fillPaint.color = (dim.colorArgb and 0x00FFFFFF) or 0x26000000
                    canvas.drawPath(path, fillPaint)
                    canvas.drawPath(path, linePaint)
                    val cx = dim.points.map { it.first }.average().toFloat()
                    val cy = dim.points.map { it.second }.average().toFloat()
                    drawPill(canvas, cx, cy, label, dim.colorArgb, inv)
                }
            }
        }
        // 2. Defect / Punch Pins
        for (def in snapshot.defects) {
            if (def.pageId != pageId) continue
            val color = if (def.status == DefectStatus.VERIFIED || def.status == DefectStatus.RESOLVED) 0xFF16A34A.toInt() else def.severity.colorArgb
            val r = 13f * inv
            fillPaint.color = color
            canvas.drawCircle(def.x, def.y, r, fillPaint)
            linePaint.color = 0xFFFFFFFF.toInt()
            linePaint.strokeWidth = 2f * inv
            canvas.drawCircle(def.x, def.y, r, linePaint)
            drawPill(canvas, def.x + r + 42f * inv, def.y, "${def.code} ${def.title.take(18)}", color, inv)
        }
    }

    private fun drawPill(canvas: Canvas, cx: Float, cy: Float, label: String, bg: Int, inv: Float) {
        textPaint.textSize = 11f * inv
        val tw = textPaint.measureText(label)
        val padH = 6f * inv
        val padV = 3f * inv
        val fm = textPaint.fontMetrics
        val h = (fm.descent - fm.ascent) + padV * 2f
        val w = tw + padH * 2f
        rect.set(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f)
        fillPaint.color = bg
        canvas.drawRoundRect(rect, 5f * inv, 5f * inv, fillPaint)
        canvas.drawText(label, rect.left + padH, rect.top + padV - fm.ascent, textPaint)
    }
}
