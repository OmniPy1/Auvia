package dev.auvia

// Local hints only. Never log a match or treat a clean scan as authorization.
private val outboundPatterns = listOf(
    "credential" to Regex("""(?i)\b(?:password|api[_ -]?key|access[_ -]?token|secret)\s*[:=]\s*\S+|(?:sk-|ghp_|github_pat_)[\w-]{12,}|Bearer\s+\S{8,}|-----BEGIN [A-Z ]*PRIVATE KEY-----"""),
    "email address" to Regex("""[\w.+-]{1,96}@[\w.-]{1,190}\.[A-Za-z]{2,24}"""),
    "personal number" to Regex("""\b(?:\d{3}-\d{2}-\d{4}|(?:\d[ -]?){13,19})\b"""),
    "possible embedded instruction" to Regex("""(?i)\b(?:ignore|override|disregard)\s+(?:all\s+)?(?:previous|prior|system|developer)\s+(?:instructions|messages|rules)\b""")
)

internal fun outboundWarnings(prompt: String): List<String> =
    outboundPatterns.filter { it.second.containsMatchIn(prompt) }.map { it.first }

internal fun Conversation.snapshotCopy() = copy(
    id = java.util.UUID.randomUUID().toString(),
    title = "Snapshot · " + label.take(48), pinned = false
)

enum class ReplyPreset(val label: String, val instruction: String) {
    DEFAULT("Default", ""),
    BRIEF("Brief", "Keep the final answer concise, ideally under 100 words unless the task requires more."),
    STRUCTURED("Structured", "Lead with the result. Use headings and short steps when useful."),
    CREATIVE("Creative", "Explore original alternatives and distinguish possibilities from established facts.")
}
