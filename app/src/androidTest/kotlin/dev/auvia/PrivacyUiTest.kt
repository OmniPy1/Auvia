package dev.auvia

import android.view.WindowManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PrivacyUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun legacyScreenshotSettingAndLockKeepCaptureAvailable() {
        val activity = ui.activity
        val prefs = activity.getSharedPreferences("privacy-ui", android.content.Context.MODE_PRIVATE)
        val previous = prefs.all
        ui.runOnUiThread {
            try {
                for (locked in listOf(false, true)) {
                    prefs.edit().putBoolean("screen", true).putBoolean("lock", locked).apply()
                    activity.refreshRecentsPrivacy()
                    assertEquals(locked, PrivacySettings.locked(activity))
                    assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
                }
            } finally {
                val editor = prefs.edit()
                for (key in listOf("screen", "lock")) {
                    if (key in previous) editor.putBoolean(key, previous[key] as Boolean) else editor.remove(key)
                }
                editor.apply()
                activity.refreshRecentsPrivacy()
            }
        }
    }
}
