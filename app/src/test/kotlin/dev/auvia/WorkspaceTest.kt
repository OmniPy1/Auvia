package dev.auvia

import org.junit.Test
import org.junit.Assert.*

class WorkspaceTest {
    @Test fun unicodeRoundTrip() {
        val w = Workspace(listOf(Turn("🌱","نعم","device")), listOf("line\nbreak"), 3, true, listOf("Done"))
        assertEquals(w, Workspace.decode(w.encode()))
    }
    @Test fun futureSchemaIsRejected() {
        assertTrue(runCatching { Workspace.decode("""{"version":2}""") }.isFailure)
    }
}
