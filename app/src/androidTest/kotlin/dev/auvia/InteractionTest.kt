package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.graphics.toArgb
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
    @Test fun chatHeaderOpensLiveEvenBeforeProviderSetup() {
        val vm = model()
        ui.onNodeWithText("Live").assertIsDisplayed().performClick()
        ui.onNodeWithText("Camera").performScrollTo().performClick().assertIsSelected()
        ui.onNodeWithText("Screen").performScrollTo().performClick().assertIsSelected()
        ui.runOnIdle {
            assertNull(LiveCall.ticket)
            vm.livePanel = false
        }
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 34)
    @Test fun liveTimeLimitIsExplicitBeforeAnySessionStarts() {
        val vm = model()
        try {
            ui.onNodeWithText("Live").assertIsDisplayed().performClick()
            ui.onNodeWithContentDescription("Call options").performClick()
            ui.onNodeWithText("3 min").performScrollTo().assertIsSelected()
            ui.onNodeWithText("10 min").performScrollTo().performClick().assertIsSelected()
            ui.onNodeWithText("Google receives your mic audio for up to 10 minutes. API charges may apply.")
                .performScrollTo().assertIsDisplayed()
            ui.onNodeWithText("30 min").performScrollTo().performClick().assertIsSelected()
            ui.onNodeWithText("Google receives your mic audio for up to 30 minutes. API charges may apply.")
                .performScrollTo().assertIsDisplayed()
            ui.runOnIdle { assertNull(LiveCall.ticket) }
        } finally {
            ui.runOnIdle { vm.livePanel = false }
        }
    }

    @Test fun voiceHasOneAnimationAndBothMediaActions() {
        val vm = model()
        val look = androidx.compose.runtime.mutableStateOf(VoiceLook.RIBBON)
        val visual = androidx.compose.runtime.mutableStateOf(true)
        var target = LiveSource.VOICE
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContentView(androidx.compose.ui.platform.ComposeView(activity).apply {
                setContent {
                    AuviaTheme(vm.state) {
                        androidx.compose.foundation.layout.Column {
                            VoiceLiveButtons(true) { target = it }
                            ChatVoiceBar(VoicePrefs(look = look.value, showVisual = true), visual.value,
                                VoicePhase.LISTEN, .5f, 0, FloatArray(32)) { VoiceEnd {} }
                        }
                    }
                }
            })
        }
        for (style in VoiceLook.entries) {
            ui.runOnIdle { look.value = style }
            ui.onAllNodesWithTag("voice-control-bar").assertCountEquals(1)
            val active = if (style == VoiceLook.GLOW) "voice-edge" else "voice-visual-LISTEN-" + style.name
            ui.onNodeWithTag(active, useUnmergedTree = true).assertIsDisplayed()
            if (style != VoiceLook.GLOW) ui.onNodeWithTag("voice-edge", useUnmergedTree = true).assertDoesNotExist()
        }
        ui.runOnIdle { visual.value = false }
        ui.onNodeWithTag("voice-edge", useUnmergedTree = true).assertDoesNotExist()
        ui.onNodeWithText("Live video").assertIsDisplayed().performClick()
        ui.runOnIdle { assertEquals(LiveSource.CAMERA, target) }
        ui.onNodeWithText("Share screen").assertIsDisplayed().performClick()
        ui.runOnIdle { assertEquals(LiveSource.SCREEN, target) }
    }

    @androidx.test.filters.SdkSuppress(minSdkVersion = 34)
    @Test fun liveInheritsWorkspaceAndKeepsOverridesSeparate() {
        val vm = model()
        val initial = ui.runOnIdle { vm.state }
        fun show(finish: Finish, accent: Int) {
            ui.runOnIdle {
                vm.update(ThemeDraft(Appearance(finish = finish), accent).applyTo(initial))
                vm.livePanel = true
            }
        }
        fun verify(finish: Finish, accent: Int, overrideIndex: Int = -1) {
            val scheme = staticColors(finish, finish == Finish.BLACK, accent)
            val colors = livePalette(scheme, overrideIndex)
            val expected = listOf(scheme.background.toArgb(), colors.first.toArgb(), colors.second.toArgb())
            ui.onNodeWithTag("live-surface").assert(SemanticsMatcher.expectValue(LiveThemeEvidence, expected))
        }
        try {
            show(Finish.BLACK, 4)
            verify(Finish.BLACK, 4)
            ui.onNodeWithContentDescription("Call options").performClick()
            ui.onNodeWithContentDescription("Powder blue").performScrollTo().performClick()
            ui.onNodeWithContentDescription("Powder blue").assertIsSelected()
            verify(Finish.BLACK, 4, 2)
            show(Finish.LIGHT, 3)
            verify(Finish.LIGHT, 3)
            show(Finish.MIDNIGHT, 1)
            verify(Finish.MIDNIGHT, 1)
            show(Finish.BLACK, 4)
            verify(Finish.BLACK, 4, 2)
            ui.onNodeWithText("Follow theme colors").performScrollTo().performClick()
            verify(Finish.BLACK, 4)
        } finally {
            ui.runOnIdle { vm.livePanel = false; vm.update(initial) }
        }
    }

    @Test fun compactLiveWindowKeepsControlsOnScreen() {
        val vm = model()
        val expanded = androidx.compose.runtime.mutableStateOf(false)
        var ended = false
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContentView(androidx.compose.ui.platform.ComposeView(activity).apply {
                setContent {
                    AuviaTheme(vm.state) {
                        LiveSurface(true, expanded.value, {}, { expanded.value = false }) {
                            if (expanded.value) LiveShareTray(LiveSource.VOICE, false, true, {}, {})
                            VoiceBar(true, liveColors(), .55f) {
                                androidx.compose.material3.TextButton(onClick = { expanded.value = true }) {
                                    androidx.compose.material3.Text("Show sources")
                                }
                                VoiceEnd { ended = true }
                            }
                        }
                    }
                }
            })
        }
        ui.onNodeWithText("Show sources").assertIsDisplayed().performClick()
        ui.onNodeWithText("Screen share").assertIsDisplayed()
        ui.onNodeWithContentDescription("End call").assertIsDisplayed().performClick()
        ui.runOnIdle { assertTrue(ended) }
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
