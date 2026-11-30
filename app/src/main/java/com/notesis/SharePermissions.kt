package com.notesis

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Base64
import java.util.UUID

/*
 * Granular sharing permissions for collaborative notes:
 * - VIEW: read-only access
 * - COMMENT: read + anchored comment threads & replies, no canvas edits
 * - EDIT: full editing across the note
 * - REGION_EDIT: editing strictly confined to one or more page coordinate boxes
 *
 * Permission grants can be serialized as HMAC-SHA256 signed share invite tokens
 * (`notesis-share://<payload>.<sig>`) and enforced locally and inside CRDT op
 * ingestion so unauthorized remote mutations are rejected automatically.
 */

internal enum class ShareRole(val label: String) {
    VIEW("View only"),
    COMMENT("Comment"),
    EDIT("Edit"),
    REGION_EDIT("Edit region only");

    companion object {
        fun of(name: String?): ShareRole =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: VIEW
    }
}

/** A rectangular area on [pageId] (or `"*"` for any page) where editing is permitted. */
internal data class AllowedRegion(
    val pageId: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val label: String = "",
) {
    fun containsPoint(targetPageId: String, x: Float, y: Float): Boolean {
        if (pageId != "*" && pageId != targetPageId) return false
        return x in left..right && y in top..bottom
    }

    /** True when the entire box [x, y, x+w, y+h] lies inside this allowed region. */
    fun containsBox(targetPageId: String, x: Float, y: Float, width: Float, height: Float): Boolean {
        if (pageId != "*" && pageId != targetPageId) return false
        val x2 = x + width.coerceAtLeast(0f)
        val y2 = y + height.coerceAtLeast(0f)
        return x >= left && y >= top && x2 <= right && y2 <= bottom
    }

    fun toJson(): JSONObject = JSONObject()
        .put("pageId", pageId)
        .put("left", left.toDouble())
        .put("top", top.toDouble())
        .put("right", right.toDouble())
        .put("bottom", bottom.toDouble())
        .put("label", label)

    companion object {
        fun fromJson(json: JSONObject): AllowedRegion = AllowedRegion(
            pageId = json.optString("pageId", "*"),
            left = json.optDouble("left", 0.0).toFloat(),
            top = json.optDouble("top", 0.0).toFloat(),
            right = json.optDouble("right", 0.0).toFloat(),
            bottom = json.optDouble("bottom", 0.0).toFloat(),
            label = json.optString("label"),
        )
    }
}

internal data class PermissionGrant(
    val grantId: String = UUID.randomUUID().toString(),
    val noteId: String,
    val subjectId: String,
    val subjectName: String = "",
    val role: ShareRole,
    val regions: List<AllowedRegion> = emptyList(),
    val issuedAt: Long = System.currentTimeMillis(),
    /** 0 means no expiration. */
    val expiresAt: Long = 0L,
    val issuerId: String = "owner",
) {
    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
        expiresAt > 0L && nowMs > expiresAt

    fun toJson(): JSONObject = JSONObject()
        .put("grantId", grantId)
        .put("noteId", noteId)
        .put("subjectId", subjectId)
        .put("subjectName", subjectName)
        .put("role", role.name)
        .put("regions", JSONArray(regions.map { it.toJson() }))
        .put("issuedAt", issuedAt)
        .put("expiresAt", expiresAt)
        .put("issuerId", issuerId)

    companion object {
        fun fromJson(json: JSONObject): PermissionGrant = PermissionGrant(
            grantId = json.optString("grantId").ifBlank { UUID.randomUUID().toString() },
            noteId = json.getString("noteId"),
            subjectId = json.getString("subjectId"),
            subjectName = json.optString("subjectName"),
            role = ShareRole.of(json.optString("role")),
            regions = json.optJSONArray("regions")?.let { arr ->
                (0 until arr.length()).map { AllowedRegion.fromJson(arr.getJSONObject(it)) }
            }.orEmpty(),
            issuedAt = json.optLong("issuedAt", 0L),
            expiresAt = json.optLong("expiresAt", 0L),
            issuerId = json.optString("issuerId", "owner"),
        )
    }
}

internal object SharePermissionEvaluator {
    fun canView(grant: PermissionGrant, nowMs: Long = System.currentTimeMillis()): Boolean =
        !grant.isExpired(nowMs)

    fun canComment(grant: PermissionGrant, nowMs: Long = System.currentTimeMillis()): Boolean =
        !grant.isExpired(nowMs) && grant.role != ShareRole.VIEW

    fun canEditWholeNote(grant: PermissionGrant, nowMs: Long = System.currentTimeMillis()): Boolean =
        !grant.isExpired(nowMs) && grant.role == ShareRole.EDIT

