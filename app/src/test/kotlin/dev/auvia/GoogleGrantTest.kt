package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class GoogleGrantTest {
    @Test fun aGrantRoundTripsWithoutAServerAddress() {
        val grant = GoogleGrant("ya29." + "a".repeat(20), "owner@gmail.com", setOf(DRIVE_SCOPE, GMAIL_SCOPE))
        val back = parseGrant(encodeGrant(grant))
        assertEquals(grant.email, back.email)
        assertEquals(grant.scopes, back.scopes)
        assertEquals(0L, back.savedAt)
        assertFalse(grantFresh(0L, 1_000L))
        assertTrue(grantFresh(1_000L, 1_000L + 20 * 60 * 1000))
        assertFalse(grantFresh(1_000L, 1_000L + 51 * 60 * 1000))
        assertEquals(listOf("Notes"), driveNames("""{"files":[{"name":"Notes"}]}"""))
        assertEquals(listOf("Hello"), listOf(gmailSubject("""{"payload":{"headers":[{"name":"Subject","value":"Hello"}]}}""")))
        assertEquals(listOf("2026-12-28 · Standup"), calendarLines("""{"items":[{"summary":"Standup","start":{"date":"2026-12-28"}}]}"""))
        assertFalse(encodeGrant(grant).contains("http://"))
    }

    @Test fun userInfoMustContainOneEmail() {
        assertEquals("owner@gmail.com", googleEmail("""{"email":"owner@gmail.com"}"""))
        assertThrows(Exception::class.java) { googleEmail("""{"email":"not an email"}""") }
        assertThrows(Exception::class.java) { parseGrant("""{"token":"short","email":"a@b.co","scopes":[]}""") }
    }
}
