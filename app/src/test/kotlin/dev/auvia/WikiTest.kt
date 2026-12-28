package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class WikiTest {
    @Test fun onlyAnExplicitWikipediaRequestIsRouted() {
        assertEquals("Ada Lovelace", wikiTopic("wikipedia Ada Lovelace"))
        assertEquals("Ada Lovelace", wikiTopic("Who is Ada Lovelace on Wikipedia?"))
        assertEquals("Ada Lovelace", wikiTopic("Hey wikipedia Ada Lovelace"))
        assertNull(wikiTopic("Who is Ada Lovelace?"))
        assertNull(wikiTopic("latest news"))
        assertNull(wikiTopic("wikipedia https://evil.example"))
        assertNull(wikiTopic("weather in Austin"))
        assertTrue(independentQuestion("wikipedia Ada Lovelace"))
        assertFalse(independentQuestion("Who is Ada Lovelace?"))
    }

    @Test fun theSummaryKeepsTheWikipediaPage() {
        val raw = """{"type":"standard","title":"Ada Lovelace","extract":"Augusta Ada King, Countess of Lovelace was an English mathematician.","content_urls":{"desktop":{"page":"https://en.wikipedia.org/wiki/Ada_Lovelace"}}}"""
        val text = wikiSummaryText(raw)
        assertTrue(text.contains("English mathematician"))
        assertTrue(text.endsWith("Source: https://en.wikipedia.org/wiki/Ada_Lovelace"))
    }

    @Test fun aForeignPageIsRejected() {
        val raw = """{"type":"standard","title":"Ada","extract":"This extract is long enough to be a real summary.","content_urls":{"desktop":{"page":"https://evil.example/wiki/Ada"}}}"""
        assertThrows(IllegalArgumentException::class.java) { wikiSummaryText(raw) }
    }
}
