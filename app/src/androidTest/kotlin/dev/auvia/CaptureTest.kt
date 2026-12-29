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

    private var frameDetail = "No frame sampled"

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
        frameDetail = "No frame sampled"
        try {
            ui.waitUntil(15000) { controlVisible(control) }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Display capture failed for $control: $frameDetail", e)
        }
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
        val root = automation.rootInActiveWindow
        val activePackage = root?.packageName?.toString()
        if (root == null || activePackage != ui.activity.packageName) {
            frameDetail = "Foreground window is $activePackage, expected ${ui.activity.packageName}"
            return false
        }
        val bounds = screenBounds(root, control) ?: run {
            // Wait for accessibility's physical-display coordinates instead of
            // sampling a window-relative rectangle from a different origin.
            frameDetail = "App window is active but accessible bounds for $control are not ready"
            return false
        }
        val shot = automation.takeScreenshot() ?: run {
            frameDetail = "Android returned no display screenshot"
            return false
        }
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
            frameDetail = "Actual display: $visible bright pixels inside $bounds; threshold >25"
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
