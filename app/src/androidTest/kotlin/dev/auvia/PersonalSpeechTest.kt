package dev.auvia

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.junit.Test
import org.junit.Assert.*

class PersonalSpeechTest {
    @Test fun offlineSynthesisWithSyntheticReference() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(isDisposableTestPackage(context.packageName))
        runBlocking {
            check(personalRecord(context).read() == null)
            val sample = ByteArray(192000) { i -> if (i % 2 == 1 && (i/2) % 77 < 5) 21 else 0 }
            try {
                replaceReference(context, java.util.Base64.getEncoder().encodeToString(sample))
                val chunks = Channel<Pair<String, FloatArray>>(1)
                val task = launch(Dispatchers.Default) {
                    try { speakPersonal(context, "Hello there.", chunks) } finally { chunks.close() }
                }
                var samples = 0
                var peak = 0f
                for ((_, data) in chunks) {
                    samples += data.size
                    for (v in data) {
                        check(v.isFinite())
                        peak = maxOf(peak, kotlin.math.abs(v))
                    }
                }
                task.join()
                assertTrue(samples > 0 && peak > 0f)
            } finally {
                replaceReference(context, "")
                assertNull(personalRecord(context).read())
            }
        }
    }
}
