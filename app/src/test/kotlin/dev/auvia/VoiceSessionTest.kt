package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class VoiceSessionTest {
    private val reply = SpokenReply("chat", "model", "Hello", 0, 2)
    private val chat = Conversation(id = "chat", turns = listOf(Turn("Hello", "Hi", "device")))

    private fun resume(
        current: Conversation = chat, model: String = "model", optedIn: Boolean = true,
        foreground: Boolean = true, ready: Boolean = true, completed: Boolean = true, plays: Int = 3
    ) = reply.canListenAgain(current, model, optedIn, foreground, ready, completed, plays)

    @Test fun successfulPlaybackOnlyReopensAnOptedInForegroundSession() {
        assertTrue(resume())
        assertFalse(resume(optedIn = false))
        assertFalse(resume(foreground = false))
        assertFalse(resume(ready = false))
        assertFalse(resume(completed = false))
        assertFalse(resume(plays = 2))
        assertFalse(resume(plays = 4))
    }

    @Test fun stalePlaybackCannotStartAnotherCapture() {
        assertFalse(resume(chat.copy(id = "other")))
        assertFalse(resume(chat.copy(draft = "edited")))
        assertFalse(resume(model = "different"))
        assertFalse(resume(chat.copy(turns = emptyList())))
        assertFalse(resume(chat.copy(turns = chat.turns + chat.turns)))
        assertFalse(resume(chat.copy(turns = listOf(Turn("Other", "Hello", "device")))))
    }

    @Test fun blankAndMissingResultsNeverPromoteAnInterimHypothesis() {
        for (result in listOf(null, "", "  ")) {
            val transcript = VoiceTranscript.resolve(result, " unfinished words ")
            assertNull(transcript.finalText)
            assertEquals("unfinished words", transcript.unfinished)
            assertEquals("Typed unfinished words", withTranscript("Typed", transcript.unfinished))
            assertNull(withTranscript("x".repeat(12000), transcript.unfinished))
        }
        val silent = VoiceTranscript.resolve(null, " ")
        assertNull(silent.finalText)
        assertEquals("", silent.unfinished)
    }

    @Test fun onlyTheFinalRecognitionIsEligibleForSubmission() {
        val result = VoiceTranscript.resolve(" full sentence ", "interim words")
        assertEquals("full sentence", result.finalText)
        assertEquals("", result.unfinished)
    }
}
