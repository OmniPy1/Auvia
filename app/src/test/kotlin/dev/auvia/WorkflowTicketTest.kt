package dev.auvia

import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class WorkflowTicketTest {
    private val clean = SkillRecipe("Clean", 1, listOf(DraftStep.TRIM, DraftStep.UNIQUE))
    private val bullets = SkillRecipe("List", 2, listOf(DraftStep.BULLETS))
    private val plan = Workflow("Checklist", listOf(clean, bullets))
    private val book = WorkflowBook().store(plan)
    private val chat = Conversation(id = "origin", draft = " a\na\n b ")
    private val state = Workspace(chats = listOf(chat), recipes = plan.stages, active = chat.id)
    private val ticket = WorkflowTicket.create("job", chat, plan)

    @Test fun replayUsesSavedChatAndRequiresActiveChatForReview() {
        val steps = mutableListOf<Int>()
        val result = requireNotNull(ticket.evaluate(state.copy(active = "elsewhere"), book) { steps.add(it) })
        assertEquals(listOf(0, 1), steps)
        assertEquals(listOf("a\nb", "• a\n• b"), result.results)
        assertEquals(" a\na\n b ", state.chats.single().draft)
        val proof = ticket.receipt(result)
        val restored = WorkflowTicket("job", ticket.target, ticket.binding)
        val review = requireNotNull(restored.verify(state, WorkflowBook.decode(book.encode()), chat.id, proof))
        assertEquals(result.results, review.results)
        assertTrue(review.canApply(chat, plan, state.recipes))
        assertNull(restored.verify(state, book, "other", proof))
        assertNull(restored.verify(state, book, chat.id, "wrong"))
        assertNull(restored.copy(nonce = "other").evaluate(state, book))
        val altered = WorkflowReview(plan, chat.id, chat.draft, listOf("different", result.after))
        assertNull(restored.verify(state, book, chat.id, ticket.receipt(altered)))
    }

    @Test fun editsDeletionAndAmbiguousTargetsAreStale() {
        val proof = ticket.receipt(requireNotNull(ticket.evaluate(state, book)))
        for (chats in listOf(emptyList(), listOf(chat, chat), listOf(chat.copy(id = "other")),
            listOf(chat.copy(draft = "a\nb")), listOf(chat.copy(draft = " ")))) {
            assertNull(ticket.verify(state.copy(chats = chats), book, chat.id, proof))
        }
        assertNull(ticket.evaluate(state, WorkflowBook()))
        assertNull(ticket.evaluate(state.copy(recipes = listOf(clean)), book))
        for (replacement in listOf(clean.copy(revision = 2), clean.copy(steps = listOf(DraftStep.UPPER)))) {
            val updated = plan.copy(stages = listOf(replacement, bullets))
            val changed = state.copy(recipes = updated.stages)
            assertNull(ticket.evaluate(changed, book))
            assertNull(ticket.evaluate(changed, book.store(updated)))
        }
        for (changed in listOf(plan.copy(name = "CHECKLIST"), plan.copy(stages = plan.stages.reversed()),
            plan.copy(stages = listOf(clean, clean, bullets)))) {
            assertNull(ticket.evaluate(state, book.store(changed)))
        }
    }

    @Test fun cancellationStopsBeforeTheNextStage() {
        val stopped = runCatching {
            ticket.evaluate(state, book) { if (it == 1) throw CancellationException() }
        }
        assertTrue(stopped.exceptionOrNull() is CancellationException)
        assertEquals(chat, state.chats.single())
    }

    @Test fun expansionFailsWithoutPartialResultAndNoOpCannotApply() {
        val long = chat.copy(draft = "a".repeat(12000))
        val overflow = WorkflowTicket.create("job", long, plan)
        assertTrue(runCatching { overflow.evaluate(state.copy(chats = listOf(long)), book) }.isFailure)
        val trim = Workflow("Trim", listOf(clean))
        val unchanged = WorkflowTicket.create("job", long, trim)
        val result = requireNotNull(unchanged.evaluate(state.copy(chats = listOf(long)), book.store(trim)))
        assertFalse(result.canApply(long, trim, state.recipes))
    }
}
