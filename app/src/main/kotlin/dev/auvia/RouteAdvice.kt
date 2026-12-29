package dev.auvia

private val privateMarks = listOf(
    "my password", "my address", "social security", "bank account", "credit card", "private note"
)

/** A hint only. It never changes the selected model or sends a request. */
internal fun looksPrivate(text: String): Boolean {
    val value = text.lowercase()
    return privateMarks.any { it in value }
}

internal fun routeAdvice(localOnly: Boolean, freeOnly: Boolean, personal: Boolean, localReady: Boolean): String = when {
    localOnly && localReady -> "On-device is selected and ready. This message stays on the phone."
    localOnly -> "On-device is selected. Check the local model before sending. Nothing goes to a server from this hint."
    personal -> "This looks personal. On-device keeps it off the network. Online still needs a separate approval."
    freeOnly -> "Free-only protection blocks direct requests with unverified prices."
    else -> "Online needs a separate approval. This hint does not send the message or pick a price."
}

internal data class LocalRecommendation(val id: String, val name: String, val reason: String)

/** Recommend only known-ready, installed models and let the user explicitly select the route. */
internal fun recommendLocalModel(question: String, freeOnly: Boolean, nanoReady: Boolean,
                                 installed: List<Installed>): LocalRecommendation? {
    if (question.isBlank() || independentQuestion(question) || (!freeOnly && !looksPrivate(question) &&
            !Regex("(?i)\\b(offline|on.device|private)\\b").containsMatchIn(question))) return null
    val reason = if (freeOnly) "Avoid unverified online charges." else "Keep this request on the phone."
    val code = Regex("(?i)\\b(code|programming|kotlin|python|javascript|debug)\\b").containsMatchIn(question)
    if (code) installed.firstOrNull { it.name.contains("Coder", true) }?.let {
        return LocalRecommendation(it.id, it.name, reason)
    }
    if (nanoReady && question.length < 1600) return LocalRecommendation("", "Gemini Nano", reason)
    return installed.minByOrNull { it.mb }?.let { LocalRecommendation(it.id, it.name, reason) }
        ?: if (nanoReady) LocalRecommendation("", "Gemini Nano", reason) else null
}
