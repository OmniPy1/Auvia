package dev.auvia

import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import org.json.JSONObject

// Only fixed place categories can reach the map service. Never interpolate speech into a map query.
internal enum class NearbyKind(val label: String, val filter: String) {
    SHOPS("stores", """["shop"]["shop"!~"^(vacant|no|closed)$"]"""),
    GROCERIES("grocery stores", """["shop"~"^(supermarket|convenience|greengrocer|grocery)$"]"""),
    RESTAURANTS("restaurants", """["amenity"~"^(restaurant|fast_food)$"]"""),
    COFFEE("cafés", """["amenity"="cafe"]"""),
    PHARMACIES("pharmacies", """["amenity"="pharmacy"]"""),
    FUEL("gas stations", """["amenity"="fuel"]""")
}

private val nearRequest = Regex(
    """(?ix)^(?:please\ )?(?:(?:can|could)\ you\ )?
       (?:(?:what|which|where\ are|show\ me|find(?:\ me)?|are\ there(?:\ any)?)\ )?
       (?:some\ |the\ )?(stores?|shops?|grocery\ stores?|supermarkets?|restaurants?|coffee\ shops?|caf[eé]s?|pharmacies|pharmacy|gas\ stations?)
       (?:\ (?:are|is|can\ i\ find))?\ (?:around\ me|near\ me|close\ to\ me|nearby|around\ here|in\ my\ area)$"""
)

internal fun nearbyKind(text: String): NearbyKind? {
    if (text.length !in 1..160 || text.any(Char::isISOControl)) return null
    val match = nearRequest.matchEntire(toolInput(text)) ?: return null
    return when (match.groupValues[1].lowercase().substringBefore(' ')) {
        "store", "stores", "shop", "shops" -> NearbyKind.SHOPS
        "grocery", "supermarket", "supermarkets" -> NearbyKind.GROCERIES
        "restaurant", "restaurants" -> NearbyKind.RESTAURANTS
        "coffee", "cafe", "café", "cafes", "cafés" -> NearbyKind.COFFEE
        "pharmacy", "pharmacies" -> NearbyKind.PHARMACIES
        "gas" -> NearbyKind.FUEL
        else -> null
    }
}

// Only coarse, recent fixes are used; never store or send the original device coordinate.
internal fun approximatePlace(lat: Double, lon: Double, ageMillis: Long, accuracyMeters: Float): WeatherPlace? {
    if (lat !in -90.0..90.0 || lon !in -180.0..180.0 ||
        ageMillis !in 0..120_000 || !accuracyMeters.isFinite() || accuracyMeters !in 0f..5000f) return null
    return WeatherPlace("Nearby", round(lat * 100) / 100, round(lon * 100) / 100)
}

private const val RADIUS = 5000

internal fun mapSearch(kind: NearbyKind, place: WeatherPlace): String {
    val lat = round(place.lat * 100) / 100
    val lon = round(place.lon * 100) / 100
    return """[out:json][timeout:9];nwr${kind.filter}["name"](around:$RADIUS,$lat,$lon);out center 100;"""
}

internal fun nearbyAnswer(raw: String, kind: NearbyKind, place: WeatherPlace): VoiceResult {
    val root = JSONObject(raw)
    require(!root.has("remark"))
    val rows = root.getJSONArray("elements")
    require(rows.length() <= 100)
    data class Match(val name: String, val meters: Double, val page: String)
    val results = (0 until rows.length()).mapNotNull { index ->
        val element = rows.optJSONObject(index) ?: return@mapNotNull null
        val name = element.optJSONObject("tags")?.optString("name")?.trim().orEmpty()
        val type = element.optString("type")
        val id = element.optLong("id")
        if (name.length !in 1..100 || name.any(Char::isISOControl) || name.contains("://") ||
            id <= 0 || type !in setOf("node", "way", "relation")) return@mapNotNull null
        val position = element.optJSONObject("center") ?: element
        val lat = position.optDouble("lat")
        val lon = position.optDouble("lon")
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return@mapNotNull null
        val a = sin(Math.toRadians(lat - place.lat) / 2).pow(2) +
            cos(Math.toRadians(place.lat)) * cos(Math.toRadians(lat)) * sin(Math.toRadians(lon - place.lon) / 2).pow(2)
        val distance = 12_742_000 * asin(sqrt(a.coerceIn(0.0, 1.0)))
        if (distance > RADIUS) return@mapNotNull null
        Match(name, distance, "https://www.openstreetmap.org/$type/$id")
    }.sortedBy { it.meters }.distinctBy { it.name.lowercase() }.take(4)
    val answer = buildString {
        if (results.isEmpty()) {
            append("No mapped ${kind.label} found within about 3 miles of your approximate location.")
        } else {
            appendLine("Nearby ${kind.label} · approximate straight-line distances")
            results.forEach {
                val miles = it.meters / 1609.344
                val label = if (miles < 0.5) "under half a mile" else String.format(Locale.US, "%.1f mi", miles)
                appendLine("${it.name} · $label")
            }
        }
        append("\n© OpenStreetMap contributors")
        append(SOURCES)
        append(if (results.isEmpty()) "https://www.openstreetmap.org/copyright" else results.joinToString("\n") { it.page })
    }
    return VoiceResult(answer, WEB_LABEL + "OpenStreetMap")
}

internal object Nearby {
    private val client = networkPolicy.builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(16, TimeUnit.SECONDS).build()

    suspend fun search(kind: NearbyKind, place: WeatherPlace): VoiceResult = withContext(Dispatchers.IO) {
        val request = okhttp3.Request.Builder().url("https://overpass-api.de/api/interpreter")
            .header("User-Agent", "Auvia/" + BuildConfig.VERSION_NAME + " (private Android; https://github.com/OmniPy1/Auvia)")
            .post(FormBody.Builder().add("data", mapSearch(kind, place)).build()).build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful)
            val source = requireNotNull(response.body).source()
            check(!source.request(512L * 1024 + 1))
            nearbyAnswer(source.readUtf8(), kind, place)
        }
    }
}
