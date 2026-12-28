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
    }
}
