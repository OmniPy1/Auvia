package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test

class ReplyPresentationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun videoNeedsReviewAndNumbersStayVisible() {
        val vm = ui.runOnIdle { ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded && !vm.keyBusy }
        val before = ui.runOnIdle { vm.state }
        val sends = vm.approvedSends
        val url = "https://example.org/video.mp4"
        try {
            ui.runOnIdle {
                val message = Turn("Example", "**Total** 12.34\n\n[Sample](" + url + ")", "Example · test-model")
                vm.open(Conversation(turns = listOf(message)))
            }
            ui.onNodeWithText("Total 12.34").assertExists()
            ui.onNodeWithText("Review video").performScrollTo().performClick()
            ui.onNodeWithText("Load media once?").assertExists()
            ui.onNodeWithText(url).assertExists()
            ui.onNodeWithText("Cancel").performClick()
            ui.onNodeWithText("Review video").assertExists()
            ui.runOnIdle { check(vm.approvedSends == sends) }
        } finally {
            ui.runOnIdle { vm.update(before) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
        }
    }
}
