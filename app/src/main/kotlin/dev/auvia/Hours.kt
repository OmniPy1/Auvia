package dev.auvia

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray

private val hoursLead = listOf(
    Regex("""(?i)^(?:please\s+)?(?:what(?:'s| is| are)\s+the\s+)?(?:opening|business|store)\s+hours\s+(?:for|of|at)\s+(.+)$"""),
    Regex("""(?i)^(?:please\s+)?hours\s+(?:for|of|at)\s+(.+)$"""),
    Regex("""(?i)^(?:please\s+)?(?:is|are)\s+(.+?)\s+open(?:\s+now)?$"""),
    Regex("""(?i)^(?:please\s+)?what time does\s+(.+?)\s+(?:open|close)(?:\s+today)?$""")
)

/** A place the user asked about. Ordinary questions stay with the model. */
internal fun hoursPlace(text: String): String? {
    if (text.length !in 1..160 || text.any { it == '\n' || it == '\r' }) return null
    val input = withoutLead(text)
    val place = hoursLead.firstNotNullOfOrNull { it.find(input)?.groupValues?.getOrNull(1)?.trim() } ?: return null
    if (place.length !in 2..80 || !place.any { it.isLetter() }) return null
    if (place.any { it.isISOControl() || it == '#' || it == '?' }) return null
    if (place.contains("://") || place.contains("http", ignoreCase = true)) return null
    return place
}

internal data class PlaceHours(val name: String, val hours: String, val page: String)

internal fun hoursChoices(raw: String): List<PlaceHours> {
    val rows = JSONArray(raw)
    require(rows.length() in 1..5)
    return List(rows.length()) { index ->
        val item = rows.getJSONObject(index)
        val name = item.getString("display_name").substringBefore(",").trim()
        val kind = item.getString("osm_type")
        val id = item.getLong("osm_id")
        require(name.length in 1..120 && name.none { it.isISOControl() })
        require(kind == "node" || kind == "way" || kind == "relation")
        require(id > 0)
        val published = item.optJSONObject("extratags")?.optString("opening_hours").orEmpty().trim()
        val hours = if (published.length in 1..200 && published.none { it.isISOControl() }) published else ""
        PlaceHours(name, hours, "https://www.openstreetmap.org/$kind/$id")
    }
}

internal fun chooseHours(places: List<PlaceHours>): PlaceHours {
    require(places.isNotEmpty())
    return places.firstOrNull { it.hours.isNotBlank() } ?: places.first()
}

internal fun hoursAnswer(place: PlaceHours): String {
    val line = if (place.hours.isBlank())
        "OpenStreetMap has no published opening hours for this place. Nothing was guessed."
    else "Published opening hours: " + place.hours
    return place.name + "\n" + line + "\n\nSource: " + place.page +
        "\nThis is the first matching place with published hours, or the first match if none list hours. Hours can be wrong or out of date."
}

internal object Hours {
    private val http = OkHttpClient.Builder()
        .followRedirects(true).followSslRedirects(true).retryOnConnectionFailure(false)
        .callTimeout(12, TimeUnit.SECONDS).connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS).build()

    suspend fun lookup(place: String): String = withContext(Dispatchers.IO) {
        val safe = hoursPlace("hours for $place") ?: throw IllegalArgumentException("Place rejected")
        val url = "https://nominatim.openstreetmap.org/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", safe)
            .addQueryParameter("format", "jsonv2")
            .addQueryParameter("extratags", "1")
            .addQueryParameter("limit", "5")
            .build()
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Auvia/" + BuildConfig.VERSION_NAME + " (private Android; https://github.com/OmniPy1/Auvia)")
            .build()
        http.newCall(request).execute().use { response ->
            if (response.request.url.host != "nominatim.openstreetmap.org") throw IOException("OpenStreetMap redirect left the expected host")
            if (!response.isSuccessful) throw IOException("OpenStreetMap returned HTTP ${response.code}")
            val body = response.body ?: throw IOException("No OpenStreetMap response")
            val source = body.source()
            if (source.request(256L * 1024 + 1)) throw IOException("OpenStreetMap response too large")
            hoursAnswer(chooseHours(hoursChoices(source.readUtf8())))
        }
    }
}
