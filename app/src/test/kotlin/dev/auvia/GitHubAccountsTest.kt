package dev.auvia

import org.junit.Test
import org.junit.Assert.*

class GitHubAccountsTest {
    @Test fun verifySubjectBeforeAccess() {
        val payload = """{"id":9,"login":"reviewer"}"""
        assertEquals(GitIdentity(9,"reviewer"),parseIdentity(payload,9))
        assertTrue(runCatching { parseIdentity(payload,8) }.isFailure)
        assertTrue(runCatching { parseIdentity("""{"id":0,"login":"bad"}""") }.isFailure)
        assertFalse(isFineGrained("test"))
        assertFalse(isFineGrained("https://example.org"))
    }
    @Test fun namesOnly() {
        assertEquals(listOf("A/one"),repoNames("""[{"full_name":"A/one","ignored":"secret"},{"full_name":"A/one"}]"""))
        assertTrue(runCatching { repoNames("""[{"full_name":"https://example.org"}]""") }.isFailure)
    }
}
