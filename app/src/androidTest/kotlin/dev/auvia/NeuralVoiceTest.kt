package dev.auvia

import ai.onnxruntime.OrtEnvironment
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class NeuralVoiceTest {
    /** Network-enabled smoke test only on the disposable, explicitly opted-in CI emulator. */
    @Test fun runtimeAndOptionalRealVoice() {
        assertTrue(OrtEnvironment.getEnvironment().version.isNotBlank())
        if (InstrumentationRegistry.getArguments().getString("auviaVoicePack") != "1") return
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        check(app.packageName == "dev.auvia.candidate9" && !NeuralVoice.installed(app))
        runBlocking {
            try {
                var percent = -1
                NeuralVoice.install(app) {
                    check(it in percent..100)
                    percent = it
                }
                check(percent == 100 && NeuralVoice.installed(app))
                for (style in listOf("F1", "M1")) {
                    var samples = 0
                    NeuralVoice.speak(app, "Good morning, how are you?", style, 100) { pcm ->
                        assertTrue(pcm.all { it.isFinite() && abs(it) <= 1f })
                        assertTrue(pcm.count { abs(it) > 0.01f } > 1000)
                        samples += pcm.size
                    }
                    assertTrue(samples in 11025..441000)
                    println("Neural voice $style emitted $samples samples")
                }
            } finally {
                NeuralVoice.remove(app)
            }
            assertFalse(NeuralVoice.installed(app))
        }
    }
}
