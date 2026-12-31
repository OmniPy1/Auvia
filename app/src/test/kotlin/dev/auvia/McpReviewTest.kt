package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class McpReviewTest {
    private val tool = McpTool("read", "Fixture", """{"type":"object"}""", emptyList())
    private val body = """{"jsonrpc":"2.0","id":7,"method":"tools/call","params":{"name":"read","arguments":{"path":"one"}}}"""
    private val review = McpReviewedRequest("https://example.org/mcp", "2025-11-25", "session", "tools/call", 7, body, tool, 1000)

    @Test fun exactReviewAndArgumentsMatch() {
        assertTrue(review.matches(review.address, review.version, review.session, review.method, 7, body, tool, 1100))
        assertTrue(review.matchesArgs("""{ "path": "one" }"""))
        assertFalse(review.matchesArgs("""{"path":"two"}"""))
    }

    @Test fun changedServerSessionSchemaOrBodyCannotReuseApproval() {
        assertFalse(review.matches("https://other.example/mcp", review.version, review.session, review.method, 7, body, tool, 1100))
        assertFalse(review.matches(review.address, review.version, "other", review.method, 7, body, tool, 1100))
        assertFalse(review.matches(review.address, review.version, review.session, review.method, 7, body, tool.copy(schema = "{}"), 1100))
        assertFalse(review.matches(review.address, review.version, review.session, review.method, 8, body, tool, 1100))
        assertFalse(review.matches(review.address, review.version, review.session, review.method, 7, body + " ", tool, 1100))
    }

    @Test fun expiredOrClockResetReviewCannotRun() {
        assertFalse(review.matches(review.address, review.version, review.session, review.method, 7, body, tool, 121001))
        assertFalse(review.matches(review.address, review.version, review.session, review.method, 7, body, tool, 999))
    }
}
