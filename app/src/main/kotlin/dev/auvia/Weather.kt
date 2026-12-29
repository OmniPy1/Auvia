package dev.auvia

import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.Request
import org.json.JSONObject

internal data class WeatherQuery(val city: String, val day: Int, val days: Int = 1) {
    init { require(day in 0..1 && days in 1..16 && (day == 0 || days == 1)) }
}
internal data class WeatherPlace(val label: String, val lat: Double, val lon: Double) {
    init {
        require(lat in -90.0..90.0 && lon in -180.0..180.0)
    }
}

private val weatherHead = Regex(
    """(?ix)^
       (?:hey\s+auvia,?\s+)?(?:please\s+)?
       (?:(?:can|could|would)\s+you\s+(?:please\s+)?)?
       (?:(?:tell\s+me|show\s+me|give\s+me|check|get|look\s+up)\s+)?
       (?:
         (?:(?:what|how)(?:'s|s|\s+is|\s+will)\s+)?
         (?:the\s+)?(?:(?:today|tomorrow)(?:'s|s)?\s+)?(?:current\s+|local\s+)?
         (?:weather(?:\s+forecast)?|forecast|temp(?:erature)?|chances?\s+of\s+(?:rain|snow))
         (?:\s+(?:going\s+to\s+be|be|looking|look))?(?:\s+like)?
         |what(?:'s|s|\s+is)\s+it\s+like\s+outside
         |how\s+(?:hot|cold|warm|windy)\s+is\s+it
         |(?:will\s+it|is\s+it\s+(?:going\s+to|gonna))\s+(?:rain|snow|storm)
         |is\s+it\s+(?:raining|snowing|storming|windy|sunny|cloudy)
       )(?=\s|$)"""
)
private val localWords = Regex("""(?i)(?:outside|out|here|near me|around me|around here|where i am|in my area|at my location|for my location|in my location)""")
private val dayNames = listOf("two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
    "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen")
private val forecastSpan = Regex("""(?i)\b(?:for )?(?:the )?(?:next )?([2-9]|1[0-6]|\p{L}+)[ -]days?\b""")
private val whenWords = Regex("""(?i)\b(?:today|tomorrow|right now|now)\b""")
private val cityShape = Regex("""[\p{L}][\p{L}\p{M}.'-]*(?:,? [\p{L}][\p{L}\p{M}.'-]*){0,6}|[0-9]{5}""")
private val nonCity = Regex(
    """(?i)\b(?:my|me|our|your|you|i|it|this|that|is|was|will|would|can|should|the|to|with|and|but|about|for|like|at|on|if|when|where|why|how|what|next|week|weekend|yesterday|tonight|morning|afternoon|evening|monday|tuesday|wednesday|thursday|friday|saturday|sunday|weather|forecast|app|api|code|data|story|poem|song|book|movie|report|meaning|definition|example|history|model|password|email|phone|address|home|work|school|office|area|location|outside|here)\b"""
)

internal fun weatherQuery(text: String): WeatherQuery? {
    if (text.length > 160 || text.any { it == '\n' || it == '\r' }) return null
    var input = withoutLead(text)
    // Handle both “the ten-day forecast” and “weather for the 10 days”.
    val span = forecastSpan.find(input)
    var count = 1
    if (span != null) {
        val number = span.groupValues[1].lowercase()
        count = number.toIntOrNull() ?: (dayNames.indexOf(number) + 2)
        if (count !in 2..16 || whenWords.containsMatchIn(input)) return null
        input = input.removeRange(span.range).replace("  ", " ").trim()
    }
    val head = weatherHead.find(input)?.value ?: return null
    val days = whenWords.findAll(input).map { it.value.equals("tomorrow", true) }.toSet()
    if (days.size > 1) return null
    val day = if (true in days) 1 else 0
    var rest = input.drop(head.length).trim()
    rest = rest.replace(Regex("(?i)^(?:for )?(?:today|tomorrow|right now|now)(?: |$)"), "")
        .replace(Regex("(?i)(?:^| )(?:for )?(?:today|tomorrow|right now|now)$"), "")
        .replace(Regex("(?i)^outside "), "").trim()
    if (rest.isEmpty() || localWords.matches(rest)) return WeatherQuery("", day, count)
    val city = rest.replace(Regex("(?i)^(?:in|for|near|around|at) "), "")
        .replace(Regex(", *"), ", ")
    // Only allow a bare place for the short command form, e.g. "weather Iowa City".
    if (city == rest && !head.equals("weather", true) && !head.equals("forecast", true)) return null
    if (!validCity(city)) return null
    return WeatherQuery(city, day, count)
}

