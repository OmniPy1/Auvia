package dev.auvia

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DockPrefsTest {
    @Test fun everyDestinationIsReachableWithAnyDock() {
        val sections = Section.entries.flatMap { it.places.toList() }
        assertEquals(Place.entries.size - 1, sections.size)
        assertEquals(Place.entries.toSet() - Place.STUDIO, sections.toSet())
        assertEquals(Mark.entries.size, Mark.entries.map { it.title }.distinct().size)
    }
    @Test fun validatesCountBoundsDuplicatesAndMalformedRecords() {
        val keys = Place.entries.map { Shortcut(it) }
        for (i in 2..6) {
            val dock = DockPrefs(keys.take(i), labels = false, iconSize = 32, margin = 8, gap = 20, fieldRadius = 16)
            assertEquals(dock, DockPrefs.decode(dock.encode()))
        }
        for (candidate in listOf(keys.take(1),keys.take(7),listOf(keys.first(),keys.first()))) {
            assertTrue(runCatching { DockPrefs(tabs = candidate) }.isFailure)
        }
        assertEquals(DockPrefs(), DockPrefs.decode(DockPrefs().encode().put("margin", -1)))
        assertEquals(DockPrefs(), DockPrefs.decode(JSONObject()))
    }
    @Test fun changingThemeKeepsCustomOrderIconsAndDrafts() {
        val custom = DockPrefs().move(1,0).edit(0, Shortcut(Place.NOTES, Mark.HEART))
        assertEquals(Place.CHAT, custom.tabs[1].place)
        val chat = Conversation(draft = "unsent")
        val w = Workspace(dock = custom, chats = listOf(chat), active = chat.id)
        for (theme in Finish.entries) {
            val updated = ThemeDraft.current(w).select(theme).applyTo(w)
            val restored = Workspace.decode(updated.encode())
            assertEquals(custom,restored.dock)
            assertEquals(chat,restored.chats.single())
            assertEquals(chat.id,restored.active)
        }
    }
    @Test fun schemaThreeUsersKeepTheirDataAndOriginalTabs() {
        val saved = Workspace(notes = listOf("sample"), agents = listOf(Specialist("Editor","Review")),
            recipes = listOf(SkillRecipe("Trim",1,listOf(DraftStep.TRIM))))
        val old = JSONObject(saved.encode()).put("version",3).apply { remove("dock") }
        assertEquals(saved,Workspace.decode(old.toString()))
        assertEquals(saved, Workspace.decode(saved.encode()))
        // Only unknown future schemas must be rejected as the workspace evolves.
        val future = JSONObject(saved.encode()).let { it.put("version", it.getInt("version") + 1) }
        assertTrue(runCatching { Workspace.decode(future.toString()) }.isFailure)
    }
}
