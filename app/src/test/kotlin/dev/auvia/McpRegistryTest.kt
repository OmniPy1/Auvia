package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class McpRegistryTest {
    @Test fun migratesLegacyAndKeepsTokensBoundToExactEndpoints() {
        val first = McpProfile("https://example.com/mcp", "token-aaa")
        val second = McpProfile("https://example.org/mcp", "token-bbb")
        val migrated = McpRegistry.parse("""{"url":"https://example.com/mcp","token":"token-aaa"}""")
        val saved = McpRegistry.save(migrated, second)
        assertEquals(listOf(first, second), McpRegistry.parse(McpRegistry.encode(saved)))
        assertEquals(listOf(second, first.copy(token = "new-token")), McpRegistry.save(saved, first.copy(token = "new-token")))
    }

    @Test fun refusesUnsafeOrUnboundedRecords() {
        assertTrue(runCatching { McpProfile("http://example.com/mcp", "") }.isFailure)
        val profiles = (1..MCP_PROFILE_LIMIT).map { McpProfile("https://example.com/mcp$it", "") }
        assertTrue(runCatching { McpRegistry.save(profiles, McpProfile("https://example.com/extra", "")) }.isFailure)
        assertTrue(runCatching { McpRegistry.encode(listOf(profiles.first(), profiles.first())) }.isFailure)
        assertEquals(emptyList<McpProfile>(), McpRegistry.parse(""))
    }
}
