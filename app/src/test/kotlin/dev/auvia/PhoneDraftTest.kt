package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class PhoneDraftTest {
    @Test fun calendarSplitsTitleAndPreservesNotes() {
        val event = PhoneAction.EVENT.preview("Picnic\r\nBring plates\nMeet at the park")
        assertEquals("Picnic", event.heading)
        assertEquals("Bring plates\nMeet at the park", event.body)
        assertNull(event.problem)
        assertNull(PhoneAction.EVENT.preview("Picnic").problem)
        assertNotNull(event.copy(heading = " ").problem)
    }

    @Test fun longDraftNeverSilentlyLosesText() {
        val draft = "a".repeat(12000)
        val event = PhoneAction.EVENT.preview(draft)
        assertEquals(draft, event.body)
        assertNotNull(event.problem)
        assertNull(event.copy(heading = "Trip").problem)
        assertNotNull(PhoneAction.MAP.preview(draft).problem)
        assertNull(PhoneAction.EMAIL.preview(draft).problem)
        assertNotNull(PhoneAction.SMS.preview(draft + "b").problem)
    }

    @Test fun blankAndInvalidFieldsCannotLaunch() {
        for (action in listOf(PhoneAction.MAP, PhoneAction.SMS, PhoneAction.EMAIL, PhoneAction.EVENT)) {
            val empty = action.preview(" ")
            assertNotNull(empty.problem)
            assertThrows(IllegalArgumentException::class.java) { empty.intent() }
        }
        val mail = PhoneAction.EMAIL.preview("Hello")
        assertNotNull(mail.copy(heading = "Hi\r\nBcc: someone").problem)
        assertNotNull(mail.copy(body = "Hello\u0000world").problem)
    }

    @Test fun timersDiscardAllDraftText() {
        val fields = PhoneAction.TIMERS.preview("Private chat material")
        assertEquals("", fields.heading)
        assertEquals("", fields.body)
        assertNull(fields.problem)
    }

    @Test fun alarmIgnoresTheDraftAndRejectsABadTime() {
        val fields = PhoneAction.ALARM.preview("Private chat material")
        assertEquals("07:30", fields.heading)
        assertEquals("", fields.body)
        assertNull(fields.problem)
        assertNotNull(alarmDraft(24, 0, "").problem)
        assertNotNull(alarmDraft(8, 15, "a\nb").problem)
        assertNull(alarmDraft(8, 15, "Library").problem)
        val saved = alarmFields("08:15", "Library")
        assertEquals(8, saved.hour)
        assertEquals(15, saved.minute)
        assertTrue(saved.skipUi)
    }
}
