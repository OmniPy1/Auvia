package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class WorkflowTest {
    private val clean = SkillRecipe("Clean", 1, listOf(DraftStep.TRIM, DraftStep.UNIQUE))
    private val list = SkillRecipe("List", 2, listOf(DraftStep.BULLETS))
    private val steps = listOf(clean, list)
    private val plan = Workflow("Checklist", steps)
    private val chat = Conversation(draft = " A\nA\n B ")

    @Test fun applyAndUndoBindToDraftAndSkills() {
        val review = plan.preview(chat.id, chat.draft, steps)
        assertEquals(listOf("A\nB", "• A\n• B"), review.results)
        assertTrue(review.canApply(chat, plan, steps))
        assertFalse(review.canApply(chat.copy(id = "other"), plan, steps))
        assertFalse(review.canApply(chat.copy(draft = "new"), plan, steps))
        assertFalse(review.canApply(chat, plan.copy(name = "new"), steps))
        assertFalse(review.canApply(chat, plan, listOf(clean.copy(revision = 3), list)))
        assertTrue(review.canUndo(chat.copy(draft = review.after)))
        assertFalse(review.canUndo(chat))
    }

    @Test fun transferAndReplacement() {
        assertEquals(plan, Workflow.parse(plan.encode().toString()))
        val book = WorkflowBook().store(plan).store(plan.copy(name = "CHECKLIST"))
        assertEquals(1, book.items.size)
        assertEquals(book, WorkflowBook.decode(book.encode()))
        assertEquals("CHECKLIST", book.find("checklist")?.name)
    }

    @Test fun rejectUnknownInputsAndOverflows() {
        assertTrue(runCatching { Workflow.parse(plan.encode().put("url", "unknown").toString()) }.isFailure)
        assertTrue(runCatching { Workflow.parse(plan.encode().toString() + " {}") }.isFailure)
        assertTrue(runCatching { plan.preview(chat.id, chat.draft, listOf(list)) }.isFailure)
        assertTrue(runCatching { plan.preview(chat.id, "x".repeat(12000), steps) }.isFailure)
        assertTrue(runCatching { Workflow("Max", List(7) { clean }) }.isFailure)
    }
}
