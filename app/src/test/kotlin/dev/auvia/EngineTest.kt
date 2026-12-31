package dev.auvia

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class EngineTest {
    private val first = """{"done":false,"message":{"role":"assistant","content":"Hi ","thinking":"hidden"}}"""
    private val last = """{"done":true,"done_reason":"stop","message":{"role":"assistant","content":"there!"}}"""

    @Test fun reasoningPayloadIsCapabilityGated() {
        val req = Request(Route.OPENAI, "https://api.openai.com", "gpt-5", "Hello",
            reasoning = ReasoningLevel.DEEP)
        assertEquals("high", chatPayload(req).getString("reasoning_effort"))
        assertFalse(chatPayload(req.copy(model = "gpt-4o")).has("reasoning_effort"))
        assertFalse(chatPayload(req.copy(route = Route.CUSTOM)).has("reasoning_effort"))
        assertFalse(chatPayload(req.copy(reasoning = ReasoningLevel.DEFAULT)).has("reasoning_effort"))
        assertEquals("xhigh", chatPayload(req.copy(model = "gpt-6.3-astra", reasoning = ReasoningLevel.EXTRA))
            .getString("reasoning_effort"))
        assertFalse(chatPayload(req.copy(model = "gpt-6.2-sol", reasoning = ReasoningLevel.EXTRA)).has("reasoning_effort"))
        assertEquals("none", chatPayload(req.copy(model = "gpt-5.4", reasoning = ReasoningLevel.INSTANT))
            .getString("reasoning_effort"))
        val groq = chatPayload(req.copy(route = Route.GROQ, model = "openai/gpt-oss-20b"))
        assertEquals("high", groq.getString("reasoning_effort"))
        assertFalse(groq.getBoolean("include_reasoning"))
        val claude = chatPayload(req.copy(route = Route.ANTHROPIC, model = "claude-sonnet-4-6"))
        assertFalse(claude.has("reasoning_effort"))
        assertEquals("high", claude.getJSONObject("output_config").getString("effort"))
        assertEquals("adaptive", claude.getJSONObject("thinking").getString("type"))
        assertEquals(8192, claude.getInt("max_tokens"))
        assertFalse(chatPayload(req.copy(route = Route.ANTHROPIC, model = "claude-3-haiku")).has("thinking"))
    }
    @Test fun acceptsCompleteMessage() {
        assertEquals("Welcome", parseReply("""{"done":true,"message":{"role":"assistant","content":"Welcome"}}"""))
    }

    @Test fun rejectsPartialAndMalformed() {
        listOf("{}", """{"done":false}""",
            """{"done":true,"message":{"role":"user","content":"Hi"}}""",
            """{"done":"true","message":{"role":"assistant","content":"Hi"}}""",
            """{"done":true,"message":{"role":"assistant","content":4}}""",
            """{"done":true,"message":{"role":"assistant","content":"Hi","tool_calls":[{}]}}""",
            last.replace("stop", "length")
        ).forEach { assertTrue(runCatching { parseReply(it) }.isFailure) }
    }

    @Test fun handlesCrlfAndFinalLineWithoutDelimiter() = runBlocking {
        val text = StringBuilder()
        readOllama(Buffer().writeUtf8(first + "\r\n\n" + last)) { text.append(it) }
        assertEquals("Hi there!", text.toString())
    }

    @Test fun refusesLostResponsesAndInBandErrors() = runBlocking {
        val error = """{"error":"incomplete"}"""
        listOf(first, first + "\n" + error, last + "\n" + first,
            first + "\nnot-json\n" + last, "x".repeat(524289), "\n".repeat(10)
        ).forEach { raw ->
            assertTrue(runCatching { readOllama(Buffer().writeUtf8(raw)) {} }.isFailure)
        }
    }

    @Test fun cancellationSuppressesFurtherPieces() = runBlocking {
        val received = mutableListOf<String>()
        val worker = launch(start = CoroutineStart.UNDISPATCHED) {
            readOllama(Buffer().writeUtf8(first + "\n" + last)) {
                received += it
                cancel()
            }
        }
        worker.join()
        assertTrue(worker.isCancelled)
        assertEquals(listOf("Hi "), received)
    }

    @Test fun publishesAtControlledIntervalsWithoutLosingTail() {
        var ms = 100L
        val out = EngineOutput { ms }
        ms += 12
        assertNull(out.append(""))
        assertEquals("Hi", out.append("Hi"))
        ms += 4
        assertNull(out.append(" "))
        ms += 46
        assertEquals("Hi there", out.append("there"))
        assertFalse(out.hasUnpublishedText)
        ms += 5
        assertNull(out.append("!"))
        assertTrue(out.hasUnpublishedText)
        assertEquals("Hi there!", out.finish())
        assertEquals(EngineTiming(12, 67), out.timing())
    }

    @Test fun boundedResponses() {
        val output = EngineOutput()
        assertTrue(runCatching { output.finish() }.isFailure)
        output.append("a".repeat(64000))
        assertTrue(runCatching { output.append("b") }.isFailure)
    }

    @Test fun catalogsMustBeBoundedAndNamesUsable() {
        val catalog = """{"models":[{"name":"q:1"},{"model":"a/b:2"},{"name":"q:1"},{"name":"bad name"},{"name":1}]}"""
        assertEquals(listOf("a/b:2", "q:1"), modelNames(catalog))
        assertEquals(emptyList<String>(), modelNames("""{"models":[]}"""))
        assertTrue(runCatching { modelNames("""{"models":[],"error":"no"}""") }.isFailure)
        assertTrue(runCatching { modelNames("""{"models": [${List(1025) { "{}" }.joinToString()}]}""") }.isFailure)
    }

    @Test fun onlyExplicitHttpsOriginsCanReceiveRequests() {
        assertEquals("https://example.org:8080/api/tags", endpoint("https://example.org:8080", "tags").toString())
        assertEquals("https://example.org/api/chat", endpoint("https://example.org:443", "chat").toString())
        listOf("http://example.org", "https://person@example.org", "https://example.org?",
            "https://example.org/path", "https://example.org:", "https://example.org#secret"
        ).forEach { assertTrue(runCatching { endpoint(it, "tags") }.isFailure) }
        assertTrue(runCatching { endpoint("https://example.org", "tools") }.isFailure)
    }
}
