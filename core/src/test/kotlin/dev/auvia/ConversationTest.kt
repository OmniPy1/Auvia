package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class ConversationTest {
    private val a = Turn("First", "Private A", "device")
    private val b = Turn("Next", "Recent", "device")
    private val chat = Conversation(turns = listOf(a,b), folder = "Travel", draft = "Final")

    @Test fun contextIsExplicitAndBounded() {
        assertEquals("Final", contextWindow(chat, useHistory = false).prompt)
        val window = contextWindow(chat, "concise")
        assertEquals(2, window.count)
        assertTrue(window.prompt.startsWith("Response style:\nconcise"))
        assertTrue(window.prompt.endsWith("Final"))
        assertTrue(window.prompt.indexOf(a.answer) < window.prompt.indexOf(b.answer))
        assertFalse(contextWindow(chat.copy(draft = "x".repeat(12000))).prompt.contains("Private"))
        assertTrue(runCatching { contextWindow(chat.copy(draft = "x".repeat(12000)), "style") }.isFailure)
    }
    @Test fun neverSkipsTheMostRecentOversizedTurn() {
        val huge = chat.copy(turns = listOf(a, b.copy(answer = "x".repeat(12001))))
        assertEquals(0, contextWindow(huge).count)
        assertEquals(2, contextWindow(huge).omitted)
    }
    @Test fun forksDoNotRewriteTheOriginal() {
        val branch = chat.branch(1, true)
        assertEquals(listOf(a), branch.turns)
        assertEquals(b.question, branch.draft)
        assertNotEquals(chat.id, branch.id)
        assertEquals("Travel", branch.folder)
        assertEquals(2, chat.turns.size)
        assertEquals(2, chat.branch(1,false).turns.size)
        assertFalse(branch.transcript().contains(b.answer))
    }
    @Test fun updatesAreScopedById() {
        val other = Conversation(title = "Two")
        val result = listOf(chat, other).upsert(chat.copy(pinned = true))
        assertEquals(2, result.size)
        assertTrue(result.first().pinned)
        assertTrue(result.first().matches("PRIVATE"))
        assertFalse(result.last().matches("PRIVATE"))
        assertFalse(contextWindow(other.copy(draft="Ask")).prompt.contains("Private"))
    }
}
