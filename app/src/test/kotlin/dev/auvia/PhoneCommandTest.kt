package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class PhoneCommandTest {
    @Test fun alarmAndTextOpenAReviewInsteadOfSending() {
        val alarm = phoneCommand("set an alarm for 7:30")
        assertEquals(PhoneAction.ALARM, alarm?.action)
        assertEquals("07:30", alarm?.heading)
        assertEquals("", alarm?.body)
        assertEquals("19:30", phoneCommand("Hey set an alarm for 7:30 pm")?.heading)
        assertEquals("00:15", phoneCommand("set an alarm for 12:15 am labeled Night")?.heading)
        assertEquals("Night", phoneCommand("set an alarm for 12:15 am labeled Night")?.body)
        val text = phoneCommand("text this: running late")
        assertEquals(PhoneAction.SMS, text?.action)
        assertEquals("running late", text?.body)
        assertEquals("hello", phoneCommand("send a text: hello")?.body)
        assertNull(phoneCommand("set an alarm for the meeting"))
        assertNull(phoneCommand("I will text this later"))
        assertEquals("Event", phoneCommand("add to my calendar tomorrow at 3pm")?.heading)
        assertEquals("dentist", phoneCommand("add to my calendar dentist at 3pm tomorrow")?.heading)
        assertTrue((phoneCommand("add to my calendar tomorrow at 3pm")?.beginMillis ?: 0L) > System.currentTimeMillis())
        assertTrue(independentQuestion("set an alarm for 7:30"))
    }
}
