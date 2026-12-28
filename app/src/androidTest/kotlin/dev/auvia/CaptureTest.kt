package dev.auvia

import android.graphics.Bitmap
import android.graphics.Color
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class CaptureTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun checkFrame(control: String) {
        ui.waitForIdle()
        ui.runOnIdle {
            assertEquals(0, ui.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
        }
        // Check the actual control bounds. The middle of the display can be empty
        // behind the scrim when a short sheet opens at the bottom.
        val node = ui.onNodeWithContentDescription(control).assertIsDisplayed()
        ui.waitUntil(5000) { controlVisible(node) }
    }

    private fun controlVisible(node: SemanticsNodeInteraction): Boolean {
        val bounds = node.fetchSemanticsNode().boundsInWindow
        val shot = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        val frame = requireNotNull(shot.copy(Bitmap.Config.ARGB_8888, false))
        shot.recycle()
        try {
            var visible = 0
            for (x in bounds.left.toInt().coerceAtLeast(0) until bounds.right.toInt().coerceAtMost(frame.width)) {
                for (y in bounds.top.toInt().coerceAtLeast(0) until bounds.bottom.toInt().coerceAtMost(frame.height)) {
                    val pixel = frame.getPixel(x, y)
                    if (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel) > 300) visible++
                }
            }
            return visible > 25
        } finally { frame.recycle() }
    }

    @Test fun chatAndProfileCanBeCaptured() {
        ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("Add or use a tool").fetchSemanticsNodes().isNotEmpty() }
        checkFrame("Add or use a tool")
        ui.onNodeWithContentDescription("Open profile").performClick()
        ui.onNodeWithContentDescription("Close profile").assertExists()
        checkFrame("Close profile")
        ui.onNodeWithContentDescription("Close profile").performClick()
    }

    @Test fun settingsFindsWorkflows() {
        ui.waitUntil(15000) { ui.onAllNodesWithTag("dock-STUDIO").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("dock-STUDIO").performClick()
        ui.onNodeWithTag("settings-search").performTextInput("workflow")
        ui.onNodeWithTag("open-WORKFLOWS").performClick()
        ui.waitUntil(15000) { ui.onAllNodesWithText("Workflow Studio").fetchSemanticsNodes().isNotEmpty() }
    }
}
