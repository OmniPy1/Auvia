package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class RemoteToolsTest {
    @Test fun requireHttpsAndNoCredentialsOrAmbiguousAddresses() {
        assertTrue(mcpAddress("https://example.org/v1/mcp"))
        assertTrue(mcpAddress("https://example.org:9443/mcp"))
        listOf("https://example.org/mcp?token=abc", "http://example.org/mcp", "https://user@example.org",
            "https://openrouter.ai/mcp", "https://example.org/../mcp", "https://example.org/mcp#token")
            .forEach { assertFalse(mcpAddress(it)) }
    }

    @Test fun requireSuccessfulMatchingResult() {
        val ok = """{"jsonrpc":"2.0","id":1,"result":{"tools":[]}}"""
        assertEquals(0, mcpResult(ok,1).getJSONArray("tools").length())
        assertThrows(Exception::class.java) { mcpResult(ok,2) }
        assertThrows(Exception::class.java) { mcpResult(ok.replace("result","error"),1) }
    }
}
