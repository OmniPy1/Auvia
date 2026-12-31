package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class IntegrationCatalogMediaTest {
    @Test fun searchCombinesLicenseAndTaskWithNoNetwork() {
        val rows = offlineCatalogMatches(localCatalog, "Apache code completion", false, emptySet(), false)
        assertTrue(rows.any { it.name.contains("Coder") })
        assertTrue(rows.none { it.dolphin })
    }

    @Test fun installedItemsAreExcludedAndSortUsesBytes() {
        val installed = localCatalog.first().digest
        val rows = offlineCatalogMatches(localCatalog.reversed(), "", false, setOf(installed), true)
        assertTrue(rows.isNotEmpty())
        assertFalse(rows.any { it.digest == installed })
        assertTrue(rows.zipWithNext().all { (a,b) -> a.requiredBytes <= b.requiredBytes })
    }

    @Test fun repeatedFrameTextOnlyCollapsesAdjacentDuplicates() {
        val note = sampledFrameText(listOf(0L to "Open", 111L to " Open ", 250L to "Closed", 500L to "Open"))
        assertTrue(note.contains("0:00.000"))
        assertFalse(note.contains("0:00.111"))
        assertTrue(note.contains("0:00.250"))
        assertTrue(note.contains("0:00.500"))
        assertEquals("", sampledFrameText(listOf(1L to "  ")))
    }
}
