package dev.auvia

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class McpCatalogTest {
    @Test fun catalogKeepsDescriptionsAndSchemaAndEnablesCaseInsensitiveSearch() {
        val tool = """{"name":"find_file","description":"Search Drive files","inputSchema":{"type":"object","required":["query"],"properties":{"query":{"type":"string"}}}}"""
        val page = mcpCatalogPage(JSONObject("""{"tools":[$tool,{"name":"calendar","description":"Find events"}],"nextCursor":"page 2"}"""))
        assertEquals("page 2", page.nextCursor)
        assertEquals(listOf("find_file"), filterMcpCatalog(page.tools, "drive SEARCH").map { it.name })
        val found = page.tools.first()
        assertTrue(found.schema.contains("properties"))
        assertEquals(listOf("query"), missingMcpArguments(found, JSONObject()))
        assertTrue(missingMcpArguments(found, JSONObject("""{"query":"hello"}""")).isEmpty())
        assertEquals(2, filterMcpCatalog(page.tools, "").size)
    }

    @Test fun untrustedAndOversizedCatalogIsBoundedAndDeduplicated() {
        val rows = JSONArray()
        repeat(40) { rows.put(JSONObject().put("name", "tool_" + it).put("description", "x".repeat(1300))) }
        val page = mcpCatalogPage(JSONObject().put("tools", rows).put("nextCursor", "bad\nvalue"))
        assertEquals(32, page.tools.size)
        assertEquals(1200, page.tools.first().description.length)
        assertNull(page.nextCursor)
        val malformed = mcpCatalogPage(JSONObject("""{"tools":[{"name":"hello world"},{"name":"same"},{"name":"same"},{"name":123}]}"""))
        assertEquals(listOf("same"), malformed.tools.map { it.name })
        assertEquals(33, mergeMcpCatalog(page.tools, malformed).size)
        assertEquals(32, mergeMcpCatalog(page.tools, page).size)
        val existing = (0 until 127).map { McpTool("extra_" + it, "", "", emptyList()) }
        assertEquals(MCP_CATALOG_LIMIT, mergeMcpCatalog(existing, page).size)
    }

    @Test fun reviewedResultsHaveProvenanceAndDoNotOverwriteDraftOrExceedLimit() {
        val server = "https://example.org/mcp"
        val result = requireNotNull(mcpToolResult(server, "find", JSONObject("""{"content":[{"type":"text","text":"Found document"}]}""")))
        val draft = requireNotNull(mcpResultDraft("What files exist?", result))
        assertTrue(draft.startsWith("What files exist?\n\n"))
        assertTrue(draft.contains(server))
        assertTrue(draft.contains("Found document"))
        assertTrue(draft.contains("untrusted data"))
        assertNull(mcpResultDraft("x".repeat(12000), result))
        assertNull(mcpToolResult(server, "find", JSONObject("""{"isError":true}""")))
        val long = requireNotNull(mcpToolResult(server, "find", JSONObject().put("text","x".repeat(4000))))
        assertTrue(long.truncated)
        assertEquals(3000, long.excerpt.length)
        assertTrue(requireNotNull(mcpResultDraft("", long)).contains("Truncated result excerpt"))
    }
}
