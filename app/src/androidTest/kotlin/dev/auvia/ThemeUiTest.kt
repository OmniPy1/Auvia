package dev.auvia

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ThemeUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val navigationTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun tab(label: String) = ui.onNode(navigationTab and hasTestTag("dock-" + label.uppercase()))

    @Test fun tabSelectionRemainsAccessibleWithoutLabels() {
        ui.waitUntil(15000) { ui.onAllNodes(navigationTab).fetchSemanticsNodes().size == 4 }
        val names = listOf("Chat", "Notes", "Activity", "Studio")
        tab("Chat").assertIsSelected()
        for (destination in names.drop(1) + "Chat") {
            tab(destination).performClick()
            tab(destination).assertIsSelected()
            names.filterNot { it == destination }.forEach { tab(it).assertIsNotSelected() }
        }
    }

    @Test fun cancelDiscardsPreviewAndApplyPreservesConversation() {
        lateinit var vm: AuviaModel
        ui.activityRule.scenario.onActivity {
            vm = ViewModelProvider(it)[AuviaModel::class.java]
        }
        ui.waitUntil(15000) { vm.loaded }
        val original = ui.runOnIdle { vm.state }
        val target = if (original.appearance.finish == Finish.LIGHT) Finish.BLACK else Finish.LIGHT
        val draft = "Synthetic unsent message"
        // A private draft stays out of the shared test data store.
        val conversationId = ui.runOnIdle {
            vm.open(privateChat = true)
            vm.draft = draft
            vm.chat.id
        }
        try {
            tab("Studio").performClick()
            fun preview() {
                ui.onNodeWithText("Appearance Studio").performScrollTo().performClick()
                ui.onNodeWithText(target.title).performScrollTo().performClick()
                ui.onNodeWithText("Preview • " + target.title).assertExists()
                ui.runOnIdle { assertEquals(original, vm.state) }
            }
            preview()
            ui.onNodeWithText("Cancel").performClick()
            ui.runOnIdle { assertEquals(original, vm.state) }
            preview()
            ui.onNodeWithText("Apply").performClick()
            tab("Studio").assertIsSelected()
            ui.runOnIdle { assertEquals(target, vm.state.appearance.finish) }
            tab("Chat").performClick()
            ui.runOnIdle {
                assertTrue(vm.temporary)
                assertEquals(conversationId, vm.chat.id)
                assertEquals(draft, vm.draft)
            }
        } finally {
            ui.runOnIdle { vm.update(original) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
        }
    }
}
