package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class GitHubDevUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun noDeveloperActionsWithoutConnectedAccount() {
        ui.waitUntil(15000) { ui.onAllNodesWithTag("dock-STUDIO").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("dock-STUDIO").performClick()
        ui.onNodeWithTag("settings-search").performTextInput("GitHub")
        ui.onNodeWithTag("open-GITHUB").performScrollTo().performClick()
        ui.onNodeWithText("Manage connections").performScrollTo().performClick()
        ui.onNodeWithTag("github-dev-no-account").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Review GitHub request").assertDoesNotExist()
    }
}
