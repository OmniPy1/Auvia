package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class LiveLookupTest {
    @Test fun generalNewsDoesNotInventATopic() {
        assertTrue(newsBrief("latest news"))
        assertTrue(newsBrief("What's the latest news?"))
        assertTrue(newsBrief("what is in the news"))
        assertFalse(newsBrief("latest news about Ada Lovelace"))
        assertFalse(newsBrief("wikipedia Ada Lovelace"))
        assertTrue(newsBrief("Hey what's the news"))
        assertEquals(TurnPath.NEWS, previewPath("Hey what's the news", true, Route.OLLAMA).path)
        assertEquals(TurnPath.NEWS, previewPath("latest news", true, Route.OLLAMA).path)
        assertEquals(TurnPath.SCORE, previewPath("current score", false, Route.OPENAI).path)
        assertEquals(TurnPath.SCORE, previewPath("Hey what's the score", true, Route.OLLAMA).path)
    }

    @Test fun newsKeepsOnlyWikipediaPages() {
        val raw = """{"news":[{"links":[{"title":"Example story","content_urls":{"desktop":{"page":"https://en.wikipedia.org/wiki/Example"}}}]}]}"""
        val text = newsAnswer(newsItems(raw), "2026/12/28")
        assertTrue(text.contains("Example story"))
        assertTrue(text.contains("Source: https://en.wikipedia.org/wiki/Example"))
        assertTrue(text.contains("2026/12/28"))
        val foreign = """{"news":[{"links":[{"title":"Bad","content_urls":{"desktop":{"page":"https://evil.example/wiki/Bad"}}}]}]}"""
        assertThrows(Exception::class.java) { newsItems(foreign) }
    }

    @Test fun hoursUseTheNamedPlaceAndDoNotGuess() {
        assertEquals("Central Library", hoursPlace("opening hours for Central Library"))
        assertEquals("the cafe", hoursPlace("what time does the cafe close"))
        assertEquals("Central Library", hoursPlace("is Central Library open now?"))
        assertEquals("Target", hoursPlace("Hey is Target open"))
        assertNull(hoursPlace("hours for https://evil.example"))
        assertNull(hoursPlace("what time is it"))
        assertEquals(TurnPath.HOURS, previewPath("hours for Central Library", true, Route.OLLAMA).path)
        val raw = """[{"display_name":"Central Library, Austin","osm_type":"way","osm_id":42,"extratags":{"opening_hours":"Mo-Fr 09:00-18:00"}},{"display_name":"Other, Austin","osm_type":"node","osm_id":7}]"""
        val chosen = chooseHours(hoursChoices(raw))
        assertEquals("Central Library", chosen.name)
        assertEquals("Mo-Fr 09:00-18:00", chosen.hours)
        assertEquals("https://www.openstreetmap.org/way/42", chosen.page)
        val missing = hoursAnswer(PlaceHours("Cafe", "", "https://www.openstreetmap.org/node/1"))
        assertTrue(missing.contains("no published opening hours"))
        assertFalse(missing.contains("09:00"))
    }

    @Test fun adviceNeverClaimsASend() {
        assertTrue(looksPrivate("here is my password: no"))
        assertFalse(looksPrivate("plan my week"))
        assertTrue(routeAdvice(true, false, false, true).contains("stays on the phone"))
        assertTrue(routeAdvice(false, true, false, true).contains("Free-only"))
        assertTrue(routeAdvice(false, false, true, true).contains("separate approval"))
    }
}
