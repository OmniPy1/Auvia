package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class ProjectHubTest {
    private val one = Conversation(folder = "Alpha", title = "New recipe", draft = "Unsent",
        turns = listOf(Turn("Find water", "In the fridge", "internal service")))
    private val two = Conversation(folder = "Bravo", title = "Fridge", pinned = true)
    private val three = Conversation(folder = "Alpha", draft = "Sensitive words")
    private val four = Conversation(title = "Free")
    private val saved = Workspace(chats = listOf(one, two, three, four), notes = listOf("Buy a fridge"),
        active = one.id, summary = "Private profile")

    @Test fun folderAndGlobalSearchRespectScope() {
        val all = projectSearch(saved, null, " FRIDGE ", ProjectScope.ALL, false)
        assertEquals(listOf(two, one), all.chats)
        assertEquals(saved.notes, all.notes)
        assertEquals(listOf(one), projectSearch(saved, null, "fridge", ProjectScope.MESSAGES, false).chats)
        assertEquals(listOf(two), projectSearch(saved, null, "fridge", ProjectScope.TITLES, false).chats)
        assertEquals(listOf(four), projectSearch(saved, "", "", ProjectScope.ALL, false).chats)
        assertEquals(ProjectHits(listOf(one), emptyList()), projectSearch(saved, "Alpha", "fridge", ProjectScope.ALL, false))
        assertEquals(ProjectHits(listOf(two), emptyList()), projectSearch(saved, null, "", ProjectScope.ALL, true))
        assertEquals(ProjectHits(emptyList(), saved.notes), projectSearch(saved, null, "", ProjectScope.NOTES, false))
        assertTrue(projectSearch(saved, "Alpha", "", ProjectScope.NOTES, false).notes.isEmpty())
    }

    @Test fun renamePreservesIdentityContentAndOtherFolders() {
        val renamed = requireNotNull(renameProject(saved, "Alpha", "Personal"))
        assertEquals(saved.copy(chats = listOf(one.copy(folder = "Personal"), two, three.copy(folder = "Personal"), four)), renamed)
        for (invalid in listOf("Alpha", "bravo", "", "  ", "Bad\nname", "a".repeat(51))) {
            assertNull(renameProject(saved, "Alpha", invalid))
        }
        assertNull(renameProject(saved, "", "Changed"))
        assertNull(renameProject(saved, "missing", "Changed"))
    }

    @Test fun plainTextExportExcludesDraftLabelsAndOtherContexts() {
        val text = projectText(saved.chats, "Alpha", false)
        assertTrue(text.contains("In the fridge"))
        for (privateText in listOf("Unsent", "Sensitive words", "Bravo", "Free", "internal service",
                "Buy a fridge", "Private profile")) assertFalse(text.contains(privateText))
        assertTrue(projectText(saved.chats, "Alpha", true).contains("Sensitive words"))
        assertTrue(runCatching { projectText(saved.chats, "Bravo", false) }.isFailure)
        assertTrue(runCatching { projectText(saved.chats, "", true) }.isFailure)
    }

    @Test fun renameKeepsFactsScopedIncludingLongProjectNames() {
        val source = saved.withFact("Work instructions", project = "Alpha")
            .withFact("Other instructions", project = "Bravo").copy(useSummary = true)
        val name = "Long project name " + "a".repeat(25)
        val renamed = requireNotNull(renameProject(source, "Alpha", name))
        assertEquals(name, renamed.facts.first().project)
        assertEquals(source.facts.first().id, renamed.facts.first().id)
        assertEquals("Bravo", renamed.facts.last().project)
        assertTrue(renamed.contextStyle(false, folder = name).contains("Work instructions"))
        assertFalse(renamed.contextStyle(false, folder = "Bravo").contains("Work instructions"))
        assertEquals(renamed, Workspace.decode(renamed.encode()))
    }

}
