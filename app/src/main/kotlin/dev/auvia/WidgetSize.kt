package dev.auvia

internal enum class WidgetTier { SLIM, COMPACT, MEDIUM, LARGE }

/** Home-screen spans from the video: a short bar, a narrow bar, a chat card, then the large panel. */
internal fun widgetTier(widthDp: Int, heightDp: Int): WidgetTier = when {
    heightDp < 130 -> if (widthDp < 210) WidgetTier.SLIM else WidgetTier.COMPACT
    heightDp < 250 || widthDp < 300 -> WidgetTier.MEDIUM
    else -> WidgetTier.LARGE
}

internal fun widgetChatRows(chats: List<Conversation>): List<Pair<String, String>> =
    chats.take(2).map { it.id to it.label.take(42) }
