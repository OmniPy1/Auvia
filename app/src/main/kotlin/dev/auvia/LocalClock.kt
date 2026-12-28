package dev.auvia

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

internal fun clockAnswer(question: String, now: ZonedDateTime = ZonedDateTime.now(),
                         locale: Locale = Locale.getDefault()): Turn? {
    val command = question.lowercase(Locale.ROOT).trim().trimEnd('.', '?', '!').replace('’', '\'')
        .replace(Regex("\\s+"), " ").removePrefix("please ").removePrefix("can you tell me ")
        .removeSuffix(" please").removeSuffix(" right now").removeSuffix(" here")
    val answer = when (command) {
        "what time is it", "what's the time", "what is the time", "what's the current time",
        "what is the current time", "the time", "current time" ->
            now.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
        "what day is it", "what day is today", "what's today's date", "what is today's date",
        "what's the date", "what is the date", "today's date" ->
            now.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale))
        else -> return null
    }
    return Turn(question, answer, "Device clock · " + now.zone.id)
}
