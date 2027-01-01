package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class OfflinePickerTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun importSelectAndRemoveWithoutKey() {
        lateinit var vm: AuviaModel
        ui.activityRule.scenario.onActivity { vm = ViewModelProvider(it)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded }
        val saved = ui.runOnIdle { vm.state }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val source = File(app.cacheDir, "scans/tiny-stories.gguf")
        val digest = "270cba1bd5109f42d03350f60406024560464db173c0e387d91f0426d3bd256d"
        try {
            ui.onNodeWithContentDescription("Choose model").performClick()
            ui.onNodeWithTag("chat-browse-models").performClick()
            ui.onNodeWithText("Download or import").performScrollTo().performClick()
            ui.onNodeWithText("Uncensored").performScrollTo().performClick()
            ui.onNodeWithText("Dolphin 3.0 1B").assertExists()
            ui.onNodeWithText("Import GGUF").assertExists()
            source.parentFile!!.mkdirs()
            instrumentation.context.assets.open("stories.gguf").use { input ->
                source.outputStream().use { input.copyTo(it) }
            }
            val uri = FileProvider.getUriForFile(app, app.packageName + ".capture", source)
            ui.runOnIdle { vm.installDevice(null, uri) }
            ui.waitUntil(60000) { !vm.deviceModels.installing }
            ui.runOnIdle {
                assertEquals(vm.deviceModels.status, digest, vm.state.weightId)
                assertTrue(vm.localOnly)
                assertEquals("Ready", vm.localStatus)
                assertEquals(digest, vm.currentSpeakerKey())
            }
            ui.onNodeWithText("Chat offline").performScrollTo().performClick()
            // The compact Home composer now uses an icon-only model button.
            // Verify its accessible current model, then the visible selected row
            // in the real picker rather than an obsolete label in the composer.
            val modelButton = ui.onNodeWithContentDescription("Choose model")
            modelButton.assertIsDisplayed().assert(
                SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "tiny-stories"))
            modelButton.performClick()
            ui.onNodeWithTag("chat-browse-models").performClick()
            // The outgoing model summary can still show the name during the transition.
            val offlineRow = hasText("tiny-stories") and hasText("Offline · ", substring = true) and hasClickAction()
            ui.onNode(offlineRow).performScrollTo().assertIsDisplayed()
                .assert(hasContentDescription("Selected"))
            ui.onNodeWithContentDescription("Close model picker").performClick()
            ui.waitUntil(5000) { ui.onAllNodesWithText("Choose a model").fetchSemanticsNodes().isEmpty() }
        } finally {
            source.delete()
            ui.runOnIdle {
                vm.deviceModels.remove(digest)
                vm.update(saved)
            }
            // A slow emulator may take longer than the prior 15-second cleanup budget.
            // A failed save is not a pass: check status and reopen encrypted storage.
            ui.waitUntil(60000) { vm.storage != "Saving locally…" }
            val expected = ui.runOnIdle {
                assertEquals("Workspace restore failed: " + vm.storage, "", vm.storage)
                vm.state
            }
            val durable = runBlocking { withTimeout(15000L) { WorkspaceStore(app).load() } }
            assertEquals("Restored model selection is not durable", expected.weightId, durable.weightId)
            assertEquals(expected.autoLocalModel, durable.autoLocalModel)
            assertEquals(expected.localOnly, durable.localOnly)
            assertEquals(expected.chats, durable.chats)
            assertFalse(modelFile(app, digest).exists())
        }
    }

    @Test fun reasoningChoiceUpdatesOfflineChatWithoutChangingModel() {
        val vm = ui.runOnIdle { ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded && !vm.keyBusy }
        val before = ui.runOnIdle { vm.state }
        val offline = networkPolicy.offline
        try {
            ui.runOnIdle { networkPolicy.setOffline(true); vm.useDevice("") }
            ui.onNodeWithContentDescription("Choose model").performClick()
            ui.onNodeWithText("Answer depth").assertExists()
            ui.onNodeWithTag("chat-reasoning-slider").performScrollTo().performTouchInput {
                swipe(centerLeft + androidx.compose.ui.geometry.Offset(6f, 0f),
                    centerRight - androidx.compose.ui.geometry.Offset(6f, 0f), durationMillis = 450)
            }
            ui.waitUntil(5000) { vm.chatReasoning == ReasoningLevel.DEEP }
            ui.runOnIdle {
                assertEquals(ReasoningLevel.DEEP, vm.chatReasoning)
                assertTrue(vm.localOnly)
                assertEquals("", vm.state.weightId)
                vm.draft = "Explain gravity"
                assertTrue(vm.window()!!.prompt.contains("Check assumptions"))
                vm.useAutoDevice(true)
                assertEquals(ReasoningLevel.DEFAULT, vm.chatReasoning)
                vm.setReasoning(ReasoningLevel.QUICK)
                vm.useDevice("")
                assertEquals(ReasoningLevel.DEEP, vm.chatReasoning)
            }
            ui.onNodeWithContentDescription("Close model picker").performClick()
        } finally {
            ui.runOnIdle { networkPolicy.setOffline(offline); vm.update(before) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
        }
    }

    @Test fun modelMarketplaceCanBrowseControlsButCannotSearchInStrictOffline() {
        val vm = ui.runOnIdle { ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded && !vm.keyBusy }
        val before = ui.runOnIdle { vm.state }
        val offline = networkPolicy.offline
        try {
            ui.runOnIdle { networkPolicy.setOffline(true); vm.useDevice("") }
            ui.onNodeWithContentDescription("Choose model").performClick()
            ui.onNodeWithTag("chat-browse-models").performClick()
            ui.onNodeWithText("Download or import").performScrollTo().performClick()
            ui.onNodeWithText("Explore more offline models").performScrollTo().performClick()
            ui.onNodeWithText("Offline model marketplace").assertExists()
            ui.onNodeWithText("Search model name or family").performTextInput("Qwen3")
            ui.onNodeWithText("Search Hugging Face").assertIsNotEnabled()
            ui.onNodeWithText("Done").performClick()
        } finally {
            ui.runOnIdle { networkPolicy.setOffline(offline); vm.update(before) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
        }
    }
}
