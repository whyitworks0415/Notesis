package com.notesis

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/*
 * Multi-tablet stitched whiteboard ("태블릿 여러 대를 이어 하나의 큰 화이트보드로"):
 * Arranges N tablets in a 2D mosaic with physical bezel compensation (mm ->
 * canvas units) so strokes drawn across the shared virtual whiteboard appear
 * aligned seamlessly across neighboring screens.
 */

internal data class WallTile(
    val deviceId: String,
    val displayName: String,
    /** Logical tile column & row in the stitched wall (0-based). */
    val gridCol: Int,
    val gridRow: Int,
    /** Local viewport size in virtual board units. */
    val widthUnits: Float = 1600f,
    val heightUnits: Float = 1000f,
    /** Physical bezel widths in millimetres, converted to virtual units via [unitsPerMm]. */
    val bezelLeftMm: Float = 9f,
    val bezelTopMm: Float = 9f,
    val bezelRightMm: Float = 9f,
    val bezelBottomMm: Float = 9f,
    val unitsPerMm: Float = 6.2f,
    /** Rotation in 90-degree increments (0, 90, 180, 270). */
    val rotationDeg: Int = 0,
) {
    val bezelLeftUnits: Float get() = bezelLeftMm * unitsPerMm
    val bezelTopUnits: Float get() = bezelTopMm * unitsPerMm
    val bezelRightUnits: Float get() = bezelRightMm * unitsPerMm
    val bezelBottomUnits: Float get() = bezelBottomMm * unitsPerMm

    fun toJson(): JSONObject = JSONObject()
        .put("deviceId", deviceId)
        .put("displayName", displayName)
        .put("gridCol", gridCol)
        .put("gridRow", gridRow)
        .put("widthUnits", widthUnits.toDouble())
        .put("heightUnits", heightUnits.toDouble())
        .put("bezelLeftMm", bezelLeftMm.toDouble())
        .put("bezelTopMm", bezelTopMm.toDouble())
        .put("bezelRightMm", bezelRightMm.toDouble())
        .put("bezelBottomMm", bezelBottomMm.toDouble())
        .put("unitsPerMm", unitsPerMm.toDouble())
        .put("rotationDeg", rotationDeg)

    companion object {
        fun fromJson(json: JSONObject): WallTile = WallTile(
            deviceId = json.getString("deviceId"),
            displayName = json.optString("displayName", json.getString("deviceId")),
            gridCol = json.optInt("gridCol", 0),
            gridRow = json.optInt("gridRow", 0),
            widthUnits = json.optDouble("widthUnits", 1600.0).toFloat(),
            heightUnits = json.optDouble("heightUnits", 1000.0).toFloat(),
            bezelLeftMm = json.optDouble("bezelLeftMm", 9.0).toFloat(),
            bezelTopMm = json.optDouble("bezelTopMm", 9.0).toFloat(),
            bezelRightMm = json.optDouble("bezelRightMm", 9.0).toFloat(),
            bezelBottomMm = json.optDouble("bezelBottomMm", 9.0).toFloat(),
            unitsPerMm = json.optDouble("unitsPerMm", 6.2).toFloat(),
            rotationDeg = json.optInt("rotationDeg", 0),
        )
    }
}

/** Computed virtual-board rectangle occupied by a single tablet tile. */
internal data class WallTileBounds(
    val tile: WallTile,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun containsWallPoint(wx: Float, wy: Float): Boolean = wx in left..right && wy in top..bottom
}

internal enum class WallEdge { LEFT, RIGHT, TOP, BOTTOM }

/**
 * Pure geometric layout engine for stitching multiple tablets into one giant
 * shared whiteboard. Accounts for neighboring physical bezels so straight lines
 * crossing from tablet A onto tablet B align visually without kink or jump.
 */
