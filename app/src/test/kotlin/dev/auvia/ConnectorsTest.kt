package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class ConnectorsTest {
    @Test fun searchAndCategoryNarrowTheDirectory() {
        val rows = connectorCatalog()
        assertEquals(listOf("github"), filterConnectors(rows, "git", "Development").map { it.id })
        assertTrue(filterConnectors(rows, "gmail", "Live").isEmpty())
        assertEquals(listOf("weather", "clock"), filterConnectors(rows, "", "Live").map { it.id })
    }

    @Test fun blockedAccountsNeverLookConnected() {
        val rows = connectorCatalog()
        assertEquals("Connected as @octo", connectorStatus(rows.first { it.id == "github" }, "octo"))
        assertEquals("Not connected", connectorStatus(rows.first { it.id == "github" }, " "))
        assertEquals("Not connected", connectorStatus(rows.first { it.id == "gmail" }, "octo"))
        assertEquals("Available", connectorStatus(rows.first { it.id == "weather" }, null))
        assertTrue(rows.filter { it.kind == ConnectorKind.BLOCKED }.all { connectorStatus(it, "octo") == "Not connected" })
    }
}
