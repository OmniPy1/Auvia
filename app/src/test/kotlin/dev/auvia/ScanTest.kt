package dev.auvia

import org.junit.Test
import org.junit.Assert.*

class ScanTest {
    private val chat = Conversation(draft = "Read this")
    private val ticket = ScanTarget(chat.id, chat.draft)
    @Test fun insertOnlyIntoExactUnchangedDraft() {
        assertEquals("Read this\n\nInvoice", ticket.combine(chat, " Invoice "))
        assertNull(ticket.combine(chat.copy(id = "other"),"one"))
        assertNull(ticket.combine(chat.copy(draft = "edited"),"two"))
        assertEquals("Read this", chat.draft)
    }
    @Test fun rejectOversizeBlankAndBinaryInput() {
        assertNull(ticket.combine(chat, "x".repeat(12000)))
        assertNull(ticket.combine(chat, "    "))
        assertNull(ticket.combine(chat, "\u0000"))
    }
}
