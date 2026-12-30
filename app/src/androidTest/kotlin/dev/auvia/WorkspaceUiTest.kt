package dev.auvia

import android.content.pm.ApplicationInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test

class WorkspaceUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun candidateGuardProtectsOwnerAndFutureVersions() {
        check(isPrivateCandidatePackage("dev.auvia.candidate147"))
        check(isPrivateCandidatePackage("dev.auvia.candidate999"))
        check(!isPrivateCandidatePackage("dev.auvia"))
        check(!isDisposableTestPackage("dev.auvia"))
        check(!isDisposableTestPackage("other.dev.auvia.candidate147"))
        check(isDisposableTestPackage("dev.auvia.debug"))
    }

    @Test fun projectsOpenFromWorkspace() {
        if (isPrivateCandidatePackage(ui.activity.packageName)) {
            assertEquals(0, ui.activity.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE)
        }
        ui.waitUntil(15000) { ui.onAllNodesWithTag("dock-STUDIO").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithTag("dock-STUDIO").performClick()
        ui.onNodeWithText("Workspace").performClick()
        ui.onNodeWithTag("open-PROJECTS").performScrollTo().performClick()
        ui.onNodeWithText("Start a project").performScrollTo().performClick()
        ui.onNodeWithText("Unique project name").assertExists()
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithTag("dock-CHAT").performClick()
        ui.onNodeWithContentDescription("Message Auvia").assertExists()
    }

    @Test fun projectKnowledgeCreatesAndVersionsWorkWithoutSending() {
        val vm = ui.runOnIdle { ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded && !vm.keyBusy }
        val before = ui.runOnIdle { vm.state }
        val sends = vm.approvedSends
        try {
            ui.runOnIdle {
                vm.open(Conversation(folder = "Knowledge UI"))
            }
            ui.onNodeWithTag("dock-STUDIO").performClick()
            ui.onNodeWithText("Workspace").performClick()
            ui.onNodeWithTag("open-PROJECTS").performScrollTo().performClick()
            ui.onNodeWithText("All projects", substring = true).performScrollTo().performClick()
            ui.onNodeWithText("Project · Knowledge UI · 1").performClick()
            ui.onNodeWithText("Project knowledge · 0").performScrollTo().performClick()
            ui.onNodeWithText("New work product").performScrollTo().performClick()
            ui.onNodeWithText("Title").performTextInput("Test plan")
            ui.onNodeWithText("Work product").performScrollTo().performTextInput("First version")
            ui.onNodeWithText("Save work product").performClick()
            ui.waitUntil(10000) { vm.state.projectKnowledge.any { it.title == "Test plan" } }
            ui.onNodeWithText("Review").performScrollTo().performClick()
            ui.onNodeWithText("Current version").performTextReplacement("Second version")
            ui.onNodeWithText("Save new version").performClick()
            ui.waitUntil(10000) { vm.state.projectKnowledge.any { it.title == "Test plan" && it.text == "Second version" } }
            ui.onNodeWithText("Undo").performScrollTo().performClick()
            ui.runOnIdle {
                val item = vm.state.projectKnowledge.single { it.title == "Test plan" }
                assertEquals("First version", item.text)
                assertEquals(sends, vm.approvedSends)
            }
        } finally {
            ui.runOnIdle { vm.update(before) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
        }
    }
}
