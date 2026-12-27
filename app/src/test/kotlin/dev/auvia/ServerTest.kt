package dev.auvia

import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ServerTest {
    private val first = """data: {"choices":[{"index":0,"delta":{"role":"assistant","content":"Hello"},"finish_reason":null}]}"""
    private val end = """data: {"choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}"""
    private val done = "data: [DONE]"
    private fun reply(vararg lines: String): String = runBlocking {
        val out = StringBuilder()
        readCompletions(Buffer().writeUtf8(lines.joinToString("\r\n\r\n") + "\r\n\r\n")) { out.append(it) }
        out.toString()
    }
    @Test fun streamsCompleteAnswersAndRejectsToolOrPartialOutput() {
        assertEquals("Hello",reply(": ping", first,end,done))
        assertTrue(runCatching { reply(first,done) }.isFailure)
        assertTrue(runCatching { reply(first,end) }.isFailure)
        assertTrue(runCatching { reply(first,end.replace("stop","length"),done) }.isFailure)
        assertTrue(runCatching { reply(first.replace("content","tool_calls"),end,done) }.isFailure)
        assertTrue(runCatching { reply(first,end,done,first) }.isFailure)
    }
    @Test fun protocolAndApprovalAreBoundTogether() {
        val req = Request(Route.LLAMA, "https://example.com", "one", "question")
        assertTrue(req.authorized(false,req))
        assertFalse(req.authorized(true,req))
        assertFalse(req.authorized(false,req.copy(route = Route.OLLAMA)))
        assertEquals("/v1/chat/completions", endpoint(req.origin, "chat",req.route).encodedPath)
        assertEquals("/v1/models",endpoint(req.origin,"tags",req.route).encodedPath)
        assertEquals(listOf("one"),modelNames("""{"data":[{"id":"one"},{"id":"bad model"}]}""",req.route))
    }
    @Test fun migrateOldInstallationsWithoutChangingTheirRoute() {
        val old = Workspace(origin="https://example.com", localOnly=false, model="one")
        val v5 = JSONObject(old.encode()).put("version",5).apply { remove("provider") }
        assertEquals(old, Workspace.decode(v5.toString()))
        val updated = old.copy(provider = Route.LLAMA)
        assertEquals(updated, Workspace.decode(updated.encode()))
    }
    @Test fun onlyKnownDurationsCountTowardMedian() {
        fun turn(ms: Long) = Turn("Question", "Answer", "Device", ms)
        val c = Conversation(folder="Project",draft="draft",turns=listOf(turn(30),turn(0),turn(10)))
        assertEquals(SessionStats(1,1,3,2,20L),sessionStats(listOf(c)))
        assertNull(sessionStats(emptyList()).median)
    }
}
