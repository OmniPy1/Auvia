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
}
