package dev.auvia

import ai.onnxruntime.OrtEnvironment
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Rule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import kotlin.math.abs

class NeuralVoiceTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    /** Network-enabled smoke test only on the disposable, explicitly opted-in CI emulator. */
    @Test fun runtimeAndOptionalRealVoice() {
        assertTrue(OrtEnvironment.getEnvironment().version.isNotBlank())
        if (InstrumentationRegistry.getArguments().getString("auviaVoicePack") != "1") {
            check(!isPrivateCandidatePackage(InstrumentationRegistry.getInstrumentation().targetContext.packageName))
            return
        }
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        check(isPrivateCandidatePackage(app.packageName) && !NeuralVoice.installed(app))
        runBlocking {
            try {
                var percent = -1
                NeuralVoice.install(app) {
                    check(it in percent..100)
                    percent = it
                }
                check(percent == 100 && NeuralVoice.installed(app))
                for (style in NeuralVoice.ids) {
                    var samples = 0
                    NeuralVoice.speak(app, "Good morning, how are you?", style, 100) { pcm ->
                        assertTrue(pcm.all { it.isFinite() && abs(it) <= 1f })
                        assertTrue("Silence in $style, ${pcm.size} samples", pcm.count { abs(it) > 0.01f } > 1000)
                        samples += pcm.size
                    }
                    assertTrue("Duration for $style: $samples samples", samples in 11025..441000)
                    println("Neural voice $style emitted $samples samples")
                }
                lateinit var voice: VoiceController
                ui.activityRule.scenario.onActivity {
                    voice = ViewModelProvider(it)[AuviaModel::class.java].voice
                    voice.installPack()
                }
                ui.waitUntil(10000) { voice.packReady }
                val plays = ui.runOnIdle {
                    voice.read("Take a deep breath. Let's make a plan together.", VoicePrefs(voiceName = "supertonic:F1"))
                    voice.completedPlaybacks
                }
                // Observe and pause on the same main-thread turn. Waiting for Compose
                // idleness here can outlast playback while the live meter is repainting.
                ui.waitUntil(60000) {
                    ui.runOnUiThread {
                        if (voice.canPause) {
                            assertTrue("Expected speech: ${voice.status}", voice.speaking)
                            voice.togglePause()
                            true
                        } else {
                            assertTrue("Ended before pause: ${voice.status}", voice.running)
                            false
                        }
                    }
                }
                ui.runOnUiThread {
                    assertTrue("Pause: ${voice.status}", voice.paused)
                    voice.togglePause()
                    assertTrue("Resume: ${voice.status}", voice.speaking)
                }
                ui.waitUntil(60000) { !voice.running }
                ui.runOnIdle { assertTrue("Completion: ${voice.status}", voice.completedPlaybacks == plays + 1) }
            } finally {
                NeuralVoice.remove(app)
            }
            assertFalse(NeuralVoice.installed(app))
            // Verify the second pack separately to keep storage use bounded.
            val studio = SpeechPack.STUDIO
            try {
                NeuralVoice.install(app, studio) { }
                assertTrue(NeuralVoice.installed(app, studio))
                assertFalse(NeuralVoice.installed(app))
                // Exercise the same real pinned graph with explicit non-English model tags.
                for ((language, sample) in listOf("es" to "Hola, ¿cómo estás?", "ja" to "こんにちは。")) {
                    var samples = 0
                    NeuralVoice.speak(app, sample, "F1", 100, studio, language) { pcm ->
                        assertTrue(pcm.all { it.isFinite() && abs(it) <= 1f })
                        assertTrue("Silence in $language", pcm.count { abs(it) > .01f } > 1000)
                        samples += pcm.size
                    }
                    assertTrue("Duration in $language: $samples samples", samples in 11025..441000)
                }
                for (style in listOf("F1", "M5")) {
                    var buffers = 0
                    NeuralVoice.speak(app, "Hello, this is Auvia. How can I help today?", style, 100, studio) { pcm ->
                        assertTrue(pcm.all { it.isFinite() && abs(it) <= 1f })
                        assertTrue("Silence in $style, ${pcm.size} samples", pcm.count { abs(it) > .01f } > 1000)
                        buffers++
                    }
                    assertTrue("Studio $style: $buffers buffers", buffers == 1)
                }
            } finally {
                NeuralVoice.remove(app, studio)
            }
            assertFalse(NeuralVoice.installed(app, studio))
        }
    }
}
