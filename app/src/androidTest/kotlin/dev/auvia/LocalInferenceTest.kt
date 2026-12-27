package dev.auvia

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*
import java.io.File

class LocalInferenceTest {
    @Test fun isolatedCpuDecodesWithoutServer() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val file = File(app.cacheDir, "test.gguf")
        try {
            instrumentation.context.assets.open("stories.gguf").use { source ->
                file.outputStream().use { source.copyTo(it) }
            }
            val out = StringBuilder()
            runBlocking {
                runGguf(app, file, "Hello", 0)
                runGguf(app, file, "Once upon a time", 12) { if (!it.startsWith("\n\n[")) out.append(it) }
            }
            assertTrue(out.isNotBlank())
        } finally { file.delete() }
    }
}
