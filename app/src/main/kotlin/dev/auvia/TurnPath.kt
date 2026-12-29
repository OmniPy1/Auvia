package dev.auvia

internal enum class TurnPath { CLOCK, PHONE, REMINDER, IMAGE, MEMORY, WEATHER, NEARBY, WIKI, NEWS, HOURS, SCORE, WEB, MODEL }

internal data class PathPreview(val path: TurnPath, val title: String, val detail: String)

/** Matches the send path in AuviaModel.prepare. It does not score models or invent a price. */
internal fun previewPath(question: String, localOnly: Boolean, provider: Route, nativeSearch: Boolean = false): PathPreview {
    if (question.isNotBlank() && question.length <= 512 && clockAnswer(question) != null) {
        return PathPreview(TurnPath.CLOCK, "Device clock", "Stays on this phone. No model and no network.")
    }
    if (question.length <= 400 && phoneCommand(question) != null) {
        return PathPreview(TurnPath.PHONE, "Phone action", "Opens a review. Nothing is sent until you confirm.")
    }
    if (reminderDraft(question) != null) {
        return PathPreview(TurnPath.REMINDER, "Reminder", "A notification is queued only after you confirm. The draft is not changed.")
    }
    if (imagePrompt(question) != null) {
        return PathPreview(TurnPath.IMAGE, "Image", "Review the prompt. Your key is charged only after you approve it.")
    }
    if (question.length <= 2000 && Regex("(?i)^(?:please\\s+)?remember\\b").containsMatchIn(withoutLead(question)) && memoryCandidates(question).isNotEmpty()) {
        return PathPreview(TurnPath.MEMORY, "Memory", "Nothing is saved until you confirm. It stays on this phone.")
    }
    val asked = if (question.length <= 512) toolInput(question) else question
    if (!localOnly && nativeSearch && provider.canSearch && question.length in 1..512 &&
        (weatherQuery(question) ?: weatherQuery(asked))?.city?.isBlank() != true &&
        nativeSearchQuestion(question, weatherQuery(question) ?: weatherQuery(asked),
            nearbyKind(question), scoreQuery(question) ?: scoreQuery(asked)) &&
        ((weatherQuery(question) ?: weatherQuery(asked)) != null || wikiTopic(question) != null ||
            wikiTopic(asked) != null || newsBrief(question) || newsBrief(asked) ||
            hoursPlace(question) != null || hoursPlace(asked) != null ||
            scoreQuery(question) != null || scoreQuery(asked) != null || isWebLookup(question))) {
        return PathPreview(TurnPath.WEB, "AI web search",
            "Uses ${provider.label} search after your approval. Only this question is sent; charges may apply.")
    }
    if (question.isNotBlank() && question.length <= 512 && (weatherQuery(question) ?: weatherQuery(asked)) != null) {
        if (!localOnly && nativeSearch && provider.canSearch)
            return PathPreview(TurnPath.WEATHER, "Live weather",
                "Choose AI search with a city, or a direct forecast. Review the destination before sending.")
        return PathPreview(TurnPath.WEATHER, "Open-Meteo",
            "Only a forecast request is sent, after you confirm the place. Chat and keys stay here.")
    }
    if (nearbyKind(question) != null) {
        if (!localOnly && nativeSearch && provider.canSearch)
            return PathPreview(TurnPath.NEARBY, "Nearby search",
                "Choose AI search with a city, or use a direct map lookup with approximate location.")
        return PathPreview(TurnPath.NEARBY, "OpenStreetMap",
            "Confirm to send the category and approximate location to Overpass. No chat or keys.")
    }
    if (question.isNotBlank() && question.length <= 512 && (wikiTopic(question) ?: wikiTopic(asked)) != null) {
        return PathPreview(TurnPath.WIKI, "Wikipedia",
            "Only the topic is sent to English Wikipedia after you confirm. No model and no key.")
    }
    if (question.isNotBlank() && question.length <= 512 && (newsBrief(question) || newsBrief(asked))) {
        return PathPreview(TurnPath.NEWS, "Wikipedia news",
            "Today’s In the news is requested after you confirm. No model, no key, and no invented headlines.")
    }
    if (question.isNotBlank() && question.length <= 512 && (hoursPlace(question) ?: hoursPlace(asked)) != null) {
        return PathPreview(TurnPath.HOURS, "OpenStreetMap",
            "Only the place name is sent after you confirm. Missing hours are not guessed.")
    }
    if (question.isNotBlank() && question.length <= 512 && (scoreQuery(question) ?: scoreQuery(asked)) != null) {
        return PathPreview(TurnPath.SCORE, "Published score",
            "Only a team name is sent after you confirm. Missing results are not invented.")
    }
    if (question.isNotBlank() && question.length <= 512 && isWebLookup(question)) {
        return PathPreview(TurnPath.WEB, "Web lookup",
            "Review your question before opening it in a browser.")
    }
    if (localOnly) return PathPreview(TurnPath.MODEL, "On-device model",
        "Uses the selected local mode on this phone. Model inference has no network.")
    return PathPreview(TurnPath.MODEL, provider.label,
        "Typed requests need a separate approval. Opted-in voice can auto-send; charges may apply.")
}
