package dev.auvia

import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetTierTest {
    @Test fun theHomeWidgetFollowsTheResizeInTheRecording() {
        assertEquals(WidgetTier.COMPACT, widgetTier(320, 72))
        assertEquals(WidgetTier.SLIM, widgetTier(160, 72))
        assertEquals(WidgetTier.MEDIUM, widgetTier(220, 240))
        assertEquals(WidgetTier.LARGE, widgetTier(360, 320))
        val long = "Phony and chats that are longer than the row"
        val rows = widgetChatRows(listOf(
            Conversation(id = "one", title = "Greeting"),
            Conversation(id = "two", title = long),
            Conversation(id = "three", title = "Hidden")
        ))
        assertEquals(listOf("one" to "Greeting", "two" to long.take(42)), rows)
    }
}
