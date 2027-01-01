package dev.auvia

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

internal const val MAX_WORKFLOWS = 16
internal const val MAX_STAGES = 6
internal const val MAX_OPERATIONS = 24

/** A snapshot is displayable after a skill changes, but can run only against exact local revisions. */
internal data class Workflow(val name: String, val stages: List<SkillRecipe>) {
    init {
        require(name.isNotBlank() && name == name.trim() && name.length <= 48)
        require(name.none { it.isISOControl() || it.category == CharCategory.FORMAT })
        require(stages.size in 1..MAX_STAGES && stages.sumOf { it.steps.size } <= MAX_OPERATIONS)
    }

    fun available(local: List<SkillRecipe>) = stages.all { it in local }

    fun preview(
        chatId: String, draft: String, local: List<SkillRecipe>,
        beforeStage: (Int) -> Unit = {}
    ): WorkflowReview {
        require(available(local))
        var text = draft
        val results = stages.mapIndexed { index, skill ->
            beforeStage(index)
            text = skill.run(text)
            text
        }
        return WorkflowReview(this, chatId, draft, results)
    }

    fun encode(): JSONObject = JSONObject()
        .put("format", "auvia-workflow-1")
        .put("name", name)
        .put("skills", JSONArray().also { rows -> stages.forEach { rows.put(it.encode()) } })

    companion object {
        fun parse(raw: String): Workflow {
            require(raw.length in 1..8192 && '\u0000' !in raw)
            // Bound nesting before the platform JSON decoder gets untrusted input.
            require(raw.count { it == '[' || it == '{' } <= 48)
            val reader = JSONTokener(raw)
            val body = reader.nextValue() as JSONObject
            require(reader.nextClean() == '\u0000')
            return decode(body)
        }

        internal fun decode(body: JSONObject): Workflow {
            require(body.length() == 3 && body.get("format") == "auvia-workflow-1")
            val skills = body.getJSONArray("skills")
            require(skills.length() in 1..MAX_STAGES)
            return Workflow(body.get("name") as String,
                List(skills.length()) { SkillRecipe.decode(skills.getJSONObject(it)) })
        }
    }
}

internal class WorkflowReview(
    val plan: Workflow,
    val chatId: String,
    val before: String,
    val results: List<String>
) {
    val after get() = results.last()
    fun canApply(chat: Conversation, current: Workflow?, local: List<SkillRecipe>) =
        chat.id == chatId && chat.draft == before && before != after && current == plan && plan.available(local)

    fun canUndo(chat: Conversation) = chat.id == chatId && chat.draft == after
}

internal data class WorkflowBook(val items: List<Workflow> = emptyList()) {
    init {
        require(items.size <= MAX_WORKFLOWS)
        require(items.distinctBy { it.name.lowercase() }.size == items.size)
    }
    fun find(name: String) = items.find { it.name.lowercase() == name.trim().lowercase() }
    fun store(plan: Workflow) = WorkflowBook(listOf(plan) + items.filterNot { it == find(plan.name) })
    fun encode(): String = JSONObject().put("version", 1)
        .put("items", JSONArray().also { rows -> items.forEach { rows.put(it.encode()) } }).toString()

    companion object {
        fun decode(raw: String?): WorkflowBook {
            if (raw == null) return WorkflowBook()
            require(raw.length <= 131072)
            val body = JSONObject(raw)
            require(body.length() == 2 && body.get("version") == 1)
            val rows = body.getJSONArray("items")
            require(rows.length() <= MAX_WORKFLOWS)
            return WorkflowBook(List(rows.length()) { Workflow.decode(rows.getJSONObject(it)) })
        }
    }
}
