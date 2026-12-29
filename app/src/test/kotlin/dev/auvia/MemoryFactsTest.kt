package dev.auvia

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MemoryFactsTest {
    private val id = "11111111-1111-4111-8111-111111111111"

    @Test fun factsRoundTripAndStayOutUntilMemoryIsOn() {
        val style = Workspace(personas = listOf(Persona("Me", "", "Concise")), chosen = "Me")
        val saved = style.withFact("Lives in Austin", id).copy(useSummary = true, summary = "Example memory")
        assertEquals(saved, Workspace.decode(saved.encode()))
        assertTrue(saved.contextStyle(false).contains("Lives in Austin"))
        assertTrue(saved.contextStyle(false).contains("Example memory"))
        assertFalse(saved.factEnabled(id, false).contextStyle(false).contains("Lives in Austin"))
        assertEquals("Concise", saved.contextStyle(true))
        assertEquals("Concise", saved.copy(localOnly = false).contextStyle(false))
        assertEquals("Concise", saved.copy(useSummary = false).contextStyle(false))
        val older = JSONObject(saved.encode()).put("version", 7)
        older.remove("facts")
        assertTrue(Workspace.decode(older.toString()).facts.isEmpty())
        assertTrue(runCatching { Workspace.decode("""{"version":9}""") }.isFailure)
        assertTrue(runCatching { style.withFact("  ") }.isFailure)
    }

    @Test fun oneFactCanBeRemovedWithoutErasingTheSummary() {
        val saved = Workspace(summary = "Keep", facts = listOf(MemoryFact(id, "One line")))
        val removed = saved.withoutFact(id)
        assertTrue(removed.facts.isEmpty())
        assertEquals("Keep", removed.summary)
        assertEquals(saved, removed.withFact("One line", id))
    }
}
