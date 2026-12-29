package dev.auvia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TurnPathTest {
    @Test fun knownQuestionsUseTheExistingPath() {
        assertEquals(TurnPath.CLOCK, previewPath("what time is it", true, Route.OLLAMA).path)
        assertEquals(TurnPath.WEATHER, previewPath("weather in Austin", true, Route.OLLAMA).path)
        assertEquals(TurnPath.WIKI, previewPath("wikipedia Ada Lovelace", true, Route.OLLAMA).path)
        assertEquals(TurnPath.NEWS, previewPath("latest news", false, Route.OPENAI).path)
        assertEquals(TurnPath.SCORE, previewPath("current score", false, Route.OPENAI).path)
        assertEquals(TurnPath.MODEL, previewPath("Rewrite this note", true, Route.OPENAI).path)
        assertEquals(TurnPath.WEATHER, previewPath("search the weather in Austin", true, Route.OLLAMA).path)
        assertEquals(TurnPath.REMINDER, previewPath("remind me in 15 minutes to stretch", true, Route.OLLAMA).path)
        assertEquals(TurnPath.MEMORY, previewPath("remember that I take tea at four", true, Route.OLLAMA).path)
        assertEquals(TurnPath.MEMORY, previewPath("please remember that I take tea at four", true, Route.OLLAMA).path)
        assertEquals(TurnPath.WIKI, previewPath("look up Ada Lovelace on Wikipedia", true, Route.OLLAMA).path)
        assertEquals("Ada Lovelace", wikiTopic("look up Ada Lovelace on Wikipedia"))
        assertNull(wikiTopic(toolInput("look up Ada Lovelace on Wikipedia")))
        assertEquals("On-device model", previewPath("", true, Route.OPENAI).title)
        assertEquals(Route.OPENAI.label, previewPath("Rewrite this note", false, Route.OPENAI).title)
    }

    @Test fun selectedAIOnlyForSupportedSearchAndKnownLocation() {
        assertEquals(TurnPath.WEB, previewPath("weather in Austin", false, Route.OPENAI, true).path)
        assertEquals(TurnPath.WEB, previewPath("latest news", false, Route.ANTHROPIC, true).path)
        assertEquals(TurnPath.WEATHER, previewPath("weather", false, Route.OPENAI, true).path)
        assertEquals(TurnPath.WEATHER, previewPath("weather in Austin", true, Route.OPENAI, true).path)
        assertEquals(TurnPath.WEATHER, previewPath("weather in Austin", false, Route.GROQ, true).path)
        assertEquals(TurnPath.NEARBY, previewPath("stores near me", false, Route.OPENAI, true).path)
        assertEquals(TurnPath.CLOCK, previewPath("what time is it", false, Route.OPENAI, true).path)
    }

    @Test fun aLongQuestionIsNotTreatedAsAClockLookup() {
        val padded = "what time is it" + " ".repeat(500)
        assertEquals(TurnPath.MODEL, previewPath(padded, true, Route.OLLAMA).path)
    }
}
