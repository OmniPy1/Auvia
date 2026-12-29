package dev.auvia

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AutoRoutingTest {
    private val installed = localCatalog.map { Installed(it.digest, it.name, it.mb.toLong()) }
    private val coder = installed.first { it.name.contains("Coder") }
    private val general = installed.first { it.name.contains("SmolLM2") }
    private val dolphin = installed.first { it.name.contains("Dolphin") }
    private val unknown = Installed("f".repeat(64), "Imported Coder", 99)

    @Test fun choosesOnlyVerifiedLocalCandidates() {
        assertEquals(coder.id, chooseLocalModel("Debug this Kotlin program", "", true, installed)?.id)
        assertEquals("", chooseLocalModel("Hello", "", true, installed)?.id)
        assertEquals(general.id, chooseLocalModel("Hello", "", false, installed)?.id)
        assertNull(chooseLocalModel("Hello", "", false, listOf(unknown, dolphin)))
        assertEquals(unknown.id, chooseLocalModel("Hello", unknown.id, false, listOf(unknown))?.id)
        assertEquals(dolphin.id, chooseLocalModel("Hello", dolphin.id, false, listOf(dolphin))?.id)
        assertNull(chooseLocalModel("Hello", "", false, emptyList()))
    }

    @Test fun autoIsOptInAndOldWorkspaceKeepsManualSelection() {
        val old = Workspace(weightId = general.id, localOnly = true)
        assertFalse(Workspace.decode(JSONObject(old.encode()).apply { remove("autoLocalModel") }.toString()).autoLocalModel)
        assertEquals(old, Workspace.decode(old.encode()))
        val selected = old.copy(autoLocalModel = true)
        assertEquals(selected, Workspace.decode(selected.encode()))
    }

    @Test fun automaticVoiceRequiresOptInAndScreensLikelySecrets() {
        assertFalse(canAutoSendVoice(false, "What is the weather?"))
        assertTrue(canAutoSendVoice(true, "What is the weather?"))
        assertFalse(canAutoSendVoice(true, "My password is secret"))
        assertFalse(canAutoSendVoice(true, "Use this API key"))
        assertFalse(canAutoSendVoice(true, "My SSN is 123-45-6789"))
        assertFalse(canAutoSendVoice(true, ""))
    }
}
