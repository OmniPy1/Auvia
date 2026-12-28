package dev.auvia

import org.junit.Assert.assertEquals
import org.junit.Test

class TurnPathTest {
    @Test fun knownQuestionsUseTheExistingPath() {
        assertEquals(TurnPath.CLOCK, previewPath("what time is it", true, Route.OLLAMA).path)
        assertEquals(TurnPath.WEATHER, previewPath("weather in Austin", true, Route.OLLAMA).path)
        assertEquals(TurnPath.WEB, previewPath("latest news", false, Route.ROUTER).path)
        assertEquals(TurnPath.MODEL, previewPath("Rewrite this note", true, Route.ROUTER).path)
        assertEquals("On-device model", previewPath("", true, Route.ROUTER).title)
        assertEquals(Route.ROUTER.label, previewPath("Rewrite this note", false, Route.ROUTER).title)
    }

    @Test fun aLongQuestionIsNotTreatedAsAClockLookup() {
        val padded = "what time is it" + " ".repeat(500)
        assertEquals(TurnPath.MODEL, previewPath(padded, true, Route.OLLAMA).path)
    }
}
