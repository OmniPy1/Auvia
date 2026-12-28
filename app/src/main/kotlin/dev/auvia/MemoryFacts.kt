package dev.auvia

import java.util.UUID

data class MemoryFact(
    val id: String,
    val text: String,
    val enabled: Boolean = true,
    val project: String = "",
    val pinned: Boolean = false,
    val persona: String = ""
) {
    init {
        require(id.matches(Regex("[0-9a-fA-F-]{8,40}")))
        require(text.length in 1..280 && text == text.trim() && text.none { it.isISOControl() })
        require(project.length <= 40 && project == project.trim() && project.none { it.isISOControl() })
        require(persona.length <= 40 && persona == persona.trim() && persona.none { it.isISOControl() })
    }
}

internal const val FACT_CAP = 80

internal fun Workspace.withFact(
    text: String,
    id: String = UUID.randomUUID().toString(),
    project: String = "",
    persona: String = ""
): Workspace {
    val next = facts + MemoryFact(id, text.trim(), project = project.trim(), persona = persona.trim())
    require(next.size <= FACT_CAP && next.map { it.id }.distinct().size == next.size)
    return copy(facts = next)
}

internal fun Workspace.withoutFact(id: String) = copy(facts = facts.filterNot { it.id == id })

internal fun Workspace.factEnabled(id: String, enabled: Boolean) =
    copy(facts = facts.map { if (it.id == id) it.copy(enabled = enabled) else it })

internal fun Workspace.pinFact(id: String, pinned: Boolean) =
    copy(facts = facts.map { if (it.id == id) it.copy(pinned = pinned) else it })

internal fun Workspace.replaceFact(id: String, text: String, project: String, persona: String): Workspace {
    val current = facts.first { it.id == id }
    val updated = MemoryFact(id, text.trim(), current.enabled, project.trim(), current.pinned, persona.trim())
    return copy(facts = facts.map { if (it.id == id) updated else it })
}

internal fun memoryCandidates(text: String): List<String> {
    if (text.length !in 1..2000 || text.any { it == '\n' || it == '\r' }) return emptyList()
    val input = withoutLead(text)
    val direct = Regex("""(?i)^(?:please\s+)?remember(?:\s+that)?\s*[:\-]?\s+(.{8,280})$""").find(input)
    if (direct != null) return listOfNotNull(cleanFact(direct.groupValues[1]))
    val patterns = listOf(
        Regex("""(?i)\bmy name is\s+[^\n.]{2,60}"""),
        Regex("""(?i)\bi live in\s+[^\n.]{2,70}"""),
        Regex("""(?i)\bi (?:prefer|like|love|hate|don't like|do not like)\s+[^\n.]{3,80}"""),
        Regex("""(?i)\bi(?:'m| am) working on\s+[^\n.]{3,80}""")
    )
    return patterns.mapNotNull { pattern -> pattern.find(input)?.value?.let(::cleanFact) }.distinct().take(4)
}

private fun cleanFact(raw: String): String? {
    val text = raw.trim().trimEnd('.', '!', '?')
    if (text.length !in 8..280 || text.any { it.isISOControl() }) return null
    return text.replaceFirstChar { it.uppercase() }
}

internal fun memoryDocument(state: Workspace): String = org.json.JSONObject()
    .put("version", 1)
    .put("summary", state.summary)
    .put("facts", org.json.JSONArray().apply {
        state.facts.forEach { put(org.json.JSONArray(listOf(it.id, it.text, it.enabled, it.project, it.pinned, it.persona))) }
    }).toString()

internal fun applyMemoryFile(current: Workspace, raw: String): Workspace {
    require(raw.length in 2..80000)
    val json = org.json.JSONObject(raw)
    require(json.getInt("version") == 1)
    val summary = json.optString("summary")
    require(summary.length <= 1500)
    val rows = json.getJSONArray("facts")
    require(rows.length() <= FACT_CAP)
    var next = if (summary.isNotBlank() && current.summary.isBlank()) current.copy(summary = summary) else current
    for (index in 0 until rows.length()) {
        if (next.facts.size >= FACT_CAP) break
        val row = rows.getJSONArray(index)
        require(row.length() == 6)
        val fact = MemoryFact(row.getString(0), row.getString(1), row.getBoolean(2), row.getString(3), row.getBoolean(4), row.getString(5))
        if (next.facts.any { it.id == fact.id || it.text.equals(fact.text, true) }) continue
        next = next.copy(facts = next.facts + fact)
    }
    return next.copy(useSummary = current.useSummary)
}
