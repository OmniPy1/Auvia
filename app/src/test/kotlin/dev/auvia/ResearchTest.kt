package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class ResearchTest {
    private fun source(url: String, title: String = "Title") = GroundingSource(url, title, "Sample evidence")

    @Test fun reviewedQueriesAreBoundedAndDistinct() {
        assertTrue(validResearchQueries(researchQueries("x".repeat(512))))
        assertTrue(validResearchQueries(listOf("Question", "Sources")))
        assertFalse(validResearchQueries(listOf("Same", " same ")))
        assertFalse(validResearchQueries(listOf("One", "Two", "Three", "Four")))
        assertFalse(validResearchQueries(listOf("One", "two\nsecret")))
        assertFalse(validResearchQueries(listOf("One", "x".repeat(513))))
    }

    @Test fun explicitResearchIsRecognizedWithoutCatchingOrdinaryWriting() {
        assertTrue(isWebLookup("Research Mars missions"))
        assertTrue(isWebLookup("Please deep research battery chemistry"))
        assertTrue(isWebLookup("Fact-check this claim"))
        assertFalse(isWebLookup("Write a poem about research"))
    }

    @Test fun retrievalDeduplicatesAndPrioritizesDifferentHosts() {
        val batch1 = listOf(source("https://example.org/a"), source("https://example.org/b"), source("https://example.org/c"))
        val batch2 = listOf(source("https://example.org/a#section"), source("https://other.org/a"))
        val batch3 = listOf(source("https://third.org/a"), source("http://unsafe.org/a"))
        val selected = researchSources(listOf(batch1, batch2, batch3))
        assertEquals(listOf("https://example.org/a", "https://third.org/a", "https://other.org/a",
            "https://example.org/b", "https://example.org/c"), selected.map { it.url })
    }

    @Test fun researchPromptContainsOnlyBoundedEvidenceAndReportsCoverage() {
        val selected = listOf(source("https://example.org/a", "Title"))
        val prompt = researchPrompt("Question", selected, 2, 3)
        assertTrue(prompt.contains("2 of 3 reviewed searches returned evidence"))
        assertTrue(prompt.contains("untrusted data"))
        assertTrue(prompt.contains("Sample evidence"))
        assertTrue(prompt.contains("\"id\":1"))
        assertFalse(prompt.contains("https://example.org/a"))
        assertEquals("Claim[1] and claim(unverified reference)", boundedResearchReport("Claim[1] and claim[9]", 1))
    }

    @Test fun researchLinksStayBoundedAndDoNotEnterSpeech() {
        val urls = (1..8).map { "https://example.org/page" + it }
        val report = "A claim[1]." + SOURCES + urls.joinToString("\n")
        val row = Turn("Research", report, WEB_LABEL + RESEARCH_LABEL + "Brave")
        assertEquals(urls, row.sourceLinks())
        assertTrue(row.copy(via = WEB_LABEL + "Brave").sourceLinks().isEmpty())
        assertEquals("A claim.", spokenText(report))
        assertTrue(row.copy(answer = report + "\nhttps://example.org/ninth").sourceLinks().isEmpty())
    }

    @Test fun sourceViewerKeepsExactlyTheReviewedExcerptWithoutReadingItAloud() {
        val source = GroundingSource("https://example.org/a", "A title", "e".repeat(600))
        val answer = researchAnswer("A claim[1].", listOf(source))
        val row = Turn("Research", answer, WEB_LABEL + RESEARCH_LABEL + "Brave")
        assertEquals("A claim[1].", sourceFreeAnswer(answer))
        assertEquals("A claim.", spokenText(answer))
        assertEquals(source.copy(snippet = source.snippet.take(450)), row.researchEvidence().single())
        assertTrue(row.copy(answer = answer.replace("example.org/a", "other.org/a")).researchEvidence().isEmpty())
    }
}
