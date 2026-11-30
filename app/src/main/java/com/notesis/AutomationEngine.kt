package com.notesis

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/*
 * Safe Declarative Automations & Plugin Packs (Section E - Common).
 * - Automations pair a Trigger + Conditions + Actions executed safely through
 *   [NoteCommands] (so every automated edit is undoable and respects LiveNotes).
 * - Plugin Packs bundle reusable Templates, Terminal Macros, Design Palettes,
 *   and Automation Rules as pure JSON manifests that can be enabled/disabled
 *   without loading untrusted executable binaries.
 */

internal enum class AutomationTrigger(val label: String) {
    NOTE_CREATED("When a note is created"),
    TAG_ADDED("When a tag is added"),
    DEFECT_CREATED("When a construction defect is logged"),
    PROPOSAL_ACCEPTED("When an agent proposal is accepted"),
    MANUAL("Run manually"),
}

internal enum class ConditionKind { FOLDER_IS, HAS_TAG, TITLE_CONTAINS, KIND_IS }

internal data class AutomationCondition(
    val kind: ConditionKind,
    val value: String,
) {
    fun matches(event: AutomationEvent): Boolean = when (kind) {
        ConditionKind.FOLDER_IS -> isInFolder(event.folder, value)
        ConditionKind.HAS_TAG -> event.tags.any { it.equals(value, ignoreCase = true) }
        ConditionKind.TITLE_CONTAINS -> event.noteTitle.contains(value, ignoreCase = true)
        ConditionKind.KIND_IS -> event.noteKind.name.equals(value, ignoreCase = true)
    }

    fun toJson(): JSONObject = JSONObject().put("kind", kind.name).put("value", value)

    companion object {
        fun fromJson(json: JSONObject): AutomationCondition = AutomationCondition(
            kind = runCatching { ConditionKind.valueOf(json.getString("kind")) }.getOrDefault(ConditionKind.TITLE_CONTAINS),
            value = json.optString("value"),
        )
    }
}

internal enum class ActionKind { ADD_TAG, MOVE_FOLDER, ADD_PAGE, APPEND_MD, RUN_COMMAND }

internal data class AutomationAction(
    val kind: ActionKind,
    val argument: String,
) {
    /** Translates this action into a safe [NoteCommands] line targeting [event.noteId]. */
    fun toCommandLine(event: AutomationEvent): String = when (kind) {
        ActionKind.ADD_TAG -> "note tag ${commandQuote(event.noteId)} +${commandQuote(argument.trimStart('#'))}"
        ActionKind.MOVE_FOLDER -> "note mv ${commandQuote(event.noteId)} ${commandQuote(argument)}"
        ActionKind.ADD_PAGE -> "page add ${commandQuote(event.noteId)} --count ${argument.toIntOrNull()?.coerceIn(1, 20) ?: 1}"
        ActionKind.APPEND_MD -> "md append ${commandQuote(event.noteId)} ${commandQuote(argument)}"
        ActionKind.RUN_COMMAND -> argument
            .replace("{{noteId}}", commandQuote(event.noteId))
            .replace("{{title}}", commandQuote(event.noteTitle))
            .replace("{{folder}}", commandQuote(event.folder))
    }

    fun toJson(): JSONObject = JSONObject().put("kind", kind.name).put("argument", argument)

    companion object {
        fun fromJson(json: JSONObject): AutomationAction = AutomationAction(
            kind = runCatching { ActionKind.valueOf(json.getString("kind")) }.getOrDefault(ActionKind.ADD_TAG),
            argument = json.optString("argument"),
        )
    }
}

internal data class AutomationRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val enabled: Boolean = true,
    val trigger: AutomationTrigger,
    val conditions: List<AutomationCondition> = emptyList(),
    val actions: List<AutomationAction> = emptyList(),
) {
    fun matches(event: AutomationEvent): Boolean =
        enabled && trigger == event.trigger && conditions.all { it.matches(event) }

    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("enabled", enabled)
        .put("trigger", trigger.name)
        .put("conditions", JSONArray(conditions.map { it.toJson() }))
        .put("actions", JSONArray(actions.map { it.toJson() }))

    companion object {
        fun fromJson(json: JSONObject): AutomationRule = AutomationRule(
            id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = json.optString("name", "Rule"),
            enabled = json.optBoolean("enabled", true),
            trigger = runCatching { AutomationTrigger.valueOf(json.optString("trigger", "MANUAL")) }.getOrDefault(AutomationTrigger.MANUAL),
            conditions = json.optJSONArray("conditions")?.let { a -> (0 until a.length()).map { AutomationCondition.fromJson(a.getJSONObject(it)) } }.orEmpty(),
            actions = json.optJSONArray("actions")?.let { a -> (0 until a.length()).map { AutomationAction.fromJson(a.getJSONObject(it)) } }.orEmpty(),
        )
    }
}

internal data class AutomationEvent(
    val trigger: AutomationTrigger,
    val noteId: String,
    val noteTitle: String,
    val folder: String = "",
    val tags: List<String> = emptyList(),
    val noteKind: NoteKind = NoteKind.INK,
)

internal data class AutomationRunResult(
    val ruleId: String,
    val ruleName: String,
    val executedCommands: List<String>,
    val ok: Boolean,
    val rawResponse: String,
)

/** Evaluates enabled [AutomationRule]s and runs matching actions safely through [NoteCommands]. */
internal class AutomationEngine(private val rulesFile: File? = null) {
    private val lock = Any()
    private val rules = ArrayList<AutomationRule>()
    private var loaded = false

