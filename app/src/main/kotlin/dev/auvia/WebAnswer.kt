package dev.auvia

import java.net.URI

internal const val WEB_LABEL = "Web search · "
internal fun safeWebLink(value: String): Boolean = value.length in 10..1500 &&
    value.all { it.code in 33..126 } && runCatching {
        val uri = URI(value)
        val host = uri.host.orEmpty()
        uri.scheme == "https" && uri.userInfo == null && uri.port in listOf(-1,443) &&
            host.contains('.') && host.matches(Regex("[a-zA-Z0-9.-]+")) &&
            host.any(Char::isLetter) && !host.endsWith(".local",true)
    }.getOrDefault(false)

internal const val SOURCES = "\n\nSources\n"

internal fun Turn.sourceLinks(): List<String> {
    if (!via.startsWith(WEB_LABEL)) return emptyList()
    val lines = answer.substringAfterLast(SOURCES, "").lines()
    return if (lines.size <= 4 && lines.all(::safeWebLink)) lines.distinct() else emptyList()
}
