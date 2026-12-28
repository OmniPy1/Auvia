package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class ConversationDrawerTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun horizontalPageGestureAndReturn() {
        ui.waitUntil(15000) { ui.onAllNodesWithTag("page-CHAT").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("page-CHAT").performTouchInput {
            swipe(androidx.compose.ui.geometry.Offset(width * .8f, height * .28f),
                androidx.compose.ui.geometry.Offset(width * .2f, height * .28f), durationMillis = 380)
        }
        ui.onNodeWithTag("dock-NOTES").assertIsSelected()
        ui.onNodeWithTag("dock-CHAT").performClick()
        ui.onNodeWithContentDescription("Message Auvia").assertExists()
    }

    @Test fun settingsSearchFiltersAndClears() {
        ui.waitUntil(15000) { ui.onAllNodesWithTag("dock-STUDIO").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("dock-STUDIO").performClick()
        val search = ui.onNodeWithTag("settings-search")
        search.performTextInput("dictation")
        ui.onNodeWithTag("open-VOICE").assertIsDisplayed()
        ui.onNodeWithTag("open-LAYOUT").assertDoesNotExist()
        search.performTextClearance()
        ui.onNodeWithText("Appearance Studio").assertExists()
    }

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