    private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        val f = rulesFile ?: return
        if (!f.isFile) return
        runCatching {
            val arr = JSONArray(f.readText())
            for (i in 0 until arr.length()) rules += AutomationRule.fromJson(arr.getJSONObject(i))
        }
    }

    private fun persistLocked() {
        val f = rulesFile ?: return
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, "${f.name}.tmp")
        tmp.writeText(JSONArray(rules.map { it.toJson() }).toString())
        replaceFileAtomically(tmp, f)
    }

    fun listRules(): List<AutomationRule> = synchronized(lock) { ensureLoaded(); rules.toList() }

    fun upsertRule(rule: AutomationRule) = synchronized(lock) {
        ensureLoaded()
        val idx = rules.indexOfFirst { it.id == rule.id }
        if (idx >= 0) rules[idx] = rule else rules += rule
        persistLocked()
    }

    fun removeRule(id: String): Boolean = synchronized(lock) {
        ensureLoaded()
        val removed = rules.removeAll { it.id == id }
        if (removed) persistLocked()
        removed
    }

    fun dispatch(event: AutomationEvent, commands: NoteCommands, extraRules: List<AutomationRule> = emptyList()): List<AutomationRunResult> {
        val matching = (listRules() + extraRules).filter { it.matches(event) }
        val results = ArrayList<AutomationRunResult>()
        for (rule in matching) {
            val lines = rule.actions.map { it.toCommandLine(event) }.filter { it.isNotBlank() }
            if (lines.isEmpty()) continue
            val response = commands.runAll(lines)
            val ok = runCatching { JSONObject(response).optBoolean("ok") }.getOrDefault(false)
            results += AutomationRunResult(rule.id, rule.name, lines, ok, response)
        }
        return results
    }
}

/**
 * Declarative Plugin Pack bundling automation rules, terminal macros, and
 * design palettes as portable JSON.
 */
internal data class PluginPack(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val version: String = "1.0.0",
    val description: String = "",
    val enabled: Boolean = true,
    val rules: List<AutomationRule> = emptyList(),
    val macros: Map<String, String> = emptyMap(),
    val palettes: List<DesignPalette> = emptyList(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("version", version)
        .put("description", description)
        .put("enabled", enabled)
        .put("rules", JSONArray(rules.map { it.toJson() }))
        .put("macros", JSONObject(macros as Map<*, *>))
        .put("palettes", JSONArray(palettes.map { it.toJson() }))

    companion object {
        fun fromJson(json: JSONObject): PluginPack {
            val macroMap = LinkedHashMap<String, String>()
            json.optJSONObject("macros")?.let { m ->
                val keys = m.keys()
                while (keys.hasNext()) { val k = keys.next(); macroMap[k] = m.optString(k) }
            }
            return PluginPack(
                id = json.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = json.optString("name", "Plugin"),
                version = json.optString("version", "1.0.0"),
                description = json.optString("description"),
                enabled = json.optBoolean("enabled", true),
                rules = json.optJSONArray("rules")?.let { a -> (0 until a.length()).map { AutomationRule.fromJson(a.getJSONObject(it)) } }.orEmpty(),
                macros = macroMap,
                palettes = json.optJSONArray("palettes")?.let { a -> (0 until a.length()).map { DesignPalette.fromJson(a.getJSONObject(it)) } }.orEmpty(),
            )
        }

        /** Built-in starter packs users can toggle on in one tap. */
        fun builtInPacks(): List<PluginPack> = listOf(
            PluginPack(
                id = "pack-meeting-auto",
                name = "Meeting Organizer Pack",
                version = "1.0.0",
                description = "Auto-files meeting notes into Meetings/ and adds #meeting tag.",
                enabled = false,
                rules = listOf(
                    AutomationRule(
                        id = "rule-meeting-file",
                        name = "Auto-file meeting notes",
                        trigger = AutomationTrigger.NOTE_CREATED,
                        conditions = listOf(AutomationCondition(ConditionKind.TITLE_CONTAINS, "Meeting")),
                        actions = listOf(
                            AutomationAction(ActionKind.MOVE_FOLDER, "Meetings"),
                            AutomationAction(ActionKind.ADD_TAG, "meeting"),
                        ),
                    ),
                ),
                macros = mapOf("standup" to "note new-md \"Daily Standup\" --folder Meetings"),
            ),
            PluginPack(
                id = "pack-construction-qa",
                name = "Construction QA Pack",
                version = "1.0.0",
                description = "Tags punch-list notes automatically and adds site inspection macros.",
                enabled = false,
                rules = listOf(
                    AutomationRule(
                        id = "rule-defect-tag",
                        name = "Tag notes with logged defects",
                        trigger = AutomationTrigger.DEFECT_CREATED,
                        actions = listOf(AutomationAction(ActionKind.ADD_TAG, "punch-list")),
                    ),
                ),
                macros = mapOf("site" to "note new $1 --folder Site --paper grid"),
            ),
        )
    }
}

internal class PluginPackStore(private val file: File) {
    private val lock = Any()

    fun list(): List<PluginPack> = synchronized(lock) {
        if (!file.isFile) return@synchronized PluginPack.builtInPacks()
        runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { PluginPack.fromJson(arr.getJSONObject(it)) }
        }.getOrDefault(PluginPack.builtInPacks())
    }

    fun installOrUpdate(pack: PluginPack) = synchronized(lock) {
        val next = list().filterNot { it.id == pack.id } + pack
        saveLocked(next)
    }

    fun setEnabled(packId: String, enabled: Boolean) = synchronized(lock) {
        val next = list().map { if (it.id == packId) it.copy(enabled = enabled) else it }
        saveLocked(next)
    }

    fun activeRules(): List<AutomationRule> = list().filter { it.enabled }.flatMap { it.rules }

    private fun saveLocked(packs: List<PluginPack>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.writeText(JSONArray(packs.map { it.toJson() }).toString())
        replaceFileAtomically(tmp, file)
    }
}
