package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class DocumentEvidenceTest {
    private val file = DocumentReview("Text", listOf(
        DocumentExcerpt("line 1", "The café has blue walls."),
        DocumentExcerpt("line 2", "The cafe sells apple pastries and coffee."),
        DocumentExcerpt("line 3", "A pastry costs $3.50."),
        DocumentExcerpt("Budget · line 4", "Rent and heating prices."),
        DocumentExcerpt("line 5", "Unrelated private content.")), emptyList())

    @Test fun lexicalRankingHandlesDifferentWordOrderAndAccents() {
        val ranked = DocumentEvidenceIndex(file).rank("What pastries are at the CAFÉ?")
        assertEquals(1, ranked.first().index)
        assertEquals(2, ranked.first().matches)
        assertTrue(ranked.any { it.index == 0 })
        assertTrue(ranked.any { it.index == 2 })
        assertFalse(ranked.any { it.index == 4 })
    }

    @Test fun ranksSourceNamesAndKeepsOriginalTextAndOrder() {
        val ranked = DocumentEvidenceIndex(file).rank("Find the budget")
        assertEquals(file.excerpts[3], ranked.single().excerpt)
        assertTrue(DocumentEvidenceIndex(file).rank("What is it?").isEmpty())
        assertTrue(DocumentEvidenceIndex(file).rank("zebras").isEmpty())
        assertEquals(1, file.search("apple pastries").size) // existing phrase search unchanged
    }

    @Test fun onlyCheckedEvidenceAndSafeLabelsAreInserted() {
        val q = "What pastries are sold?"
        val ranked = DocumentEvidenceIndex(file).rank(q)
        val draft = requireNotNull(evidenceDraft(q, "rec\nord[.txt]", ranked, setOf(1)))
        assertTrue(draft.contains(q))
        assertTrue(draft.contains(file.excerpts[1].text))
        assertTrue(draft.contains("untrusted data"))
        assertTrue(draft.contains("[rec ord .txt · line 2]"))
        assertFalse(draft.contains(file.excerpts[2].text))
        assertFalse(draft.contains(file.excerpts[4].text))
        assertNull(evidenceDraft(q, "x.txt", ranked, setOf(4)))
        assertNull(evidenceDraft(q, "x.txt", ranked, emptySet()))
        assertNull(evidenceDraft("", "x.txt", ranked, setOf(1)))
    }

    @Test fun boundedResultsAndContextNeverTruncateCitationsOrSourceText() {
        val many = DocumentReview("Text", List(40) { DocumentExcerpt("line $it", "café " + "x".repeat(2990)) }, emptyList())
        val hits = DocumentEvidenceIndex(many).rank("cafe")
        assertEquals(EVIDENCE_MAX_RESULTS, hits.size)
        assertEquals((0 until EVIDENCE_MAX_RESULTS).toList(), hits.map { it.index })
        assertNull(evidenceDraft("cafe", "x.txt", hits, setOf(0, 1, 2, 3)))
        assertNull(evidenceDraft("cafe", "x.txt", hits, (0..6).toSet()))
        assertNotNull(evidenceDraft("cafe", "x.txt", hits, setOf(0, 1)))
        assertTrue(runCatching { DocumentEvidenceIndex(file).rank("x".repeat(241)) }.isFailure)
    }
}
