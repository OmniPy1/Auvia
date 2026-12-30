package dev.auvia

import java.util.Locale

/**
 * A presentation-only view of a saved answer. The original answer stays in storage and export,
 * including its full location, measurements, provenance, and model timestamp.
 */
internal data class WeatherPresentation(val title: String, val body: String, val detail: String,
    val speech: String, val place: String, val dateLabel: String = "",
    val forecast: List<ForecastSummary> = emptyList(), val current: CurrentConditions? = null)
internal data class ForecastSummary(val date: String, val condition: String, val high: String,
    val low: String, val precipitation: Int?)
internal data class CurrentConditions(val temperature: String, val condition: String, val wind: String)

private val modelTime = Regex("""Open-Meteo · Model time (.{1,100})""")
private val dayHeading = Regex("""(.{1,180}) · (Today|Tomorrow) \(([^\n]{1,40})\)""")
private val rangeHeading = Regex("""(.{1,180}) · (\d{1,2})-day forecast""")
private val currentLine = Regex("""Now (-?\d+)°F · (.{1,60}) · Wind (\d+) mph""")
private val dayLine = Regex("""(.{1,60}) · High (-?\d+)°F · Low (-?\d+)°F""")
private val tomorrowWind = Regex("""Winds up to (\d+) mph""")
private val chanceLine = Regex("""Peak chance of precipitation (\d{1,3})%""")
private val rangeLine = Regex("""(.{1,40}) · (.{1,60}) · High (-?\d+)°F, low (-?\d+)°F(?: · (\d{1,3})% precipitation)?""")

// Trim the country when a state and city are supplied, keeping the complete label in Details.
private fun concisePlace(place: String): String =
    if (place == "Nearby") "Your area" else if (place.count { it == ',' } > 1) place.removeSuffix(", United States") else place

private fun conditionWord(value: String): String = when (value) {
    "Rain" -> "raining"
    "Heavy rain" -> "raining heavily"
    "Freezing rain" -> "experiencing freezing rain"
    "Snow" -> "snowing"
    "Heavy snow" -> "snowing heavily"
    "Fog" -> "foggy"
    "Drizzle" -> "drizzling"
    "Freezing drizzle" -> "experiencing freezing drizzle"
    "Rain showers", "Snow showers", "Thunderstorms", "Thunderstorms with hail" -> value.lowercase(Locale.ROOT) + " in the area"
    else -> value.lowercase(Locale.ROOT)
}

private fun conditionSentence(value: String): String =
    when (value) {
        "Conditions unavailable" -> "Current conditions are unavailable."
        "Rain showers", "Snow showers", "Thunderstorms", "Thunderstorms with hail" ->
            "There are " + conditionWord(value) + "."
        "Freezing rain", "Freezing drizzle" -> "There is " + value.lowercase(Locale.ROOT) + "."
        else -> "It's currently " + conditionWord(value) + "."
    }

/**
 * Recognize only the app's established, validated Open-Meteo record layout. Unknown shapes are
 * left untouched. This also makes older saved answers benefit without a storage migration.
 */
