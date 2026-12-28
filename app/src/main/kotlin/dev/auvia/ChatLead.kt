package dev.auvia

internal val casualLead = Regex(
    """(?ix)^(?:(?:hey|hi|hello|hiya|yo|ok|okay|alright|all\s+right|so|well|um|uh|auvia)[,!.]*\s+)+"""
)

/** Drop a greeting or filler so “Hey, what’s the news” is the same question as “what’s the news”. */
internal fun withoutLead(text: String): String {
    val line = text.trim().trimEnd('?', '!', '.').replace('’', '\'').replace('‘', '\'')
        .replace(Regex("""\s+"""), " ")
        .replace(Regex("(?i),? please$"), "")
        .trim()
    return line.replace(casualLead, "").trim()
}
