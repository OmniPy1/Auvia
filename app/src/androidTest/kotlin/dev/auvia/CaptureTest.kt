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

    private fun checkFrame() {
        ui.waitForIdle()
        ui.runOnIdle {
            assertEquals(0, ui.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
        }
        // Inspect only a synthetic emulator frame in memory. Exclude the system bars.
        val shot = requireNotNull(InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot())
        val frame = requireNotNull(shot.copy(Bitmap.Config.ARGB_8888, false))
        shot.recycle()
        try {
            var visible = 0
            for (x in frame.width / 5 until frame.width * 4 / 5 step 3) {
                for (y in frame.height / 5 until frame.height * 4 / 5 step 3) {
                    val pixel = frame.getPixel(x, y)
                    if (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel) > 300) visible++
                }
            }
            assertTrue("Expected visible Auvia content", visible > 25)
        } finally { frame.recycle() }
    }

    @Test fun chatAndProfileCanBeCaptured() {
        ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("Open profile").fetchSemanticsNodes().isNotEmpty() }
        checkFrame()
        ui.onNodeWithContentDescription("Open profile").performClick()
        ui.onNodeWithContentDescription("Close profile").assertExists()
        checkFrame()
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
