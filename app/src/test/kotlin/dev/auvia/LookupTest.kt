package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class LookupTest {
    @Test fun neverSubmitOtherVendorsKeysForVerification() {
        assertFalse(validRouterKey("sk-" + "a".repeat(48)))
        assertFalse(validRouterKey("sk-or-v1-" + "a".repeat(30) + "\n"))
        assertTrue(validRouterKey("sk-or-v1-" + "a".repeat(64)))
    }

    @Test fun searchIntent() {
        assertTrue(isWebLookup("Search the web for next week's games"))
        assertTrue(isWebLookup("What's the latest news?"))
        assertFalse(isWebLookup("Can you summarize this article?"))
        assertFalse(isWebLookup("Explain how search engines work"))
        assertEquals("the weather in Austin", toolInput("search the weather in Austin"))
        assertEquals("wikipedia Ada Lovelace", toolInput("search wikipedia Ada Lovelace"))
        assertTrue(sameAsk("What's the weather?", "What's the weather"))
        assertTrue(sameAsk("search the weather in Austin", "the weather in Austin"))
        assertFalse(sameAsk("Write a haiku", "the weather in Austin"))
        assertNotNull(weatherQuery(toolInput("search the weather in Austin")))
        val now = java.time.ZonedDateTime.of(2026, 12, 28, 15, 0, 0, 0, java.time.ZoneId.of("America/Chicago"))
        val reminder = reminderDraft("remind me in 15 minutes to stretch", now)
        assertEquals("stretch", reminder?.text)
        assertEquals(now.plusMinutes(15).toInstant().toEpochMilli(), reminder?.at)
        assertEquals("a red bicycle", imagePrompt("draw a picture of a red bicycle"))
        assertEquals(PhoneAction.EVENT, phoneCommand("add to my calendar dentist tomorrow at 3pm")?.action)
    }
}
