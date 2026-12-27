package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class TextToolsTest {
    @Test fun keepsSourceLocations() {
        val result = highlights("First line.\nSecond thought.\nFirst line. Last sentence.", "last")
        assertEquals(listOf(Passage(4,"Last sentence.")), result)
    }
    @Test fun boundedAndExact() {
        val input = "Only rain. Rain this morning. Rain into evening. Sun tomorrow."
        val found = highlights(input, limit = 2)
        assertEquals(2, found.size)
        assertTrue(found.all { it.text in input })
        assertTrue(found[0].position < found[1].position)
        assertTrue(highlights(input, "missing").isEmpty())
        assertTrue(highlights("   ").isEmpty())
    }
}
