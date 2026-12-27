package dev.auvia

import java.io.FilterInputStream
import java.io.InputStream
import java.io.InterruptedIOException
import java.nio.ByteBuffer
import java.util.zip.ZipInputStream

internal const val PAGE_BYTES = 2048
private const val MAX_PACKED = 32 * 1024 * 1024
private const val MAX_EXPANDED = 24 * 1024 * 1024
private const val MAX_ENTRIES = 128

internal data class FilePage(val number: Long, val text: String, val binary: Boolean, val more: Boolean, val zip: Boolean)
internal data class ArchiveItem(val index: Int, val name: String)
internal data class ArchiveIndex(val items: List<ArchiveItem>, val partial: Boolean)

private fun checkReading() {
    if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
}

// The document may be a non-seekable stream. Skip rather than accumulating its prefix.
internal fun readFilePage(input: InputStream, page: Long): FilePage {
    require(page in 1..(Long.MAX_VALUE / PAGE_BYTES))
    var remaining = (page - 1) * PAGE_BYTES
    while (remaining > 0) {
        checkReading()
        val count = input.skip(remaining)
        if (count == 0L) {
            require(input.read() >= 0)
            remaining--
        } else {
            require(count in 1..remaining)
            remaining -= count
        }
    }
    // A four-byte code point may begin on the final byte. Complete it on this
    // page and omit any continuation bytes at the beginning of the next one.
    val bytes = ByteArray(PAGE_BYTES + 4)
    var size = 0
    while (size < bytes.size) {
        checkReading()
        val n = input.read(bytes, size, bytes.size - size)
        if (n < 0) break
        require(n > 0)
        size += n
    }
    require(size > 0 || page == 1L)
    fun continuation(i: Int) = bytes[i].toInt() and 0xc0 == 0x80
    var start = 0
    if (page > 1) while (start < minOf(3, size) && continuation(start)) start++
    var end = minOf(size, PAGE_BYTES)
    while (end < minOf(size, PAGE_BYTES + 3) && continuation(end)) end++
    val decoded = runCatching {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, start, end - start)).toString()
    }.getOrNull()?.takeUnless { s -> s.any { it.isISOControl() && it !in "\r\n\t" } }
    val text = decoded ?: buildString {
        val alphabet = "0123456789abcdef"
        for (i in 0 until minOf(size, PAGE_BYTES)) {
            if (i > 0) append(if (i % 16 == 0) '\n' else ' ')
            append(alphabet[(bytes[i].toInt() ushr 4) and 15])
            append(alphabet[bytes[i].toInt() and 15])
        }
    }
    val zip = page == 1L && size >= 4 && bytes[0] == 80.toByte() && bytes[1] == 75.toByte() &&
        bytes[2] == 3.toByte() && bytes[3] == 4.toByte()
    return FilePage(page, text, decoded == null, size > if (decoded == null) PAGE_BYTES else end, zip)
}

private class ReadBudget(input: InputStream, var left: Int) : FilterInputStream(input) {
    override fun read(): Int {
        checkReading()
        require(left > 0)
        return super.read().also { if (it >= 0) left-- }
    }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        checkReading()
        require(left > 0)
        val n = super.read(b, off, minOf(len, left))
        if (n > 0) left -= n
        return n
    }
    private val scratch = ByteArray(8192)
    override fun skip(n: Long): Long =
        read(scratch, 0, minOf(n, scratch.size.toLong()).toInt()).coerceAtLeast(0).toLong()
}

// Manually drain only through the same expanded-byte budget. Calling nextEntry on
// an unfinished entry would otherwise let ZipInputStream inflate unbounded data.
private fun visitArchive(input: InputStream, visit: (ArchiveItem, InputStream) -> Boolean): Boolean {
    ZipInputStream(ReadBudget(input, MAX_PACKED)).use { zip ->
        val bounded = ReadBudget(zip, MAX_EXPANDED)
        val scratch = ByteArray(8192)
        for (index in 0 until MAX_ENTRIES) {
            checkReading()
            val entry = zip.nextEntry ?: return false
            val name = entry.name
            if (!entry.isDirectory && name.length in 1..256 && !name.startsWith('/') &&
                '\\' !in name && ".." !in name.split('/') && name.none { it.isISOControl() || it.category == CharCategory.FORMAT }) {
                if (visit(ArchiveItem(index, name), bounded)) return false
            }
            while (bounded.left > 0) {
                val n = bounded.read(scratch, 0, scratch.size)
                if (n < 0) break
                require(n > 0)
            }
            if (bounded.left == 0) return true
        }
        return true
    }
}

internal fun archiveIndex(input: InputStream): ArchiveIndex {
    val items = mutableListOf<ArchiveItem>()
    val partial = visitArchive(input) { item, _ -> items.add(item); false }
    require(items.isNotEmpty())
    return ArchiveIndex(items, partial)
}

internal fun archivePage(input: InputStream, item: ArchiveItem, page: Long): FilePage {
    require(page in 1L..(MAX_EXPANDED / PAGE_BYTES).toLong())
    var result: FilePage? = null
    visitArchive(input) { candidate, stream ->
        if (candidate == item) result = readFilePage(stream, page)
        result != null
    }
    return requireNotNull(result)
}
