package dev.auvia

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*

class VoiceLibraryUiTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun visualPickerUpdatesRenderedPreviewAndKeepsGlobalPreference() {
        val vm = ui.runOnIdle { ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded }
        val original = ui.runOnIdle { vm.state.voice }
        try {
            ui.runOnIdle { vm.update(vm.state.copy(voice = original.copy(showVisual = true, look = VoiceLook.BARS))) }
            ui.onNodeWithContentDescription("Open profile").performClick()
            ui.onNodeWithText("Voice").performScrollTo().performClick()
            ui.onNodeWithText("Visual", substring = false).performScrollTo().performClick()
            ui.onNodeWithText("Aurora").performClick()
            ui.onNodeWithTag("voice-visual-PREVIEW-AURORA", useUnmergedTree = true).assertExists()
            ui.onNodeWithTag("voice-visual-PREVIEW-BARS", useUnmergedTree = true).assertDoesNotExist()
            ui.runOnIdle {
                assertEquals(VoiceLook.AURORA, vm.state.voice.look)
                assertEquals(VoiceLook.AURORA, vm.effectiveVoice().look)
                assertEquals(VoiceLook.AURORA, VoicePrefs.decode(vm.state.voice.encode()).look)
            }
        } finally {
            ui.runOnIdle { vm.update(vm.state.copy(voice = original)) }
        }
    }

    @Test fun libraryFiltersAndFavoritesWithoutDownloading() {
        val vm = ui.runOnIdle { ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded }
        ui.onNodeWithContentDescription("Open profile").performClick()
        ui.onNodeWithText("Voice").performScrollTo().performClick()
        ui.onNodeWithText("Voices").performScrollTo().performClick()
        ui.onNodeWithText("Browse voice library").performScrollTo().performClick()
        ui.onNodeWithText("Search voices").performTextInput("Supertonic 3 M5")
        val id = "supertonic3:M5"
        if (id in vm.state.voice.favoriteSpeakers) {
            ui.onNodeWithContentDescription("Remove favorite Supertonic 3 M5").performScrollTo().performClick()
        }
        ui.onNodeWithContentDescription("Favorite Supertonic 3 M5").performScrollTo().performClick()
        ui.runOnIdle { assertTrue(id in vm.state.voice.favoriteSpeakers) }
        if (SpeechPack.STUDIO !in vm.voice.installedPacks) {
            ui.onNodeWithText("Use voice").assertIsNotEnabled()
            ui.onNodeWithText("Preview").assertIsNotEnabled()
        }
        ui.onNodeWithText("All ▾").performScrollTo().performClick()
        ui.onNodeWithText("Favorites").performClick()
        ui.onNode(hasText("Supertonic 3 M5") and !hasSetTextAction()).assertExists()
        ui.onNodeWithContentDescription("Remove favorite Supertonic 3 M5").performScrollTo().performClick()
        ui.onNodeWithText("No voices match. Try another filter.").assertExists()
        ui.onNodeWithText("Done").performClick()
        ui.runOnIdle {
            assertFalse(id in vm.state.voice.favoriteSpeakers)
            assertEquals(-1, vm.voice.packProgress)
        }
    }
}
