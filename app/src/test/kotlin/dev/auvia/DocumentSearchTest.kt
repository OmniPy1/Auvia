package dev.auvia

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class DocumentSearchTest {
    private fun review(vararg entries: Pair<String, String>): DocumentReview {
        val buffer = ByteArrayOutputStream()
        ZipOutputStream(buffer).use { zip ->
            entries.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return reviewArchive(buffer.toByteArray().inputStream())
    }

    @Test fun docxJoinsRunsAndPreservesRealParagraphNumbers() {
        val doc = review("word/document.xml" to """
            <w:document xmlns:w="urn:word"><w:body><w:p/><w:p>
            <w:r><w:t>Salt &amp; </w:t></w:r><w:r><w:t>pepper</w:t></w:r>
            </w:p></w:body></w:document>""".trimIndent(), "word/footer.xml" to "hidden")
        assertEquals("DOCX", doc.kind)
        assertTrue(doc.search("hidden").isEmpty())
        val hit = doc.search("SALT & PEPPER").single()
        assertEquals("[menu.docx · paragraph 2]\npepper", hit.cite("menu.docx", "pepper"))
        assertEquals("", hit.cite("menu.docx", " "))
    }

    @Test fun spreadsheetResolvesSharedInlineAndCachedCellsWithoutRunningFormula() {
        val doc = review("xl/worksheets/sheet2.xml" to """
            <worksheet><row><c r="B2" t="s"><v>0</v></c>
            <c r="C2" t="inlineStr"><is><t>green</t></is></c>
            <c r="D2"><f>SUM(A1)</f><v>7</v></c><c r="E2" t="s"><v>5</v></c></row></worksheet>""",
            "xl/sharedStrings.xml" to "<sst><si><r><t>red</t></r><r><t>bud</t></r></si></sst>")
        assertEquals("XLSX", doc.kind)
        assertEquals(listOf("redbud", "green", "7"), doc.excerpts.map { it.text })
        assertEquals("xl/worksheets/sheet2.xml · B2", doc.search("redbud").single().source)
        assertTrue(doc.omissions.any { "unresolved" in it })
    }

    @Test fun unsafeNamesBinaryAndXmlEntitiesAreNeverIncluded() {
        val doc = review("../unsafe" to "secret", "C:/bad" to "secret", "bytes" to "secret\u0000",
            "notes/test.md" to "alpha\r\n\nBeta")
        assertEquals(DocumentExcerpt("notes/test.md · line 3", "Beta"), doc.search("BETA").single())
        assertTrue(doc.search("secret").isEmpty())
        assertTrue(doc.omissions.any { "unsafe" in it })
        val xml = review("word/document.xml" to "<!DOCTYPE p [<!ENTITY x 'bad'>]><p><t>&x;</t></p>")
        assertTrue(xml.excerpts.isEmpty())
        assertTrue(xml.omissions.any { "invalid" in it })
    }

    @Test fun oversizedEntryIsDrainedAndResultsAreBounded() {
        val doc = review("big" to "a".repeat(2 * 1024 * 1024 + 1), "ok" to "line\n".repeat(4001))
        assertEquals(4000, doc.excerpts.size)
        assertTrue(doc.omissions.any { "memory limit" in it })
        assertTrue(doc.omissions.any { "excerpt" in it })
        val many = review(*Array(129) { "file$it" to "text" })
        assertEquals(128, many.excerpts.size)
        assertTrue(many.omissions.any { "entry limit" in it })
    }

    @Test fun presentationReadsSlideTextInNumericPartOrderAndSkipsNotes() {
        fun slide(text: String) = """<p:sld xmlns:p="urn:presentation" xmlns:a="urn:drawing"><p:spTree><a:p/>
            <a:p><a:r><a:t>$text </a:t></a:r><a:r><a:t>summary</a:t></a:r></a:p>
            </p:spTree></p:sld>"""
        val doc = review("ppt/slides/slide12.xml" to slide("Later"),
            "ppt/slides/slide2.xml" to slide("First"),
            "ppt/notesSlides/notesSlide2.xml" to slide("Private notes"),
            "ppt/slides/_rels/slide2.xml.rels" to slide("Other"))
        assertEquals("PPTX", doc.kind)
        assertEquals(listOf("First summary", "Later summary"), doc.excerpts.map { it.text })
        assertEquals("[deck.pptx · slide part 2 · paragraph 2]\nFirst summary", doc.excerpts.first().cite("deck.pptx"))
        assertTrue(doc.search("Private notes").isEmpty())
        assertTrue(doc.omissions.any { "Speaker notes" in it })
    }

    @Test fun presentationRejectsMaliciousAndMalformedPartsButContinues() {
        val doc = review("ppt/slides/slide1.xml" to "<!DOCTYPE p [<!ENTITY x 'secret'>]><p><t>&x;</t></p>",
            "ppt/slides/slide2.xml" to "<slide><p><t>invalid partial</t></p>",
            "ppt/slides/slide3.xml" to "<slide><p><t>Readable</t></p></slide>")
        assertEquals(listOf("Readable"), doc.excerpts.map { it.text })
        assertTrue(doc.omissions.any { "invalid" in it })
    }

    @Test fun plainTextFindsLineNumbersAndRejectsBinary() {
        val doc = reviewPlainText("\uFEFFalpha\r\n\nBeta and more".byteInputStream())
        assertEquals("Text", doc.kind)
        assertEquals(DocumentExcerpt("line 3", "Beta and more"), doc.search("BETA").single())
        assertEquals("[report.txt · line 3]\nBeta", doc.search("line 3").single().cite("report.txt", "Beta"))
        assertTrue(runCatching { reviewPlainText("binary\u0000".byteInputStream()) }.isFailure)
    }

    @Test fun plainTextBoundsInputAndHandlesAnInterruptedUtf8CodePoint() {
        val size = 2 * 1024 * 1024
        val bytes = ("a".repeat(size - 1) + "😀 beyond limit").toByteArray()
        val input = bytes.inputStream()
        val doc = reviewPlainText(input)
        assertEquals(bytes.size - size - 1, input.available())
        assertEquals(300_000, doc.excerpts.sumOf { it.text.length })
        assertTrue(doc.omissions.any { "2 MiB" in it })
        assertTrue(doc.omissions.any { "character limit" in it })
    }

    @Test fun pdfRespectsBoundsReportsOmissionsAndOnlyInsertsCheckedText() {
        assertFalse(validPdfRange(0, 1))
        assertFalse(validPdfRange(4, 3))
        assertFalse(validPdfRange(1, PDF_BATCH_SIZE + 1))
        assertTrue(validPdfRange(Int.MAX_VALUE, Int.MAX_VALUE))
        val visited = mutableListOf<Int>()
        val review = reviewPdfRange(6, 2, 7) {
            visited += it
            when (it) {
                2 -> "First"
                3 -> " "
                4 -> error("damaged")
                5 -> "a".repeat(32001)
                else -> "Last"
            }
        }
        assertEquals((2..6).toList(), visited)
        assertEquals(4, review.omissions.size)
        assertEquals("[x.pdf · page 2]\nFirst\n\n[x.pdf · page 6]\nLast", pdfDraft("x.pdf", review.pages))
        assertEquals("[x.pdf · page 6]\nLast", pdfDraft("x.pdf", review.pages.map { it.copy(include = it.number == 6) }))
    }
}
