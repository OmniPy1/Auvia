package dev.auvia

import java.io.ByteArrayOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.io.InterruptedIOException
import java.nio.ByteBuffer
import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

internal data class DocumentExcerpt(val source: String, val text: String) {
    fun cite(file: String, selection: String = text): String =
        if (selection.isBlank()) "" else "[$file · $source]\n${selection.trim()}"
}

internal data class DocumentReview(
    val kind: String,
    val excerpts: List<DocumentExcerpt>,
    val omissions: List<String>
) {
    fun search(query: String): List<DocumentExcerpt> {
        val term = query.trim()
        return if (term.isEmpty()) excerpts else excerpts.filter {
            it.text.contains(term, ignoreCase = true) || it.source.contains(term, ignoreCase = true)
        }
    }
}

private const val MIB = 1024 * 1024
private const val ENTRY_LIMIT = 2 * MIB
private const val MEMORY_LIMIT = 6 * MIB
private const val CHARACTER_LIMIT = 300_000
private const val RESULT_LIMIT = 4000
internal const val PLAIN_SEARCH_LIMITS = "First 2 MiB of UTF-8 text · 4,000 excerpts or 300,000 characters."
internal const val SEARCH_LIMITS = "First 128 entries · 32 MiB packed · 24 MiB expanded · 2 MiB per file · 6 MiB retained · 4,000 excerpts or 300,000 characters."

private fun checkSearch() {
    if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
}

private class PackedStream(input: InputStream) : FilterInputStream(input) {
    var remaining = 32 * MIB
    override fun read(): Int {
        checkSearch()
        require(remaining > 0)
        return super.read().also { if (it >= 0) remaining-- }
    }
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        checkSearch()
        require(remaining > 0)
        return super.read(buffer, offset, minOf(length, remaining)).also { if (it > 0) remaining -= it }
    }
    override fun skip(n: Long) = 0L
}

private fun safeEntry(path: String) = path.length in 1..256 && !path.startsWith('/') &&
    '\\' !in path && ':' !in path && ".." !in path.split('/') &&
    path.none { it.isISOControl() || it.category == CharCategory.FORMAT }

// Read each entry exactly once. No paths are resolved, and even discarded entries
// are drained through the expanded-byte budget before moving to the next header.
private fun collectEntries(input: InputStream, notes: MutableSet<String>): Map<String, ByteArray> {
    val entries = linkedMapOf<String, ByteArray>()
    val seen = mutableSetOf<String>()
    val scratch = ByteArray(8192)
    var expanded = 24 * MIB
    var retained = MEMORY_LIMIT
    val packed = PackedStream(input)
    try {
        ZipInputStream(packed).use { zip ->
            repeat(128) {
                checkSearch()
                val entry = zip.nextEntry ?: return entries
                val path = entry.name
                val keep = !entry.isDirectory && safeEntry(path) && seen.add(path)
                if (!entry.isDirectory && !keep) notes += "Skipped unsafe or duplicate paths."
                val bytes = ByteArrayOutputStream()
                var size = 0
                while (expanded > 0) {
                    checkSearch()
                    val read = zip.read(scratch, 0, minOf(scratch.size, expanded))
                    if (read < 0) break
                    require(read > 0)
                    expanded -= read
                    size += read
                    if (keep && size <= minOf(ENTRY_LIMIT, retained)) bytes.write(scratch, 0, read)
                }
                if (expanded == 0) {
                    notes += "Reached the expanded size limit. Remaining content omitted."
                    return entries
                }
                if (keep) {
                    if (size != bytes.size()) notes += "Skipped files exceeding the file or memory limit."
                    else {
                        entries[path] = bytes.toByteArray()
                        retained -= size
                    }
                }
            }
            notes += "Reached the entry limit. Later entries were not checked."
        }
    } catch (e: InterruptedIOException) {
        throw e
    } catch (_: Exception) {
        notes += if (packed.remaining == 0) "Reached the packed size limit."
            else "Stopped at an unreadable, invalid or encrypted entry."
    }
    return entries
}

