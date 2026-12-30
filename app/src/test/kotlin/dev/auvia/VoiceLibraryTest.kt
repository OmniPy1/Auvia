package dev.auvia

import java.util.Locale
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VoiceLibraryTest {
    @Test fun packAvailabilityAndAndroidSpeakersReflectRealInstallation() {
        val entries = voiceLibrary(
            listOf(Speaker("us-voice", Locale.US), Speaker("fr-voice", Locale.FRANCE)),
            setOf(SpeechPack.STUDIO)
        )
        assertEquals(23, entries.size)
        assertEquals(10, entries.count { it.category == "Supertonic 2" && !it.installed })
        assertEquals(10, entries.count { it.category == "Supertonic 3" && it.installed })
        assertEquals(13, matchingVoices(entries, "", "Installed", VoicePrefs()).size)
        assertEquals("fr-voice", matchingVoices(entries, "", "Android", VoicePrefs(), "fr").single().id)
        assertEquals("supertonic3:F1", matchingVoices(entries, "supertonic 3 F1", "Installed", VoicePrefs()).single().id)
        assertTrue(matchingVoices(entries, "nonexistent", "All", VoicePrefs()).isEmpty())
    }

    @Test fun favoritesAndRecentsRoundTripWithoutChangingModelOverrides() {
        val original = VoicePrefs(modelVoices = mapOf("device" to VoiceOutput("supertonic:F2", 120, 100)))
            .toggleFavoriteSpeaker("supertonic3:F1").usedSpeaker("supertonic:F2")
            .usedSpeaker("supertonic3:M1").usedSpeaker("supertonic:F2")
        val restored = VoicePrefs.decode(JSONObject(original.encode().toString()))
        assertEquals(original, restored)
        val entries = voiceLibrary(emptyList(), emptySet())
        assertEquals(listOf("supertonic:F2", "supertonic3:M1"),
            matchingVoices(entries, "", "Recent", restored).map { it.id })
        assertEquals("supertonic3:F1", matchingVoices(entries, "", "Favorites", restored).single().id)
        assertTrue(restored.toggleFavoriteSpeaker("supertonic3:F1").favoriteSpeakers.isEmpty())
        assertEquals("supertonic:F2", restored.forModel("device").voiceName)
        assertEquals(restored, restored.usedSpeaker(""))
    }

    @Test fun catalogPreferencesAreBoundedAndInvalidIdsDiscarded() {
        var prefs = VoicePrefs()
        repeat(30) { prefs = prefs.usedSpeaker("voice-$it").toggleFavoriteSpeaker("voice-$it") }
        assertEquals(12, prefs.recentSpeakers.size)
        assertEquals(24, prefs.favoriteSpeakers.size)
        assertEquals("voice-29", prefs.recentSpeakers.first())
        assertEquals(prefs, prefs.toggleFavoriteSpeaker("bad\nname"))
        val decoded = VoicePrefs.decode(JSONObject().put("favoriteSpeakers",
            org.json.JSONArray(listOf("good", "good", "", "bad\nname", "x".repeat(129)))))
        assertEquals(listOf("good"), decoded.favoriteSpeakers)
    }

    @Test fun neuralLanguageFiltersReflectBothInstalledModelLanguageSets() {
        val entries = voiceLibrary(emptyList(), setOf(SpeechPack.CLASSIC, SpeechPack.STUDIO))
        val prefs = VoicePrefs()
        assertEquals(20, matchingVoices(entries, "", "Installed", prefs, "es").size)
        val japanese = matchingVoices(entries, "", "Installed", prefs, "ja")
        assertEquals(10, japanese.size)
        assertTrue(japanese.all { it.category == "Supertonic 3" })
        assertTrue(matchingVoices(entries, "", "All", prefs, "fa").isEmpty())
    }

    @Test fun downloadAndEngineFiltersRespectInstallationAndLanguage() {
        val catalog = voiceLibrary(emptyList(), setOf(SpeechPack.STUDIO))
        assertEquals(10, matchingVoices(catalog, "", "Available to download", VoicePrefs()).size)
        assertTrue(matchingVoices(catalog, "", "Available to download", VoicePrefs(), "ja").isEmpty())
        assertEquals(10, matchingVoices(catalog, "", "Supertonic 3", VoicePrefs(), "ja").size)
        assertEquals(10, matchingVoices(catalog, "", "Supertonic 2", VoicePrefs()).size)
    }
}
