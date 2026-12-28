package dev.auvia

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class VoiceTest {
    @Test fun autoSelectsBestReportedQualityThenLatencyWithinLocale() {
        val options = listOf(Speaker("slow", Locale.US, 500, 400), Speaker("normal", Locale.US, 300, 100),
            Speaker("fast", Locale.US, 500, 100), Speaker("uk", Locale.UK, 300, 100))
        assertEquals("fast", pickSpeaker(options, "", Locale.US)?.id)
        assertEquals("uk", pickSpeaker(options, "", Locale.UK)?.id)
        assertEquals("normal", pickSpeaker(options, "normal", Locale.US)?.id)
        assertNull(pickSpeaker(options, "", Locale.FRANCE))
    }

    @Test fun modelOverridesKeepGlobalPrivacyControlsAndRemainServerScoped() {
        val key = requireNotNull(speakerKey(Route.OLLAMA, "https://example.com", "test"))
        assertNull(speakerKey(Route.OLLAMA, "https://key@example.com", "test"))
        assertNotEquals(key, speakerKey(Route.LLAMA, "https://example.com", "test"))
        assertNotEquals(key, speakerKey(Route.OLLAMA, "https://another.org", "test"))
        assertNotEquals(key, speakerKey(Route.OLLAMA, "https://example.com", "other"))
        val shared = VoicePrefs("one", "es-US", 90, 110)
        val all = shared.withOutput(key, VoicePrefs("two", "en-US", 100, 120, readReplies = true))
        val stored = all.encode().toString()
        assertFalse(stored.contains("example.com"))
        val restored = VoicePrefs.decode(JSONObject(stored))
        assertEquals(all, restored)
        assertEquals(restored.copy(voiceName = "two", speed = 100, pitch = 120), restored.forModel(key))
        assertEquals(restored, restored.forModel("device"))
        assertEquals(shared, restored.copy(modelVoices = restored.modelVoices - key))
    }

    @Test fun visualLevelIsBoundedAndInvalidInputIsQuiet() {
        assertEquals(0f, visualLevel(Float.NaN), 0f)
        assertEquals(0f, visualLevel(-18f), 0f)
        assertEquals(.5f, visualLevel(5f), .001f)
        assertEquals(1f, visualLevel(58f), 0f)
    }

    @Test fun automaticPlaybackRequiresAnExplicitBoolean() {
        val legacy = JSONObject().put("speed", 120).put("pitch", 80)
        assertFalse(VoicePrefs.decode(legacy).readReplies)
        assertFalse(VoicePrefs.decode(legacy.put("readReplies","true")).readReplies)
        assertEquals(VoiceLook.RIBBON, VoicePrefs.decode(legacy.put("look","UNKNOWN")).look)
        VoiceLook.entries.forEach {
            val stored = VoicePrefs(readReplies = true, showVisual = false, look = it)
            assertEquals(stored, VoicePrefs.decode(JSONObject(stored.encode().toString())))
        }
    }

    @Test fun preferencesRoundTripAndRejectInvalidRanges() {
        val prefs = VoicePrefs("voice-1", "es-US", 90, 110)
        assertEquals(prefs, VoicePrefs.decode(JSONObject(prefs.encode().toString())))
        assertEquals(VoicePrefs(), VoicePrefs.decode(JSONObject()))
        assertTrue(runCatching { VoicePrefs(speed = 201) }.isFailure)
        assertTrue(runCatching { VoicePrefs(pitch = 69) }.isFailure)
    }

    @Test fun missingSavedSpeakerNeverSilentlyChangesVoice() {
        val uk = Speaker("uk", Locale.UK)
        val us = Speaker("us", Locale.US)
        val list = listOf(uk, us)
        assertEquals(us, pickSpeaker(list, "", Locale.US))
        assertEquals(uk, pickSpeaker(list, "uk", Locale.US))
        assertNull(pickSpeaker(list, "missing", Locale.US))
        assertNull(pickSpeaker(list, "", Locale.JAPAN))
    }

    @Test fun dictationPreservesTypedDraft() {
        assertEquals("Type first", withTranscript("Type", " first "))
        assertEquals("Line\nnext", withTranscript("Line\n", "next"))
        assertNull(withTranscript("A".repeat(12000), "additional"))
        assertNull(withTranscript("Untouched", " "))
    }

    @Test fun longSpeechPreservesEveryCharacterWithinEngineLimit() {
        val text = "abc🌱def and more words. ".repeat(350)
        val parts = speechParts(text, 4)
        assertEquals(text, parts.joinToString(""))
        assertTrue(parts.all { it.length <= 4 && !it.last().isHighSurrogate() })
    }

    @Test fun dictationControlsAreIndependentAndSurviveSpeakerOverrides() {
        val options = VoicePrefs(soundEffects = true, autoStop = true, liveTranscript = false,
            modelVoices = mapOf("device" to VoiceOutput("test", 100, 110)))
        val restored = VoicePrefs.decode(JSONObject(options.encode().toString()))
        assertEquals(options, restored)
        assertTrue(restored.forModel("device").soundEffects)
        assertFalse(restored.forModel("device").liveTranscript)
        assertTrue(restored.forModel("device").autoStop)
        val legacy = VoicePrefs.decode(JSONObject().put("soundEffects", "true").put("autoStop", 1))
        assertFalse(legacy.soundEffects)
        assertFalse(legacy.autoStop)
        assertTrue(legacy.liveTranscript)
    }

    @Test fun voicePreviewUsesAppliedRateWithoutChangingSavedOutput() {
        val android = VoicePrefs(voiceName = "system", speed = 200, pitch = 120)
        val preview = android.previewOutput("supertonic:F1")
        assertEquals(160, preview.speed)
        assertEquals(100, preview.pitch)
        assertEquals(70, android.copy(speed = 50).previewOutput("supertonic:F2").speed)
        assertEquals("system", android.voiceName)
        assertEquals(200, android.previewOutput("system2").speed)
        assertEquals(120, android.previewOutput("system2").pitch)
    }
}
