package dev.auvia

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/** Advance at phrase boundaries. Never return half of a surrogate pair or wait for a long URL forever. */
internal fun nextPhrase(text: String, shown: Int, finished: Boolean): Int {
    if (shown >= text.length) return text.length
    val remaining = text.length - shown
    val target = when {
        finished -> maxOf(14, (remaining + 14) / 15)
        remaining > 480 -> maxOf(40, remaining / 12)
        remaining > 100 -> 24
        else -> 16
    }
    var boundary = shown
    for (i in shown until minOf(text.length, shown + target + 18)) {
        val c = text[i]
        if (c == '\n' || c in ".!?。！？" && (i + 1 == text.length || text[i + 1].isWhitespace())) {
            if (i > shown) return i + 1
        }
        if (c.isWhitespace()) {
            boundary = i + 1
            if (boundary - shown >= target) return boundary
        }
    }
    if (finished && remaining <= target + 18) return text.length
    if (boundary > shown && (finished || boundary - shown >= 8)) return boundary
    if (!finished && remaining < 48) return shown
    val end = minOf(text.length, shown + target)
    return if (end < text.length && text[end - 1].isHighSurrogate()) end + 1 else end
}

/** The network reader always continues. Only the newest cumulative snapshot is queued for display. */
internal suspend fun pacedReply(
    reduced: Boolean, publish: (String) -> Unit,
    generate: suspend ((String) -> Unit) -> String
): String = coroutineScope {
    if (reduced) return@coroutineScope generate(publish)
    val queue = Channel<String>(Channel.CONFLATED)
    val reader = async {
        try { generate { queue.trySend(it) }.also { queue.trySend(it) } }
        finally { queue.close() }
    }
    var shown = 0
    var text = ""
    var finishing = false
    var finishSteps = 0
    while (true) {
        ensureActive()
        val update = if (!finishing && (shown == text.length || nextPhrase(text, shown, false) == shown))
            queue.receiveCatching() else queue.tryReceive()
        update.getOrNull()?.let { text = it }
        finishing = finishing || update.isClosed
        if (finishing && shown >= text.length) break
        // Drain large bursts evenly. A fixed budget avoids a large jump at the end.
        val end = if (finishing) {
            val frames = 24 - finishSteps++
            if (frames <= 1) text.length else {
                val step = (text.length - shown) / frames
                val start = if (step > 36) shown + step - 14 else shown
                nextPhrase(text, start, true)
            }
        } else nextPhrase(text, shown, false)
        if (end > shown) {
            shown = end
            publish(text.take(end))
            if (finishing && shown == text.length) {
                delay(86L)
                break
            }
            delay(if (text.length - shown > 500) 62L else 92L)
        }
    }
    reader.await()
}

private val spokenFence = Regex("""(?ms)^ {0,3}(```|~~~)[^\n]*\n.*?^ {0,3}\1[ \t]*(?=\n|$)""")
private val spokenLink = Regex("""!?\[([^\]\n]{1,140})]\(https?://[^)\s]+\)""")
private val spokenUrl = Regex("""https?://[^\s]+""")
private val spokenEmphasis = Regex("""(?<!\w)(\*\*|__|\*)([^\n*]{1,320}?)\1(?!\w)""")
private val speechUnit = Regex("""(?<![\w.])(-?\d+(?:\.\d+)?)[ \t]*(°F|°C|km/h|mph|mi|km|%)(?![\w%])""")
private val spokenCitation = Regex("""(?<=\S)\[\d{1,3}](?=[\s,.!?;:]|$)""")

internal fun spokenText(raw: String): String {
    val weather = weatherPresentation(raw)
    val body = weather?.speech ?: sourceFreeAnswer(raw)
    return conversationalProse(body)
        .replace(spokenFence, "Code is shown in chat.")
        .replace(spokenLink, "$1")
        // Known standalone metadata and attribution lines do not belong in the spoken answer.
        // Attribution stays on screen and in the original transcript.
        .replace(Regex("""(?m)^© OpenStreetMap contributors[ \t]*$"""), "")
        .replace(Regex("""(?m)^Source: https?://[^\n]*$"""), "")
        .replace(spokenUrl) { match -> match.value.takeLastWhile { it in ".,!?" } }
        .replace(Regex("""(?m)^[ \t]*(?:#{1,6}[ \t]+|[-*+>•][ \t]+|[-_*]{3,}$)"""), "")
        .replace(spokenEmphasis, "$2")
        .replace(Regex("""`([^`\n]+)`"""), "$1")
        .replace(spokenCitation, "")
        .replace(speechUnit) { match ->
            val number = match.groupValues[1]
            val unit = match.groupValues[2]
            val singular = number.toDoubleOrNull()?.let { kotlin.math.abs(it) == 1.0 } ?: false
            val normalized = if (number.startsWith('-')) "minus " + number.drop(1) else number
            "$normalized " + when (unit) {
                "°F" -> if (singular) "degree Fahrenheit" else "degrees Fahrenheit"
                "°C" -> if (singular) "degree Celsius" else "degrees Celsius"
                "mph" -> if (singular) "mile per hour" else "miles per hour"
                "km/h" -> if (singular) "kilometer per hour" else "kilometers per hour"
                "mi" -> if (singular) "mile" else "miles"
                "km" -> if (singular) "kilometer" else "kilometers"
                else -> "percent"
            }
        }
        .replace(Regex("""[ \t]*·[ \t]*"""), ". ")
        .replace(Regex("""[ \t]+"""), " ")
        .replace(Regex("""[ \t]+([,.!?;:])"""), "$1")
        .trim()
}

internal fun shortSource(via: String): String =
    via.substringBefore(" · ").substringBefore("https://").trim().take(60).ifEmpty { "Auvia" }
