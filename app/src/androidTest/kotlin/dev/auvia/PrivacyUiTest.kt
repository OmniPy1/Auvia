package dev.auvia

import android.view.WindowManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PrivacyUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun screenshotProtectionCanBeEnabledAndDisabled() {
        val activity = ui.activity
        ui.runOnUiThread {
            try {
                assertTrue(PrivacySettings.setProtection(activity, true))
                activity.refreshScreenProtection()
                assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                assertTrue(PrivacySettings.setProtection(activity, false))
                activity.refreshScreenProtection()
                assertFalse(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            } finally {
                PrivacySettings.setProtection(activity, false)
                activity.refreshScreenProtection()
            }
        }
    }
}
