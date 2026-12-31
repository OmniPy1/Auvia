package dev.auvia

import org.junit.Test
import org.junit.Assert.*

class WorkspaceTest {
    @Test fun reasoningPreferencePersistsAndOldWorkspacesDefault() {
        val selected = Workspace(reasoning = ReasoningLevel.DEEP)
        assertEquals(ReasoningLevel.DEEP, Workspace.decode(selected.encode()).reasoning)
        val old = org.json.JSONObject(selected.encode()).apply { remove("reasoning") }
        assertEquals(ReasoningLevel.DEFAULT, Workspace.decode(old.toString()).reasoning)
        assertEquals(ReasoningLevel.DEFAULT, ReasoningLevel.restore("unexpected"))
    }
    @Test fun unicodeRoundTrip() {
        val c = Conversation(turns = listOf(Turn("🌱","نعم","device",3,2)), draft = "draft", pinned = true, folder = "A")
        val w = Workspace(listOf(c), listOf("line\nbreak"), 3, true, listOf("Done"),
            appearance = Appearance(reduceMotion = true), voice = VoicePrefs(speed=125),
            active = c.id, personas = listOf(Persona("V","Hi","Precise")), chosen = "V",
            localOnly = false, origin = "https://example.org", model = "example")
        assertEquals(w, Workspace.decode(w.encode()))
        assertEquals("Precise", Workspace.decode(w.encode()).persona?.style)
    }
    @Test fun oldQuestionsStayIsolated() {
        val source = """{"version":1,"turns":[["a","x","device"],["b","y","cloud"]],"notes":["A"],"palette":4,"black":true,"events":["old"]}"""
        val migrated = Workspace.decode(source)
        assertTrue(migrated.localOnly)
        assertTrue(migrated.black)
        assertEquals(listOf("A"), migrated.notes)
        assertEquals(2, migrated.chats.size)
        assertEquals(listOf("a","b"), migrated.chats.map { it.turns.single().question })
        assertEquals(migrated, Workspace.decode(migrated.encode()))
    }
    @Test fun secondSchemaMigration() {
        val original = Workspace(notes = listOf("seed"))
        val legacy = org.json.JSONObject(original.encode()).put("version", 2)
        listOf("agents","recipes","synthesize","callLimit").forEach { legacy.remove(it) }
        assertEquals(original, Workspace.decode(legacy.toString()))
        val updated = original.copy(agents = listOf(Specialist("Review","Assess")), callLimit=2, synthesize=false,
            recipes=listOf(SkillRecipe("Clean",1,listOf(DraftStep.TRIM))))
        assertEquals(updated, Workspace.decode(updated.encode()))
    }
    @Test fun futureSchemaIsRejected() {
        assertTrue(runCatching { Workspace.decode("""{"version":7}""") }.isFailure)
    }
}
