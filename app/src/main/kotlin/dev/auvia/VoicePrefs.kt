package dev.auvia

import org.json.JSONObject
import org.json.JSONArray
import java.util.Locale
import java.security.MessageDigest

enum class VoiceLook(val title: String) {
    RIBBON("Silk"), HALO("Orbit"), BARS("Chimes"), PULSE("Pulse"),
    AURORA("Aurora"), LIQUID("Liquid"), MINIMAL("Minimal"), GLOW("Glow")
}

// Recognition services use different scales. This only controls a visual, never a recording decision.
internal fun visualLevel(db: Float): Float = if (db.isFinite()) ((db + 2f) / 14f).coerceIn(0f, 1f) else 0f

data class VoiceOutput(val id: String, val speed: Int, val pitch: Int, val neuralLanguage: String = "en") {
    init { require(speed in 50..200 && pitch in 70..130 && neuralLanguage in studioVoiceLanguages) }
}

// No credentials, endpoint strings or model names enter the voice preferences.
internal fun speakerKey(route: Route, host: String, model: String): String? {
    if (route == Route.DEVICE) return "device"
    if (!validOrigin(host) || host.length > 256 || !model.matches(Regex("[a-zA-Z0-9._:/~-]{1,128}"))) return null
    // Keep the existing per-model voice and response preferences after DIRECT is split.
    val identity = if (route.fixedOrigin.isNotEmpty()) "DIRECT" else route.name
    val binding = listOf(identity, host.lowercase(Locale.ROOT), model).joinToString("\n")
    return MessageDigest.getInstance("SHA-256").digest(binding.toByteArray())
        .joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
}

internal fun AuviaModel.currentSpeakerKey(): String? =
    if (localOnly) (if (state.autoLocalModel) "device-auto" else state.weightId.ifEmpty { "device" }) else speakerKey(state.provider, serverHost, model.trim())

internal fun AuviaModel.effectiveVoice(): VoicePrefs = state.voice.forModel(currentSpeakerKey())

/** Empty IDs follow the current device language and its best installed match. */
data class VoicePrefs(
    val voiceName: String = "",
    val inputTag: String = "",
    val speed: Int = 100,
    val pitch: Int = 100,
    val readReplies: Boolean = false,
    val showVisual: Boolean = true,
    val look: VoiceLook = VoiceLook.RIBBON,
    val modelVoices: Map<String, VoiceOutput> = emptyMap(),
    val longPauses: Boolean = false,
    val autoStop: Boolean = false,
    val liveTranscript: Boolean = true,
    val soundEffects: Boolean = false,
    val voiceAutoSend: Boolean = false,
    val voiceBrowser: Boolean = true,
    val chatWake: Boolean = false,
    val favoriteSpeakers: List<String> = emptyList(),
    val recentSpeakers: List<String> = emptyList(),
    val pronunciations: Map<String, String> = emptyMap(),
    val neuralLanguage: String = "en",
    val replyGap: ReplyGap = ReplyGap.QUICK,
    val unmeteredVoiceDownloads: Boolean = true,
    val personalTone: Int = 0
) {
    init {
        require(speed in 50..200 && pitch in 70..130)
        require(pronunciations.size <= 32 && pronunciations.all { (key, value) -> validPronunciation(key, value) })
        require(inputTag.isEmpty() || Locale.forLanguageTag(inputTag).language.isNotEmpty())
        require(neuralLanguage in studioVoiceLanguages)
    }

    internal fun previewOutput(id: String): VoicePrefs =
        SpeechPack.fromId(id)?.let { pack ->
            copy(voiceName = id, pitch = 100, speed = speed.coerceIn(70, 160),
                neuralLanguage = pack.outputLanguage(neuralLanguage))
        } ?: copy(voiceName = id)

    internal fun forModel(key: String?): VoicePrefs {
        val selected = key?.let { modelVoices[it] } ?: return this
        return copy(voiceName = selected.id, speed = selected.speed, pitch = selected.pitch,
            neuralLanguage = selected.neuralLanguage)
    }

    internal fun withOutput(key: String?, output: VoicePrefs): VoicePrefs =
        if (key == null) copy(voiceName = output.voiceName, speed = output.speed, pitch = output.pitch,
            neuralLanguage = output.neuralLanguage)
        else copy(modelVoices = modelVoices + (key to VoiceOutput(output.voiceName, output.speed, output.pitch, output.neuralLanguage)))

    internal fun usedSpeaker(id: String): VoicePrefs =
        if (!validSpeakerId(id) || id.isEmpty()) this
        else copy(recentSpeakers = (listOf(id) + recentSpeakers).distinct().take(12))

    internal fun toggleFavoriteSpeaker(id: String): VoicePrefs =
        if (!validSpeakerId(id) || id.isEmpty()) this
        else copy(favoriteSpeakers = if (id in favoriteSpeakers) favoriteSpeakers - id
            else (listOf(id) + favoriteSpeakers).distinct().take(24))

    fun encode(): JSONObject = JSONObject()
        .put("voice", voiceName).put("input", inputTag).put("neuralLanguage", neuralLanguage)
        .put("speed", speed).put("pitch", pitch)
        .put("personalTone", personalTone).put("readReplies", readReplies).put("visual", showVisual).put("look", look.name)

        .put("longPauses", longPauses).put("autoStop", autoStop)
        .put("liveTranscript", liveTranscript).put("soundEffects", soundEffects).put("voiceAutoSend", voiceAutoSend)
        .put("voiceBrowser", voiceBrowser)
        .put("chatWake", chatWake)
        .put("replyGap", replyGap.name).put("unmeteredVoiceDownloads", unmeteredVoiceDownloads)
        .put("favoriteSpeakers", JSONArray(favoriteSpeakers))
        .put("recentSpeakers", JSONArray(recentSpeakers))
        .put("pronunciations", JSONObject(pronunciations))
        .put("byModel", JSONObject().also { map ->
            modelVoices.forEach { (key, v) ->
                map.put(key, JSONObject().put("voice", v.id).put("speed", v.speed).put("pitch", v.pitch).put("neuralLanguage", v.neuralLanguage))
            }
        })

    companion object {
        fun decode(json: JSONObject) = VoicePrefs(
            json.optString("voice", ""), json.optString("input", ""),
            json.optInt("speed", 100), json.optInt("pitch", 100),
            json.opt("readReplies") == true, json.optBoolean("visual", true),
            VoiceLook.entries.firstOrNull { it.name == json.optString("look") } ?: VoiceLook.RIBBON,
            json.optJSONObject("byModel")?.let { map ->
                map.keys().asSequence().associateWith { key ->
                    val item = map.getJSONObject(key)
                    VoiceOutput(item.getString("voice"), item.getInt("speed"), item.getInt("pitch"),
                        item.optString("neuralLanguage").takeIf { it in studioVoiceLanguages } ?: "en")
                }
            }.orEmpty(), json.optBoolean("longPauses", false),
            autoStop = json.opt("autoStop") == true,
            liveTranscript = json.optBoolean("liveTranscript", true),
            soundEffects = json.opt("soundEffects") == true,
            voiceAutoSend = json.optBoolean("voiceAutoSend", false),
            voiceBrowser = json.optBoolean("voiceBrowser", true),
            chatWake = json.opt("chatWake") == true,
            favoriteSpeakers = speakerIds(json.optJSONArray("favoriteSpeakers"), 24),
            recentSpeakers = speakerIds(json.optJSONArray("recentSpeakers"), 12),
            pronunciations = json.optJSONObject("pronunciations")?.let { objectValue ->
                objectValue.keys().asSequence().take(32).mapNotNull { key ->
                    val value = objectValue.opt(key) as? String
                    if (value != null && validPronunciation(key, value)) key to value else null
                }.toMap()
            }.orEmpty(),
            neuralLanguage = json.optString("neuralLanguage").takeIf { it in studioVoiceLanguages } ?: "en",
            replyGap = ReplyGap.entries.firstOrNull { it.name == json.optString("replyGap") } ?: ReplyGap.QUICK,
            personalTone = json.optInt("personalTone", 0).coerceIn(-50, 50),
            unmeteredVoiceDownloads = json.optBoolean("unmeteredVoiceDownloads", true)
        )
    }
}

