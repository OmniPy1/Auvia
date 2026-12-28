package dev.auvia

import java.util.UUID

internal data class MemoryFact(val id: String, val text: String, val enabled: Boolean = true) {
    init {
        require(id.matches(Regex("[0-9a-fA-F-]{8,40}")))
        require(text.length in 1..280 && text == text.trim() && text.none { it.isISOControl() })
    }
}

internal fun Workspace.withFact(text: String, id: String = UUID.randomUUID().toString()): Workspace {
    val next = facts + MemoryFact(id, text.trim())
    require(next.size <= 24 && next.map { it.id }.distinct().size == next.size)
    return copy(facts = next)
}

internal fun Workspace.withoutFact(id: String) = copy(facts = facts.filterNot { it.id == id })

internal fun Workspace.factEnabled(id: String, enabled: Boolean) =
    copy(facts = facts.map { if (it.id == id) it.copy(enabled = enabled) else it })
