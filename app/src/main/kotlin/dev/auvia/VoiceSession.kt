package dev.auvia

/** A recognizer hypothesis is only ever available for explicit draft recovery. */
internal data class VoiceTranscript private constructor(val finalText: String?, val unfinished: String) {
    companion object {
        fun resolve(result: String?, partial: String): VoiceTranscript {
            val final = result?.trim()?.takeIf { it.isNotEmpty() }
            return VoiceTranscript(final, if (final == null) partial.trim() else "")
        }
    }
}

/** Only the just-completed local turn can reopen an opted-in microphone. */
internal data class SpokenReply(
    val thread: String,
    val weightId: String,
    val question: String,
    val previousTurns: Int,
    val previousPlays: Int
) {
    fun canListenAgain(
        chat: Conversation, selected: String, handsFree: Boolean, foreground: Boolean,
        ready: Boolean, completed: Boolean, plays: Int
    ): Boolean = handsFree && foreground && ready && completed && plays == previousPlays + 1 &&
        chat.id == thread && chat.draft.isBlank() && weightId == selected &&
        chat.turns.size == previousTurns + 1 && chat.turns.lastOrNull()?.question == question
}

// Model readiness is irrelevant to phone-clock answers and the separate lookup review.
internal fun independentQuestion(text: String) = text.length in 1..512 &&
    (clockAnswer(text) != null || weatherQuery(text) != null || weatherQuery(toolInput(text)) != null ||
        wikiTopic(text) != null || wikiTopic(toolInput(text)) != null ||
        newsBrief(text) || newsBrief(toolInput(text)) || hoursPlace(text) != null || hoursPlace(toolInput(text)) != null ||
        scoreQuery(text) != null || scoreQuery(toolInput(text)) != null ||
        phoneCommand(text) != null || nearbyKind(text) != null || isWebLookup(text) || reminderDraft(text) != null || imagePrompt(text) != null ||
        (Regex("(?i)^(?:please\\s+)?remember\\b").containsMatchIn(withoutLead(text)) && memoryCandidates(text).isNotEmpty()))
