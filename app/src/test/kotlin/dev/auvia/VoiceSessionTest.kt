package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class VoiceSessionTest {
    private val local = VoiceDestination(Route.DEVICE, "model")
    private val reply = SpokenReply("chat", local, "Hello", 0, 2)
    private val chat = Conversation(id = "chat", turns = listOf(Turn("Hello", "Hi", "device")))

    private fun resume(
        current: Conversation = chat, model: VoiceDestination = local, optedIn: Boolean = true,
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
        assertFalse(resume(model = local.copy(model = "different")))
        assertFalse(resume(chat.copy(turns = emptyList())))
        assertFalse(resume(chat.copy(turns = chat.turns + chat.turns)))
        assertFalse(resume(chat.copy(turns = listOf(Turn("Other", "Hello", "device")))))
    }

    @Test fun onlineVoiceRepeatStaysInsideOriginalDestination() {
        val remote = VoiceDestination(Route.OPENAI, "gpt-model", "https://api.openai.com")
        val online = reply.copy(destination = remote)
        fun next(selected: VoiceDestination = remote) = online.canListenAgain(chat, selected, true, true, true, true, 3)
        assertTrue(next())
        assertFalse(next(remote.copy(route = Route.XAI)))
        assertFalse(next(remote.copy(model = "other")))
        assertFalse(next(remote.copy(origin = "https://different.example")))
        assertFalse(next(local))
        assertTrue(remote.authorized(false, true, true, false))
        assertFalse(remote.authorized(false, true, false, false))
        assertFalse(remote.authorized(false, true, true, true))
        assertFalse(remote.authorized(false, false, true, false))
        assertTrue(local.authorized(true, false, false, true))
        assertFalse(local.authorized(false, true, true, false))
        assertFalse(resume(model = local.copy(autoLocal = true)))
    }

    @Test fun soundInterruptionRejectsClicksAndRequiresSustainedAboveBaseline() {
        val detector = BargeDetector()
        repeat(8) { assertFalse(detector.accept(.03)) }
        repeat(4) { assertFalse(detector.accept(.35)) }
        assertFalse(detector.accept(.01))
        repeat(4) { assertFalse(detector.accept(.35)) }
        assertTrue(detector.accept(.35))
    }

    @Test fun soundInterruptionRejectsNoisyBaselineAndInvalidValues() {
        val detector = BargeDetector()
        repeat(8) { assertFalse(detector.accept(.15)) }
        repeat(80) { assertFalse(detector.accept(.20)) }
        repeat(4) { assertFalse(detector.accept(.80)) }
        assertFalse(detector.accept(Double.NaN))
        repeat(4) { assertFalse(detector.accept(.80)) }
        assertTrue(detector.accept(.80))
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

    @Test fun endpointWaitsForQuietEvenWhenRecognizedWordsStopChanging() {
        val detector = SpeechEndpoint(3000L)
        detector.activity(0L)
        detector.audio(5f, 100L)
        assertNull(detector.remaining(1000L)) // No hypothesis to finalize yet.
        assertTrue(detector.partial("hello", 1100L))
        assertEquals(1000L, detector.remaining(3100L) ?: -1L)
        assertFalse(detector.partial("hello", 3200L))
        detector.audio(8f, 4000L)
        assertEquals(2900L, detector.remaining(4100L) ?: -1L)
        detector.audio(-6f, 6200L)
        assertEquals(800L, detector.remaining(6200L) ?: -1L)
        assertEquals(0L, detector.remaining(7000L) ?: -1L)
    }

    @Test fun endpointIgnoresEmptyHypothesesAndInvalidAudioAndHonorsLongPause() {
        val detector = SpeechEndpoint(5000L)
        assertFalse(detector.partial(" ", 50L))
        assertNull(detector.remaining(200L))
        assertTrue(detector.partial("hello", 300L))
        detector.audio(Float.NaN, 1000L)
        detector.audio(Float.NEGATIVE_INFINITY, 3000L)
        assertEquals(300L, detector.remaining(5000L) ?: -1L)
        assertTrue(detector.partial("hello there", 5100L))
        assertEquals(5000L, detector.remaining(5100L) ?: -1L)
        assertEquals(0L, detector.remaining(10100L) ?: -1L)
        // Timer expiration itself never turns interim text into a sendable query.
        assertNull(VoiceTranscript.resolve(null, "hello there").finalText)
    }

    @Test fun contextualVoiceRequiresExplicitSameDestinationAndKnownTurn() {
        val target = VoiceDestination(Route.OPENAI, "m", Route.OPENAI.fixedOrigin)
        val thread = chat.copy(draft = "Continue")
        fun prompt(grant: VoiceDestination?, turns: List<Turn>, history: Boolean = true) =
            sharedVoicePrompt(thread, target, grant, history, turns)
        assertTrue(prompt(target, chat.turns).contains("Hello"))
        assertEquals("Continue", prompt(null, chat.turns))
        assertEquals("Continue", prompt(target.copy(model = "other"), chat.turns))
        assertEquals("Continue", prompt(target, chat.turns, false))
        assertEquals("Continue", prompt(target, chat.turns.map { it.copy() }))
        val secret = Turn("my password", "private", "device")
        assertEquals("Continue", sharedVoicePrompt(thread.copy(turns = listOf(secret)), target, target, true, listOf(secret)))
    }

    @Test fun followupRoutingHonorsHistoryAndCurrentLookups() {
        val prior = Turn("Debug my Kotlin code", "answer", "device")
        assertTrue(routingQuestion("Fix it", prior, true).contains("Kotlin"))
        assertEquals("Fix it", routingQuestion("Fix it", prior, false))
        assertEquals("New question", routingQuestion("New question", prior, true))
        assertTrue(isWebLookup("What is the latest version of Android?"))
        assertFalse(freshInformation("Rewrite the latest version of my letter"))
        assertFalse(freshInformation("What is my password?"))
    }

    @Test fun headsetRouteLossStopsInsteadOfReturningToSpeaker() {
        val route = PrivatePlaybackRoute()
        assertTrue(route.observe(null, false))
        assertTrue(route.observe(1, false))
        assertTrue(route.observe(8, true))
        assertTrue(route.observe(8, true))
        assertFalse(route.observe(1, false))
        assertFalse(route.observe(null, false))
        assertFalse(route.observe(9, true))
    }

    @Test fun newPlaybackSessionCanChooseAnotherOutput() {
        val route = PrivatePlaybackRoute()
        assertTrue(route.observe(8, true))
        route.reset()
        assertTrue(route.observe(1, false))
        assertTrue(route.observe(2, true))
        assertFalse(route.observe(2, false))
    }
}