private fun decode(bytes: ByteArray): String = Charsets.UTF_8.newDecoder()
    .decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
    .also { text -> require(text.none { it.isISOControl() && it !in "\r\n\t" }) }

private class ReviewFull : RuntimeException()

private class ExcerptCollector {
    val excerpts = mutableListOf<DocumentExcerpt>()
    private var remaining = CHARACTER_LIMIT

    fun add(source: String, value: String) {
        checkSearch()
        val text = value.trim()
        if (text.isEmpty()) return
        var offset = 0
        while (offset < text.length) {
            if (remaining == 0 || excerpts.size == RESULT_LIMIT) throw ReviewFull()
            var end = minOf(text.length, offset + minOf(3000, remaining))
            if (end < text.length && text[end - 1].isHighSurrogate()) end--
            if (end == offset) throw ReviewFull()
            val label = if (offset == 0 && end == text.length) source else "$source · char ${offset + 1}"
            excerpts += DocumentExcerpt(label, text.substring(offset, end))
            remaining -= end - offset
            offset = end
        }
    }

    fun discardFrom(index: Int) {
        // Refund only the text from the failed part.
        for (i in index until excerpts.size) remaining += excerpts[i].text.length
        excerpts.subList(index, excerpts.size).clear()
    }
}

/** Search plain UTF-8 files without reading the whole source into memory. */
internal fun reviewPlainText(input: InputStream): DocumentReview {
    val bytes = ByteArrayOutputStream()
    val scratch = ByteArray(8192)
    while (bytes.size() < ENTRY_LIMIT) {
        checkSearch()
        val count = input.read(scratch, 0, minOf(scratch.size, ENTRY_LIMIT - bytes.size()))
        if (count < 0) break
        require(count > 0)
        bytes.write(scratch, 0, count)
    }
    checkSearch()
    val truncated = bytes.size() == ENTRY_LIMIT && input.read() >= 0
    val data = bytes.toByteArray()
    // A truncated final code point isn't invalid content. Only omit a suffix that
    // could be an incomplete UTF-8 code point, never invalid bytes in the middle.
    var length = data.size
    if (truncated && length > 0) {
        var start = length - 1
        while (start > 0 && length - start <= 3 && data[start].toInt() and 0xC0 == 0x80) start--
        val head = data[start].toInt() and 0xFF
        val needed = when (head) {
            in 0xC2..0xDF -> 2
            in 0xE0..0xEF -> 3
            in 0xF0..0xF4 -> 4
            else -> 0
        }
        if (needed > length - start && (start + 1 until length).all {
                data[it].toInt() and 0xC0 == 0x80
            }) length = start
    }
    val text = decode(if (length == data.size) data else data.copyOf(length))
    val notes = mutableListOf("UTF-8 lines only. Formatting and embedded media are omitted.")
    if (truncated) notes += "Reached the 2 MiB text limit. Later content omitted."
    val collector = ExcerptCollector()
    try {
        text.lineSequence().forEachIndexed { index, line -> collector.add("line ${index + 1}", line) }
    } catch (_: ReviewFull) {
        notes += "Reached the excerpt or character limit. Later content omitted."
    }
    return DocumentReview("Text", collector.excerpts, notes)
}

// Only consume the string values of known OOXML elements. Reject DTDs before
// parsing the decoded character stream, including on Android's Expat backend.
private fun readOfficePart(xml: String, unit: String, emit: (String, String, String) -> Unit) {
    require("<!DOCTYPE" !in xml && "<!ENTITY" !in xml)
    val handler = object : DefaultHandler() {
        var depth = 0
        var active = 0
        var content = false
        var reference = ""
        var type = ""
        val value = StringBuilder()
        override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
            throw SAXException("External reference")
        override fun startElement(uri: String, localName: String, qName: String, attrs: Attributes) {
            checkSearch()
            require(++depth <= 96)
            if (localName == unit) {
                require(active == 0)
                active = depth
                reference = attrs.getValue("r").orEmpty().take(32)
                type = attrs.getValue("t").orEmpty()
                value.setLength(0)
            } else if (active > 0) {
                when (localName) {
                    "t" -> content = true
                    "v" -> content = unit == "c"
                    "tab" -> value.append('\t')
                    "br", "cr" -> value.append('\n')
                }
            }
        }
        override fun characters(ch: CharArray, start: Int, length: Int) {
            if (content) value.append(ch, start, length)
        }
        override fun endElement(uri: String, localName: String, qName: String) {
            if (localName == "t" || localName == "v") content = false
            if (depth == active) {
                emit(reference, type, value.toString())
                active = 0
            }
            depth--
        }
    }
    val parser = SAXParserFactory.newInstance().apply { isNamespaceAware = true }.newSAXParser()
    parser.parse(InputSource(xml.reader()), handler)
}

