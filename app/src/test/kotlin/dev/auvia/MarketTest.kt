package dev.auvia

import kotlinx.coroutines.runBlocking
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MarketTest {
    @Test fun destinationsAndConsentMatchForAllProviders() {
        val fixed = Route.entries.filter { it.fixedOrigin.isNotEmpty() }
        assertEquals(13, fixed.size)
        for (route in fixed) {
            val req = Request(route, route.fixedOrigin, if (route == Route.PERPLEXITY) "perplexity/one" else "example/one", "Hello")
            assertTrue(req.authorized(false, req))
            assertFalse(req.authorized(true, req))
            assertFalse(req.authorized(false, null))
            assertFalse(req.authorized(false, req.copy(prompt = "Changed")))
            assertFalse(req.authorized(false, req.copy(model = "two")))
            assertFalse(req.authorized(false, req.copy(route = Route.CUSTOM)))
            assertEquals(req.origin + route.catalogPath, endpoint(req.origin, "tags", route).toString())
            assertEquals(req.origin + route.chatPath, endpoint(req.origin, "chat", route).toString())
            val wrong = req.copy(origin = "https://example.org")
            assertFalse(wrong.authorized(false, wrong))
            assertThrows(Exception::class.java) { endpoint(wrong.origin,"chat",route) }
            val key = if (route == Route.OPENROUTER) "sk-or-" + "a".repeat(24) else "test-local-placeholder"
            val message = okhttp3.Request.Builder().url(endpoint(req.origin, "tags", route))
            message.authorize(route, key)
            val built = message.build()
            assertFalse(built.url.toString().contains(key))
            if (route == Route.ANTHROPIC) {
                assertEquals(key, built.header("x-api-key"))
                assertNull(built.header("Authorization"))
            } else assertEquals("Bearer " + key, built.header("Authorization"))
        }
    }

    @Test fun scopedCredentialsNeverFollowAnEditedAddress() {
        val value = "https://example.org\nsample-key"
        assertEquals("sample-key", providerToken(value,"https://example.org"))
        assertNull(providerToken(value,"https://example.org:443"))
        assertNull(providerToken(value,"https://example.net"))
        for (host in listOf("https://openrouter.ai", "https://API.OPENROUTER.AI.:443", "http://localhost",
                "https://user@example.org","https://example.org/?token=123")) assertFalse(Route.CUSTOM.accepts(host))
    }

    @Test fun migrateSavedChatAndRetireOldRoute() {
        val c = Conversation(draft = "Keep draft", turns = listOf(Turn("Keep", "Answer", "Historical")))
        val saved = Workspace(chats = listOf(c), active = c.id, localOnly = false, model = "old",
            origin = "https://openrouter.ai", freeOnly = true)
        val old = JSONObject(saved.encode()).put("provider","ROUTER")
        old.remove("directModels")
        val next = Workspace.decode(old.toString())
        assertEquals(saved.copy(localOnly = true, model = "", origin = ""), next)
        assertEquals(next, Workspace.decode(next.encode()))
        old.put("provider", "DIRECT").put("origin", Route.GROQ.fixedOrigin)
        val migrated = Workspace.decode(old.toString())
        assertEquals(Route.GROQ, migrated.provider)
        assertEquals("old", migrated.model)
        assertEquals(c, migrated.chats.single())
    }

    @Test fun anthropicStreamsOnlyTextAndRequiresNormalCompletion() {
        val frames = listOf(
            """{"type":"message_start","message":{"role":"assistant"}}""",
            """{"type":"content_block_delta","delta":{"type":"thinking_delta","thinking":"hidden"}}""",
            """{"type":"content_block_delta","delta":{"type":"text_delta","text":"Hello"}}""",
            """{"type":"message_delta","delta":{"stop_reason":"end_turn"}}""",
            """{"type":"message_stop"}"""
        )
        fun stream(lines: List<String>) = runBlocking {
            var text = ""
            readMessages(Buffer().writeUtf8(lines.joinToString("") { "data: " + it + "\n\n" })) { text += it }
            text
        }
        assertEquals("Hello", stream(frames))
        assertThrows(Exception::class.java) { stream(frames.dropLast(1)) }
        assertThrows(Exception::class.java) { stream(frames.map { it.replace("end_turn", "max_tokens") }) }
    }
}
