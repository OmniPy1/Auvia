package dev.auvia

import java.math.BigDecimal
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WebAnswerTest {
    private val free = Offer("test/alpha","Alpha", BigDecimal.ZERO,BigDecimal.ZERO,BigDecimal.ZERO,
        10000,false,"", listOf("tools"))
    private val raw = """{"usage":{"cost":0.012,"server_tool_use_details":{"web_search_requests":1}},
        "choices":[{"finish_reason":"stop","message":{"role":"assistant","content":"A finding.",
        "annotations":[{"type":"url_citation","url_citation":{"url":"https://example.org/a"}},
        {"type":"url_citation","url_citation":{"url":"https://example.org/a"}},
        {"type":"url_citation","url_citation":{"url":"http://localhost/a"}}]}}]}"""

    @Test fun freeOnlyBlocksMeteredToolsAndPaidText() {
        assertTrue(free.allowed(true))
        assertFalse(free.allowed(true,true))
        assertFalse(free.copy(fee = BigDecimal.ONE).allowed(true))
        assertFalse(free.copy(controls = emptyList()).allowed(false,true))
        val body = JSONObject(searchBody("latest news",free))
        assertEquals(2,body.getJSONArray("messages").length())
        assertEquals(1,body.getInt("max_tool_calls"))
        assertFalse(body.getJSONObject("provider").getBoolean("allow_fallbacks"))
        assertTrue(runCatching { searchBody("x".repeat(513), free) }.isFailure)
    }

    @Test fun evidenceRequiresSearchAndUsableCitations() {
        val result = parseWebAnswer(raw)
        assertEquals(listOf("https://example.org/a"),result.urls)
        assertEquals("Reported USD 0.012",result.charge)
        val turn = Turn("Question", result.render(), WEB_LABEL + "Alpha")
        assertEquals(result.urls,turn.sourceLinks())
        assertTrue(turn.copy(via = "Local").sourceLinks().isEmpty())
        for (invalid in listOf(raw.replace("stop","length"), raw.replace("https:","http:"),
            raw.replace("web_search_requests","missing"),raw.replace("example.org","someone@example.org"))) {
            assertTrue(runCatching { parseWebAnswer(invalid) }.isFailure)
        }
    }

    @Test fun folderInstructionsStayInLocalOrdinaryChat() {
        val saved = Workspace(projectBriefs = mapOf("Example" to "Concise"), freeOnly = true, favorites = listOf(free.id))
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