internal fun validCity(city: String) = city.length in 2..70 && city.count { it == ',' } <= 1 &&
    cityShape.matches(city) && !nonCity.containsMatchIn(city.replace(Regex("(?i),? ME$"), "")) && !whenWords.containsMatchIn(city)

// Geocoding accepts "city, state". Speech recognition often omits that comma.
private val states = (
    "Alabama|Alaska|Arizona|Arkansas|California|Colorado|Connecticut|Delaware|Florida|Georgia|" +
    "Hawaii|Idaho|Illinois|Indiana|Iowa|Kansas|Kentucky|Louisiana|Maine|Maryland|Massachusetts|" +
    "Michigan|Minnesota|Mississippi|Missouri|Montana|Nebraska|Nevada|New Hampshire|New Jersey|" +
    "New Mexico|New York|North Carolina|North Dakota|Ohio|Oklahoma|Oregon|Pennsylvania|" +
    "Rhode Island|South Carolina|South Dakota|Tennessee|Texas|Utah|Vermont|Virginia|Washington|" +
    "West Virginia|Wisconsin|Wyoming|District of Columbia|" +
    "AL|AK|AZ|AR|CA|CO|CT|DE|FL|GA|HI|ID|IL|IN|IA|KS|KY|LA|ME|MD|MA|MI|MN|MS|MO|MT|NE|" +
    "NV|NH|NJ|NM|NY|NC|ND|OH|OK|OR|PA|RI|SC|SD|TN|TX|UT|VT|VA|WA|WV|WI|WY|DC"
).split('|').sortedByDescending { it.length }

internal fun geocodingName(city: String): String {
    require(validCity(city))
    if (',' in city || states.any { city.equals(it, true) }) return city
    val suffix = states.firstOrNull { city.endsWith(" $it", true) } ?: return city
    return city.dropLast(suffix.length + 1) + ", " + suffix
}

internal fun weatherPlaces(raw: String, search: String): List<WeatherPlace> {
    val data = JSONObject(raw)
    if (data.optBoolean("error")) throw IOException("Location search failed")
    val results = data.optJSONArray("results") ?: return emptyList()
    val candidates = (0 until results.length()).map { i ->
        val row = results.getJSONObject(i)
        val name = row.getString("name")
        val label = listOf(name, row.optString("admin1"), row.optString("country"))
            .filter { it.isNotBlank() }.distinct().joinToString(", ")
        name to WeatherPlace(label, row.getDouble("latitude"), row.getDouble("longitude"))
    }
    // A prefix search for a city may also return its parks and airport.
    val exact = candidates.filter { it.first.equals(search.substringBefore(','), true) }
    return exact.ifEmpty { candidates }.map { it.second }.distinct().take(6)
}

