package dev.auvia

import org.json.JSONArray
import org.json.JSONObject

internal data class VoiceQuery(val text: String, val weather: WeatherQuery?, val score: ScoreQuery?,
    val topic: String?, val news: Boolean, val place: String?, val nearby: NearbyKind? = null) {
    val general get() = weather == null && score == null && topic == null && !news && place == null && nearby == null
    val localPosition get() = weather?.city?.isBlank() == true || nearby != null
    fun needsDetail(locationGranted: Boolean = false) =
        (localPosition && !locationGranted) || (score != null && cleanScoreTeam(score.team) == null)
}

/** Native search must use the selected provider, never a substitute or implicit location. */
internal fun nativeSearchQuestion(question: String, weather: WeatherQuery?, nearby: NearbyKind?, score: ScoreQuery?): Boolean =
    question.length in 1..512 && nearby == null && weather?.city?.isBlank() != true &&
        (score == null || cleanScoreTeam(score.team) != null) &&
        !Regex("""(?i)\b(?:near me|around me|here|my location|my area|where i am|outside)\b""").containsMatchIn(question)

internal data class VoiceResult(val text: String, val source: String)
internal val Route.canSearch get() = this == Route.OPENAI || this == Route.XAI || this == Route.ANTHROPIC || this == Route.PERPLEXITY

private const val conciseSearchInstruction = "Search the live web before answering. Answer naturally and concisely, put the direct answer first, retain essential facts and units, cite sources using the search tool, and do not guess unknown current information. Ask for a city if needed. Do not print raw metadata or duplicate sources in prose."

internal fun webQueryBody(req: Request): String {
    require(req.route.canSearch && req.route.accepts(req.origin) && req.prompt.length in 1..512)
    val body = JSONObject().put("model",req.model)
    val search = JSONObject()
    if (req.route == Route.ANTHROPIC) {
        body.put("max_tokens",1200).put("system", conciseSearchInstruction).put("messages",JSONArray().put(
            JSONObject().put("role","user").put("content",req.prompt)))
        search.put("type","web_search_20250305").put("name","web_search").put("max_uses",1)
    } else if (req.route == Route.PERPLEXITY) {
        require(req.model.startsWith("perplexity/"))
        body.put("store", false).put("input", req.prompt)
            .put("max_output_tokens", 1200).put("max_steps", 3)
            .put("instructions", conciseSearchInstruction)
        search.put("type", "web_search")
    } else {
        body.put("store",false).put("input",req.prompt).put("tool_choice","required")
            .put("instructions", conciseSearchInstruction).put("max_output_tokens", 1200)
        search.put("type","web_search")
    }
    return body.put("tools", JSONArray().put(search)).toString()
}

internal fun readSearchResult(raw: String, route: Route): VoiceResult {
    val root = JSONObject(raw)
    require(!root.has("error") && route.canSearch)
    val urls = linkedSetOf<String>()
    val parts = mutableListOf<String>()
    fun add(part: JSONObject, links: String) {
        val text = part.optString("text")
        if (text.isNotBlank()) parts += text
        val items = part.optJSONArray(links) ?: return
        for (i in 0 until minOf(64,items.length())) {
            val url = items.optJSONObject(i)?.optString("url") ?: continue
            if (safeWebLink(url)) urls.add(url)
        }
    }
    if (route == Route.ANTHROPIC) {
        require(root.getString("stop_reason") == "end_turn")
        val items = root.getJSONArray("content")
        for (i in 0 until minOf(96, items.length())) {
            val item = items.getJSONObject(i)
            if (item.optString("type") == "text") add(item, "citations")
        }
    } else {
        require(root.getString("status") == "completed")
        val items = root.getJSONArray("output")
        var searched = false
        for (i in 0 until minOf(96,items.length())) {
            val item = items.getJSONObject(i)
            if (item.optString("type") == "web_search_call" && item.optString("status") == "completed") searched = true
            if (route == Route.PERPLEXITY && item.optString("type") == "search_results") {
                val results = item.optJSONArray("results")
                if (results != null) for (j in 0 until minOf(64, results.length())) {
                    val url = results.optJSONObject(j)?.optString("url") ?: continue
                    if (safeWebLink(url)) { urls.add(url); searched = true }
                }
            }
            if (item.optString("type") != "message" || item.optString("role") != "assistant") continue
            val content = item.getJSONArray("content")
            for (j in 0 until minOf(64,content.length())) {
                val part = content.getJSONObject(j)
                if (part.optString("type") == "output_text") add(part, "annotations")
            }
        }
        require(searched)
    }
    val answer = parts.joinToString(if (route == Route.ANTHROPIC) "" else "\n\n").trim()
    require(answer.length in 1..32000 && urls.isNotEmpty())
    return VoiceResult(answer + SOURCES + urls.take(4).joinToString("\n"), WEB_LABEL + route.label)
}
