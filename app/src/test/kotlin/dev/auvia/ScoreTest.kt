package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class ScoreTest {
    @Test fun greetingsAndBlankTeamsStayConfirmFirst() {
        assertEquals(ScoreQuery(""), scoreQuery("current score"))
        assertEquals(ScoreQuery(""), scoreQuery("Hey what's the score"))
        assertEquals(ScoreQuery("Chiefs"), scoreQuery("what's the score of the Chiefs"))
        assertEquals(ScoreQuery("Chiefs"), scoreQuery("who won last night for the Chiefs"))
        assertNull(scoreQuery("Hey write a story about the score"))
        assertNull(scoreQuery("https://example.com/score"))
        assertEquals(TurnPath.SCORE, previewPath("current score", true, Route.OLLAMA).path)
    }

    @Test fun missingOrRealResultsAreNotInvented() {
        assertEquals(emptyList<ScoreTeam>(), scoreTeams("""{"teams":null}"""))
        val teams = scoreTeams("""{"teams":[{"idTeam":"134934","strTeam":"Kansas City Chiefs"}]}""")
        assertEquals(ScoreTeam("134934", "Kansas City Chiefs"), teams.single())
        val missing = scoreReport("""{"results":null}""", "Kansas City Chiefs")
        assertTrue(missing.contains("No published result"))
        assertFalse(missing.contains(" - "))
        val report = scoreReport(
            """{"results":[{"strEvent":"Kansas City Chiefs vs Buffalo Bills","intHomeScore":"27","intAwayScore":"24","dateEvent":"2026-01-18","strLeague":"NFL"}]}""",
            "Kansas City Chiefs")
        assertTrue(report.contains("Kansas City Chiefs vs Buffalo Bills"))
        assertTrue(report.contains("27 - 24"))
        assertTrue(report.contains("2026-01-18"))
        assertTrue(report.contains("Nothing was added") || report.contains("nothing was added"))
    }

    @Test fun forecastLineStaysShort() {
        assertEquals("Austin · Today · Now 70°F", forecastBrief("Austin · Today\nNow 70°F\nHigh 75°F"))
    }
}
