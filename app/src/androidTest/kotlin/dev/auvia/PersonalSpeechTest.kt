package dev.auvia

import androidx.test.platform.app.InstrumentationRegistry
import com.k2fsa.sherpa.onnx.GenerationConfig
import org.junit.Test
import org.junit.Assert.*

class PersonalSpeechTest {
    @Test fun offlineSynthesisWithSyntheticReference() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(isDisposableTestPackage(context.packageName))
        val engine = personalEngine(context)
        try {
            assertEquals(24000,engine.sampleRate())
            val sample = FloatArray(96000) { i -> if (i % 77 < 3) .15f else 0f }
            var count = 0
            val audio = engine.generateWithConfigAndCallback("Hello there.",
                GenerationConfig(referenceAudio = sample, referenceSampleRate = 16000)) { pcm ->
                count += pcm.size
                1
            }
            assertTrue(count > 0 || audio.samples.isNotEmpty())
            assertTrue(audio.samples.all { it.isFinite() })
        } finally { engine.release() }
    }
}
