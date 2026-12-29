package dev.auvia

import java.time.Instant
import okhttp3.HttpUrl
import org.junit.Assert.*
import org.junit.Test

class GoogleReadsTest {
    private val now = Instant.parse("2026-12-29T15:00:00Z")
    private val email = "owner@example.org"

    @Test fun filePrefixEscapesDriveSyntaxSeparatelyFromUrlEncoding() {
        val query = "Quinn's paper\\essay & travel"
        val url = googleListUrl(GoogleReadKind.DRIVE, query, now)
        assertEquals("www.googleapis.com", url.host)
        assertEquals("/drive/v3/files", url.encodedPath)
        assertEquals("trashed = false and name contains 'Quinn\\'s paper\\\\essay & travel'", url.queryParameter("q"))
        assertEquals("files(name)", url.queryParameter("fields"))
        assertEquals("5", url.queryParameter("pageSize"))
        assertEquals("trashed = false", googleListUrl(GoogleReadKind.DRIVE, "", now).queryParameter("q"))
    }

    @Test fun gmailUsesSearchOperatorsAndOnlyRequestsSubjectMetadata() {
        val seen = mutableListOf<HttpUrl>()
        val approval = GoogleReadApproval(GoogleReadKind.GMAIL, "is:unread from:a@b.co & c", email, 100)
        val result = googleRead(approval, now) { url ->
            seen.add(url)
            if (url.encodedPath.endsWith("/messages")) {
                """{"messages":[{"id":"abcdefgh"},{"id":"abcdefgh"},{"id":"ijklmnop"},{"id":"qrstuvwx"}]}"""
            } else """{"payload":{"headers":[{"name":"Subject","value":"Test mail"}]}}"""
        }
        assertEquals(3, seen.size) // bounded to first three items, duplicates do not cause repeat requests
        assertEquals(approval, result.approval)
        assertEquals(listOf("Test mail", "Test mail"), result.rows)
        assertEquals(approval.query, seen.first().queryParameter("q"))
        assertEquals("messages(id)", seen.first().queryParameter("fields"))
        assertTrue(seen.drop(1).all {
            it.host == "gmail.googleapis.com" && it.queryParameter("format") == "metadata" &&
                it.queryParameter("metadataHeaders") == "Subject" &&
                it.queryParameter("fields") == "payload(headers)" && it.queryParameter("q") == null
        })
        assertThrows(IllegalArgumentException::class.java) { googleMessageUrl("../outside") }
    }

    @Test fun calendarSearchStartsNowAndKeepsOnlyUpcomingPrimaryCalendarFields() {
        val approval = GoogleReadApproval(GoogleReadKind.CALENDAR, "Dentist", email, 100)
        val result = googleRead(approval, now) { url ->
            assertEquals("/calendar/v3/calendars/primary/events", url.encodedPath)
            assertEquals("Dentist", url.queryParameter("q"))
            assertEquals(now.toString(), url.queryParameter("timeMin"))
            assertEquals("startTime", url.queryParameter("orderBy"))
            assertEquals("true", url.queryParameter("singleEvents"))
            assertEquals("items(summary,start)", url.queryParameter("fields"))
            """{"items":[{"summary":"Dentist","start":{"dateTime":"2027-01-02T09:00:00-06:00"}}]}"""
        }
        assertEquals(listOf("2027-01-02T09:00:00-06:00 · Dentist"), result.rows)
        assertNull(googleListUrl(GoogleReadKind.CALENDAR, "", now).queryParameter("q"))
    }

    @Test fun reviewIsBoundToExactCurrentGrantAndQueryValidationIsBounded() {
        val access = setOf(DRIVE_SCOPE)
        val approval = GoogleReadApproval(GoogleReadKind.DRIVE, "Invoices", email, 100)
        assertTrue(approval.matches(email, 100, access, true))
        assertFalse(approval.matches("different@example.org", 100, access, true))
        assertFalse(approval.matches(email, 101, access, true))
        assertFalse(approval.matches(email, 100, setOf(GMAIL_SCOPE), true))
        assertFalse(approval.matches(email, 100, access, false))
        assertFalse(googleQueryValid(" padded "))
        assertFalse(googleQueryValid("one\ntwo"))
        assertFalse(googleQueryValid("x".repeat(161)))
        assertTrue(googleQueryValid(""))
    }

    @Test fun firstPageOnlyAndEmptyResultsAreNotInvented() {
        val approval = GoogleReadApproval(GoogleReadKind.DRIVE, "", email, 100)
        var count = 0
        val result = googleRead(approval, now) {
            count++
            """{"nextPageToken":"ignored","files":[]}"""
        }
        assertEquals(1, count)
        assertTrue(result.rows.isEmpty())
    }
}
