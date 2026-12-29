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
        assertFalse(tagged.contextStyle(false).contains("Lives in Austin"))
        assertTrue(tagged.contextStyle(false, folder = "Home").contains("[Home] Lives in Austin"))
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
        assertEquals(80, full.toPack(Transfer(emptyList(), emptyList())).facts.size)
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
        assertEquals(saved, removed.withFact("One line", id, source = MemorySource.LEGACY, now = 0))
    }

    @Test fun retrievalUsesOnlyAppropriateFactsAndRanksRelevantOnes() {
        var saved = Workspace(useSummary = true, personas = listOf(Persona("Me", "", "")), chosen = "Me")
            .withFact("I prefer green tea", project = "Kitchen", persona = "Me")
            .withFact("One global pin")
            .withFact("Kitchen secret", project = "Work")
            .withFact("Persona secret", persona = "Other")
            .withFact("Disabled tea fact")
        saved = saved.pinFact(saved.facts[1].id, true).factEnabled(saved.facts[4].id, false)
        repeat(15) { i -> saved = saved.withFact("Unrelated fact $i") }
        val selected = saved.memoryForPrompt(false, "Kitchen", "What green tea should I buy?")
        assertEquals("One global pin", selected.first().text)
        assertEquals("I prefer green tea", selected[1].text)
        assertTrue(selected.size <= 10)
        assertTrue(selected.none { it.text.contains("secret", true) || it.text.startsWith("Disabled") })
        assertTrue(saved.memoryForPrompt(false, "kitchen", "tea").none { it.project.isNotBlank() })
        assertTrue(saved.memoryForPrompt(true, "Kitchen", "tea").isEmpty())
        assertTrue(saved.copy(localOnly = false).memoryForPrompt(false, "Kitchen", "tea").isEmpty())
        assertTrue(saved.copy(useSummary = false).memoryForPrompt(false, "Kitchen", "tea").isEmpty())
        assertEquals(listOf("One global pin"), saved.briefMemoryLines())
        assertTrue(saved.copy(useSummary = false).briefMemoryLines().isEmpty())
        val long = (1..10).fold(Workspace(useSummary = true)) { state, i -> state.withFact("a".repeat(270) + i) }
        assertTrue(long.memoryForPrompt(false, "", "").sumOf { promptFactLine(it).length + 1 } <= 1600)
    }

    @Test fun duplicatesAreScopedAndSearchMatchesMultipleFields() {
        val saved = Workspace().withFact("I prefer tea", project = "Home")
        assertTrue(runCatching { saved.withFact("i   prefer TEA", project = "Home") }.isFailure)
        val other = saved.withFact("I prefer tea", project = "Work")
        val mine = other.withFact("I prefer tea", project = "Home", persona = "Alice")
        assertEquals(3, mine.facts.size)
        assertEquals(listOf(mine.facts.last()), mine.facts.filter { it.matchesMemorySearch("Home tea Alice") })
        assertEquals(2, applyMemoryFile(saved, memoryDocument(other)).facts.size)
        assertTrue(runCatching { mine.replaceFact(mine.facts.last().id, "I prefer tea", "Home", "") }.isFailure)
    }


    @Test fun expirationAndProvenanceSurviveBothFormats() {
        val now = 1_700_000_000_000L
        val deadline = memoryDeadline(7, now)
        val saved = Workspace(useSummary = true).withFact("Likes fresh berries", source = MemorySource.CHAT, now = now, expiresAt = deadline)
        val item = saved.facts.single()
        assertEquals(MemorySource.CHAT, item.source)
        assertEquals(listOf(item), saved.memoryForPrompt(false, "", "berry", deadline - 1))
        assertTrue(saved.memoryForPrompt(false, "", "berry", deadline).isEmpty())
        assertTrue(saved.pinFact(item.id, true).briefMemoryLines().isEmpty())
        assertEquals(saved, Workspace.decode(saved.encode()))
        assertEquals(saved.facts, applyMemoryFile(Workspace(), memoryDocument(saved)).facts)
        assertEquals(deadline, saved.replaceFact(item.id, "Likes blueberries", "", "").facts.single().expiresAt)
        val old = JSONObject(saved.encode()).put("version", 10)
        val row = old.getJSONArray("facts").getJSONArray(0)
        while (row.length() > 6) row.remove(row.length() - 1)
        assertEquals(MemorySource.LEGACY, Workspace.decode(old.toString()).facts.single().source)
        assertEquals(0L, Workspace.decode(old.toString()).facts.single().expiresAt)
        val legacyFile = JSONObject(memoryDocument(saved)).put("version", 1).put("facts", old.getJSONArray("facts"))
        assertEquals(MemorySource.LEGACY, applyMemoryFile(Workspace(), legacyFile.toString()).facts.single().source)
    }

    @Test fun overlappingImportsNeverSilentlyTruncate() {
        val full = (1..80).fold(Workspace()) { state, i -> state.withFact("Fact $i") }
        val incoming = Workspace().withFact("A new distinct fact")
        assertTrue(runCatching { applyMemoryFile(full, memoryDocument(incoming)) }.isFailure)
        assertEquals(full, applyMemoryFile(full, memoryDocument(full)))
    }

    @Test fun unrelatedMemoryIsNotInjectedAndAccentFoldedTermsMatch() {
        val saved = Workspace(useSummary = true).withFact("I prefer café drinks")
            .withFact("My bicycle is red").withFact("Keep this pinned")
        val pinned = saved.pinFact(saved.facts.last().id, true)
        assertEquals(listOf("Keep this pinned", "I prefer café drinks"), pinned.memoryForPrompt(false, "", "Recommend a cafe").map { it.text })
        assertEquals(listOf("Keep this pinned"), pinned.memoryForPrompt(false, "", "Explain calculus").map { it.text })
        assertTrue(saved.facts.first().matchesMemorySearch("CAFE"))
        assertTrue(pinned.memoryForPrompt(true, "", "cafe").isEmpty())
    }

    @Test fun simpleConflictsDoNotAffectOtherScopesOrSilentlyDeleteData() {
        val initial = Workspace(useSummary = true).withFact("I live in Austin")
            .withFact("I live in Seattle")
            .withFact("I live in Boston", project = "Travel")
            .withFact("I live in Austin, Texas", persona = "Other")
        val pinned = initial.pinFact(initial.facts.first().id, true)
        val old = pinned.facts[0]
        val newer = pinned.facts[1]
        assertEquals(listOf(old), pinned.memoryConflicts(newer))
        assertTrue(pinned.memoryForPrompt(false, "", "Where do I live?").isEmpty())
        assertTrue(pinned.briefMemoryLines().isEmpty())
        assertTrue(runCatching { pinned.resolveMemoryConflict(newer.id, emptySet()) }.isFailure)
        val reviewed = pinned.resolveMemoryConflict(newer.id, setOf(old.id))
        assertEquals(pinned.facts.size, reviewed.facts.size)
        assertFalse(reviewed.facts[0].enabled)
        assertTrue(reviewed.facts.drop(1).all { it.enabled })
        assertEquals(listOf(newer), reviewed.memoryForPrompt(false, "", "Where do I live?"))
        assertEquals(reviewed, Workspace.decode(reviewed.encode()))
    }

    @Test fun conflictDetectionIsConservativeAndIgnoresInactiveFacts() {
        val saved = Workspace(useSummary = true).withFact("I like green tea")
            .withFact("I do not like green tea")
            .withFact("I like hot tea")
            .withFact("I live in Austin")
            .withFact("I live in Austin, Texas")
            .withFact("I live in Boston when I work")
        assertEquals(listOf(saved.facts[1]), saved.memoryConflicts(saved.facts[0]))
        assertTrue(saved.facts.drop(2).all { saved.memoryConflicts(it).isEmpty() })
        val inactive = saved.factEnabled(saved.facts[1].id, false)
        assertTrue(inactive.memoryConflicts(inactive.facts[0]).isEmpty())
        assertTrue(inactive.memoryForPrompt(false, "", "green tea").contains(inactive.facts[0]))
    }

    @Test fun expiredFactsCanBeRemovedWithoutTouchingOtherMemory() {
        val now = 100L
        val saved = Workspace(useSummary = true).withFact("I like green tea", now = 1, expiresAt = now)
        val other = saved.withFact("I like coffee").copy(summary = "Keep me")
        assertEquals(other.copy(facts = listOf(other.facts.last())), other.removeExpiredMemory(now))
        assertFalse(saved.removeExpiredMemory(now).useSummary)
        assertEquals(saved, saved.removeExpiredMemory(now - 1))
        assertTrue(saved.copy(summary = "Keep me").removeExpiredMemory(now).useSummary)
    }

}