internal fun validSpeakerId(id: String) = id.length <= 128 && id.none { it.isISOControl() }

private fun speakerIds(array: JSONArray?, max: Int) = if (array == null) emptyList() else
    (0 until minOf(array.length(), max * 2)).mapNotNull { array.opt(it) as? String }
        .filter { it.isNotEmpty() && validSpeakerId(it) }.distinct().take(max)

internal data class Speaker(val id: String, val locale: Locale, val quality: Int = 0, val latency: Int = 0)

internal val speakerOrder = compareByDescending<Speaker> { it.quality }
    .thenBy { it.latency }.thenBy { it.id }

internal fun pickSpeaker(options: List<Speaker>, saved: String, device: Locale): Speaker? {
    if (saved.isNotEmpty()) return options.firstOrNull { it.id == saved }
    return options.filter { it.locale.language == device.language }
        .minWithOrNull(compareByDescending<Speaker> {
            when {
                it.locale == device -> 2
                device.country.isNotEmpty() && it.locale.country == device.country -> 1
                else -> 0
            }
        }.then(speakerOrder))
}

/** Never overwrite an edited draft or cut a transcription to fit. */
internal fun withTranscript(draft: String, transcript: String): String? {
    val words = transcript.trim().ifEmpty { return null }
    val combined = if (draft.isEmpty() || draft.last().isWhitespace()) draft + words else "$draft $words"
    return combined.takeIf { it.length <= 12000 }
}

/** Prefer natural breaks and preserve UTF-16 pairs even when a word exceeds the engine limit. */
internal fun speechParts(text: String, limit: Int): List<String> = buildList {
    require(limit >= 2)
    var start = 0
    while (start < text.length) {
        var end = minOf(text.length, start + limit)
        if (end < text.length) {
            val space = text.lastIndexOf(' ', end - 1)
            if (space >= start + limit / 2) end = space + 1
            if (text[end - 1].isHighSurrogate()) end--
        }
        add(text.substring(start, end))
        start = end
    }
}

internal fun validPronunciation(term: String, replacement: String): Boolean =
    term.length in 1..48 && replacement.length in 1..80 &&
        term == term.trim() && replacement == replacement.trim() &&
        term.any { it.isLetterOrDigit() } && replacement.any { it.isLetterOrDigit() } &&
        term.none { it.isISOControl() } && replacement.none { it.isISOControl() }

internal fun applyPronunciations(text: String, entries: Map<String, String>): String {
    if (entries.isEmpty() || text.length > 100_000) return text
    val rules = entries.entries.filter { validPronunciation(it.key, it.value) }.take(32)
        .sortedByDescending { it.key.length }
    if (rules.isEmpty()) return text
    val pattern = Regex("(?<![\\p{L}\\p{N}_])(?:" + rules.joinToString("|") { Regex.escape(it.key) } +
        ")(?![\\p{L}\\p{N}_])", RegexOption.IGNORE_CASE)
    val result = pattern.replace(text) { match ->
        rules.firstOrNull { it.key.equals(match.value, ignoreCase = true) }?.value ?: match.value
    }
    return result.takeIf { it.length <= 100_000 } ?: text
}