internal fun weatherPresentation(raw: String): WeatherPresentation? {
    val lines = raw.trimEnd().lines()
    if (lines.size !in 3..18) return null
    val time = modelTime.matchEntire(lines.last())?.groupValues?.get(1) ?: return null
    val heading = dayHeading.matchEntire(lines.first())
    if (heading != null) {
        val (place, period, date) = heading.destructured
        val today = period == "Today"
        if (lines.size != 5) return null
        val daily = dayLine.matchEntire(lines[if (today) 2 else 1]) ?: return null
        val (forecast, high, low) = daily.destructured
        val chance = chanceLine.matchEntire(lines[3])?.groupValues?.get(1)?.toIntOrNull()
        if (chance == null && lines[3] != "Precipitation chance unavailable" ||
            chance != null && chance !in 0..100) return null
        val chanceText = when {
            chance == null -> "Precipitation chance is unavailable."
            chance == 0 -> "The maximum chance of precipitation is 0%."
            chance in 1..5 -> "There's very little chance of precipitation, up to ${chance}%."
            else -> "The chance of precipitation reaches ${chance}%."
        }
        val name = concisePlace(place)
        val detail = "$place\n$period ($date)\nModel time $time"
        val highLow = "$period's high is $high°F, with a low of $low°F."
        if (today) {
            val match = currentLine.matchEntire(lines[1]) ?: return null
            val (temp, current, wind) = match.destructured
            val dailyExtra = if (forecast == current) "" else if (forecast == "Conditions unavailable")
                " Conditions for the rest of the day are unavailable."
            else " The day's forecast is ${forecast.lowercase(Locale.ROOT)}."
            val currentText = conditionSentence(current)
            val body = "$currentText Winds are around $wind mph. $highLow$dailyExtra $chanceText"
            val speech = "It's $temp°F in $name. $body"
            return WeatherPresentation("$name · $temp°F", body, detail, speech, place, date,
                listOf(ForecastSummary(date, forecast, high, low, chance)), CurrentConditions(temp, current, wind))
        }
        val wind = tomorrowWind.matchEntire(lines[2])?.groupValues?.get(1) ?: return null
        val forecastText = if (forecast == "Conditions unavailable") "Tomorrow's conditions are unavailable."
            else "Expect ${forecast.lowercase(Locale.ROOT)} tomorrow."
        val body = "$forecastText $highLow Winds may reach $wind mph. $chanceText"
        return WeatherPresentation("$name · Tomorrow", body, detail, "For $name, $body", place, date,
            listOf(ForecastSummary(date, forecast, high, low, chance)))
    }

    val range = rangeHeading.matchEntire(lines.first()) ?: return null
    val (place, countText) = range.destructured
    val count = countText.toIntOrNull()?.takeIf { it in 2..16 } ?: return null
    if (lines.size != count + 2) return null
    val title = "${concisePlace(place)} · $count-day forecast"
    val forecast = lines.subList(1, lines.lastIndex).map { line ->
        val row = rangeLine.matchEntire(line) ?: return null
        val (date, state, high, low, chance) = row.destructured
        if (chance.isNotEmpty() && (chance.toIntOrNull() ?: -1) !in 0..100) return null
        ForecastSummary(date, state, high, low, chance.toIntOrNull())
    }
    val rows = forecast.map { row ->
        val precipitation = row.precipitation?.let { "Chance of precipitation reaches $it%." }
            ?: "Precipitation chance unavailable."
        "${row.date}: ${row.condition}, high ${row.high}°F and low ${row.low}°F. $precipitation"
    }
    return WeatherPresentation(title, rows.joinToString("\n\n"), "$place\nModel time $time",
        "Here's the $count-day forecast for ${concisePlace(place)}. " + rows.joinToString(" "), place,
        forecast = forecast)
}

/** Conservative deduplication of exact adjacent substantial prose paragraphs only.
 *  Formatting, source code, numbers, tables, poetry, quoted text and repeated list items stay intact.
 */
internal fun conversationalProse(raw: String): String {
    if (raw.length > 32_000 || raw.contains("```") || raw.contains("~~~")) return raw
    val blocks = raw.split(Regex("""\n\s*\n"""))
    if (blocks.size < 2) return raw
    val kept = ArrayList<String>(blocks.size)
    for (block in blocks) {
        val prose = block.trim()
        val safe = prose.length >= 36 && prose.endsWith('.') && prose.none { it.isDigit() || it in "`|#*<>_=;\n“”\"" } &&
            prose.firstOrNull()?.isLetter() == true
        if (!safe || kept.lastOrNull()?.trim() != prose) kept.add(block)
    }
    return if (kept.size == blocks.size) raw else kept.joinToString("\n\n")
}

internal fun sourceFreeAnswer(raw: String): String {
    val marker = raw.lastIndexOf(SOURCES)
    if (marker < 0) return raw
    val links = raw.substring(marker + SOURCES.length).lines()
    if (links.isEmpty() || links.size > RESEARCH_SOURCE_MAX || !links.all(::safeWebLink)) return raw
    val body = raw.substring(0, marker)
    val evidence = body.lastIndexOf(RESEARCH_EVIDENCE)
    return if (evidence >= 0 && parseResearchEvidence(body.substring(evidence + RESEARCH_EVIDENCE.length), links) != null)
        body.substring(0, evidence) else body
}