internal fun reviewArchive(input: InputStream): DocumentReview {
    val notes = linkedSetOf<String>()
    val files = collectEntries(input, notes)
    val word = "word/document.xml" in files
    val sheets = files.keys.filter { it.startsWith("xl/worksheets/") && it.endsWith(".xml") }
    val slidePattern = Regex("""ppt/slides/slide([1-9][0-9]{0,8})\.xml""")
    val slides = files.keys.mapNotNull { path ->
        slidePattern.matchEntire(path)?.groupValues?.get(1)?.toIntOrNull()?.let { path to it }
    }.sortedBy { it.second }
    val collector = ExcerptCollector()
    val excerpts = collector.excerpts
    fun add(source: String, value: String) = collector.add(source, value)
    fun parse(path: String, block: (String) -> Unit) {
        val before = excerpts.size
        try {
            block(decode(files.getValue(path)))
        } catch (e: InterruptedIOException) {
            throw e
        } catch (e: ReviewFull) {
            throw e
        } catch (_: Exception) {
            collector.discardFrom(before)
            notes += "Skipped binary, non-UTF-8 or invalid content."
        }
    }
    val kind = if (word) "DOCX" else if (sheets.isNotEmpty()) "XLSX" else if (slides.isNotEmpty()) "PPTX" else "ZIP"
    try {
        when (kind) {
            "DOCX" -> {
                notes += "Main document paragraphs only. Headers, footers and attachments omitted."
                parse("word/document.xml") { xml ->
                    var index = 0
                    readOfficePart(xml, "p") { _, _, text -> add("paragraph ${++index}", text) }
                }
            }
            "XLSX" -> {
                notes += "Stored worksheet values only, including hidden cells. No formatting or formula evaluation."
                var strings = emptyList<String>()
                if ("xl/sharedStrings.xml" in files) parse("xl/sharedStrings.xml") { xml ->
                    val shared = ArrayList<String>()
                    readOfficePart(xml, "si") { _, _, value ->
                        require(shared.size < 50_000)
                        shared.add(value)
                    }
                    strings = shared
                }
                val cell = Regex("[A-Z]{1,3}[1-9][0-9]{0,6}")
                for (sheet in sheets) parse(sheet) { xml ->
                    var index = 0
                    readOfficePart(xml, "c") { address, type, value ->
                        index++
                        val label = address.takeIf { cell.matches(it) } ?: "cell $index"
                        val text = if (type == "s") strings.getOrNull(value.trim().toIntOrNull() ?: -1) else value
                        if (text == null) notes += "Skipped unresolved shared strings (limit 50,000)."
                        else add("$sheet · $label", text)
                    }
                }
            }
            "PPTX" -> {
                notes += "Slide text only, including hidden slides. Slide part numbers may differ from presentation order. Speaker notes, layouts, images and charts omitted."
                for ((path, number) in slides) parse(path) { xml ->
                    var paragraph = 0
                    readOfficePart(xml, "p") { _, _, text ->
                        add("slide part $number · paragraph ${++paragraph}", text)
                    }
                }
            }
            else -> {
                notes += "UTF-8 lines only. Nested archives stay packed."
                for (path in files.keys) parse(path) { text ->
                    text.lineSequence().forEachIndexed { index, line -> add("$path · line ${index + 1}", line) }
                }
            }
        }
    } catch (_: ReviewFull) {
        notes += "Reached the excerpt or character limit. Later content omitted."
    }
    return DocumentReview(kind, excerpts, notes.toList())
}
