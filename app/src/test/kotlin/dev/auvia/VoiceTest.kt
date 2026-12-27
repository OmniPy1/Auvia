package dev.auvia

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class VoiceTest {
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
}
