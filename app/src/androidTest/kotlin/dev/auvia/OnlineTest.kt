package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test

class OnlineTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun spokenWeatherBeforeModelThenKeyOnlySetup() {
        ui.waitUntil(15000) { ui.onAllNodesWithContentDescription("Choose model").fetchSemanticsNodes().isNotEmpty() }
        val vm = ui.runOnIdle { ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.runOnIdle {
            vm.finishIntro()
            vm.open(privateChat = true)
            vm.useDevice("")
            vm.draft = "What's the weather?"
            vm.prepare(spokenTurn = true)
            check(vm.pending == null && vm.lookup?.weather == WeatherQuery("", 0))
        }
        ui.onNodeWithText("Use approximate location").assertExists()
        ui.onNodeWithText("Cancel").performClick()
        ui.runOnIdle {
            check(vm.draft == "What's the weather?")
            vm.draft = "Weather in Iowa City tomorrow"
            vm.prepare()
        }
        ui.onNodeWithText("Use approximate location").assertDoesNotExist()
        ui.onNodeWithText("Find city").assertExists()
        ui.onNodeWithText("Cancel").performClick()
        ui.runOnIdle { vm.open() }
        ui.onNodeWithContentDescription("Choose model").performClick()
        ui.onNodeWithTag("chat-browse-models").performClick()
        ui.onNodeWithText("Online models").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Choose provider").performScrollTo().performClick()
        ui.onNodeWithText("Groq").performScrollTo().performClick()
        ui.onNodeWithText("Groq API key").assertExists()
        ui.onNodeWithText("Save key on phone").assertExists()
        ui.onNodeWithText("Load models").assertIsNotEnabled()
        ui.onNodeWithText("OpenRouter API key").assertDoesNotExist()
        ui.onNodeWithText("HTTPS origin").assertDoesNotExist()
        ui.waitUntil(15000) { !vm.keyBusy }
        ui.runOnIdle { vm.useDevice("") }
    }
}
