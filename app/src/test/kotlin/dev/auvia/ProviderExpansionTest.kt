package dev.auvia

import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class ProviderExpansionTest {
    @Test fun fixedOriginsAndCatalogs() {
        assertEquals("https://api.cohere.com/v2/chat", endpoint(Route.COHERE.fixedOrigin,"chat",Route.COHERE).toString())
        assertEquals("chat", catalogEndpoint(Route.COHERE.fixedOrigin,Route.COHERE).queryParameter("endpoint"))
        assertEquals("/inference/v1/chat/completions", endpoint(Route.FIREWORKS.fixedOrigin,"chat",Route.FIREWORKS).encodedPath)
        assertEquals("/v1/accounts/fireworks/models", catalogEndpoint(Route.FIREWORKS.fixedOrigin,Route.FIREWORKS).encodedPath)
        assertEquals(listOf("command"),modelNames("""{"models":[{"name":"command","endpoints":["chat"],"is_deprecated":false},{"name":"old","endpoints":["chat"],"is_deprecated":true},{"name":"embed","endpoints":["embed"]}]}""",Route.COHERE))
        assertEquals(listOf("accounts/fireworks/models/one"),modelNames("""{"models":[{"name":"accounts/fireworks/models/one"}]}""",Route.FIREWORKS))
        assertEquals(listOf("perplexity/hydra"),modelNames("""{"data":[{"id":"perplexity/hydra"},{"id":"openai/test"}]}""",Route.PERPLEXITY))
        assertEquals(listOf("qwen"),modelNames("""{"data":[{"id":"qwen"}]}""",Route.CEREBRAS))
    }

    @Test fun perProviderPayloadAndConsent() {
        val req = Request(Route.PERPLEXITY,Route.PERPLEXITY.fixedOrigin,"perplexity/hydra","Hello")
        assertTrue(req.authorized(false,req))
        val crossVendor = req.copy(model="openai/test")
        assertFalse(crossVendor.authorized(false,crossVendor))
        val body = chatPayload(req)
        assertEquals("Hello",body.getString("input"))
        assertFalse(body.getBoolean("store"))
        assertFalse(body.has("messages"))
        assertEquals(2048,body.getInt("max_output_tokens"))
        for (route in listOf(Route.COHERE,Route.FIREWORKS,Route.CEREBRAS)) {
            val other = Request(route,route.fixedOrigin,"model","Hello")
            val payload = chatPayload(other)
            assertEquals("Hello",payload.getJSONArray("messages").getJSONObject(0).getString("content"))
            assertEquals(2048,payload.getInt("max_tokens"))
        }
        assertFalse(Route.COHERE.photoRequestSupported)
        assertFalse(Route.PERPLEXITY.photoRequestSupported)
        assertFalse(Route.CEREBRAS.photoRequestSupported)
    }

    private fun stream(frames: List<String>) = Buffer().writeUtf8(frames.joinToString("") { "data: " + it + "\n\n" })
    @Test fun cohereStreamHidesThinkingAndRejectsTruncation() {
        val frames = listOf(
            """{"type":"message-start","delta":{"message":{"role":"assistant"}}}""",
            """{"type":"content-start","index":0,"delta":{"message":{"content":{"type":"thinking","thinking":""}}}}""",
            """{"type":"content-delta","index":0,"delta":{"message":{"content":{"thinking":"hidden"}}}}""",
            """{"type":"content-end","index":0}""",
            """{"type":"content-start","index":1,"delta":{"message":{"content":{"type":"text","text":""}}}}""",
            """{"type":"content-delta","index":1,"delta":{"message":{"content":{"text":"Hello"}}}}""",
            """{"type":"content-end","index":1}""",
            """{"type":"message-end","delta":{"finish_reason":"COMPLETE"}}"""
        )
        fun parse(lines: List<String>) = runBlocking {
            val out = StringBuilder()
            readCohere(stream(lines)) { out.append(it) }
            out.toString()
        }
        assertEquals("Hello", parse(frames))
        assertTrue(runCatching { parse(frames.dropLast(1)) }.isFailure)
        assertTrue(runCatching { parse(frames.map { it.replace("COMPLETE","MAX_TOKENS") }) }.isFailure)
    }

    @Test fun perplexityStreamAndSearchRequireCompletionAndSources() {
        val frames = listOf(
            """{"type":"response.reasoning.delta","delta":"hidden"}""",
            """{"type":"response.output_text.delta","delta":"Hello"}""",
            """{"type":"response.completed","response":{"status":"completed"}}"""
        )
        fun parse(lines: List<String>) = runBlocking {
            val out = StringBuilder()
            readPerplexity(stream(lines)) { out.append(it) }
            out.toString()
        }
        assertEquals("Hello",parse(frames))
        assertTrue(runCatching { parse(frames.dropLast(1)) }.isFailure)
        assertTrue(runCatching { parse(frames.map { it.replace("\"completed\"","\"incomplete\"") }) }.isFailure)
        val req = Request(Route.PERPLEXITY,Route.PERPLEXITY.fixedOrigin,"perplexity/hydra","Search today")
        assertTrue(Route.PERPLEXITY.canSearch)
        assertTrue(webQueryBody(req).contains("web_search"))
        val raw = """{"status":"completed","output":[{"type":"search_results","results":[{"url":"https://example.org/a"}]},{"type":"message","role":"assistant","content":[{"type":"output_text","text":"Answer"}]}]}"""
        val result = readSearchResult(raw,Route.PERPLEXITY)
        assertEquals("Answer" + SOURCES + "https://example.org/a",result.text)
        assertTrue(runCatching { readSearchResult(raw.replace("https://example.org/a","http://localhost"),Route.PERPLEXITY) }.isFailure)
    }

    @Test fun recommendationsNeverInventAvailabilityOrChangeRoutes() {
        val installed = listOf(Installed("one","Writer",800),Installed("two","Coder",1000))
        assertNull(recommendLocalModel("Private note",false,false,emptyList()))
        assertNull(recommendLocalModel("What's the weather?",true,true,installed))
        assertNull(recommendLocalModel("Hi",false,true,installed))
        assertEquals("one",recommendLocalModel("Hi",true,false,installed)?.id)
        assertEquals("two",recommendLocalModel("Debug this code",true,false,installed)?.id)
        assertEquals("",recommendLocalModel("Private note",false,true,installed)?.id)
    }
}
