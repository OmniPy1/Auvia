package dev.auvia

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import kotlinx.coroutines.runBlocking

class FlowTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun persistedDraftAndTemporaryChatAreSeparated() {
        lateinit var vm: AuviaModel
        ui.activityRule.scenario.onActivity { vm = ViewModelProvider(it)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded && !vm.keyBusy }
        val original = ui.runOnIdle { vm.state }
        val store = WorkspaceStore(ui.activity.application)
        try {
            ui.runOnIdle {
                vm.open()
                vm.draft = "Synthetic saved draft"
                vm.flush()
            }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
            val stored = runBlocking { store.load() }
            assertEquals("Synthetic saved draft", stored.chats.first { it.id == stored.active }.draft)
            ui.runOnIdle {
                vm.open(privateChat = true)
                vm.draft = "Not for storage"
                vm.setLocal(false)
            }
            ui.waitUntil(15000) { !vm.keyBusy }
            ui.runOnIdle {
                // This test exercises a keyless review only. Online now defaults to a key-required service.
                vm.switchProtocol(Route.OLLAMA)
            }
            ui.waitUntil(15000) { !vm.keyBusy }
            ui.runOnIdle {
                assertEquals(Route.OLLAMA, vm.state.provider)
                vm.changeOrigin("https://example.org")
                vm.model = "example"
                vm.prepare()
                assertEquals("Not for storage", vm.pending?.prompt)
                vm.dismiss()
                assertFalse(vm.busy)
            }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
            assertFalse(runBlocking { store.load() }.encode().contains("Not for storage"))
        } finally {
            ui.runOnIdle { vm.update(original) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
        }
    }
}
