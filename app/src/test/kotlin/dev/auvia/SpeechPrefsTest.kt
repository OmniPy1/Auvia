package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class SpeechPrefsTest {
    @Test fun preserveVoiceOverridesAndRemoveOnlyPackSelections() {
        val user = VoicePrefs(voiceName = "supertonic:F1", longPauses = true, modelVoices = mapOf(
            "one" to VoiceOutput("supertonic:M2", 110, 100), "two" to VoiceOutput("android", 120, 110)))
        assertEquals(user, VoicePrefs.decode(user.encode()))
        val next = user.withoutNeuralVoices()
        assertEquals("", next.voiceName)
        assertEquals("", next.forModel("one").voiceName)
        assertEquals(110, next.forModel("one").speed)
        assertEquals("android", next.forModel("two").voiceName)
        assertTrue(next.longPauses)
        assertFalse(VoicePrefs.decode(user.encode().apply { remove("longPauses") }).longPauses)
    }

    @Test fun removingOnePackKeepsTheOthersAndDeviceVoices() {
        val user = VoicePrefs(voiceName = "supertonic3:M5", modelVoices = mapOf(
            "one" to VoiceOutput("supertonic:F1", 110, 100),
            "two" to VoiceOutput("supertonic3:F2", 100, 100),
            "three" to VoiceOutput("android", 95, 95)))
        val next = VoicePrefs.decode(user.encode()).withoutNeuralVoices(SpeechPack.STUDIO)
        assertEquals("", next.voiceName)
        assertEquals("supertonic:F1", next.forModel("one").voiceName)
        assertEquals("", next.forModel("two").voiceName)
        assertEquals("android", next.forModel("three").voiceName)
        assertEquals(SpeechPack.STUDIO, SpeechPack.fromId(user.voiceName))
        assertEquals(100, user.copy(pitch = 130).previewOutput(user.voiceName).pitch)
        assertNull(SpeechPack.fromId("android"))
    }

    @Test fun neuralLanguagePersistsSeparatelyFromDictationAndPerModelVoice() {
        val source = VoicePrefs(inputTag = "en-US", voiceName = "supertonic3:F1", neuralLanguage = "ja")
        val french = source.previewOutput("supertonic:F1").copy(neuralLanguage = "fr")
        val saved = source.withOutput("device", french)
        val restored = VoicePrefs.decode(saved.encode())
        assertEquals(saved, restored)
        assertEquals("ja", restored.neuralLanguage)
        assertEquals("fr", restored.forModel("device").neuralLanguage)
        assertEquals("en-US", restored.forModel("device").inputTag)
        assertEquals("en", restored.previewOutput("supertonic:M2").neuralLanguage)
        assertEquals("ja", restored.previewOutput("supertonic3:M2").neuralLanguage)
        assertEquals("en", VoicePrefs.decode(saved.encode().put("neuralLanguage", "unknown")).neuralLanguage)
        assertEquals("en", VoicePrefs.decode(saved.encode().apply { remove("neuralLanguage") }).neuralLanguage)
    }

    @Test fun replyGapAndDownloadPolicyRoundTripGlobally() {
        val prefs = VoicePrefs(replyGap = ReplyGap.RELAXED, unmeteredVoiceDownloads = false,
            modelVoices = mapOf("device" to VoiceOutput("android", 110, 100)))
        val restored = VoicePrefs.decode(prefs.encode())
        assertEquals(prefs, restored)
        assertEquals(1600L, restored.forModel("device").replyGap.millis)
        assertFalse(restored.forModel("device").unmeteredVoiceDownloads)
        val old = VoicePrefs.decode(prefs.encode().apply {
            remove("replyGap")
            remove("unmeteredVoiceDownloads")
        })
        assertEquals(ReplyGap.QUICK, old.replyGap)
        assertTrue(old.unmeteredVoiceDownloads)
    }
}
