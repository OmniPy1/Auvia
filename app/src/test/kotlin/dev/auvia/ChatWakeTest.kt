package dev.auvia

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ChatWakeTest {
    @Test fun acceptsOnlyAStandaloneWakePhrase() {
        for (phrase in listOf("Hey Auvia", "hey, Auvia!", " HEY  AUVIA. ", "Hey Auvia?")) {
            assertTrue(phrase, isChatWakePhrase(phrase))
        }
        for (phrase in listOf("", "Hey", "Auvia", "Hey Olivia", "She said hey Auvia", "Hey Auvia send this")) {
            assertFalse(phrase, isChatWakePhrase(phrase))
        }
    }

    @Test fun wakeMustBeExplicitAndIsNeverEnabledByAnImportedBackup() {
        assertFalse(VoicePrefs().chatWake)
        assertFalse(VoicePrefs.decode(JSONObject()).chatWake)
        assertFalse(VoicePrefs.decode(JSONObject().put("chatWake", "true")).chatWake)
        val enabled = VoicePrefs(chatWake = true, speed = 111)
        assertTrue(VoicePrefs.decode(enabled.encode()).chatWake)
        val imported = Workspace().withImportedLook(Workspace(voice = enabled).lookJson())
        assertEquals(111, imported.voice.speed)
        assertFalse(imported.voice.chatWake)
    }

    @Test fun aSpokenQuestionNeverContainsThePreviousDraft() {
        val choice = VoiceDraftChoice("connect my GitHub", "Hello what's the weather") { true }
        assertEquals("Hello what's the weather", choice.spoken)
        assertEquals("connect my GitHub", choice.before)
        assertEquals("connect my GitHub Hello what's the weather", choice.appended)
        val full = VoiceDraftChoice("A".repeat(12000), "What's the time?") { false }
        assertNull(full.appended)
        assertEquals("What's the time?", full.spoken)
    }
}
