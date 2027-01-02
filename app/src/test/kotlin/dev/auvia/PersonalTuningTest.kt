package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class PersonalTuningTest {
    @Test fun fullLengthAndGaps() {
        val take = ByteArray(960000) { i -> if (i%4 == 1) 17 else 0 }
        validateTake(take)
        assertEquals(480000, voiceReference(take).size)
        take.fill(0, 100000)
        assertTrue(runCatching { validateTake(take) }.isFailure)
        assertTrue(runCatching { voiceReference(take + byteArrayOf(0,0)) }.isFailure)
    }

    @Test fun liveToneAndContinuity() {
        val original = FloatArray(300) { if (it%2 == 0) .2f else -.2f }
        fun filtered(tone: Int) = original.copyOf().also { PersonalTone(tone).apply(it) }
        assertArrayEquals(original, filtered(0), 0f)
        assertTrue(filtered(50)[100] > filtered(-50)[100])
        val filter = PersonalTone(-30)
        val parts = original.take(100).toFloatArray().also(filter::apply) +
            original.drop(100).toFloatArray().also(filter::apply)
        assertArrayEquals(filtered(-30), parts, 0f)
    }

    @Test fun restoreSettings() {
        val prefs = VoicePrefs(voiceName = PERSONAL_VOICE, pitch = 95, speed = 108, personalTone = -17)
        assertEquals(prefs, VoicePrefs.decode(prefs.encode()))
        assertEquals(0, VoicePrefs.decode(prefs.encode().apply { remove("personalTone") }).personalTone)
    }
}
