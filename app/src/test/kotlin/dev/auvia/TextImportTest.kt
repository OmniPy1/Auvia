package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class TextImportTest {
    @Test fun boundedUtf8() {
        val s = "Hello 🌱"
        assertEquals(s, readTextSelection(s.byteInputStream()))
        for (invalid in listOf(byteArrayOf(0), byteArrayOf(-1), ByteArray(12001) { 65 })) {
            assertTrue(runCatching { readTextSelection(invalid.inputStream()) }.isFailure)
        }
    }
}
