package dev.auvia

import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

private val wikiLead = listOf(
    Regex("""(?i)^(?:please\s+)?(?:look\s+up\s+|search\s+|find\s+|define\s+)?wikipedia(?:\s+(?:for|about))?\s+(.+)$"""),
    Regex("""(?i)^(?:please\s+)?(?:look\s+up\s+|search\s+|find\s+|what\s+is\s+|who\s+is\s+|who\s+was\s+|define\s+)(.+?)\s+(?:on|in|from)\s+wikipedia$""")
)

/** A topic the user explicitly asked Wikipedia for. Ordinary questions stay with the model. */
internal fun wikiTopic(text: String): String? {
    if (text.length !in 1..160 || text.any { it == '\n' || it == '\r' }) return null
    val input = withoutLead(text)
    val topic = wikiLead.firstNotNullOfOrNull { pattern ->
        pattern.find(input)?.groupValues?.getOrNull(1)?.trim()
    } ?: return null
    if (topic.length !in 2..80 || !topic.any { it.isLetter() }) return null
    if (topic.any { it.isISOControl() || it == '/' || it == '\\' || it == '#' || it == '?' }) return null
    if (topic.contains("://") || topic.contains("http", ignoreCase = true)) return null
    return topic
}

internal fun wikiSummaryText(raw: String): String {
    val json = JSONObject(raw)
    val type = json.optString("type")
    require(type == "standard" || type == "disambiguation")
    val title = json.getString("title").trim()
    val extract = json.getString("extract").trim()
    require(title.length in 1..200 && extract.length in 20..4000)
    val page = json.getJSONObject("content_urls").getJSONObject("desktop").getString("page")
    val uri = URI(page)
    require(uri.scheme == "https" && uri.host == "en.wikipedia.org" && uri.rawQuery == null)
    val note = if (type == "disambiguation") "This title matches more than one page. " else ""
    return note + extract + "\n\nSource: " + page
}

internal object Wiki {
    private val http = OkHttpClient.Builder()
        .followRedirects(true).followSslRedirects(true).retryOnConnectionFailure(false)
        .callTimeout(12, TimeUnit.SECONDS).connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS).build()

    suspend fun summary(topic: String): String = withContext(Dispatchers.IO) {
        val safe = wikiTopic("wikipedia $topic") ?: throw IllegalArgumentException("Topic rejected")
        val url = "https://en.wikipedia.org/api/rest_v1/page/summary/".toHttpUrl().newBuilder()
            .addPathSegment(safe).build()
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Auvia/" + BuildConfig.VERSION_NAME + " (private Android; https://github.com/OmniPy1/Auvia)")
            .build()
        http.newCall(request).execute().use { response ->
            val host = response.request.url.host
            if (host != "en.wikipedia.org") throw IOException("Wikipedia redirect left the expected host")
            if (!response.isSuccessful) throw IOException("Wikipedia returned HTTP ${response.code}")
            val body = response.body ?: throw IOException("No Wikipedia response")
            val source = body.source()
            if (source.request(128L * 1024 + 1)) throw IOException("Wikipedia response too large")
            wikiSummaryText(source.readUtf8())
        }
    }
}
