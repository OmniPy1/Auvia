package dev.auvia

internal fun taggedModel(value: String): Boolean =
    Regex("""(?i)\buncensored\b|abliterated|dolphin-(llama3|phi|mistral|mixtral)""").containsMatchIn(value.replace('_','-'))


/** Favorites bind to a single provider origin, not just a model name. */
internal fun onlineFavoriteKey(route: Route, host: String, id: String): String? =
    speakerKey(route, host, id)?.let { "model:" + it }

internal fun onlineModelMatches(ids: List<String>, descriptions: Map<String, String>, query: String): List<String> {
    val terms = query.trim().take(128).split(Regex("\\s+")).filter(String::isNotBlank)
    return ids.filter { id -> terms.all { word -> id.contains(word, true) || descriptions[id].orEmpty().contains(word, true) } }
}
