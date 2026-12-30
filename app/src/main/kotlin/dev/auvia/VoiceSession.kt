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

/** Bind repeat listening to exactly the route and model that started the conversation. */
internal data class VoiceDestination(
    val route: Route,
    val model: String,
    val origin: String = "",
    val autoLocal: Boolean = false
) {
    val isLocal get() = route == Route.DEVICE
    fun authorized(localReady: Boolean, onlineReady: Boolean, autoSend: Boolean, offline: Boolean): Boolean =
        if (isLocal) localReady else onlineReady && autoSend && !offline
}

/** Only the just-completed turn can reopen an opted-in microphone. */
internal data class SpokenReply(
    val thread: String,
    val destination: VoiceDestination,
    val question: String,
    val previousTurns: Int,
    val previousPlays: Int
) {
    fun current(chat: Conversation, selected: VoiceDestination): Boolean =
        chat.id == thread && chat.draft.isBlank() && destination == selected &&
            chat.turns.size == previousTurns + 1 && chat.turns.lastOrNull()?.question == question

    fun canListenAgain(
        chat: Conversation, selected: VoiceDestination, handsFree: Boolean, foreground: Boolean,
        ready: Boolean, completed: Boolean, plays: Int
    ): Boolean = handsFree && foreground && ready && completed && plays == previousPlays + 1 &&
        current(chat, selected)
}

/** Best-effort sound interruption for a confirmed headset output, not speech recognition.
 * Initial room noise sets a conservative threshold. Isolated taps never trigger it. */
internal class BargeDetector {
    private var frames = 0
    private var baseline = 0.0
    private var hot = 0
    fun accept(rms: Double): Boolean {
        if (!rms.isFinite() || rms !in 0.0..1.0) { hot = 0; return false }
        if (frames < 8) {
            baseline += rms / 8
            frames++
            return false
        }
        val threshold = maxOf(0.10, baseline * 3.0 + 0.045)
        if (rms < threshold) {
            baseline = baseline * .97 + rms * .03
            hot = 0
        } else hot++
        return hot >= 5
    }
}

// Model readiness is irrelevant to phone-clock answers and the separate lookup review.
internal fun independentQuestion(text: String) = text.length in 1..512 &&
    (clockAnswer(text) != null || weatherQuery(text) != null || weatherQuery(toolInput(text)) != null ||
        wikiTopic(text) != null || wikiTopic(toolInput(text)) != null ||
        newsBrief(text) || newsBrief(toolInput(text)) || hoursPlace(text) != null || hoursPlace(toolInput(text)) != null ||
        scoreQuery(text) != null || scoreQuery(toolInput(text)) != null ||
        phoneCommand(text) != null || nearbyKind(text) != null || isWebLookup(text) || reminderDraft(text) != null || imagePrompt(text) != null ||
        (Regex("(?i)^(?:please\\s+)?remember\\b").containsMatchIn(withoutLead(text)) && memoryCandidates(text).isNotEmpty()))

/**
 * A conservative endpoint fallback for recognizers that stall instead of supplying a final result.
 * The Android recognizer still owns finalization. We never submit an interim hypothesis.
 * RMS is advisory and device-specific: sustained non-quiet audio postpones the fallback;
 * it does not prove that speech is occurring.
 */
internal class SpeechEndpoint(private val quietMillis: Long) {
    init { require(quietMillis > 0) }
    private var lastSignal: Long? = null
    private var hypothesis = ""

    fun partial(words: String, now: Long): Boolean {
        if (words.isBlank() || words == hypothesis) return false
        hypothesis = words
        activity(now)
        return true
    }

    fun activity(now: Long) {
        lastSignal = maxOf(lastSignal ?: now, now)
    }

    fun audio(db: Float, now: Long) {
        if (db.isFinite() && db >= 0f) activity(now)
    }

    fun remaining(now: Long): Long? {
        if (hypothesis.isEmpty()) return null
        return (quietMillis - (now - (lastSignal ?: now)).coerceAtLeast(0L)).coerceAtLeast(0L)
    }
}

/** Session-only consent. Walk back only over ordinary replies to this exact destination. */
internal fun sharedVoicePrompt(chat: Conversation, destination: VoiceDestination, grant: VoiceDestination?,
                               history: Boolean, sessionTurns: List<Turn>): String {
    if (!history || destination != grant || destination.isLocal || sessionTurns.isEmpty()) return chat.draft
    val recent = chat.turns.asReversed().take(6).takeWhile { turn ->
        sessionTurns.any { it === turn } && !looksPrivate(turn.question) && !looksPrivate(turn.answer)
    }.asReversed()
    if (recent.isEmpty()) return chat.draft
    return contextWindow(chat.copy(turns = recent), budget = ChatBudget(12000, 6)).prompt
}


/** Once private playback reaches a headset, never silently continue on another route. */
internal class PrivatePlaybackRoute {
    private var headsetId: Int? = null
    fun observe(id: Int?, headset: Boolean): Boolean {
        val prior = headsetId
        if (prior != null && (id != prior || !headset)) return false
        if (headset && id != null) headsetId = id
        return true
    }
    fun reset() { headsetId = null }
}

enum class ReplyGap(val title: String, val millis: Long) {
    QUICK("Quick", 450L), NATURAL("Natural", 900L), RELAXED("Relaxed", 1600L)
}
