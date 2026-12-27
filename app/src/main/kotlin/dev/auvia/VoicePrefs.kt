package dev.auvia

import org.json.JSONObject
import java.util.Locale

enum class VoiceLook(val title: String) {
    RIBBON("Silk"), HALO("Orbit"), BARS("Chimes")
}

// Recognition services use different scales. This only controls a visual, never a recording decision.
internal fun visualLevel(db: Float): Float = if (db.isFinite()) ((db + 2f) / 14f).coerceIn(0f, 1f) else 0f

/** Empty IDs follow the current device language and its best installed match. */
data class VoicePrefs(
    val voiceName: String = "",
    val inputTag: String = "",
    val speed: Int = 100,
    val pitch: Int = 100,
    val readReplies: Boolean = false,
    val showVisual: Boolean = true,
    val look: VoiceLook = VoiceLook.RIBBON
) {
    init {
        require(speed in 50..200 && pitch in 70..130)
        require(inputTag.isEmpty() || Locale.forLanguageTag(inputTag).language.isNotEmpty())
    }

    fun encode(): JSONObject = JSONObject()
        .put("voice", voiceName).put("input", inputTag)
        .put("speed", speed).put("pitch", pitch)
        .put("readReplies", readReplies).put("visual", showVisual).put("look", look.name)

    companion object {
        fun decode(json: JSONObject) = VoicePrefs(
            json.optString("voice", ""), json.optString("input", ""),
            json.optInt("speed", 100), json.optInt("pitch", 100),
            json.opt("readReplies") == true, json.optBoolean("visual", true),
            VoiceLook.entries.firstOrNull { it.name == json.optString("look") } ?: VoiceLook.RIBBON
        )
    }
}

internal data class Speaker(val id: String, val locale: Locale)

internal fun pickSpeaker(options: List<Speaker>, saved: String, device: Locale): Speaker? {
    if (saved.isNotEmpty()) return options.firstOrNull { it.id == saved }
    return options.firstOrNull { it.locale == device }
        ?: options.firstOrNull { it.locale.language == device.language }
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
