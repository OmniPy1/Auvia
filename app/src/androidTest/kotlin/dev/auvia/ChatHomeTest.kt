package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test

class ChatHomeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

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
        val demo = ui.onNodeWithText("Visual preview · silent")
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
        ui.onNodeWithText("Scan PDF page").assertExists()
    }
}
