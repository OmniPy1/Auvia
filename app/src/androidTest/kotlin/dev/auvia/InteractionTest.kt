package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class InteractionTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun model(): AuviaModel {
        lateinit var vm: AuviaModel
        ui.activityRule.scenario.onActivity { vm = ViewModelProvider(it)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded }
        return vm
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 34)
    @Test fun liveSourceSelectionDoesNotStartCaptureOrChangeDraft() {
        val vm = model()
        ui.runOnIdle { vm.draft = "Keep this"; vm.livePanel = true }
        ui.onNodeWithContentDescription("Call options").performClick()
        ui.onNodeWithText("Follow theme colors").assertExists()
        ui.onNodeWithContentDescription("Call options").performClick()
        ui.onNodeWithText("Camera").performClick().assertIsSelected()
        ui.onNodeWithText("Screen").performClick().assertIsSelected()
        ui.onNodeWithText("Floating pointer").assertExists()
        ui.onNodeWithText("Share a selected area").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Horizontal image selection").assertExists()
        ui.onNodeWithContentDescription("Vertical image selection").assertExists()
        ui.onNodeWithText("Use full capture").performScrollTo().performClick()
        ui.onNodeWithText("Voice").performScrollTo().performClick().assertIsSelected()
        ui.onNodeWithText("Floating pointer").assertDoesNotExist()
        ui.runOnIdle {
            assertNull(LiveCall.ticket)
            assertNull(LiveCall.cameraSink)
            assertEquals("Keep this", vm.draft)
            vm.livePanel = false
        }
    }

    @Test fun liveBarAndShareTrayRouteEachChoiceWithoutOpeningHardware() {
        val vm = model()
        val selection = androidx.compose.runtime.mutableStateOf(LiveSource.VOICE)
        val preview = androidx.compose.runtime.mutableStateOf(false)
        var ends = 0
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContentView(androidx.compose.ui.platform.ComposeView(activity).apply {
                setContent {
                    AuviaTheme(vm.state) {
                        androidx.compose.foundation.layout.Column {
                            LiveShareTray(selection.value, preview.value, true, select = {
                                selection.value = it
                                preview.value = false
                            }, photos = {
                                selection.value = LiveSource.VOICE
                                preview.value = true
                            })
                            VoiceBar(true, liveColors(), .5f) { VoiceEnd { ends++ } }
                        }
                    }
                }
            })
        }
        ui.onNodeWithTag("voice-control-bar").assertIsDisplayed()
        ui.onNodeWithText("Camera").performClick().assertIsSelected()
        ui.onNodeWithText("Screen share").performClick().assertIsSelected()
        ui.onNodeWithText("Camera").assertIsNotSelected()
        ui.onNodeWithText("Photos").performClick().assertIsSelected()
        ui.onNodeWithText("Screen share").assertIsNotSelected()
        ui.onNodeWithContentDescription("End call").performClick()
        ui.runOnIdle {
            assertEquals(1, ends)
            assertNull(LiveCall.ticket)
            assertNull(LiveCall.cameraSink)
        }
    }

    @Test fun oneWaveformNeverOpensVoiceSetup() {
        val vm = model()
        ui.onAllNodesWithContentDescription("Talk to Auvia").assertCountEquals(1)
        ui.onNodeWithContentDescription("Voice settings").assertDoesNotExist()
        ui.onNodeWithContentDescription("Dictate on device").assertDoesNotExist()
        if (!vm.voice.supportsDictation()) {
            ui.onNodeWithContentDescription("Talk to Auvia").performClick()
            ui.onNodeWithText("Voice input unavailable").assertExists()
            ui.onNodeWithText("Find installed voices").assertDoesNotExist()
            ui.onNodeWithText("Got it").performClick()
        }
    }

    @Test fun fileAndToolPanelsAreExclusiveAndPreserveDraft() {
        val vm = model()
        ui.runOnIdle { vm.open(privateChat = true); vm.draft = "Test draft" }
        ui.onNodeWithContentDescription("Add or use a tool").performClick()
        ui.onNodeWithText("Files").assertIsSelected()
        ui.onNodeWithText("Any file").assertExists()
        ui.onNodeWithText("Insert a note").assertDoesNotExist()
        ui.onNodeWithText("Tools").performClick()
        ui.onNodeWithText("Any file").assertDoesNotExist()
        ui.onNodeWithText("Insert a note").assertExists()
        ui.onNodeWithText("Skills").assertExists()
        ui.onNodeWithText("Connectors").assertExists()
        ui.onNodeWithContentDescription("Close attachments").performClick()
        ui.runOnIdle { assertEquals("Test draft", vm.draft) }
    }

    @Test fun voicePackRequiresConsentAndCanBeDismissed() {
        val vm = model()
        ui.onNodeWithContentDescription("Open profile").performClick()
        ui.onNodeWithText("Voice").performScrollTo().performClick()
        ui.onNodeWithText("Voices").performScrollTo().performClick()
        ui.onNodeWithText("Supertonic 2").assertExists()
        if (!vm.voice.packReady) {
            ui.onNodeWithText("Get voices · 267 MB").performScrollTo().performClick()
            ui.onNodeWithText("Agree and download").assertExists()
            ui.onNodeWithText("Cancel").performClick()
            ui.runOnIdle { assertEquals(-1, vm.voice.packProgress); assertFalse(vm.voice.packReady) }
        }
    }
}
