package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class SelectedLiveTest {
    @Test fun selectedProviderStaysBoundToItsOwnEndpoint() {
        for (route in Route.entries.filter { it != Route.DEVICE }) {
            val host = route.fixedOrigin.ifBlank { "https://example.org" }
            val target = LiveTarget(route, host, "selected-model")
            assertFalse(target.native)
            assertTrue(route.name, target.ready(true, true, false, false))
            assertFalse(target.ready(true, true, true, false))
            if (route.direct) {
                assertFalse(target.ready(false, true, false, false))
                assertFalse(target.ready(true, true, false, true))
            }
            if (route == Route.WEBUI) assertFalse(target.ready(true, false, false, false))
        }
    }
    @Test fun nativeSocketRequiresExplicitLiveModelAndExactOrigin() {
        val selected = LiveTarget(Route.GEMINI, Route.GEMINI.fixedOrigin, LiveWire.model)
        assertTrue(selected.native)
        assertFalse(selected.copy(route = Route.OPENAI).native)
        assertFalse(selected.copy(host = "https://example.org").native)
        assertFalse(selected.copy(model = "different").native)
    }
    @Test fun deviceDoesNotNeedOnlineAccess() {
        val target = LiveTarget(Route.DEVICE, "", "local")
        assertTrue(target.ready(false, false, true, true))
        assertFalse(target.native)
    }
    @Test fun turnContextIsBoundedAndQuestionIsPreserved() {
        val s = liveTurnPrompt("Read the total", "abc".repeat(2000), "x".repeat(6000))
        assertTrue(s.length < 3500)
        assertTrue(s.endsWith("Read the total"))
        assertFalse(liveTurnPrompt("hello", null, "").contains("Previous exchange"))
    }
    @Test fun automaticRoutingExcludesUnapprovedHostsAndGemini() {
        val current = LiveTarget(Route.OPENAI, Route.OPENAI.fixedOrigin, "gpt-4.1")
        val blocked = listOf(current.copy(host = "https://example.org"),
            LiveTarget(Route.CUSTOM, "https://example.org", "fast"),
            LiveTarget(Route.GEMINI, Route.GEMINI.fixedOrigin, LiveWire.model),
            current.copy(model = "text-embedding-3-small"))
        assertNull(pickLiveTarget(blocked, current, true, ""))
        assertEquals(current, pickLiveTarget(blocked + current, current, false, ""))
    }

    @Test fun automaticRoutingUsesOnlyAvailableChoicesAndTaskHints() {
        val general = LiveTarget(Route.OPENAI, Route.OPENAI.fixedOrigin, "gpt-4.1")
        val coding = LiveTarget(Route.MISTRAL, Route.MISTRAL.fixedOrigin, "codestral")
        val fast = LiveTarget(Route.GROQ, Route.GROQ.fixedOrigin, "instant")
        val choices = listOf(general, coding, fast)
        assertEquals(general, pickLiveTarget(choices, coding, true, ""))
        assertEquals(coding, pickLiveTarget(choices, general, false, "debug kotlin"))
        assertEquals(fast, pickLiveTarget(choices, general, false, "hello"))
    }
}
