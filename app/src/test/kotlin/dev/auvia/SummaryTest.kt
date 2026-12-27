package dev.auvia

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SummaryTest {
    @Test fun onlyExplicitRegularDeviceChatsReceiveSummary() {
        val clean = Workspace(summary = "Example memory", personas = listOf(Persona("Me","","Concise")), chosen = "Me")
        assertEquals("Concise", clean.contextStyle(false))
        val enabled = clean.copy(useSummary = true)
        assertTrue(enabled.contextStyle(false).contains("Example memory"))
        assertEquals("Concise", enabled.contextStyle(true))
        assertEquals("Concise", enabled.copy(localOnly = false).contextStyle(false))
        assertEquals(enabled, Workspace.decode(enabled.encode()))
    }

    @Test fun oldInstallationsKeepDockAndStartWithMemoryOff() {
        val settings = Workspace(dock = DockPrefs(labels = false))
        val old = JSONObject(settings.encode()).put("version",4).apply { remove("summary"); remove("useSummary") }
        assertEquals(settings, Workspace.decode(old.toString()))
    }
}
