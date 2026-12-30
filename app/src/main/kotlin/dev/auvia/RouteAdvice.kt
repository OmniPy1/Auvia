package dev.auvia

private val privateMarks = listOf(
    "password", "my address", "social security", "bank account", "credit card", "private note",
    "api key", "secret key", "access token", "private key", "medical record"
)

/** A hint only. It never changes the selected model or sends a request. */
internal fun looksPrivate(text: String): Boolean {
    val value = text.lowercase()
    return privateMarks.any { it in value } ||
        Regex("\\b[0-9]{3}-[0-9]{2}-[0-9]{4}\\b").containsMatchIn(value) ||
        Regex("\\b(?:[0-9][ -]?){13,19}\\b").containsMatchIn(value)
}

/** This conservative screen is not a guarantee that a transcript contains no secrets. */
internal fun canAutoSendVoice(enabled: Boolean, question: String): Boolean =
    enabled && question.isNotBlank() && !looksPrivate(question)

internal fun routeAdvice(localOnly: Boolean, freeOnly: Boolean, personal: Boolean, localReady: Boolean): String = when {
    localOnly && localReady -> "Local model ready: model chat stays on the phone. Online tools have a separate policy."
    localOnly -> "Local model not checked or unavailable. Check Models. Online tools have a separate policy."
    personal -> "This looks personal. On-device keeps it off the network. Online still needs a separate approval."
    freeOnly -> "Free-only protection blocks direct requests with unverified prices."
    else -> "Typed online requests need separate approval. Voice can auto-send with your opt-in."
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

/** An opt-in local route only. Never picks a remote model or downloads anything.
 * Known catalog entries may be auto-selected; imported or Dolphin models are used
 * only when explicitly selected before entering Auto. No capability is inferred
 * from untrusted imported model names.
 */
internal fun chooseLocalModel(question: String, preferred: String, nanoReady: Boolean,
                              installed: List<Installed>): LocalRecommendation? {
    val known = installed.filter { model -> localCatalog.any { it.digest == model.id && !it.dolphin } }
    fun choice(model: Installed, reason: String) = LocalRecommendation(model.id, model.name, reason)
    val coding = Regex("(?i)\\b(code|coding|programming|kotlin|python|javascript|debug|typescript|rust|sql)\\b")
        .containsMatchIn(question)
    if (coding) known.filter { it.name.contains("Coder", ignoreCase = true) }.minByOrNull { it.mb }?.let {
        return choice(it, "Installed coding model")
    }
    if (nanoReady && question.length < 1600) return LocalRecommendation("", "Gemini Nano", "Ready local assistant")
    // Respect the explicit manual preference before choosing another installed model.
    installed.find { it.id == preferred }?.let { return choice(it, "Your preferred offline model") }
    known.filterNot { it.name.contains("Coder", ignoreCase = true) }.minByOrNull { it.mb }?.let {
        return choice(it, "Smallest installed general model")
    }
    known.minByOrNull { it.mb }?.let { return choice(it, "Installed offline model") }
    return if (nanoReady) LocalRecommendation("", "Gemini Nano", "Ready local assistant") else null
}

/** A short follow-up can retain a coding task without sharing the last turn with any tool. */
internal fun routingQuestion(question: String, previous: Turn?, history: Boolean): String {
    if (!history || previous == null || question.length > 160) return question
    if (!Regex("""(?i)^(?:please )?(?:continue|fix (?:it|that)|try again|explain that|refactor it|add tests|finish it)[.!? ]*$""").matches(question.trim())) return question
    return previous.question.take(512) + "\n" + question
}

internal fun freshInformation(text: String): Boolean = text.length in 1..512 &&
    Regex("""(?i)^(?:what(?:'s| is| are)|who (?:is|are)|when (?:is|does)|show me|check) (?:the )?(?:latest (?:version|release|update|results?|prices?)|current (?:prices?|standings|availability|exchange rate)|today['’]s (?:schedule|prices?|results?))\b""")
        .containsMatchIn(withoutLead(text))