internal object Weather {
    private val http = networkPolicy.builder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(12, TimeUnit.SECONDS).connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS).build()

    private fun fetch(url: HttpUrl): String {
        val request = Request.Builder().url(url).header("Accept", "application/json").build()
        return http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Weather service returned HTTP ${response.code}")
            val body = response.body ?: throw IOException("No weather response")
            val source = body.source()
            // Enforce the limit on decompressed bytes, including chunked bodies.
            if (source.request(128L * 1024 + 1)) throw IOException("Weather response too large")
            source.readUtf8()
        }
    }

    suspend fun places(city: String): List<WeatherPlace> = withContext(Dispatchers.IO) {
        val search = geocodingName(city.trim().replace('’', '\'').replace(Regex(", *"), ", "))
        val url = HttpUrl.Builder().scheme("https").host("geocoding-api.open-meteo.com")
            .addPathSegments("v1/search").addQueryParameter("name", search)
            .addQueryParameter("count", "12").addQueryParameter("language", "en").build()
        weatherPlaces(fetch(url), search)
    }

    suspend fun forecast(place: WeatherPlace, day: Int, days: Int = 1): String = withContext(Dispatchers.IO) {
        require(day in 0..1 && days in 1..16 && (day == 0 || days == 1))
        val url = HttpUrl.Builder().scheme("https").host("api.open-meteo.com")
            .addPathSegments("v1/forecast")
            .addQueryParameter("latitude", place.lat.toString())
            .addQueryParameter("longitude", place.lon.toString())
            .addQueryParameter("timezone", "auto").addQueryParameter("forecast_days", (day + days).toString())
            .addQueryParameter("temperature_unit", "fahrenheit").addQueryParameter("wind_speed_unit", "mph")
            .addQueryParameter("current", "temperature_2m,weather_code,wind_speed_10m")
            .addQueryParameter("daily", "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max")
            .build()
        forecastText(fetch(url), place, day, days)
    }
}

private fun condition(code: Int) = when (code) {
    0 -> "Clear"
    1 -> "Mostly clear"
    2 -> "Partly cloudy"
    3 -> "Overcast"
    45, 48 -> "Fog"
    51, 53, 55 -> "Drizzle"
    56, 57 -> "Freezing drizzle"
    61, 63 -> "Rain"
    65 -> "Heavy rain"
    66, 67 -> "Freezing rain"
    71, 73, 77 -> "Snow"
    75 -> "Heavy snow"
    80, 81, 82 -> "Rain showers"
    85, 86 -> "Snow showers"
    95, 97 -> "Thunderstorms"
    96, 99 -> "Thunderstorms with hail"
    else -> "Conditions unavailable"
}

internal fun forecastText(raw: String, place: WeatherPlace, day: Int, days: Int = 1): String {
    require(day in 0..1 && days in 1..16 && (day == 0 || days == 1))
    val response = JSONObject(raw)
    val current = response.getJSONObject("current")
    val daily = response.getJSONObject("daily")
    val date = LocalDate.parse(daily.getJSONArray("time").getString(day))
    val now = LocalDateTime.parse(current.getString("time"))
    require(date == now.toLocalDate().plusDays(day.toLong()))
    val zone = response.optString("timezone_abbreviation").ifBlank { response.getString("timezone") }
    fun value(key: String, index: Int = day) = daily.getJSONArray(key).getDouble(index).roundToInt()
    fun precipitation(index: Int) = daily.optJSONArray("precipitation_probability_max")?.optDouble(index)
        ?.takeIf { it in 0.0..100.0 }?.roundToInt()
    val chance = precipitation(day)
    val format = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
    val dateLabel = date.format(format)
    val time = now.format(DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.US))
    val period = if (day == 0) "Today" else "Tomorrow"
    if (days > 1) return buildString {
        appendLine("${place.label} · $days-day forecast")
        for (i in 0 until days) {
            val row = LocalDate.parse(daily.getJSONArray("time").getString(i))
            require(row == date.plusDays(i.toLong()))
            append("${row.format(format)} · ${condition(value("weather_code", i))}")
            append(" · High ${value("temperature_2m_max", i)}°F, low ${value("temperature_2m_min", i)}°F")
            precipitation(i)?.let { append(" · $it% precipitation") }
            appendLine()
        }
        append("Open-Meteo · Model time $time $zone")
    }
    return buildString {
        appendLine("${place.label} · $period ($dateLabel)")
        if (day == 0) {
            val temp = current.getDouble("temperature_2m").roundToInt()
            val wind = current.getDouble("wind_speed_10m").roundToInt()
            appendLine("Now $temp°F · ${condition(current.getInt("weather_code"))} · Wind $wind mph")
        }
        appendLine("${condition(value("weather_code"))} · High ${value("temperature_2m_max")}°F · Low ${value("temperature_2m_min")}°F")
        if (day == 1) appendLine("Winds up to ${value("wind_speed_10m_max")} mph")
        appendLine(if (chance != null) "Peak chance of precipitation $chance%" else "Precipitation chance unavailable")
        append("Open-Meteo · Model time $time $zone")
    }
}

