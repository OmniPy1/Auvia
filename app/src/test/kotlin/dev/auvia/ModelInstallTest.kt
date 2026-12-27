package dev.auvia

import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.Assert.*

class ModelInstallTest {
    private val sample = "GGUF".toByteArray() + ByteArray(60)
    private fun copy(bytes: ByteArray, max: Long, hash: String?) = runBlocking {
        copyWeights(bytes.inputStream(), ByteArrayOutputStream(), max, hash) {}
    }
    @Test fun pinsAndIdentifiersAreDistinct() {
        assertEquals(6, localCatalog.map { it.digest }.distinct().size)
        assertEquals(2, localCatalog.count { it.dolphin })
        assertTrue(localCatalog.all { it.digest.matches(modelId) && it.url.startsWith("https://huggingface.co/") })
    }
    @Test fun rejectNonWeightsAndChangedContent() {
        assertThrows(LocalFailure::class.java) { copy(ByteArray(60), 100, null) }
        assertThrows(LocalFailure::class.java) { copy(sample, 63, null) }
        assertThrows(LocalFailure::class.java) { copy(sample, 64, "a".repeat(64)) }
        val hash = copy(sample, 64, null)
        assertEquals(hash, copy(sample, 64, hash))
    }
    @Test fun restoreChoiceAndRejectUnsafeIdentifiers() {
        val item = Workspace(weightId = localCatalog.first().digest)
        assertEquals(item, Workspace.decode(item.encode()))
        assertThrows(IllegalArgumentException::class.java) { Workspace.decode(item.copy(weightId = "../outside").encode()) }
    }
}
