package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class ConnectorMarketplaceUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun customConnectorRequiresConfigurationBeforeInstall() {
        ui.waitUntil(15000) { ui.onAllNodesWithTag("dock-STUDIO").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("dock-STUDIO").performClick()
        ui.onNodeWithTag("settings-search").performTextInput("Connectors")
        ui.onNodeWithTag("open-CONNECTORS").performScrollTo().performClick()
        ui.waitUntil(15000) { ui.onAllNodesWithTag("connector-new-api").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("connector-new-api").performScrollTo().performClick()
        ui.onNodeWithText("Configure direct API").assertExists()
        ui.onNodeWithText("Install configuration only").assertIsNotEnabled()
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithText("Configure direct API").assertDoesNotExist()
    }
}
