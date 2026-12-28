package dev.auvia

import java.math.BigDecimal
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WebAnswerTest {
    @Test fun historicalSourcesRemainReadable() {
        val row = Turn("Question", "Answer" + SOURCES + "https://example.org/a", WEB_LABEL + "Alpha")
        assertEquals(listOf("https://example.org/a"), row.sourceLinks())
        assertTrue(row.copy(via = "Local").sourceLinks().isEmpty())
        assertTrue(row.copy(answer = "Answer" + SOURCES + "http://localhost/a").sourceLinks().isEmpty())
    }

    @Test fun folderInstructionsStayInLocalOrdinaryChat() {
        val saved = Workspace(projectBriefs = mapOf("Example" to "Concise"), freeOnly = true, favorites = listOf("test/alpha"))
        val w = Workspace.decode(saved.encode())
        assertEquals(saved,w)
        assertTrue(w.projectContext("Example",false).contains("Concise"))
        assertEquals("",w.projectContext("Example",true))
        assertEquals("",w.projectContext("Other",false))
        assertEquals("",w.copy(localOnly = false).projectContext("Example",false))
        val before = JSONObject(saved.encode()).put("version",6)
        assertTrue(Workspace.decode(before.toString()).favorites.isEmpty())
    }

    @Test fun pageDragsRequireDistanceOrIntentionalFlick() {
        assertEquals(0,pageStep(12f,900f,400f))
        assertEquals(1,pageStep(-40f,-600f,400f))
        assertEquals(-1,pageStep(123f,0f,400f))
        assertEquals(0,pageStep(130f,-500f,400f))
    }
}

class LocalClockTest {
    @Test fun deviceQueriesCanProceedWithoutAModel() {
        assertTrue(independentQuestion("What time is it?"))
        assertTrue(independentQuestion("What's the weather?"))
        assertTrue(independentQuestion("Search the web for Mars missions"))
        assertTrue(independentQuestion("please remember that I take tea at four"))
        assertTrue(independentQuestion("remember that I take tea at four"))
        assertFalse(independentQuestion("Write a haiku"))
        assertFalse(independentQuestion("Search " + "x".repeat(510)))
    }
    @Test fun usesPhoneTimeZoneOnlyForStandaloneRequests() {
        val fixed = java.time.ZonedDateTime.parse("2026-02-03T12:34:00-06:00[America/Chicago]")
        val turn = requireNotNull(clockAnswer("What time is it right now?",fixed,java.util.Locale.UK))
        assertEquals("12:34",turn.answer)
        assertTrue(turn.via.contains("America/Chicago"))
        assertTrue(clockAnswer("What day is today?",fixed, java.util.Locale.US)!!.answer.contains("February"))
        assertNull(clockAnswer("What time is it in Tokyo?",fixed))
        assertNull(clockAnswer("What time does the store close?",fixed))
    }
}
