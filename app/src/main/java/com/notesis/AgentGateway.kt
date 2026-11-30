package com.notesis

import org.json.JSONArray
import org.json.JSONObject

/*
 * Where an agent's command lines meet the owner's rules (Todo.md, C2 and
 * C3). Reading is always answered. A change is asked about first, queued as
 * individual proposals for 1-by-1 review, or made at once and kept as a card
 * with an Undo, as the owner chose; a refusal, a wait that ran out or a full
 * queue is a "no" the agent is told in words.
 * The commands themselves, and their safety rules (a note open on screen is
 * only read, deleting is to the trash, everything can be undone), are
 * NoteCommands; this only decides whether to run them.
 */
internal class AgentGateway(
    private val commands: () -> NoteCommands,
    private val policy: () -> AgentPolicy,
    private val now: () -> Long = System::currentTimeMillis,
    /** Asks the owner; true when allowed. Blocks the connection's thread until the word comes. */
    private val ask: (client: String, lines: List<ChangeLine>) -> Boolean = { client, lines -> AgentApprovals.request(client, lines) },
    /** Hears of a change that was made, for the card that takes it back. */
    private val applied: (ChangeRecord) -> Unit = {},
    /** Queues proposals when [AgentPolicy.PROPOSE] is active. */
    private val proposals: AgentProposalStore = AgentProposalStore.shared,
) {
    /** [lines] as one batch from [client]; the answer as the commands give it, JSON. */
    fun run(lines: List<String>, client: String): String {
        val core = commands()
        val currentPolicy = policy()
        if (currentPolicy == AgentPolicy.ASK) {
            val changes = core.preview(lines).filter { it.changes }
            if (changes.isNotEmpty() && !ask(client, changes)) {
                return JSONObject().put("ok", false).put("denied", true)
                    .put("error", "The owner did not allow this change, or did not answer in time. Nothing was changed.").toString()
            }
        } else if (currentPolicy == AgentPolicy.PROPOSE) {
            val previews = core.preview(lines)
            val changingIndices = previews.indices.filter { previews[it].changes }
            if (changingIndices.isNotEmpty()) {
                val ids = JSONArray()
                val readLines = lines.filterIndexed { idx, _ -> idx !in changingIndices }
                for (idx in changingIndices) {
                    val line = lines.getOrNull(idx) ?: continue
                    val desc = previews[idx].text()
                    val prop = proposals.enqueue(
                        client = client,
                        commandLine = line,
                        description = desc,
                        createdAt = now(),
                    )
                    ids.put(prop.id)
                }
                val readResult = if (readLines.isNotEmpty()) runCatching { JSONObject(core.runAll(readLines)) }.getOrNull() else null
                return JSONObject()
                    .put("ok", true)
                    .put("proposed", true)
                    .put("proposalIds", ids)
                    .put("count", ids.length())
                    .apply { if (readResult != null) put("reads", readResult) }
                    .put("message", "Queued ${ids.length()} proposal(s) for the owner to accept or reject one by one.")
                    .toString()
            }
        }
        val answer = core.runAll(lines)
        runCatching {
            val json = JSONObject(answer)
            if (json.optBoolean("ok") && json.has("step")) {
                val labels = json.optJSONArray("changes")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
                val step = json.getLong("step")
                val ts = now()
                applied(ChangeLog.add(client, ts, labels, step))
                AgentProvenanceHub.recordGlobal(
                    actorName = client,
                    actorRole = "Agent",
                    sourceCommand = lines.joinToString("; "),
                    createdAt = ts,
                    undoStep = step,
                    summary = labels.joinToString(" · "),
                )
            }
        }
        return answer
    }
}
