package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class BackgroundSkillsTest {
    private val chat = Conversation(id = "one", draft = "  test text  ")
    private val skill = SkillRecipe("clean", 1, listOf(DraftStep.TRIM))
    private val state = Workspace(chats = listOf(chat), recipes = listOf(skill))
    private val ticket = SkillTicket("nonce", chat.id, skillBinding("nonce", chat.id, skill, chat.draft))

    @Test fun checksWithoutMutatingTheStoredDraft() {
        val result = requireNotNull(ticket.evaluate(state))
        val receipt = ticket.receipt(result)
        assertEquals("test text", result.after)
        assertEquals("  test text  ", state.chats.single().draft)
        assertEquals(result, ticket.verify(state, chat.id, receipt))
        assertNull(ticket.verify(state, "different", receipt))
        assertNull(ticket.verify(state, chat.id, "wrong"))
    }

    @Test fun invalidatesEditsDeletionAndChangedSteps() {
        assertNull(ticket.evaluate(state.copy(chats = emptyList())))
        assertNull(ticket.evaluate(state.copy(chats = listOf(chat.copy(draft = "x")))))
        assertNull(ticket.evaluate(state.copy(recipes = listOf(skill.copy(revision = 2)))))
        assertNull(ticket.evaluate(state.copy(recipes = listOf(skill.copy(steps = listOf(DraftStep.UPPER))))))
        assertNull(ticket.evaluate(state.copy(recipes = emptyList())))
        assertNull(ticket.copy(nonce = "another").evaluate(state))
    }
}
