package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class ChatHomeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun approvedBrandPaletteAndEmptyChatSurviveActivityRecreation() {
        val vm = ui.runOnIdle { androidx.lifecycle.ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded }
        ui.runOnIdle {
            val resources = ui.activity.resources
            check(resources.getColor(R.color.brand_arc, ui.activity.theme) == 0xFFD97D5D.toInt())
            check(resources.getColor(R.color.brand_wave, ui.activity.theme) == 0xFFADD0B7.toInt())
            vm.finishIntro()
            vm.open(privateChat = true)
        }
        ui.onNodeWithTag("home-backdrop").assertIsDisplayed()
        ui.activityRule.scenario.recreate()
        ui.waitUntil(15000) {
            ui.onAllNodesWithTag("home-backdrop").fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithTag("home-backdrop").assertIsDisplayed()
        ui.onNodeWithTag("first-run").assertDoesNotExist()
        ui.runOnIdle { vm.open() }
    }

    @Test fun threeSeparateSuggestionsOnlyInsertDrafts() {
        val vm = ui.runOnIdle { androidx.lifecycle.ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded }
        ui.runOnIdle { vm.finishIntro(); vm.open(privateChat = true) }
        ui.onNodeWithText("Give me ideas").performScrollTo().performClick()
        val items = listOf("Plan my week", "Refine a draft", "Explore an idea").map {
            ui.onNodeWithText(it).assertHasClickAction().fetchSemanticsNode().boundsInRoot
        }
        check(items.zipWithNext().all { (a,b) -> a.bottom < b.top })
        ui.onNodeWithText("Refine a draft").performScrollTo().performClick()
        ui.runOnIdle {
            check(vm.draft.startsWith("Make this draft"))
            check(!vm.busy && vm.pending == null)
            vm.open()
        }
    }

    @Test fun voicePreviewFollowsSwitchAndChatStaysAccessible() {
        ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("Message Auvia").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("Open profile").performClick()
        ui.onNodeWithText("Voice").performScrollTo().performClick()
        val toggle = ui.onNodeWithText("Live voice visual")
        val demo = ui.onNodeWithTag("voice-visual-preview")
        demo.assertExists()
        toggle.performScrollTo().performClick()
        demo.assertDoesNotExist()
        toggle.performScrollTo().performClick()
        demo.assertExists()
        ui.onNodeWithTag("dock-CHAT").performClick()
        ui.onNodeWithContentDescription("Add or use a tool").performClick()
        ui.onNodeWithText("Text file").assertExists()
        ui.onNodeWithText("Photos").assertExists()
        ui.onNodeWithText("Camera").assertExists()
        ui.onNodeWithText("Any file").assertExists()
        ui.onNodeWithText("Scan PDF page").performScrollTo().assertIsDisplayed()
    }

    @Test fun weatherDraftFoldsToCompactFieldAndKeepsRelevantDetails() {
        val vm = ui.runOnIdle { androidx.lifecycle.ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded }
        val original = ui.runOnIdle { vm.state }
        try {
            ui.runOnIdle {
                vm.finishIntro()
                vm.open()
                vm.useDevice("")
                vm.update(vm.state.copy(useSummary = true))
                vm.draft = "What's the weather?"
            }
            val field = ui.onNodeWithContentDescription("Message Auvia").fetchSemanticsNode().boundsInRoot
            val add = ui.onNodeWithContentDescription("Add or use a tool").fetchSemanticsNode().boundsInRoot
            val send = ui.onNodeWithContentDescription("Review request").fetchSemanticsNode().boundsInRoot
            val details = ui.onNodeWithTag("composer-request-details").fetchSemanticsNode().boundsInRoot
            // A draft supplied without opening the IME uses the compact row.
            // Narrow or accessibility layouts can still stack if controls need room.
            check(field.bottom <= details.top && send.bottom <= details.top)
            if (field.bottom > add.top) {
                check(add.right <= field.left && field.right <= send.left)
            } else check(field.width >= details.width * .9f)
            check(add.right <= send.left)
            ui.onNodeWithText("Try this draft with agents").assertDoesNotExist()
            ui.onNodeWithText("Open-Meteo").assertExists()
            ui.onNodeWithTag("composer-request-details").performClick()
            ui.onNodeWithText("Only a forecast request is sent, after you confirm the place. Chat and keys stay here.").assertExists()
            ui.onNodeWithText("Personal memory on").assertDoesNotExist()
            ui.onNodeWithTag("composer-request-details").performClick()
            ui.onNodeWithContentDescription("Review request").performClick()
            ui.onNodeWithText("Use approximate location").assertExists()
            ui.onNodeWithText("Cancel").performClick()
            ui.runOnIdle { check(vm.draft == "What's the weather?") }
        } finally {
            ui.runOnIdle { vm.open(); vm.update(original) }
        }
    }

    @Test fun attachmentSheetActionsAreSeparatedAndPreserveDraft() {
        val vm = ui.runOnIdle { androidx.lifecycle.ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded }
        ui.runOnIdle { vm.finishIntro(); vm.open(privateChat = true); vm.draft = "Keep my draft" }
        ui.onNodeWithContentDescription("Add or use a tool").performClick()
        val tabs = ui.onNodeWithText("Files").assertIsSelected().fetchSemanticsNode().boundsInRoot
        val photos = ui.onNodeWithText("Photos").assertHasClickAction().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val camera = ui.onNodeWithText("Camera").assertHasClickAction().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val text = ui.onNodeWithText("Text file").assertHasClickAction().assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        check(photos.right < camera.left && camera.right < text.left && photos.top >= tabs.bottom)
        ui.onNodeWithText("Audio or video").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Scan PDF page").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Tools").assertIsDisplayed().performClick()
        ui.onNodeWithText("Files").assertIsNotSelected()
        ui.onNodeWithText("Photos").assertDoesNotExist()
        ui.onNodeWithText("Tools").assertIsSelected()
        ui.onNodeWithText("Connectors").performScrollTo().assertIsDisplayed()
        ui.onNodeWithContentDescription("Close attachments").assertIsDisplayed().performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithText("Add to chat").fetchSemanticsNodes().isEmpty() }
        ui.runOnIdle {
            check(vm.draft == "Keep my draft" && vm.pending == null && !vm.busy)
            vm.open()
        }
    }

    @Test fun expandedLandscapeUsesSideDockAndPreservesDraftAcrossRotation() {
        val vm = ui.runOnIdle { androidx.lifecycle.ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded }
        val original = ui.runOnIdle { ui.activity.requestedOrientation }
        val originalState = ui.runOnIdle { vm.state }
        try {
            ui.runOnIdle {
                vm.finishIntro()
                vm.open(privateChat = true)
                vm.draft = "Synthetic landscape draft"
                vm.update(vm.state.copy(dock = vm.state.dock.copy(fullChat = false, start = Place.CHAT)))
                ui.activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            ui.waitUntil(30000) {
                ui.runOnIdle { ui.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE }
            }
            ui.waitUntil(15000) { ui.onAllNodesWithTag("adaptive-side-dock", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithTag("dock-CHAT").assertIsDisplayed().assertIsSelected()
            ui.onNodeWithContentDescription("Message Auvia").assertIsDisplayed()
            ui.runOnIdle { check(vm.draft == "Synthetic landscape draft") }
        } finally {
            ui.runOnIdle {
                vm.open()
                vm.update(originalState)
                ui.activity.requestedOrientation = original
            }
            ui.waitUntil(20000) {
                runCatching { ui.onAllNodesWithContentDescription("Message Auvia").fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
            }
        }
    }

}
