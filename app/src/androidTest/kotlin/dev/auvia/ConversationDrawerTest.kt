package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class ConversationDrawerTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun openingAndClosingRecentsPreservesComposer() {
        ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("Message Auvia").fetchSemanticsNodes().isNotEmpty() }
        val field = ui.onNodeWithContentDescription("Message Auvia")
        val text = "Keep this synthetic draft across the drawer transition"
        field.performTextReplacement(text)
        field.assertTextEquals(text)
        ui.onNodeWithContentDescription("Conversations").performClick()
        ui.onNodeWithText("Recents").assertIsDisplayed()
        ui.onNodeWithContentDescription("New chat").assertIsDisplayed()
        ui.onNodeWithContentDescription("Close library").performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithContentDescription("Close library").fetchSemanticsNodes().isEmpty() }
        field.assertTextEquals(text)
        field.performTextClearance()
    }
}
