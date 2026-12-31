package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class PolicyTest {
    private val req = Request(Route.OLLAMA, "https://example.org:11434", "test:1", "Hello")
    @Test fun exactConsent() {
        assertTrue(req.authorized(false, req))
        assertFalse(req.authorized(true, req))
        assertFalse(req.authorized(false, null))
        assertFalse(req.copy(prompt = "Changed").authorized(false, req))
        assertFalse(req.copy(model = "other").authorized(false, req))
        assertFalse(req.copy(origin = "https://other.example").authorized(false, req))
    }
    @Test fun effortIsPartOfExactConsent() {
        val selected = Request(Route.OPENAI, "https://api.openai.com", "gpt-5", "Hello",
            reasoning = ReasoningLevel.DEEP)
        assertEquals("high", selected.nativeEffort)
        assertFalse(selected.copy(reasoning = ReasoningLevel.QUICK).authorized(false, selected))
        assertNull(selected.copy(model = "gpt-4o").nativeEffort)
        assertNull(selected.copy(route = Route.CUSTOM).nativeEffort)
        assertNull(selected.copy(reasoning = ReasoningLevel.DEFAULT).nativeEffort)
        assertEquals("Existing style", responseDepthStyle("Existing style", ReasoningLevel.DEEP, Route.OPENAI, "gpt-5"))
        assertTrue(responseDepthStyle("Existing style", ReasoningLevel.DEEP, Route.DEVICE, "Gemini Nano").contains("Check assumptions"))
        assertEquals("Existing style", responseDepthStyle("Existing style", ReasoningLevel.DEFAULT, Route.DEVICE, "Gemini Nano"))
    }
    @Test fun modelSpecificEffortChoicesRejectUnsupportedValues() {
        assertTrue(ReasoningLevel.EXTRA in reasoningLevels(Route.OPENAI, "gpt-6.3-astra"))
        assertFalse(ReasoningLevel.EXTRA in reasoningLevels(Route.OPENAI, "gpt-6.2-sol"))
        assertFalse(ReasoningLevel.INSTANT in reasoningLevels(Route.OPENAI, "gpt-6.2-sol"))
        assertTrue(ReasoningLevel.INSTANT in reasoningLevels(Route.OPENAI, "gpt-5.4"))
        assertTrue(ReasoningLevel.MINIMAL in reasoningLevels(Route.OPENAI, "gpt-5"))
        assertFalse(ReasoningLevel.EXTRA in reasoningLevels(Route.DEVICE, "Gemini Nano"))
        val extra = Request(Route.OPENAI, "https://api.openai.com", "gpt-6.3-astra", "Hello",
            reasoning = ReasoningLevel.EXTRA)
        assertEquals("xhigh", extra.nativeEffort)
        assertTrue(extra.authorized(false, extra))
        val incompatible = extra.copy(model = "gpt-6.2-sol")
        assertNull(incompatible.nativeEffort)
        assertFalse(incompatible.authorized(false, incompatible))
        assertEquals("Medium", reasoningLabel(ReasoningLevel.BALANCED, true))
    }
    @Test fun endpoints() {
        listOf("http://example.com", "https://user@example.org", "https://example.org/a",
            "https://a.test?token=1", "file:///tmp", "https://host:70000", "https://host#secret"
        ).forEach { assertFalse(it, validOrigin(it)) }
    }
    @Test fun localOnly() {
        assertTrue(req.copy(route = Route.DEVICE).authorized(true, null))
        assertFalse(req.copy(prompt = " ").authorized(false, req))
        assertEquals(12001, safePrompt("x".repeat(14000)).length)
    }
}
