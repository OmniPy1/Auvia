package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class WorkbenchesTest {
    private fun output(tool: Bench, input: String) = workOutput(tool, input, "", false)

    @Test fun properCsvParsingAndStatistics() {
        val text = "item,price\r\n\"one, two\",1.25\r\n\"x\"\"y\na\",2.75\r\nlast,\r\n"
        val rows = benchTable(text)
        assertEquals("one, two", rows[1][0])
        assertEquals("x\"y\na", rows[2][0])
        assertEquals("", rows[3][1])
        val report = output(Bench.DATA, text)
        assertTrue(report.contains("Sum 4 · mean 2"))
        assertTrue(report.contains("blank 1"))
        assertTrue(output(Bench.DATA, "x\n1\n=SUM(1)").contains("Text or mixed"))
    }

    @Test fun refusesAmbiguousCsvAndEmptySources() {
        listOf("header", "a,b\n1", "x\n\"y", "z\n\"q\"q", "x\na\"b").forEach { raw ->
            assertTrue(raw, runCatching { benchTable(raw) }.isFailure)
        }
        Bench.entries.forEach {
            assertTrue(runCatching { output(it, "  ") }.isFailure)
            assertTrue(runCatching { output(it, "x".repeat(12001)) }.isFailure)
        }
    }

    @Test fun researchRecordsFirstLineAndExcludesCredentials() {
        val input = "Source https://example.org/a.\nhttps://example.org/a\nhttps://user:pw@example.com\nhttps://x.org/b"
        val report = output(Bench.RESEARCH,input)
        assertTrue(report.contains("L1  ·  https://example.org/a"))
        assertTrue(report.contains("L4  ·  https://x.org/b"))
        assertTrue(report.contains("Unverified sources · 2"))
        assertFalse(report.contains("user:pw"))
    }

    @Test fun structureAndCodeCuesPreserveLineNumbers() {
        val outline = output(Bench.DOCUMENT,"# Topic\nPart A\ncontinued\n\nPart B")
        assertTrue(outline.contains("L5  ·  Part B"))
        assertTrue(outline.contains("Paragraphs · 2"))
        assertFalse(outline.contains("continued"))
        val report = output(Bench.CODE,"private fun process() {\n// FIXME\n}")
        assertTrue(report.contains("L1  ·  private fun process"))
        assertTrue(report.contains("L2  ·  follow up"))
        assertTrue(output(Bench.CREATIVE,"First line\n\nSecond line").contains("Scene 2"))
    }

    @Test fun worksheetAndPromptStayDistinct() {
        assertTrue(runCatching { output(Bench.TRANSLATE, "hello") }.isFailure)
        assertTrue(workOutput(Bench.TRANSLATE, "hello", "Spanish", false).contains("Spanish → ____"))
        Bench.entries.forEach {
            val prompt = workOutput(it,"sample", "Spanish", true)
            assertTrue(prompt.endsWith("sample"))
            assertTrue(prompt.startsWith(it.request))
        }
    }
}
