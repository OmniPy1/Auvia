package dev.auvia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    @Test fun localQuestions() {
        listOf("What’s the weather?", "What's the weather like outside?",
            "How's the weather here today?", "weather near me", "Will it rain today?",
            "What’s it like outside right now?", "Is it raining where I am?",
            "Can you please tell me the current temperature?", "How cold is it outside?")
            .forEach { assertEquals(it, WeatherQuery("", 0), weatherQuery(it)) }
        assertEquals(WeatherQuery("", 1), weatherQuery("Tomorrow’s forecast, please?"))
        assertEquals(WeatherQuery("", 1), weatherQuery("Will it snow tomorrow near me?"))
        assertEquals(WeatherQuery("", 0), weatherQuery("Hey what's the weather"))
        assertEquals(WeatherQuery("", 0), weatherQuery("Hey, what’s the weather?"))
        assertEquals(WeatherQuery("", 0), weatherQuery("Hi Auvia, what's the weather"))
        assertEquals(WeatherQuery("Austin", 0), weatherQuery("Hey what's the weather in Austin"))
        assertNull(weatherQuery("Hey write a story about the weather"))
    }

    @Test fun onlyExtractsTheRequestedPlace() {
        assertEquals(WeatherQuery("Iowa City Iowa", 1), weatherQuery("What's the weather like tomorrow in Iowa City Iowa?"))
        assertEquals(WeatherQuery("Cedar Rapids, IA", 0), weatherQuery("Weather in Cedar Rapids,IA today"))
        assertEquals(WeatherQuery("St. Louis, MO", 1), weatherQuery("Will it rain in St. Louis, MO tomorrow?"))
        assertEquals(WeatherQuery("São Paulo", 0), weatherQuery("weather São Paulo"))
        assertEquals(WeatherQuery("52240", 0), weatherQuery("weather in 52240"))
        assertEquals("Iowa City, Iowa", geocodingName("Iowa City Iowa"))
        assertEquals("New York", geocodingName("New York"))
        assertEquals("Portland, ME", geocodingName("Portland, ME"))
        assertEquals("Cedar Rapids, IA", geocodingName("Cedar Rapids IA"))
    }

    @Test fun ignoresNonRequestsAndMixedContent() {
        listOf("Write a story about the weather", "I love this weather",
            "How is weather forecast data collected?", "weather API example",
            "What is the weather like in my story?", "What's the weather in Iowa and send a text",
            "Will it rain next week?", "weather in 123 Main Street", "weather yesterday",
            "weather in Rome? email pat@example.com", "weather in Iowa\nprivate",
            "weather in Toronto tomorrow and today", "weather for my appointment",
            "weather in " + "a".repeat(500), "forecast our revenue").forEach {
            assertNull(it, weatherQuery(it))
        }
    }

    @Test fun exactCityMatchesRetainAmbiguity() {
        val raw = """{"results":[
           {"name":"Springfield","admin1":"Illinois","latitude":39.8,"longitude":-89.6},
           {"name":"Springfield Airport","latitude":39.7,"longitude":-89.6},
           {"name":"Springfield","admin1":"Missouri","latitude":37.2,"longitude":-93.3}]}"""
        assertEquals(listOf("Springfield, Illinois", "Springfield, Missouri"),
            weatherPlaces(raw, "springfield").map { it.label })
        assertTrue(weatherPlaces("{}", "Unknown").isEmpty())
    }

    private val place = WeatherPlace("Iowa City, Iowa", 41.66, -91.53)
    private val sample = """{
        "timezone_abbreviation":"CDT",
        "current":{"time":"2026-07-05T14:15","temperature_2m":81.7,"wind_speed_10m":7.3,"weather_code":2},
        "daily":{"time":["2026-07-05","2026-07-06"],"weather_code":[61,95],
                 "temperature_2m_max":[85.7,73.1],"temperature_2m_min":[68.3,59.6],
                 "precipitation_probability_max":[35,90],"wind_speed_10m_max":[9.8,18.9]}}"""

    @Test fun todayHasCurrentAndDailyConditions() {
        val output = forecastText(sample, place, 0)
        listOf("Iowa City", "Today", "82°F", "Partly cloudy", "7 mph", "86°F", "68°F", "35%",
            "Open-Meteo", "2:15 PM CDT").forEach { assertTrue(it, output.contains(it)) }
    }

    @Test fun tomorrowOmitsCurrentReadings() {
        val output = forecastText(sample, place, 1)
        assertFalse(output.contains("82°F"))
        listOf("Tomorrow", "Thunderstorms", "73°F", "60°F", "19 mph", "90%", "Jul 6")
            .forEach { assertTrue(it, output.contains(it)) }
    }

    @Test fun nullIsNotZero() {
        val output = forecastText(sample.replace("[35,90]", "[null,null]"), place, 0)
        assertTrue(output.contains("unavailable"))
        assertFalse(output.contains("0%"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidCoordinates() { WeatherPlace("Invalid", Double.NaN, 2.0) }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidDay() { forecastText(sample, place, 2) }
}
