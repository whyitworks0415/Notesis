package com.notesis

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/*
 * Note version history with Git-like commits, branches for alternative design
 * drafts ("시안 갈래"), visual branch diffing, and 3-way branch merging with
 * conflict resolution (OURS, THEIRS, KEEP_BOTH).
 */

internal enum class DiffKind { ADDED, MODIFIED, REMOVED }

internal enum class ConflictResolution { OURS, THEIRS, KEEP_BOTH }

internal data class NoteCommit(
    val id: String = UUID.randomUUID().toString(),
    val parentIds: List<String> = emptyList(),
    val branch: String = "main",
    val message: String,
    val author: String = "local",
    val createdAt: Long = System.currentTimeMillis(),
    val objects: List<NoteObjectRecord> = emptyList(),
    val pageStrokeCounts: Map<String, Int> = emptyMap(),
) {
    fun toJson(): JSONObject {
        val counts = JSONObject()
        for ((k, v) in pageStrokeCounts) counts.put(k, v)
        return JSONObject()
            .put("id", id)
            .put("parentIds", JSONArray(parentIds))
            .put("branch", branch)
            .put("message", message)
            .put("author", author)
            .put("createdAt", createdAt)
            .put("objects", JSONArray(objects.map { it.toJson() }))
            .put("pageStrokeCounts", counts)
    }

    companion object {
        fun fromJson(json: JSONObject): NoteCommit {
            val parents = json.optJSONArray("parentIds")?.let { arr ->
                (0 until arr.length()).map { arr.getString(it) }
            }.orEmpty()
            val objs = json.optJSONArray("objects")?.let { arr ->
                (0 until arr.length()).map { NoteObjectRecord.fromJson(arr.getJSONObject(it)) }
            }.orEmpty()
            val counts = LinkedHashMap<String, Int>()
            val cObj = json.optJSONObject("pageStrokeCounts")
            if (cObj != null) {
                val keys = cObj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    counts[k] = cObj.optInt(k, 0)
                }
            }
            return NoteCommit(
                id = json.getString("id"),
                parentIds = parents,
                branch = json.optString("branch", "main"),
                message = json.optString("message"),
                author = json.optString("author", "local"),
                createdAt = json.optLong("createdAt", 0L),
                objects = objs,
                pageStrokeCounts = counts,
            )
        }
    }
}

internal data class NoteBranch(
    val name: String,
    val headCommitId: String?,
    val baseCommitId: String?,
    val createdAt: Long = System.currentTimeMillis(),
    val description: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("headCommitId", headCommitId ?: JSONObject.NULL)
        .put("baseCommitId", baseCommitId ?: JSONObject.NULL)
        .put("createdAt", createdAt)
        .put("description", description)

    companion object {
        fun fromJson(json: JSONObject): NoteBranch = NoteBranch(
            name = json.getString("name"),
            headCommitId = if (json.isNull("headCommitId")) null else json.optString("headCommitId").takeIf { it.isNotBlank() },
            baseCommitId = if (json.isNull("baseCommitId")) null else json.optString("baseCommitId").takeIf { it.isNotBlank() },
            createdAt = json.optLong("createdAt", 0L),
            description = json.optString("description"),
        )
    }
}

internal data class ObjectDiffEntry(
    val objectId: String,
    val pageId: String,
    val kind: NoteObjectKind,
    val change: DiffKind,
    val before: NoteObjectRecord?,
    val after: NoteObjectRecord?,
    val changedFields: List<String> = emptyList(),
)

internal data class BranchDiff(
    val sourceBranch: String,
    val targetBranch: String,
    val baseCommitId: String?,
    val entries: List<ObjectDiffEntry>,
) {
    val addedCount: Int get() = entries.count { it.change == DiffKind.ADDED }
    val modifiedCount: Int get() = entries.count { it.change == DiffKind.MODIFIED }
    val removedCount: Int get() = entries.count { it.change == DiffKind.REMOVED }
}

