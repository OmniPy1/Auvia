package dev.auvia

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.unit.dp

internal object PrivacySettings {
    private fun prefs(c: Context) = c.getSharedPreferences("privacy-ui", Context.MODE_PRIVATE)
    fun locked(c: Context) = prefs(c).getBoolean("lock", false)
    fun protected(c: Context) = prefs(c).getBoolean("screen", false)
    fun setLock(c: Context, value: Boolean) = prefs(c).edit().putBoolean("lock", value).commit()
    fun setProtection(c: Context, value: Boolean) = prefs(c).edit().putBoolean("screen", value).commit()
    fun deviceSecure(c: Context) = c.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true
}

@Composable
internal fun LockedAuvia(error: String, unlock: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(24.dp))
            Text("Auvia is locked", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
            Text("Unlock with your device’s security method.")
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(24.dp))
            Button(onClick = unlock) { Text("Unlock") }
        }
    }
}

@Composable
internal fun PrivacyControls() {
    val activity = LocalActivity.current as? MainActivity ?: return
    var lock by remember { mutableStateOf(PrivacySettings.locked(activity)) }
    var screen by remember { mutableStateOf(PrivacySettings.protected(activity)) }
    var error by remember { mutableStateOf("") }
    Text("Privacy and security", style = MaterialTheme.typography.titleLarge)
    Text("Protect the app interface on this device. Your encrypted workspace is unchanged.")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Lock when leaving Auvia")
            Text("Use your phone's screen lock. Also hides widget details and blocks screenshots and recent-app previews.",
                style = MaterialTheme.typography.bodySmall)
        }
        Switch(lock, { enabled ->
            if (!PrivacySettings.deviceSecure(activity)) error = "Set up a secure screen lock in Android first."
            else activity.authenticate {
                if (PrivacySettings.setLock(activity, enabled)) {
                    lock = enabled
                    if (enabled) activity.stopService(Intent(activity, BubbleService::class.java))
                    activity.refreshScreenProtection()
                    ShortcutWidget.refreshPrivacy(activity)
                    error = ""
                } else error = "Could not save protection. Try again."
            }
        })
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Block screenshots")
            Text("Also blocks ordinary screen recording of Auvia.", style = MaterialTheme.typography.bodySmall)
        }
        Switch(screen || lock, { enabled ->
            if (PrivacySettings.setProtection(activity, enabled)) {
                screen = enabled
                activity.refreshScreenProtection()
            } else error = "Could not save screenshot protection."
        }, enabled = !lock)
    }
    if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
    if (activity.privacyError.isNotEmpty()) Text(activity.privacyError, color = MaterialTheme.colorScheme.error)
    Text("Existing exports, notifications and other apps are outside this screen lock.", style = MaterialTheme.typography.bodySmall)
}
