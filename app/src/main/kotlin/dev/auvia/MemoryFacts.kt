package dev.auvia

import java.util.UUID

enum class MemorySource(val label: String) {
    LEGACY("Saved before source tracking"), MANUAL("Added by you"), CHAT("Approved from a chat")
}

data class MemoryFact(
    val id: String,
    val text: String,
    val enabled: Boolean = true,
    val project: String = "",
    val pinned: Boolean = false,
    val persona: String = "",
    val source: MemorySource = MemorySource.LEGACY,
    val savedAt: Long = 0L,
    val expiresAt: Long = 0L
) {
    fun isExpired(now: Long = System.currentTimeMillis()) = expiresAt > 0 && now >= expiresAt

    init {
        require(savedAt >= 0 && expiresAt >= 0)
        require(id.matches(Regex("[0-9a-fA-F-]{8,40}")))
        require(text.length in 1..280 && text == text.trim() && text.none { it.isISOControl() })
        require(project.length <= 50 && project == project.trim() && project.none { it.isISOControl() })
        require(persona.length <= 40 && persona == persona.trim() && persona.none { it.isISOControl() })
    }
}

internal const val FACT_CAP = 80
internal const val MEMORY_IMPORT_CAP = 80000
private const val PROMPT_FACT_CAP = 10
private const val PROMPT_FACT_CHARS = 1600
internal val memoryDurations = listOf(0, 7, 30, 90)
internal fun memoryDeadline(days: Int, now: Long = System.currentTimeMillis()): Long {
    require(days in memoryDurations)
    return if (days == 0) 0L else Math.addExact(now, days * 86_400_000L)
}

internal fun MemoryFact.memoryRow(): org.json.JSONArray = org.json.JSONArray(listOf(
    id, text, enabled, project, pinned, persona, source.name, savedAt, expiresAt
))

internal fun decodeMemoryRow(row: org.json.JSONArray): MemoryFact = MemoryFact(
    row.getString(0), row.getString(1), row.getBoolean(2),
    if (row.length() >= 4) row.getString(3) else "",
    row.length() >= 6 && row.getBoolean(4),
    if (row.length() >= 6) row.getString(5) else "",
    if (row.length() >= 9) MemorySource.valueOf(row.getString(6)) else MemorySource.LEGACY,
    if (row.length() >= 9) row.getLong(7) else 0L,
    if (row.length() >= 9) row.getLong(8) else 0L
)

private fun normalizedFact(text: String) = text.trim().replace(Regex("\\s+"), " ").lowercase(java.util.Locale.ROOT)

internal fun MemoryFact.sameScopedFact(otherText: String, otherProject: String, otherPersona: String) =
    project == otherProject.trim() && persona == otherPersona.trim() && normalizedFact(text) == normalizedFact(otherText)

internal fun MemoryFact.sameScopedFact(other: MemoryFact) = sameScopedFact(other.text, other.project, other.persona)

internal fun Workspace.hasMemory(text: String, project: String, persona: String) =
    facts.any { it.sameScopedFact(text, project, persona) }

private val memoryWords = Regex("[\\p{L}\\p{N}]{2,}")
private val commonWords = setOf("the", "and", "for", "that", "this", "with", "your", "you", "what", "how", "when", "where", "who", "can", "could", "would", "should", "are", "was", "were", "have", "has", "had", "not", "but", "from", "about", "some", "into", "my", "me", "is", "it", "to", "in", "on", "or", "of", "at", "an", "do", "be", "as")
private fun memoryTerms(text: String): Set<String> = memoryWords.findAll(text.lowercase(java.util.Locale.ROOT))
    .map { it.value }.filterNot { it in commonWords }.flatMap { word ->
        // Keep exact tokens and simple English plurals. Do not rewrite the stored fact.
        sequenceOf(word, when {
            word.length > 5 && word.endsWith("ies") -> word.dropLast(3) + "y"
            word.length > 4 && word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
            else -> word
        })
    }.toSet()

