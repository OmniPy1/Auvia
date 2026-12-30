package dev.auvia

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProjectKnowledgeTest {
    private val alpha = Conversation(folder = "Alpha")
    private val beta = Conversation(folder = "Beta")
    private val base = Workspace(chats = listOf(alpha, beta), active = alpha.id)

    private fun demo(project: String, text: String): ProjectKnowledgeItem = requireNotNull(
        fileKnowledge(project, "Manual.txt", listOf(DocumentExcerpt("Page 1", text)), 5L)).single()

    @Test fun retrievalAndReviewedDraftAreStrictlyProjectScoped() {
        val one = demo("Alpha", "The blue antenna has a replacement filter.")
        val two = demo("Beta", "The private antenna password is SECRET.")
        val workspace = requireNotNull(base.addProjectKnowledge(listOf(one, two)))
        assertEquals(listOf(one), workspace.knowledgeMatches("Alpha", "antenna"))
        assertEquals(listOf(two), workspace.knowledgeMatches("Beta", "antenna"))
        assertTrue(workspace.knowledgeMatches("", "antenna").isEmpty())
        val draft = requireNotNull(workspace.knowledgeDraft("Alpha", "Which filter?", setOf(one.id)))
        assertTrue(draft.contains("Manual.txt · Page 1"))
        assertTrue(draft.contains(one.text))
        assertFalse(draft.contains("SECRET"))
        assertNull(workspace.knowledgeDraft("Alpha", "Which filter?", setOf(one.id, two.id)))
        assertFalse(workspace.contextStyle(false, "Alpha", "antenna").contains(one.text))
    }

    @Test fun selectedFileExcerptsAreImmutableDeduplicatedAndBounded() {
        val row = demo("Alpha", "A fact")
        val saved = requireNotNull(base.addProjectKnowledge(listOf(row, row.copy(id = "aaaaaaaa"))))
        assertEquals(listOf(row), saved.projectKnowledge)
        assertNull(row.editWork("Changed"))
        assertNull(base.addProjectKnowledge(listOf(demo("Missing", "Other"))))
        assertNull(fileKnowledge("Alpha", "file", listOf(DocumentExcerpt("Page", "x".repeat(KNOWLEDGE_TEXT_LIMIT + 1)))))
        assertNull(base.addProjectKnowledge((0..KNOWLEDGE_PROJECT_LIMIT).map { demo("Alpha", "Fact $it") }))
    }

    @Test fun workVersionsSupportUndoRedoAndRejectStaleEdits() {
        val saved = requireNotNull(base.newProjectWork("Alpha", "Plan", "First"))
        val item = saved.projectKnowledge.single()
        val second = requireNotNull(item.editWork("Second"))
        val updated = requireNotNull(saved.replaceKnowledge(item, second))
        assertEquals(listOf("First"), second.history.past)
        val undone = requireNotNull(second.stepWork(false))
        assertEquals("First", undone.text)
        assertEquals("Second", undone.stepWork(true)?.text)
        assertNull(updated.replaceKnowledge(item, item.editWork("Stale")))
        assertTrue(requireNotNull(undone.editWork("New")).history.future.isEmpty())
        var row = second
        repeat(10) { row = requireNotNull(row.editWork("Version $it")) }
        assertEquals(KNOWLEDGE_REVISIONS, row.history.past.size)
    }

    @Test fun savedKnowledgeRetainsAProjectWithoutChatsAndRenamesWithIt() {
        val one = demo("Alpha", "Saved passage")
        val two = demo("Beta", "Other passage")
        val saved = requireNotNull(base.addProjectKnowledge(listOf(one, two))).copy(chats = listOf(beta))
        assertTrue("Alpha" in saved.knowledgeProjectNames())
        val renamed = requireNotNull(renameProject(saved, "Alpha", "New name"))
        assertEquals(one.copy(project = "New name"), renamed.projectKnowledge.first())
        assertEquals(two, renamed.projectKnowledge.last())
        assertNull(renameProject(saved, "Alpha", "beta"))
    }

    @Test fun encryptedWorkspaceRoundTripAndLegacyMigrationKeepRecords() {
        val saved = requireNotNull(base.addProjectKnowledge(listOf(demo("Alpha", "Stored passage"))))
        assertEquals(saved, Workspace.decode(saved.encode()))
        val old = JSONObject(saved.encode()).put("version", 12).apply { remove("projectKnowledge") }
        assertTrue(Workspace.decode(old.toString()).projectKnowledge.isEmpty())
    }

    @Test fun encryptedBackupMakesOlderWorkVersionsExplicitAndPreservesCurrentText() {
        val saved = requireNotNull(base.newProjectWork("Alpha", "Plan", "First"))
        val item = saved.projectKnowledge.single()
        val state = requireNotNull(saved.replaceKnowledge(item, item.editWork("Second")))
        val transfer = Transfer(emptyList(), listOf("Ordinary note"))
        assertTrue(state.toPack(transfer).projectKnowledge.single().history.past.isEmpty())
        val pack = state.toPack(transfer, includeProjectHistory = true)
        val pass = "a long sample passphrase".toCharArray()
        val bytes = PackBackup.seal(pack, pass)
        val reopened = PackBackup.open(bytes.inputStream(), pass)
        assertEquals(pack.projectKnowledge, reopened.projectKnowledge)
        assertEquals(transfer.notes, reopened.transfer.notes)
        assertEquals(listOf(NoteRevisions()), reopened.addTo(Workspace()).noteHistoryRows())
        assertEquals(pack.projectKnowledge, reopened.addTo(Workspace()).projectKnowledge)
        assertTrue(reopened.selectedCopy(transfer, true).projectKnowledge.single().history.past.isEmpty())
        assertTrue(reopened.selectedCopy(transfer, false).projectKnowledge.isEmpty())
    }

    @Test fun restoredResearchEvidenceIsInspectableWithoutRestoringARoute() {
        val retrieved = GroundingSource("https://example.org/a", "Report", "Excerpt")
        val turn = Turn("Research", researchAnswer("Finding[1].", listOf(retrieved)), "Imported copy")
        val restored = Transfer(listOf(Conversation(turns = listOf(turn))), emptyList()).addTo(Workspace())
            .chats.single().turns.single()
        assertEquals(WEB_LABEL + RESEARCH_LABEL + "Imported copy", restored.via)
        assertEquals(listOf(retrieved), restored.researchEvidence())
        assertEquals("Imported copy", importedTurnLabel("Ordinary answer"))
    }
}