    /** Checks whether [grant] permits modifying content inside [x, y, width, height] on [pageId]. */
    fun canEditBox(
        grant: PermissionGrant,
        pageId: String,
        x: Float,
        y: Float,
        width: Float = 0f,
        height: Float = 0f,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (grant.isExpired(nowMs)) return false
        return when (grant.role) {
            ShareRole.VIEW, ShareRole.COMMENT -> false
            ShareRole.EDIT -> true
            ShareRole.REGION_EDIT -> grant.regions.any { it.containsBox(pageId, x, y, width, height) }
        }
    }

    /** Enforces [grant] against an incoming [CrdtOp] and the target object's existing bounds. */
    fun canApplyCrdtOp(
        grant: PermissionGrant,
        op: CrdtOp,
        existing: CrdtObjectState?,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (grant.isExpired(nowMs)) return false
        if (grant.role == ShareRole.EDIT) return true
        if (grant.role == ShareRole.VIEW) return false
        if (grant.role == ShareRole.COMMENT) {
            return (op.objType ?: existing?.type) == NoteObjectKind.COMMENT_PIN.wire
        }
        // REGION_EDIT: both existing location (if any) and target location must be inside allowed regions.
        val pageId = op.pageId.ifBlank { existing?.pageId ?: "page-1" }
        val targetX = if (op.payload.has("x")) op.payload.optDouble("x", 0.0).toFloat() else (existing?.x ?: 0f)
        val targetY = if (op.payload.has("y")) op.payload.optDouble("y", 0.0).toFloat() else (existing?.y ?: 0f)
        val targetW = if (op.payload.has("width")) op.payload.optDouble("width", 0.0).toFloat() else (existing?.width ?: 0f)
        val targetH = if (op.payload.has("height")) op.payload.optDouble("height", 0.0).toFloat() else (existing?.height ?: 0f)

        val targetOk = canEditBox(grant, pageId, targetX, targetY, targetW, targetH, nowMs)
        if (!targetOk) return false
        if (existing != null) {
            val sourceOk = canEditBox(grant, existing.pageId, existing.x, existing.y, existing.width, existing.height, nowMs)
            if (!sourceOk) return false
        }
        return true
    }
}

/** Tamper-evident signed invite tokens (`notesis-share://<payloadB64>.<hmacB64>`). */
internal object ShareInviteToken {
    private const val PREFIX = "notesis-share://"

    fun encode(grant: PermissionGrant, signingKey: ByteArray): String {
        val payloadBytes = grant.toJson().toString().toByteArray(Charsets.UTF_8)
        val payloadB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(payloadBytes)
        val sig = CollabCrypto.hmacSign(signingKey, payloadB64.toByteArray(Charsets.UTF_8))
        return "$PREFIX$payloadB64.$sig"
    }

    fun decodeAndVerify(token: String, signingKey: ByteArray, nowMs: Long = System.currentTimeMillis()): PermissionGrant? {
        if (!token.startsWith(PREFIX)) return null
        val body = token.removePrefix(PREFIX)
        val dot = body.lastIndexOf('.')
        if (dot <= 0 || dot >= body.lastIndex) return null
        val payloadB64 = body.substring(0, dot)
        val sig = body.substring(dot + 1)
        if (!CollabCrypto.hmacVerify(signingKey, payloadB64.toByteArray(Charsets.UTF_8), sig)) return null
        val grant = runCatching {
            val raw = String(Base64.getUrlDecoder().decode(payloadB64), Charsets.UTF_8)
            PermissionGrant.fromJson(JSONObject(raw))
        }.getOrNull() ?: return null
        return grant.takeUnless { it.isExpired(nowMs) }
    }
}

/** Disk-backed per-note permissions roster (`<noteDir>/permissions.json`). */
internal class PermissionStore(private val noteDir: File) {
    private val file = File(noteDir, "permissions.json")
    private val lock = Any()

    fun list(): List<PermissionGrant> = synchronized(lock) {
        if (!file.isFile) return@synchronized emptyList()
        runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { PermissionGrant.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }

    fun grantFor(subjectId: String): PermissionGrant? =
        list().firstOrNull { it.subjectId == subjectId }

    fun put(grant: PermissionGrant) = synchronized(lock) {
        val next = list().filterNot { it.grantId == grant.grantId || it.subjectId == grant.subjectId } + grant
        saveLocked(next)
    }

    fun revoke(subjectId: String): Boolean = synchronized(lock) {
        val current = list()
        val next = current.filterNot { it.subjectId == subjectId }
        if (next.size == current.size) return@synchronized false
        saveLocked(next)
        true
    }

    private fun saveLocked(grants: List<PermissionGrant>) {
        noteDir.mkdirs()
        val tmp = File(noteDir, "permissions.json.tmp")
        tmp.writeText(JSONArray(grants.map { it.toJson() }).toString())
        replaceFileAtomically(tmp, file)
    }
}
