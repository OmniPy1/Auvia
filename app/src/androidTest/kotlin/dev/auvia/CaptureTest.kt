package dev.auvia

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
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
        ui.onNodeWithContentDescription(control).assertIsDisplayed()
        // UiAutomation captures the physical display. A sheet has its own window
        // origin, and the IME and inset animations can move it between frames.
        ui.waitUntil(15000) { controlVisible(control) }
    }

    private fun screenBounds(node: AccessibilityNodeInfo, label: String): Rect? {
        if (node.isVisibleToUser && node.contentDescription?.toString() == label) {
            return Rect().also { node.getBoundsInScreen(it) }
        }
        for (index in 0 until node.childCount) {
            val child = node.getChild(index) ?: continue
            screenBounds(child, label)?.let { return it }
        }
        return null
    }

    private fun controlVisible(control: String): Boolean {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val bounds = automation.rootInActiveWindow?.let { screenBounds(it, control) } ?: run {
            // Compose semantics can be ready before the accessibility tree.
            val b = ui.onNodeWithContentDescription(control).fetchSemanticsNode().boundsInWindow
            Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
        }
        val shot = automation.takeScreenshot() ?: return false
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
