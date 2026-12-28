package dev.auvia

import java.io.IOException
import java.net.URI
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

private val newsLead = Regex(
    """(?i)^(?:please\s+)?(?:what(?:'s| is)\s+(?:in\s+the\s+|the\s+)?)?(?:latest\s+|current\s+|today'?s\s+)?(?:news|headlines)(?:\s+today)?$"""
)

/** A general news question. A topic after the word stays with search or the model. */
internal fun newsBrief(text: String): Boolean {
    if (text.length !in 1..80 || text.any { it == '\n' || it == '\r' }) return false
    return newsLead.matches(withoutLead(text))
}

internal data class NewsItem(val title: String, val page: String)

internal fun newsDay(epochMillis: Long = System.currentTimeMillis()): String {
    val date = Instant.ofEpochMilli(epochMillis).atZone(ZoneOffset.UTC).toLocalDate()
    return "%04d/%02d/%02d".format(date.year, date.monthValue, date.dayOfMonth)
}

internal fun newsItems(raw: String): List<NewsItem> {
    val news = JSONObject(raw).getJSONArray("news")
    require(news.length() in 1..12)
    return List(news.length()) { index ->
        val links = news.getJSONObject(index).getJSONArray("links")
        require(links.length() in 1..8)
        val link = links.getJSONObject(0)
        val title = link.getString("title").trim()
        val page = link.getJSONObject("content_urls").getJSONObject("desktop").getString("page")
        val uri = URI(page)
        require(title.length in 2..240 && title.none { it.isISOControl() })
        require(uri.scheme == "https" && uri.host == "en.wikipedia.org" && uri.rawQuery == null && uri.rawFragment == null)
        NewsItem(title, page)
    }
}

internal fun newsAnswer(items: List<NewsItem>, day: String): String {
    require(items.isNotEmpty() && day.matches(Regex("""\d{4}/\d{2}/\d{2}""")))
    return buildString {
        append("Wikipedia In the news for ")
        append(day)
        append(" UTC. These are the pages Wikipedia linked. This is not a full news feed, and nothing was added.")
        items.forEach { item ->
            append("\n\n")
            append(item.title)
            append("\nSource: ")
            append(item.page)
        }
    }
}

internal object News {
    private val http = OkHttpClient.Builder()
        .followRedirects(true).followSslRedirects(true).retryOnConnectionFailure(false)
        .callTimeout(12, TimeUnit.SECONDS).connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS).build()

    suspend fun today(): String = withContext(Dispatchers.IO) {
        val day = newsDay()
        val parts = day.split("/")
        val url = "https://en.wikipedia.org/api/rest_v1/feed/featured".toHttpUrl().newBuilder()
            .addPathSegment(parts[0]).addPathSegment(parts[1]).addPathSegment(parts[2]).build()
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Auvia/" + BuildConfig.VERSION_NAME + " (private Android; https://github.com/OmniPy1/Auvia)")
            .build()
        http.newCall(request).execute().use { response ->
            if (response.request.url.host != "en.wikipedia.org") throw IOException("Wikipedia redirect left the expected host")
            if (!response.isSuccessful) throw IOException("Wikipedia returned HTTP ${response.code}")
            val body = response.body ?: throw IOException("No Wikipedia response")
            val source = body.source()
            if (source.request(512L * 1024 + 1)) throw IOException("Wikipedia response too large")
            newsAnswer(newsItems(source.readUtf8()), day)
        }
    }
}
