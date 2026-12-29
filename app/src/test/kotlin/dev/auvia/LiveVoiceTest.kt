package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class LiveVoiceTest {
    @Test fun liveQuestionsDoNotDependOnModelReadiness() {
        val examples = mapOf(
            "What's the weather for the 10 days" to TurnPath.WEATHER,
            "What stores are around me" to TurnPath.NEARBY,
            "What shows are on TV currently?" to TurnPath.WEB,
            "What's on television tonight?" to TurnPath.WEB
        )
        examples.forEach { (query, path) ->
            assertTrue(query, independentQuestion(query))
            assertEquals(query, path, previewPath(query, true, Route.OLLAMA).path)
            assertEquals(query, path, previewPath(query, false, Route.OPENAI).path)
        }
        assertFalse(isWebLookup("Write a story about what's on TV"))
        assertFalse(independentQuestion("Write me a paragraph about dinosaurs"))
    }

    @Test fun forecastIntentUnderstandsVoiceAndRejectsUnsupportedRanges() {
        assertEquals(WeatherQuery("", 0, 10), weatherQuery("What's the weather for the 10 days"))
        assertEquals(WeatherQuery("", 0, 10), weatherQuery("Hey, what's the ten-day forecast here?"))
        assertEquals(WeatherQuery("Austin", 0, 7), weatherQuery("Weather in Austin for the next seven days"))
        assertEquals(WeatherQuery("Austin", 0, 16), weatherQuery("16-day forecast in Austin"))
        assertNull(weatherQuery("Forecast for 17 days"))
        assertNull(weatherQuery("Forecast tomorrow for ten days"))
        assertNull(weatherQuery("What's the weather for ten days and email it to me"))
    }

    @Test fun approximateLocationIsOnlyUsedForRecognizedLocalRequests() {
        val stores = VoiceQuery("What stores are around me", null, null, null, false, null, NearbyKind.SHOPS)
        assertTrue(stores.localPosition)
        assertTrue(stores.needsDetail(false))
        assertFalse(stores.needsDetail(true))
        assertFalse(stores.general)
        val weather = VoiceQuery("weather", WeatherQuery("", 0), null, null, false, null)
        assertTrue(weather.needsDetail(false))
        assertFalse(weather.needsDetail(true))
        assertFalse(weather.copy(weather = WeatherQuery("Austin", 0)).localPosition)
        assertEquals(NearbyKind.SHOPS, nearbyKind("What stores are around me?"))
        assertEquals(NearbyKind.GROCERIES, nearbyKind("Find me grocery stores nearby"))
        assertEquals(NearbyKind.COFFEE, nearbyKind("Are there any coffee shops near me?"))
        assertNull(nearbyKind("I saw stores around me"))
        assertNull(nearbyKind("Stores around me and send an email"))
        assertNull(nearbyKind("Restaurants in Berlin"))
        val request = mapSearch(NearbyKind.SHOPS, WeatherPlace("Private", 41.6626, -91.534))
        assertTrue(request.contains("around:5000,41.66,-91.53"))
        assertFalse(request.contains("Private"))
        assertFalse(request.contains("41.6626"))
    }

    @Test fun approximateLocationRequiresRecentValidFix() {
        assertEquals(WeatherPlace("Nearby", 41.66, -91.53), approximatePlace(41.6626, -91.534, 10_000, 900f))
        assertNull(approximatePlace(41.6626, -91.534, 120_001, 900f))
        assertNull(approximatePlace(41.6626, -91.534, -1, 900f))
        assertNull(approximatePlace(41.6626, -91.534, 1, 7000f))
        assertNull(approximatePlace(Double.NaN, -91.534, 1, 10f))
        assertNull(approximatePlace(41.6626, -91.534, 1, Float.NaN))
    }

    @Test fun nearbySourcesAreBuiltOnlyFromPublishedMapObjects() {
        val raw = """{"elements":[
            {"type":"node","id":23,"lat":41.68,"lon":-91.53,"tags":{"name":"Corner Market"}},
            {"type":"way","id":2,"center":{"lat":41.66,"lon":-91.531},"tags":{"name":"Coffee Stand"}},
            {"type":"node","id":7,"lat":0,"lon":0,"tags":{"name":"Far away"}},
            {"type":"node","id":9,"lat":41.66,"lon":-91.53,"tags":{"name":"https://example.org"}}]}"""
        val place = WeatherPlace("Nearby", 41.66, -91.53)
        val answer = nearbyAnswer(raw, NearbyKind.SHOPS, place)
        assertFalse(answer.text.contains("Far away"))
        assertFalse(answer.text.contains("example.org"))
        assertTrue(answer.text.indexOf("Coffee Stand") < answer.text.indexOf("Corner Market"))
        assertEquals(listOf("https://www.openstreetmap.org/way/2", "https://www.openstreetmap.org/node/23"),
            Turn("stores", answer.text, answer.source).sourceLinks())
        assertTrue(nearbyAnswer("""{"elements":[]}""", NearbyKind.SHOPS, place).text.contains("No mapped stores"))
        assertThrows(IllegalArgumentException::class.java) {
            nearbyAnswer("""{"remark":"timeout","elements":[]}""", NearbyKind.SHOPS, place)
        }
    }

    @Test fun forecastShowsAllRequestedDaysAndChecksDates() {
        val place = WeatherPlace("Nearby", 41.66, -91.53)
        val raw = """{"timezone":"America/Chicago","current":{"time":"2026-07-01T14:15"},
            "daily":{"time":["2026-07-01","2026-07-02","2026-07-03"],"weather_code":[0,3,95],
            "temperature_2m_max":[85,80,81],"temperature_2m_min":[68,61,62],
            "precipitation_probability_max":[0,null,82]}}"""
        val result = forecastText(raw, place, 0, 3)
        assertEquals(3, result.lines().count { it.contains("High ") })
        assertTrue(result.contains("Jul 3 · Thunderstorms"))
        assertTrue(result.contains("82% precipitation"))
        assertThrows(IllegalArgumentException::class.java) {
            forecastText(raw.replace("2026-07-02", "2026-07-04"), place, 0, 3)
        }
    }
}
