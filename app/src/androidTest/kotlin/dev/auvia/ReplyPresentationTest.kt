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

    @Test fun jumpToLatestPreservesManualScrollWhenNewTurnArrives() {
        val vm = ui.runOnIdle { ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded }
        val original = ui.runOnIdle { vm.state }
        try {
            ui.runOnIdle {
                vm.open(Conversation(turns = (0..19).map {
                    Turn("Question $it", "Reply $it", "On this phone")
                }))
            }
            val feed = ui.onNodeWithTag("conversation-feed")
            feed.performScrollToIndex(0)
            ui.onNodeWithText("Reply 19").assertIsDisplayed()
            ui.onNodeWithContentDescription("Jump to latest").assertDoesNotExist()
            feed.performScrollToIndex(10)
            ui.onNodeWithText("Reply 9").assertIsDisplayed()
            val jump = ui.onNodeWithContentDescription("Jump to latest").assertIsDisplayed()
            ui.runOnIdle {
                vm.update(vm.state.copy(chats = vm.state.chats.map { chat ->
                    if (chat.id == vm.chat.id) chat.copy(turns = chat.turns +
                        Turn("New question", "New reply", "On this phone")) else chat
                }))
            }
            // A just-arrived reply should not yank the feed away from old content.
            ui.onNodeWithText("Reply 9").assertIsDisplayed()
            jump.assertIsDisplayed().performClick()
            ui.waitUntil(10000) {
                ui.onAllNodesWithContentDescription("Jump to latest").fetchSemanticsNodes().isEmpty()
            }
            ui.onNodeWithText("New reply").assertIsDisplayed()
        } finally {
            ui.runOnIdle { vm.update(original) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
        }
    }

    @Test fun researchShowsVerifiedRetrievalLinksAndExcerptsWithoutOpeningThem() {
        val vm = ui.runOnIdle { ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded && !vm.keyBusy }
        val before = ui.runOnIdle { vm.state }
        val sends = vm.approvedSends
        val source = GroundingSource("https://example.org/study", "Example study", "An excerpt from the search service.")
        try {
            ui.runOnIdle {
                vm.open(Conversation(turns = listOf(Turn("Research example",
                    researchAnswer("Finding[1].", listOf(source)), WEB_LABEL + RESEARCH_LABEL + "Brave"))))
            }
            ui.onNodeWithText("1 source").performScrollTo().performClick()
            ui.onNodeWithText("Example study").assertExists()
            ui.onNodeWithText(source.snippet).assertExists()
            ui.onNodeWithText(source.url).assertExists()
            ui.runOnIdle { check(vm.approvedSends == sends) }
        } finally {
            ui.runOnIdle { vm.update(before) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
        }
    }
}
