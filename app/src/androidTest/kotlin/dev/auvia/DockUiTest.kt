package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class DockUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private fun model(): AuviaModel {
        lateinit var vm: AuviaModel
        ui.activityRule.scenario.onActivity { vm = ViewModelProvider(it)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded }
        return vm
    }

    @Test fun dragAcrossDockCommitsTheDestinationUnderTheFinger() {
        val vm = model()
        val old = ui.runOnIdle { vm.state }
        try {
            ui.runOnIdle { vm.update(old.copy(dock = DockPrefs())) }
            val row = ui.onNodeWithTag("dock-row")
            // A wide screen shows a vertical rail, where vertical swipes scroll.
            val chat = ui.onNodeWithTag("dock-CHAT").assertIsSelected()
            val notes = ui.onNodeWithTag("dock-NOTES")
            if (notes.fetchSemanticsNode().boundsInRoot.top >= chat.fetchSemanticsNode().boundsInRoot.bottom) {
                notes.performClick().assertIsSelected()
                chat.performClick().assertIsSelected()
                return
            }
            val origin = row.fetchSemanticsNode().boundsInRoot.topLeft
            val from = chat.fetchSemanticsNode().boundsInRoot.center - origin
            val to = notes.fetchSemanticsNode().boundsInRoot.center - origin
            row.performTouchInput { swipe(from, to, durationMillis = 300L) }
            notes.assertIsSelected()
            chat.assertIsNotSelected()
            row.performTouchInput { swipe(to, from, durationMillis = 300L) }
            chat.assertIsSelected()
        } finally {
            ui.runOnIdle { vm.update(old) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
        }
    }

    @Test fun horizontalPageGesturesCancelAndNavigateWithoutLosingDraft() {
        val vm = model()
        val old = ui.runOnIdle { vm.state }
        try {
            ui.runOnIdle {
                vm.finishIntro()
                vm.open(privateChat = true)
                vm.draft = "Keep this unsent"
                vm.update(old.copy(dock = DockPrefs()))
            }
            ui.onNodeWithTag("dock-CHAT").performClick()
            val chat = ui.onNodeWithTag("page-CHAT")
            chat.performTouchInput {
                swipe(androidx.compose.ui.geometry.Offset(width * .65f, height * .45f),
                    androidx.compose.ui.geometry.Offset(width * .55f, height * .45f), durationMillis = 350)
            }
            ui.onNodeWithTag("dock-CHAT").assertIsSelected()
            chat.performTouchInput {
                swipe(androidx.compose.ui.geometry.Offset(width * .85f, height * .45f),
                    androidx.compose.ui.geometry.Offset(width * .18f, height * .45f), durationMillis = 300)
            }
            ui.onNodeWithTag("dock-NOTES").assertIsSelected()
            ui.onNodeWithTag("page-NOTES").performTouchInput {
                swipe(androidx.compose.ui.geometry.Offset(width * .18f, height * .45f),
                    androidx.compose.ui.geometry.Offset(width * .85f, height * .45f), durationMillis = 300)
            }
            ui.onNodeWithTag("dock-CHAT").assertIsSelected()
            ui.runOnIdle { assertEquals("Keep this unsent", vm.draft) }
        } finally {
            ui.runOnIdle { vm.open(); vm.update(old) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
        }
    }

    @Test fun addShortcutAndOpenVoiceWithoutLosingDraft() {
        val vm = model()
        val old = ui.runOnIdle { vm.state }
        try {
            ui.runOnIdle {
                vm.open(privateChat = true)
                vm.draft = "unsent test"
            }
            ui.onNodeWithContentDescription("All tools and settings").performClick()
            ui.onNodeWithTag("open-LAYOUT").performScrollTo().performClick()
            ui.onNodeWithText("Add shortcut").performScrollTo().performClick()
            ui.onNodeWithTag("add-VOICE").performClick()
            ui.onNodeWithText("Apply layout").performClick()
            ui.waitUntil(15000) { vm.storage.isEmpty() }
            val stored = runBlocking { WorkspaceStore(ui.activity.application).load() }
            assertEquals(Place.VOICE,stored.dock.tabs.last().place)
            ui.activityRule.scenario.recreate()
            // Activity recreation can finish before the restored Compose dock is mounted.
            // Keep the persisted shortcut, navigation and draft assertions mandatory.
            try {
                ui.waitUntil(15000) {
                    ui.onAllNodesWithTag("dock-VOICE").fetchSemanticsNodes().size == 1
                }
            } catch (failure: androidx.compose.ui.test.ComposeTimeoutException) {
                val summary = ui.runOnIdle {
                    val restored = ViewModelProvider(ui.activity)[AuviaModel::class.java]
                    val dock = restored.state.dock
                    "loaded=${restored.loaded} tabs=${dock.tabs.map { it.place }} fullChat=${dock.fullChat}"
                }
                val chatCount = ui.onAllNodesWithTag("dock-CHAT").fetchSemanticsNodes().size
                throw AssertionError("Voice shortcut missing after recreation: $summary chatDock=$chatCount", failure)
            }
            ui.onNodeWithTag("dock-VOICE").assertIsDisplayed().performClick()
            ui.onNodeWithText("Find installed voices").assertExists()
            ui.onNodeWithTag("dock-CHAT").performClick()
            ui.runOnIdle { assertEquals("unsent test",vm.draft) }
        } finally {
            ui.runOnIdle { vm.update(old) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
        }
    }

    @Test fun sixIconsAndLargeTextStillReachSettingsAndAlignedAgentFields() {
        val vm = model()
        val old = ui.runOnIdle { vm.state }
        val slots = listOf(Place.AGENTS, Place.VOICE, Place.ACTIVITY, Place.IDENTITY, Place.LABS, Place.BACKUPS)
        try {
            ui.runOnIdle {
                vm.update(old.copy(dock = DockPrefs(slots.map { Shortcut(it) },false,32,28,22,20),
                    appearance = Appearance(typePercent = 135)))
            }
            val bounds = slots.map { ui.onNodeWithTag("dock-" + it.name).fetchSemanticsNode().boundsInRoot }
            bounds.zipWithNext().forEach { (a,b) -> assertTrue(a.right <= b.left || a.bottom <= b.top) }
            ui.onNodeWithTag("dock-AGENTS").assertContentDescriptionEquals("Agents").performClick()
            val name = ui.onNodeWithTag("agent-name").getUnclippedBoundsInRoot()
            val brief = ui.onNodeWithTag("agent-brief").getUnclippedBoundsInRoot()
            assertEquals(name.left, brief.left)
            assertEquals(name.right, brief.right)
            ui.onNodeWithContentDescription("All tools and settings").performClick()
            ui.onNodeWithText("Appearance Studio").assertExists()
            val search = ui.onNodeWithTag("settings-search").fetchSemanticsNode().boundsInRoot
            for (label in listOf("Personal", "Workspace", "AI tools", "System")) {
                val node = ui.onNodeWithText(label).assertIsDisplayed()
                val rect = node.fetchSemanticsNode().boundsInRoot
                assertTrue("Clipped " + label, rect.left >= search.left - 1 && rect.right <= search.right + 1)
                val full = node.getUnclippedBoundsInRoot()
                assertTrue("Narrow touch target " + label, full.right.value - full.left.value >= 47f)
            }
            ui.onNodeWithText("AI tools").performScrollTo().performClick()
            ui.onNodeWithTag("open-MODELS").performClick()
            ui.onNodeWithText("Check availability").assertExists()
        } finally {
            ui.runOnIdle { vm.update(old) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
        }
    }
}
