package dev.auvia

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

internal data class ScoreQuery(val team: String)

private val scoreLead = listOf(
    Regex("""(?i)^(?:what(?:'s| is)\s+(?:the\s+)?)?(?:current|live|final|game)\s+score(?:\s+(?:of|for)\s+(.+))?$"""),
    Regex("""(?i)^what(?:'s| is)\s+the\s+score(?:\s+(?:of|for)\s+(.+))?$"""),
    Regex("""(?i)^who\s+won(?:\s+the\s+game)?(?:\s+(?:last\s+night|yesterday|today))?(?:\s+(?:for|of)\s+(.+))?$"""),
    Regex("""(?i)^score(?:\s+(?:of|for)\s+(.+))?$""")
)

internal fun scoreQuery(text: String): ScoreQuery? {
    if (text.length !in 1..160 || text.any { it == '\n' || it == '\r' }) return null
    val input = withoutLead(text)
    if (input.contains("://") || input.contains("http", ignoreCase = true)) return null
    val match = scoreLead.firstNotNullOfOrNull { it.find(input) } ?: return null
    val team = match.groupValues.getOrNull(1).orEmpty().trim().replace(Regex("(?i)^the\\s+"), "")
    if (team.isEmpty()) return ScoreQuery("")
    return cleanScoreTeam(team)?.let { ScoreQuery(it) }
}

internal fun cleanScoreTeam(name: String): String? {
    val team = name.trim().replace(Regex("(?i)^the\\s+"), "")
    if (team.length !in 2..60 || !team.any { it.isLetter() }) return null
    if (team.any { it.isISOControl() }) return null
    if (team.contains("://") || team.contains("http", ignoreCase = true)) return null
    return team
}

internal data class ScoreTeam(val id: String, val name: String)

internal fun scoreTeams(raw: String): List<ScoreTeam> {
    val json = JSONObject(raw)
    if (!json.has("teams") || json.isNull("teams")) return emptyList()
    val rows = json.getJSONArray("teams")
    require(rows.length() in 0..20)
    return List(rows.length()) { index ->
        val row = rows.getJSONObject(index)
        val id = row.getString("idTeam").trim()
        val name = row.getString("strTeam").trim()
        require(id.matches(Regex("""\d{1,12}""")))
        require(name.length in 1..80 && name.none { it.isISOControl() })
        ScoreTeam(id, name)
    }.take(5)
}

internal fun scoreReport(raw: String, team: String): String {
    val missing = "No published result was found for $team. Nothing was invented."
    val json = JSONObject(raw)
    if (!json.has("results") || json.isNull("results")) return missing
    val rows = json.getJSONArray("results")
    if (rows.length() == 0) return missing
    val row = rows.getJSONObject(0)
    val event = row.optString("strEvent").trim()
    val home = row.optString("intHomeScore").trim()
    val away = row.optString("intAwayScore").trim()
    val date = row.optString("dateEvent").trim()
    val league = row.optString("strLeague").trim()
    val score = Regex("""\d{1,3}""")
    if (event.length !in 3..160 || event.any { it.isISOControl() }) return missing
    if (!score.matches(home) || !score.matches(away)) return missing
    if (date.isNotEmpty() && !date.matches(Regex("""\d{4}-\d{2}-\d{2}"""))) return missing
    if (league.length > 80 || league.any { it.isISOControl() }) return missing
    return buildString {
        append(event)
        append("\n")
        append(home)
        append(" - ")
        append(away)
        if (date.isNotEmpty()) {
            append("\n")
            append(date)
        }
        if (league.isNotEmpty()) {
            append("\n")
            append(league)
        }
        append("\n\nSource: TheSportsDB. This is the latest published event returned for the first matching team. It may not be live, and nothing was added.")
    }
}

internal object Scores {
    private val http = OkHttpClient.Builder()
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(12, TimeUnit.SECONDS).connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS).build()

    suspend fun latest(team: String): String = withContext(Dispatchers.IO) {
        val safe = cleanScoreTeam(team) ?: throw IllegalArgumentException("Team rejected")
        val found = scoreTeams(get("searchteams.php", "t", safe))
        if (found.isEmpty()) return@withContext "No published result was found for $safe. Nothing was invented."
        scoreReport(get("eventslast.php", "id", found.first().id), found.first().name)
    }

    private fun get(path: String, key: String, value: String): String {
        val url = "https://www.thesportsdb.com/api/v1/json/3/".toHttpUrl().newBuilder()
            .addPathSegment(path)
            .addQueryParameter(key, value)
            .build()
        val request = Request.Builder().url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Auvia/" + BuildConfig.VERSION_NAME + " (private Android; https://github.com/OmniPy1/Auvia)")
            .build()
        http.newCall(request).execute().use { response ->
            if (response.request.url.host != "www.thesportsdb.com") throw IOException("Score host was not accepted")
            if (response.code in 300..399) throw IOException("Score lookup redirected")
            if (!response.isSuccessful) throw IOException("TheSportsDB returned HTTP ${response.code}")
            val body = response.body ?: throw IOException("No score response")
            val source = body.source()
            if (source.request(256L * 1024 + 1)) throw IOException("Score response too large")
            return source.readUtf8()
        }
    }
}