internal data class MergeConflict(
    val objectId: String,
    val pageId: String,
    val ours: NoteObjectRecord?,
    val theirs: NoteObjectRecord?,
    val base: NoteObjectRecord?,
)

internal data class MergeResult(
    val commit: NoteCommit,
    val mergedObjects: List<NoteObjectRecord>,
    val conflicts: List<MergeConflict>,
)

/**
 * Per-note version & branch repository persisted in `<noteDir>/versions/history.json`.
 */
internal class NoteVersionStore(private val noteDir: File) {
    private val dir = File(noteDir, "versions")
    private val file = File(dir, "history.json")
    private val lock = Any()

    private val commits = LinkedHashMap<String, NoteCommit>()
    private val branches = LinkedHashMap<String, NoteBranch>()
    private var currentBranchName: String = MAIN_BRANCH
    private var loaded = false

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        if (!file.isFile) {
            branches[MAIN_BRANCH] = NoteBranch(MAIN_BRANCH, null, null, description = "Main timeline")
            return
        }
        runCatching {
            val root = JSONObject(file.readText())
            currentBranchName = root.optString("currentBranch", MAIN_BRANCH).ifBlank { MAIN_BRANCH }
            root.optJSONArray("commits")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val c = NoteCommit.fromJson(arr.getJSONObject(i))
                    commits[c.id] = c
                }
            }
            root.optJSONArray("branches")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val b = NoteBranch.fromJson(arr.getJSONObject(i))
                    branches[b.name] = b
                }
            }
        }
        if (MAIN_BRANCH !in branches) {
            branches[MAIN_BRANCH] = NoteBranch(MAIN_BRANCH, null, null, description = "Main timeline")
        }
    }

    private fun persistLocked() {
        dir.mkdirs()
        val root = JSONObject()
            .put("currentBranch", currentBranchName)
            .put("commits", JSONArray(commits.values.map { it.toJson() }))
            .put("branches", JSONArray(branches.values.map { it.toJson() }))
        val tmp = File(dir, "history.json.tmp")
        tmp.writeText(root.toString())
        replaceFileAtomically(tmp, file)
    }

    fun currentBranch(): String = synchronized(lock) {
        ensureLoaded()
        currentBranchName
    }

    fun listBranches(): List<NoteBranch> = synchronized(lock) {
        ensureLoaded()
        branches.values.toList()
    }

    fun getCommit(id: String): NoteCommit? = synchronized(lock) {
        ensureLoaded()
        commits[id]
    }

    /** Creates a snapshot commit on [branch] (defaults to current branch). */
    fun commit(
        objects: List<NoteObjectRecord>,
        message: String,
        author: String = "local",
        branch: String = currentBranch(),
        pageStrokeCounts: Map<String, Int> = emptyMap(),
        createdAt: Long = System.currentTimeMillis(),
    ): NoteCommit = synchronized(lock) {
        ensureLoaded()
        val targetBranch = branches[branch] ?: NoteBranch(branch, null, null).also { branches[branch] = it }
        val parents = listOfNotNull(targetBranch.headCommitId)
        val snap = objects.filter { !it.deleted }.map { it.copy(data = it.copyData()) }
        val commit = NoteCommit(
            parentIds = parents,
            branch = branch,
            message = message.ifBlank { "Snapshot" },
            author = author,
            createdAt = createdAt,
            objects = snap,
            pageStrokeCounts = pageStrokeCounts,
        )
        commits[commit.id] = commit
        branches[branch] = targetBranch.copy(headCommitId = commit.id, baseCommitId = targetBranch.baseCommitId ?: commit.id)
        persistLocked()
        commit
    }

    /** Creates a new branch for an alternative draft starting from [fromBranch]'s current head. */
    fun createBranch(name: String, fromBranch: String = currentBranch(), description: String = ""): NoteBranch = synchronized(lock) {
        ensureLoaded()
        val clean = name.trim()
        require(clean.isNotEmpty()) { "Branch name cannot be empty" }
        require(clean !in branches) { "Branch \"$clean\" already exists" }
        val parentHead = branches[fromBranch]?.headCommitId
        val created = NoteBranch(
            name = clean,
            headCommitId = parentHead,
            baseCommitId = parentHead,
            description = description,
        )
        branches[clean] = created
        persistLocked()
        created
    }

    fun switchBranch(name: String): NoteCommit? = synchronized(lock) {
        ensureLoaded()
        val branch = branches[name] ?: error("Branch \"$name\" not found")
        currentBranchName = branch.name
        persistLocked()
        branch.headCommitId?.let { commits[it] }
    }

    /** Walks parent commits of [branch], newest first. */
    fun history(branch: String = currentBranch()): List<NoteCommit> = synchronized(lock) {
        ensureLoaded()
        val out = ArrayList<NoteCommit>()
        val visited = HashSet<String>()
        var cursor = branches[branch]?.headCommitId
        while (cursor != null && visited.add(cursor)) {
            val c = commits[cursor] ?: break
            out += c
            cursor = c.parentIds.firstOrNull()
        }
        out
    }

    /** Finds the lowest common ancestor commit between two branches. */
    fun findCommonAncestor(branchA: String, branchB: String): String? = synchronized(lock) {
        ensureLoaded()
        val headA = branches[branchA]?.headCommitId ?: return@synchronized null
        val headB = branches[branchB]?.headCommitId ?: return@synchronized null
        val ancestorsA = HashSet<String>()
        val queueA = ArrayDeque<String>()
        queueA.add(headA)
        while (queueA.isNotEmpty()) {
            val id = queueA.removeFirst()
            if (ancestorsA.add(id)) {
                commits[id]?.parentIds?.forEach { queueA.addLast(it) }
            }
        }
        val visitedB = HashSet<String>()
        val queueB = ArrayDeque<String>()
        queueB.add(headB)
        while (queueB.isNotEmpty()) {
            val id = queueB.removeFirst()
            if (id in ancestorsA) return@synchronized id
            if (visitedB.add(id)) {
                commits[id]?.parentIds?.forEach { queueB.addLast(it) }
            }
        }
        null
    }

    /** Compares [sourceBranch] against [targetBranch], listing every added/modified/removed object. */
    fun diffBranches(sourceBranch: String, targetBranch: String): BranchDiff = synchronized(lock) {
        ensureLoaded()
        val sourceObjs = branches[sourceBranch]?.headCommitId?.let { commits[it]?.objects }.orEmpty().associateBy { it.id }
        val targetObjs = branches[targetBranch]?.headCommitId?.let { commits[it]?.objects }.orEmpty().associateBy { it.id }
        val baseId = findCommonAncestor(sourceBranch, targetBranch)
        val allIds = (targetObjs.keys + sourceObjs.keys).distinct()
        val entries = ArrayList<ObjectDiffEntry>()
        for (id in allIds) {
            val before = targetObjs[id]
            val after = sourceObjs[id]
            when {
                before == null && after != null -> entries += ObjectDiffEntry(id, after.pageId, after.kind, DiffKind.ADDED, null, after)
                before != null && after == null -> entries += ObjectDiffEntry(id, before.pageId, before.kind, DiffKind.REMOVED, before, null)
                before != null && after != null -> {
                    val fields = changedFieldsBetween(before, after)
                    if (fields.isNotEmpty()) {
                        entries += ObjectDiffEntry(id, after.pageId, after.kind, DiffKind.MODIFIED, before, after, fields)
                    }
                }
            }
        }
        BranchDiff(sourceBranch, targetBranch, baseId, entries)
    }

    /**
     * 3-way merges [sourceBranch] into [targetBranch].
     * Non-overlapping additions, moves, updates and deletions merge cleanly;
     * when both branches edited the same object since their common ancestor,
     * [strategy] chooses OURS, THEIRS, or KEEP_BOTH (keeps target object and
     * places a slightly offset clone of source's version side-by-side).
     */
    fun mergeBranch(
        sourceBranch: String,
        targetBranch: String = currentBranch(),
        strategy: ConflictResolution = ConflictResolution.KEEP_BOTH,
        author: String = "local",
        message: String = "Merge branch '$sourceBranch' into '$targetBranch'",
    ): MergeResult = synchronized(lock) {
        ensureLoaded()
        val src = branches[sourceBranch] ?: error("Source branch \"$sourceBranch\" not found")
        val dst = branches[targetBranch] ?: error("Target branch \"$targetBranch\" not found")
        val baseId = findCommonAncestor(sourceBranch, targetBranch)
        val baseMap = baseId?.let { commits[it]?.objects }.orEmpty().associateBy { it.id }
        val oursMap = dst.headCommitId?.let { commits[it]?.objects }.orEmpty().associateBy { it.id }
        val theirsMap = src.headCommitId?.let { commits[it]?.objects }.orEmpty().associateBy { it.id }

        val allIds = (baseMap.keys + oursMap.keys + theirsMap.keys).distinct()
        val merged = ArrayList<NoteObjectRecord>()
        val conflicts = ArrayList<MergeConflict>()

        for (id in allIds) {
            val base = baseMap[id]
            val ours = oursMap[id]
            val theirs = theirsMap[id]
            val oursChanged = !sameObjectState(base, ours)
            val theirsChanged = !sameObjectState(base, theirs)
            when {
                !oursChanged && !theirsChanged -> if (ours != null) merged += ours
                oursChanged && !theirsChanged -> if (ours != null) merged += ours
                !oursChanged && theirsChanged -> if (theirs != null) merged += theirs
                sameObjectState(ours, theirs) -> if (ours != null) merged += ours
                else -> {
                    conflicts += MergeConflict(id, (ours ?: theirs ?: base)?.pageId ?: "page-1", ours, theirs, base)
                    when (strategy) {
                        ConflictResolution.OURS -> if (ours != null) merged += ours
                        ConflictResolution.THEIRS -> if (theirs != null) merged += theirs
                        ConflictResolution.KEEP_BOTH -> {
                            if (ours != null) merged += ours
                            if (theirs != null) {
                                merged += theirs.copy(
                                    id = UUID.randomUUID().toString(),
                                    x = theirs.x + 28f,
                                    y = theirs.y + 28f,
                                    data = theirs.copyData(),
                                )
                            }
                        }
                    }
                }
            }
        }

        val mergeCommit = NoteCommit(
            parentIds = listOfNotNull(dst.headCommitId, src.headCommitId).distinct(),
            branch = targetBranch,
            message = message,
            author = author,
            objects = merged.map { it.copy(data = it.copyData()) },
        )
        commits[mergeCommit.id] = mergeCommit
        branches[targetBranch] = dst.copy(headCommitId = mergeCommit.id)
        persistLocked()
        MergeResult(mergeCommit, merged, conflicts)
    }

    companion object {
        const val MAIN_BRANCH = "main"

        internal fun sameObjectState(a: NoteObjectRecord?, b: NoteObjectRecord?): Boolean {
            if (a == null && b == null) return true
            if (a == null || b == null) return false
            return changedFieldsBetween(a, b).isEmpty()
        }

        internal fun changedFieldsBetween(a: NoteObjectRecord, b: NoteObjectRecord): List<String> {
            val diff = ArrayList<String>()
            if (a.pageId != b.pageId) diff += "pageId"
            if (a.kind != b.kind) diff += "kind"
            if (a.x != b.x || a.y != b.y) diff += "position"
            if (a.width != b.width || a.height != b.height) diff += "size"
            if (a.rotation != b.rotation) diff += "rotation"
            if (a.layerId != b.layerId) diff += "layer"
            if (a.locked != b.locked) diff += "locked"
            if (a.deleted != b.deleted) diff += "deleted"
            if (a.data.toString() != b.data.toString()) diff += "data"
            return diff
        }
    }
}
