package dev.auvia

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test
import kotlinx.coroutines.runBlocking

class PersonalPlaybackTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    @Test fun compareDraftAndPlayTunedSavedReply() {
        val context = ui.activity.applicationContext
        check(isDisposableTestPackage(context.packageName))
        val sample = ByteArray(960000) { i -> if (i % 2 == 1 && (i/2) % 77 < 5) 21 else 0 }
        validateTake(sample)
        val prefs = VoicePrefs(voiceName = PERSONAL_VOICE, speed = 110, pitch = 95, personalTone = -20)
        val voice = ui.runOnUiThread { ViewModelProvider(ui.activity)[AuviaModel::class.java].voice }
        runBlocking { check(personalRecord(context).read() == null) }
        try {
            for (original in listOf(true, false)) {
                var heard = false
                ui.runOnUiThread {
                    voice.previewPersonal("Hello.", prefs, sample, original) { heard = true }
                }
                ui.waitUntil(120000) { !voice.running }
                ui.runOnUiThread { check(heard) { "Playback failed: ${voice.status}" } }
            }
            runBlocking {
                check(personalRecord(context).read() == null)
                replaceReference(context, java.util.Base64.getEncoder().encodeToString(sample))
            }
            val before = voice.completedPlaybacks
            ui.runOnUiThread { voice.read("Hello again.", prefs) }
            ui.waitUntil(120000) { !voice.running }
            check(voice.completedPlaybacks > before) { "Reply failed: ${voice.status}" }
        } finally {
            ui.runOnUiThread { voice.stop() }
            runBlocking { replaceReference(context, "") }
        }
    }
}
