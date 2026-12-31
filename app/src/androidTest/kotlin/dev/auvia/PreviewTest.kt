package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class PreviewTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun noteSurvivesRecreationAndCanBeForgotten() {
        ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("Message Auvia").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("dock-NOTES").performClick()
        ui.onNodeWithText("New note").performTextInput("Synthetic violet")
        ui.onNodeWithText("Save note", substring = true).performScrollTo().performClick()
        ui.waitUntil(15000) { ui.onAllNodesWithText("Synthetic violet").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Synthetic violet").assertIsDisplayed()
        ui.activityRule.scenario.recreate()
        ui.waitUntil(15000) { ui.onAllNodesWithText("Synthetic violet").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Delete note").performScrollTo().performClick()
        ui.onNodeWithText("Delete permanently").performClick()
        ui.onNodeWithText("Synthetic violet").assertDoesNotExist()
    }
}