internal data class MultiTabletWallLayout(
    val wallId: String = UUID.randomUUID().toString(),
    val tiles: List<WallTile>,
    /** Whether to insert physical bezel dead-zone gaps between adjacent tiles. */
    val compensateBezels: Boolean = true,
) {
    /** Computes the virtual-board origin and bounds for every tile in the mosaic. */
    fun computeBounds(): List<WallTileBounds> {
        if (tiles.isEmpty()) return emptyList()
        val maxCol = tiles.maxOf { it.gridCol }
        val maxRow = tiles.maxOf { it.gridRow }
        val colWidths = FloatArray(maxCol + 1)
        val colRightBezel = FloatArray(maxCol + 1)
        val colLeftBezel = FloatArray(maxCol + 1)
        val rowHeights = FloatArray(maxRow + 1)
        val rowBottomBezel = FloatArray(maxRow + 1)
        val rowTopBezel = FloatArray(maxRow + 1)

        for (t in tiles) {
            if (t.gridCol >= 0) {
                colWidths[t.gridCol] = maxOf(colWidths[t.gridCol], t.widthUnits)
                colRightBezel[t.gridCol] = maxOf(colRightBezel[t.gridCol], t.bezelRightUnits)
                colLeftBezel[t.gridCol] = maxOf(colLeftBezel[t.gridCol], t.bezelLeftUnits)
            }
            if (t.gridRow >= 0) {
                rowHeights[t.gridRow] = maxOf(rowHeights[t.gridRow], t.heightUnits)
                rowBottomBezel[t.gridRow] = maxOf(rowBottomBezel[t.gridRow], t.bezelBottomUnits)
                rowTopBezel[t.gridRow] = maxOf(rowTopBezel[t.gridRow], t.bezelTopUnits)
            }
        }

        val colOffsets = FloatArray(maxCol + 1)
        for (c in 1..maxCol) {
            val bezelGap = if (compensateBezels) colRightBezel[c - 1] + colLeftBezel[c] else 0f
            colOffsets[c] = colOffsets[c - 1] + colWidths[c - 1] + bezelGap
        }
        val rowOffsets = FloatArray(maxRow + 1)
        for (r in 1..maxRow) {
            val bezelGap = if (compensateBezels) rowBottomBezel[r - 1] + rowTopBezel[r] else 0f
            rowOffsets[r] = rowOffsets[r - 1] + rowHeights[r - 1] + bezelGap
        }

        return tiles.map { tile ->
            val left = colOffsets[tile.gridCol.coerceAtLeast(0)]
            val top = rowOffsets[tile.gridRow.coerceAtLeast(0)]
            WallTileBounds(tile, left, top, left + tile.widthUnits, top + tile.heightUnits)
        }
    }

    fun boundsOf(deviceId: String): WallTileBounds? =
        computeBounds().firstOrNull { it.tile.deviceId == deviceId }

    /** Total virtual whiteboard width and height covering all tiles. */
    fun totalSize(): Pair<Float, Float> {
        val all = computeBounds()
        if (all.isEmpty()) return 0f to 0f
        return all.maxOf { it.right } to all.maxOf { it.bottom }
    }

    /** Maps a local coordinate on [deviceId] to the shared virtual whiteboard coordinate. */
    fun localToWall(deviceId: String, localX: Float, localY: Float): Pair<Float, Float>? {
        val b = boundsOf(deviceId) ?: return null
        return (b.left + localX) to (b.top + localY)
    }

    /** Maps a shared virtual whiteboard coordinate back to [deviceId]'s local screen coordinate. */
    fun wallToLocal(deviceId: String, wallX: Float, wallY: Float): Pair<Float, Float>? {
        val b = boundsOf(deviceId) ?: return null
        return (wallX - b.left) to (wallY - b.top)
    }

    /** Finds the adjacent tablet across [edge] from [deviceId], if any. */
    fun neighborAt(deviceId: String, edge: WallEdge): WallTile? {
        val self = tiles.firstOrNull { it.deviceId == deviceId } ?: return null
        val targetCol = self.gridCol + when (edge) {
            WallEdge.LEFT -> -1
            WallEdge.RIGHT -> 1
            else -> 0
        }
        val targetRow = self.gridRow + when (edge) {
            WallEdge.TOP -> -1
            WallEdge.BOTTOM -> 1
            else -> 0
        }
        return tiles.firstOrNull { it.gridCol == targetCol && it.gridRow == targetRow }
    }

    /** Returns the [ViewportRect] that locks [deviceId]'s canvas strictly onto its stitched tile slice. */
    fun viewportForDevice(deviceId: String, pageId: String): ViewportRect? {
        val b = boundsOf(deviceId) ?: return null
        return ViewportRect(pageId = pageId, left = b.left, top = b.top, right = b.right, bottom = b.bottom, zoom = 1f)
    }

    fun toJson(): JSONObject = JSONObject()
        .put("wallId", wallId)
        .put("compensateBezels", compensateBezels)
        .put("tiles", JSONArray(tiles.map { it.toJson() }))

    fun toWireMessage(): CollabWireMessage =
        CollabWireMessage(type = CollabWireMessage.TYPE_WALL_LAYOUT, payload = toJson())

    companion object {
        fun fromJson(json: JSONObject): MultiTabletWallLayout {
            val arr = json.optJSONArray("tiles")
            val list = if (arr != null) (0 until arr.length()).map { WallTile.fromJson(arr.getJSONObject(it)) } else emptyList()
            return MultiTabletWallLayout(
                wallId = json.optString("wallId").ifBlank { UUID.randomUUID().toString() },
                tiles = list,
                compensateBezels = json.optBoolean("compensateBezels", true),
            )
        }
    }
}
