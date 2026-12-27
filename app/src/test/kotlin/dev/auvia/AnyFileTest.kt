package dev.auvia

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class AnyFileTest {
    private fun zip(entries: List<Pair<String, String>>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { stream ->
            for ((name, text) in entries) {
                stream.putNextEntry(ZipEntry(name))
                stream.write(text.toByteArray())
                stream.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    @Test fun unicodeSurvivesPageBoundaries() {
        val text = "a".repeat(PAGE_BYTES - 1) + "🌿hello"
        val first = readFilePage(text.byteInputStream(), 1)
        val second = readFilePage(text.byteInputStream(), 2)
        assertTrue(first.more)
        assertFalse(second.more)
        assertEquals(text, first.text + second.text)
        assertTrue(runCatching { readFilePage(text.byteInputStream(), 3) }.isFailure)
    }

    @Test fun hugeSourceUsesLongOffsetsAndReadsOnlyOnePage() {
        var position = 0L
        val input = object : InputStream() {
            override fun read(): Int { position++; return 65 }
            override fun skip(n: Long): Long { position += n; return n }
        }
        val page = readFilePage(input, 4_000_001L)
        assertTrue(page.more)
        assertEquals("A".repeat(PAGE_BYTES), page.text)
        assertEquals(4_000_001L * PAGE_BYTES + 4, position)
    }

    @Test fun binaryAndZipReview() {
        assertEquals("00 0a ff", readFilePage(byteArrayOf(0,10,-1).inputStream(), 1).text)
        val data = zip(listOf("../outside" to "hidden", "src/app.kt" to "A".repeat(PAGE_BYTES) + "tail"))
        assertTrue(readFilePage(data.inputStream(), 1).zip)
        val index = archiveIndex(data.inputStream())
        assertFalse(index.partial)
        assertEquals(listOf(ArchiveItem(1, "src/app.kt")), index.items)
        assertEquals("tail", archivePage(data.inputStream(), index.items.single(), 2).text)
        assertTrue(runCatching { archivePage(data.inputStream(), ArchiveItem(1,"other"), 1) }.isFailure)
    }

    @Test fun stopsIndexAtLimitAndRejectsOversizedSeeks() {
        val data = zip(List(130) { "item$it" to "a" })
        val index = archiveIndex(data.inputStream())
        assertTrue(index.partial)
        assertEquals(128, index.items.size)
        assertTrue(runCatching { archivePage(data.inputStream(), index.items.first(), Long.MAX_VALUE) }.isFailure)
    }
}