private const val WEATHER_LOCATION = " · Weather location: "

/** Only a city that was explicitly supplied to a successful AI search is kept.
 * Never infer a location from generated answer prose or precise device coordinates. */
internal fun weatherSearchSource(source: String, city: String?): String =
    if (source.startsWith(WEB_LABEL) && city != null && validCity(city)) source + WEATHER_LOCATION + city else source

internal fun priorWeatherCity(turn: Turn): String? {
    if (turn.via.startsWith(WEB_LABEL) && turn.sourceLinks().isNotEmpty()) {
        val stored = turn.via.substringAfter(WEATHER_LOCATION, "")
        if (validCity(stored)) return stored
        // Earlier native-search builds stored only the original question.
        return (weatherQuery(turn.question) ?: weatherQuery(toolInput(turn.question)))?.city?.takeIf(::validCity)
    }
    if (!turn.via.startsWith("Open-Meteo")) return null
    val prior = weatherPresentation(turn.answer) ?: return null
    return when {
        prior.place == "Nearby" -> ""
        validCity(prior.place.removeSuffix(", United States")) -> prior.place.removeSuffix(", United States")
        else -> weatherQuery(turn.question)?.city?.takeIf { it.isNotBlank() }
    }
}

internal fun explicitWeatherSearch(question: String, query: WeatherQuery): String {
    require(validCity(query.city))
    val span = if (query.days > 1) "for the next ${query.days} days" else if (query.day == 1) "tomorrow" else "today"
    val direct = weatherQuery(question) ?: weatherQuery(toolInput(question))
    return if (direct?.city == query.city) question
        else "Weather in ${query.city} $span. Answer this question: $question"
}

/** Interpret short, unambiguous follow-ups only after a completed weather lookup. */
internal fun followupWeather(text: String, previous: Turn?): WeatherQuery? {
    if (previous == null || text.length !in 1..100 || text.any { it.isISOControl() }) return null
    val city = priorWeatherCity(previous) ?: return null
    val request = withoutLead(text)
    val unqualified = weatherQuery(request)
    if (unqualified != null && unqualified.city.isBlank()) {
        // An explicitly local request belongs to the user's current approximate position.
        if (Regex("(?i)\\b(?:here|outside|near me|around me|where i am|my location|my area)\\b").containsMatchIn(request)) return null
        if (Regex("(?i)\\b(?:today|tomorrow|rain|snow|storm|precipitation|days?)\\b").containsMatchIn(request))
            return unqualified.copy(city = city)
    }
    val day = when {
        request.equals("tomorrow", true) || request.equals("what about tomorrow", true) ||
            request.equals("how about tomorrow", true) -> 1
        request.equals("today", true) || request.equals("what about today", true) ||
            request.equals("how about today", true) -> 0
        else -> null
    }
    if (day != null) return WeatherQuery(city, day)
    val span = Regex("""(?i)^(?:(?:show|give|tell) me |what about |how about )?(?:the )?(?:next )?([2-9]|1[0-6]|\p{L}+)[ -]days?(?: forecast)?$""").matchEntire(request)
        ?: return null
    val count = span.groupValues[1].lowercase().let { it.toIntOrNull() ?: (dayNames.indexOf(it) + 2) }
    if (count !in 2..16) return null
    return WeatherQuery(city, 0, count)
}
