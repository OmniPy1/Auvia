package dev.auvia

private val privateMarks = listOf(
    "my password", "my address", "social security", "bank account", "credit card", "private note"
)

/** A hint only. It never changes the selected model or sends a request. */
internal fun looksPrivate(text: String): Boolean {
    val value = text.lowercase()
    return privateMarks.any { it in value }
}

internal fun routeAdvice(localOnly: Boolean, freeOnly: Boolean, personal: Boolean, localReady: Boolean): String = when {
    localOnly && localReady -> "On-device is selected and ready. This message stays on the phone."
    localOnly -> "On-device is selected. Check the local model before sending. Nothing goes to a server from this hint."
    personal -> "This looks personal. On-device keeps it off the network. Online still needs a separate approval."
    freeOnly -> "Free-only is on. Paid models and paid web answers stay blocked until you turn it off."
    else -> "Online needs a separate approval. This hint does not send the message or pick a price."
}
