package dev.auvia

import java.io.ByteArrayInputStream
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class WebFilesTest {
    @Test fun streamsOriginalBytesWithoutOpeningFileDuringReview() {
        val data = ByteArray(195432) { it.toByte() }
        var opened = 0
        val file = WholeFile("chat","https://example.org", "example.zip", null) {
            opened++
            ByteArrayInputStream(data)
        }
        val form = file.multipart()
        assertEquals(-1L,form.contentLength())
        assertEquals(0,opened)
        val out = Buffer()
        form.writeTo(out)
        assertEquals(1,opened)
        val parts = Buffer()
        form.part(0).body.writeTo(parts)
        assertArrayEquals(data,parts.readByteArray())
        assertTrue(out.readUtf8(150).contains("example.zip"))
    }
    @Test fun truncatedOrGrowingFileFailsClosed() {
        for (size in listOf(2L,4L)) {
            val file = WholeFile("c","https://example.org","test.txt",size) { "ABC".byteInputStream() }
            assertTrue(runCatching { file.multipart().writeTo(Buffer()) }.isFailure)
        }
        assertEquals("myFile.zip", safeFilename("../my\r\nFile.zip"))
    }
    @Test fun fileApprovalIsBoundToExactFileAndHost() {
        val req = Request(Route.WEBUI,"https://example.org","model","draft","one")
        assertTrue(req.authorized(false,req))
        assertFalse(req.authorized(true,req))
        assertFalse(req.authorized(false,req.copy(attachmentId="two")))
        assertFalse(req.authorized(false,req.copy(origin="https://other.org")))
        val other = req.copy(route=Route.OLLAMA)
        assertFalse(other.authorized(false,other))
        assertEquals("/api/chat/completions", endpoint(req.origin,"chat",req.route).encodedPath)
    }
    @Test fun doNotSubmitPromptIfFileIndexingFailed() {
        val row = """{"status":true,"id":"abc-123","data":{"status":"completed"}}"""
        assertEquals("abc-123",indexedFile(row))
        assertTrue(runCatching { indexedFile(row.replace("completed","failed")) }.isFailure)
        assertTrue(runCatching { indexedFile(row.replace("abc-123","../unsafe")) }.isFailure)
    }
}
