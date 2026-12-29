package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class AnswerPresentationTest {
    private val sample = """Iowa City, Iowa, United States · Today (Mon, Dec 28)
Now 31°F · Overcast · Wind 6 mph
Overcast · High 44°F · Low 25°F
Peak chance of precipitation 1%
Open-Meteo · Model time Dec 28, 7:30 PM GMT-6"""
    @Test fun screenshotWeatherKeepsFactsButHidesTechnicalMetadata() {
        val record = requireNotNull(weatherPresentation(sample))
        assertEquals("Iowa City, Iowa · 31°F", record.title)
        assertEquals(CurrentConditions("31", "Overcast", "6"), record.current)
        assertEquals(ForecastSummary("Mon, Dec 28", "Overcast", "44", "25", 1), record.forecast.single())
        assertEquals(1, Regex("overcast", RegexOption.IGNORE_CASE).findAll(record.body).count())
        for (value in listOf("6 mph", "44°F", "25°F", "1%")) assertTrue(value, record.body.contains(value))
        assertFalse(record.body.contains("Model time"))
        assertTrue(record.detail.contains("United States"))
        assertTrue(record.detail.contains("7:30 PM GMT-6"))
        val audible = spokenText(sample)
        for (value in listOf("31 degrees Fahrenheit", "6 miles per hour", "44 degrees Fahrenheit", "25 degrees Fahrenheit", "1 percent"))
            assertTrue(value, audible.contains(value))
        assertFalse(audible.contains("Open-Meteo"))
        assertFalse(audible.contains("Model time"))
        assertFalse(audible.contains("United States"))
    }

    @Test fun noInventedWeatherData() {
        assertNull(weatherPresentation(sample.replace("Now 31°F","Temperature 31°F")))
        assertNull(weatherPresentation(sample.replace("1%", "101%")))
        val missing = requireNotNull(weatherPresentation(sample.replace("Peak chance of precipitation 1%", "Precipitation chance unavailable")))
        assertTrue(missing.body.contains("unavailable"))
        val rain = requireNotNull(weatherPresentation(sample.replace("Overcast · High", "Rain · High")))
        assertTrue(rain.body.contains("rain"))
        assertTrue(rain.body.contains("overcast"))
    }

    @Test fun rangeAndFollowupUseOnlyTheLatestWeatherTurn() {
        val turn = Turn("what's the weather", sample, "Open-Meteo")
        assertEquals(WeatherQuery("Iowa City, Iowa", 1), followupWeather("What about tomorrow?", turn))
        assertEquals(WeatherQuery("Iowa City, Iowa", 0, 10), followupWeather("Show me the next ten days.", turn))
        assertEquals(WeatherQuery("Iowa City, Iowa", 0), followupWeather("Is it going to rain?", turn))
        assertNull(followupWeather("Tomorrow?", turn.copy(via = "Local model")))
        assertNull(followupWeather("What about tomorrow and send an email", turn))
        assertNull(followupWeather("weather near me", turn))
        val range = """Iowa City, Iowa, United States · 2-day forecast
Mon, Dec 28 · Overcast · High 44°F, low 25°F · 1% precipitation
Tue, Dec 29 · Clear · High 36°F, low 18°F
Open-Meteo · Model time Dec 28, 7:30 PM GMT-6"""
        val presentation = requireNotNull(weatherPresentation(range))
        assertEquals(2, presentation.forecast.size)
        assertEquals(1, presentation.forecast[0].precipitation)
        assertNull(presentation.forecast[1].precipitation)
        assertTrue(presentation.body.contains("Mon, Dec 28"))
        assertTrue(presentation.body.contains("18°F"))
        assertTrue(presentation.body.contains("unavailable"))
        assertFalse(presentation.speech.contains("Model time"))
    }

    @Test fun sourcedAIWeatherFollowupsUseOnlyExplicitLocation() {
        val source = weatherSearchSource(WEB_LABEL + "OpenAI", "Iowa City, Iowa")
        val answer = "Sourced answer." + SOURCES + "https://example.org/weather"
        val prior = Turn("What's the weather?", answer, source)
        assertEquals(WeatherQuery("Iowa City, Iowa", 1), followupWeather("What about tomorrow?", prior))
        assertEquals(WeatherQuery("Iowa City, Iowa", 0, 10), followupWeather("next ten days", prior.copy(question = "What about tomorrow?")))
        assertNull(followupWeather("Tomorrow?", prior.copy(answer = "Unverified")))
        assertNull(followupWeather("Tomorrow?", prior.copy(via = WEB_LABEL + "OpenAI")))
        assertNull(followupWeather("weather near me", prior))
        assertEquals("weather in Austin", explicitWeatherSearch("weather in Austin", WeatherQuery("Austin", 0)))
        val prompt = explicitWeatherSearch("What about tomorrow?", WeatherQuery("Iowa City, Iowa", 1))
        assertTrue(prompt.contains("Iowa City, Iowa tomorrow"))
        assertTrue(prompt.contains("What about tomorrow?"))
    }

    @Test fun repeatedProseOnlyAndSpeechUnitsAreConservative() {
        val line = "The weather forecast is available in your conversation."
        assertEquals(line, conversationalProse("$line\n\n$line"))
        val code = "```kotlin\nval x = 2 * 3\nval x = 2 * 3\n```"
        assertEquals(code, conversationalProse(code))
        val table = "A | B\n\nA | B"
        assertEquals(table, conversationalProse(table))
        val quote = "“A deliberately duplicated phrase in the quotation.”"
        assertEquals("$quote\n\n$quote", conversationalProse("$quote\n\n$quote"))
        assertEquals("minus 5 degrees Celsius and 1 mile per hour.", spokenText("-5°C and 1 mph."))
        assertEquals("20 percent", spokenText("20%"))
        assertEquals("The result is 5 * 7.", spokenText("The result is 5 * 7."))
        assertEquals("Statement." , spokenText("Statement." + SOURCES + "https://example.org"))
        assertEquals("Code is shown in chat.", spokenText(code))
    }
}
