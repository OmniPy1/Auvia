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
        val tagged = style.withFact("Lives in Austin", id, "Home").copy(useSummary = true)
        assertTrue(tagged.contextStyle(false).contains("[Home] Lives in Austin"))
        assertEquals(tagged, Workspace.decode(tagged.encode()))
        assertTrue(saved.contextStyle(false).contains("Example memory"))
        assertFalse(saved.factEnabled(id, false).contextStyle(false).contains("Lives in Austin"))
        assertEquals("Concise", saved.contextStyle(true))
        assertEquals("Concise", saved.copy(localOnly = false).contextStyle(false))
        assertEquals("Concise", saved.copy(useSummary = false).contextStyle(false))
        val hidden = style.withFact("Secret tea", "22222222-2222-4222-8222-222222222222", persona = "Other").copy(useSummary = true)
        assertFalse(hidden.contextStyle(false).contains("Secret tea"))
        val mine = style.withFact("Secret tea", "22222222-2222-4222-8222-222222222222", persona = "Me").copy(useSummary = true)
        assertTrue(mine.contextStyle(false).contains("Secret tea"))
        val pinned = saved.pinFact(id, true).copy(morningHour = 8)
        assertEquals(pinned, Workspace.decode(pinned.encode()))
        assertEquals(listOf("I live in Austin"), memoryCandidates("I live in Austin"))
        val exported = applyMemoryFile(Workspace(), memoryDocument(pinned))
        assertEquals("Lives in Austin", exported.facts.single().text)
        val older = JSONObject(saved.encode()).put("version", 7)
        older.remove("facts")
        assertTrue(Workspace.decode(older.toString()).facts.isEmpty())
        assertTrue(runCatching { Workspace.decode("""{"version":9}""") }.isFailure)
        assertTrue(runCatching { style.withFact("  ") }.isFailure)
        var full = Workspace()
        repeat(80) { index ->
            full = full.withFact("Fact $index", "%08x-1111-4111-8111-111111111111".format(index))
        }
        assertEquals(80, full.facts.size)
        assertEquals(24, full.toPack(Transfer(emptyList(), emptyList())).facts.size)
        assertTrue(runCatching { full.withFact("overflow", "ffffffff-1111-4111-8111-111111111111") }.isFailure)
        val legacy = org.json.JSONObject(Workspace(facts = listOf(MemoryFact(id, "One line"))).encode()).put("version", 8)
        val row = legacy.getJSONArray("facts").getJSONArray(0)
        while (row.length() > 3) row.remove(row.length() - 1)
        legacy.remove("notePast")
        val opened = Workspace.decode(legacy.toString())
        assertEquals("One line", opened.facts.single().text)
        assertEquals("", opened.facts.single().project)
        assertTrue(opened.notePast.isEmpty())
    }

    @Test fun importKeepsTheSwitchAndAnExistingSummary() {
        val current = Workspace(summary = "Mine", useSummary = false, facts = listOf(MemoryFact(id, "Already here")))
        val incoming = memoryDocument(Workspace(summary = "Theirs").withFact("New fact", "33333333-3333-4333-8333-333333333333", persona = "Me"))
        val next = applyMemoryFile(current, incoming)
        assertEquals("Mine", next.summary)
        assertFalse(next.useSummary)
        assertEquals("Me", next.facts.first { it.text == "New fact" }.persona)
        assertTrue(next.facts.any { it.text == "Already here" })
    }

    @Test fun oneFactCanBeRemovedWithoutErasingTheSummary() {
        val saved = Workspace(summary = "Keep", facts = listOf(MemoryFact(id, "One line")))
        val removed = saved.withoutFact(id)
        assertTrue(removed.facts.isEmpty())
        assertEquals("Keep", removed.summary)
        assertEquals(saved, removed.withFact("One line", id))
    }
}