/** Only scoped, explicitly saved local memory is eligible. Recent facts break relevance ties. */
internal fun Workspace.memoryForPrompt(privateChat: Boolean, folder: String, query: String, now: Long = System.currentTimeMillis()): List<MemoryFact> {
    if (privateChat || !localOnly || !useSummary) return emptyList()
    val who = persona?.name.orEmpty()
    val terms = memoryTerms(query)
    val eligible = facts.asReversed().filter { item -> item.enabled && !item.isExpired(now) &&
        (item.project.isBlank() || item.project == folder) && (item.persona.isBlank() || item.persona == who) }
        .distinctBy { Triple(normalizedFact(it.text), it.project, it.persona) }
    val scores = eligible.associateWith { memoryTerms(it.text).intersect(terms).size }
    val ranked = eligible.sortedWith(compareByDescending<MemoryFact> { it.pinned }
        .thenByDescending { scores.getValue(it) }.thenByDescending { it.project.isNotBlank() }
        .thenByDescending { it.persona.isNotBlank() })
    var remaining = PROMPT_FACT_CHARS
    return ranked.distinctBy { normalizedFact(it.text) }.filter { item ->
        val cost = promptFactLine(item).length + 1
        if (cost > remaining) false else { remaining -= cost; true }
    }.take(PROMPT_FACT_CAP)
}

internal fun promptFactLine(fact: MemoryFact): String {
    val pin = if (fact.pinned) "Pinned · " else ""
    val tag = fact.project.takeIf(String::isNotBlank)?.let { "[$it] " }.orEmpty()
    return "• " + pin + tag + fact.text
}

/** Never expose a project or persona fact in a general notification. */
internal fun Workspace.briefMemoryLines(): List<String> = facts.filter {
    // A scheduled notification caches its body and cannot re-check expiry offline.
    useSummary && it.enabled && it.pinned && it.expiresAt == 0L && it.project.isBlank() && it.persona.isBlank()
}.map { it.text }

internal fun MemoryFact.matchesMemorySearch(query: String): Boolean = query.trim().split(Regex("\\s+")).all { term ->
    listOf(text, project, persona).any { it.contains(term, ignoreCase = true) }
}


internal fun Workspace.withFact(
    text: String,
    id: String = UUID.randomUUID().toString(),
    project: String = "",
    persona: String = "",
    source: MemorySource = MemorySource.MANUAL,
    now: Long = System.currentTimeMillis(),
    expiresAt: Long = 0L
): Workspace {
    val incoming = MemoryFact(id, text.trim(), project = project.trim(), persona = persona.trim(), source = source, savedAt = now, expiresAt = expiresAt)
    require(!hasMemory(incoming.text, incoming.project, incoming.persona)) { "A fact with this scope is already saved." }
    val next = facts + incoming
    require(next.size <= FACT_CAP && next.map { it.id }.distinct().size == next.size)
    return copy(facts = next)
}

internal fun Workspace.withoutFact(id: String) = copy(facts = facts.filterNot { it.id == id })

internal fun Workspace.factEnabled(id: String, enabled: Boolean) =
    copy(facts = facts.map { if (it.id == id) it.copy(enabled = enabled) else it })

internal fun Workspace.pinFact(id: String, pinned: Boolean) =
    copy(facts = facts.map { if (it.id == id) it.copy(pinned = pinned) else it })

internal fun Workspace.replaceFact(id: String, text: String, project: String, persona: String, expiresAt: Long? = null): Workspace {
    val current = facts.first { it.id == id }
    val updated = current.copy(text = text.trim(), project = project.trim(), persona = persona.trim(), expiresAt = expiresAt ?: current.expiresAt)
    require(facts.none { it.id != id && it.sameScopedFact(updated) }) { "A fact with this scope is already saved." }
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
    .put("version", 2)
    .put("summary", state.summary)
    .put("facts", org.json.JSONArray().apply {
        state.facts.forEach { put(it.memoryRow()) }
    }).toString()

internal fun applyMemoryFile(current: Workspace, raw: String): Workspace {
    require(raw.length in 2..MEMORY_IMPORT_CAP)
    val json = org.json.JSONObject(raw)
    val version = json.getInt("version").also { require(it in 1..2) }
    val summary = json.optString("summary")
    require(summary.length <= 1500)
    val rows = json.getJSONArray("facts")
    require(rows.length() <= FACT_CAP)
    var next = if (summary.isNotBlank() && current.summary.isBlank()) current.copy(summary = summary) else current
    for (index in 0 until rows.length()) {
        val row = rows.getJSONArray(index)
        require(row.length() == if (version == 1) 6 else 9)
        val fact = decodeMemoryRow(row)
        if (next.facts.any { it.id == fact.id || it.sameScopedFact(fact) }) continue
        require(next.facts.size < FACT_CAP) { "Memory import would exceed capacity." }
        next = next.copy(facts = next.facts + fact)
    }
    return next.copy(useSummary = current.useSummary)
}
