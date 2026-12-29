package dev.auvia

import android.content.pm.ApplicationInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WorkspaceUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun projectsOpenFromWorkspace() {
        if (ui.activity.packageName == "dev.auvia.candidate141") {
            assertEquals(0, ui.activity.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE)
        }
        ui.waitUntil(15000) { ui.onAllNodesWithTag("dock-STUDIO").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("dock-STUDIO").performClick()
        ui.onNodeWithText("Workspace").performClick()
        ui.onNodeWithTag("open-PROJECTS").performScrollTo().performClick()
        ui.onNodeWithText("Start a project").performScrollTo().performClick()
        ui.onNodeWithText("Unique project name").assertExists()
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithTag("dock-CHAT").performClick()
        ui.onNodeWithContentDescription("Message Auvia").assertExists()
    }
}
