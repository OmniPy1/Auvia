package dev.auvia

internal fun taggedModel(value: String): Boolean =
    Regex("""(?i)\buncensored\b|abliterated|dolphin-(llama3|phi|mistral|mixtral)""").containsMatchIn(value.replace('_','-'))


/** Favorites bind to a single provider origin, not just a model name. */
internal fun onlineFavoriteKey(route: Route, host: String, id: String): String? =
    speakerKey(route, host, id)?.let { "model:" + it }

internal fun onlineModelMatches(ids: List<String>, descriptions: Map<String, String>, query: String): List<String> {
    // Match word groups across reported names and descriptions, treating common model-ID separators as spaces.
    fun normalized(value: String) = value.replace(Regex("[-_/:]+"), " ")
    val terms = normalized(query.trim().take(128)).split(Regex("\\s+")).filter(String::isNotBlank)
    return ids.filter { id ->
        val searchable = normalized(id + " " + descriptions[id].orEmpty())
        terms.all { word -> searchable.contains(word, true) }
    }
}

internal fun offlineCatalogMatches(models: List<DownloadModel>, query: String, dolphin: Boolean,
                                  installed: Set<String>, smallestFirst: Boolean): List<DownloadModel> {
    val candidates = models.filter { it.dolphin == dolphin && it.digest !in installed }
    val matches = onlineModelMatches(candidates.map { it.digest }, candidates.associate {
        it.digest to listOf(it.name, it.about, it.repo, it.quantization, it.terms).joinToString(" ")
    }, query).toSet()
    val result = candidates.filter { it.digest in matches }
    return if (smallestFirst) result.sortedBy { it.requiredBytes } else result
}
