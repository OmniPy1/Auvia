package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class ConnectorsTest {
    @Test fun searchAndCategoryNarrowTheDirectory() {
        val rows = connectorCatalog()
        assertEquals(listOf("github"), filterConnectors(rows, "git", "Development").map { it.id })
        assertEquals(listOf("mcp"), filterConnectors(rows, "MCP", "Tools").map { it.id })
        assertTrue(filterConnectors(rows, "gmail", "Live").isEmpty())
        assertEquals(listOf("weather", "wikipedia", "news", "hours", "clock"), filterConnectors(rows, "", "Live").map { it.id })
    }

    @Test fun blockedAccountsNeverLookConnected() {
        val rows = connectorCatalog()
        assertEquals("Connected as @octo", connectorStatus(rows.first { it.id == "github" }, "octo"))
        assertEquals("Not connected", connectorStatus(rows.first { it.id == "github" }, " "))
        assertEquals("Not connected", connectorStatus(rows.first { it.id == "gmail" }, "octo"))
        assertEquals("Available", connectorStatus(rows.first { it.id == "weather" }, null))
        assertEquals("Managed in Providers", connectorStatus(rows.first { it.id == "mcp" }, "octo"))
        assertEquals("Not connected", connectorStatus(rows.first { it.id == "drive" }, null, "a@b.co", emptySet()))
        assertEquals("Signed in as a@b.co", connectorStatus(rows.first { it.id == "drive" }, null, "a@b.co", setOf(DRIVE_SCOPE)))
        assertEquals("Not connected", connectorStatus(rows.first { it.id == "gmail" }, "octo", "a@b.co", setOf(DRIVE_SCOPE)))
        assertTrue(rows.filter { it.kind == ConnectorKind.BLOCKED }.all { connectorStatus(it, "octo") == "Not connected" })
    }
}
