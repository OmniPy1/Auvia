package dev.auvia

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Locale

class VoiceTest {
    @Test fun pronunciationRulesAreLocalBoundedAndNonRecursive() {
        val rules = linkedMapOf("Auvia" to "Aw vee uh", "AI" to "A I", "Aw vee uh" to "different")
        val saved = VoicePrefs(pronunciations = rules)
        assertEquals(saved, VoicePrefs.decode(saved.encode()))
        assertEquals("Aw vee uh and A I, not rain or AI2.", applyPronunciations("Auvia and AI, not rain or AI2.", rules))
        assertEquals("Auvia", applyPronunciations("Auvia", mapOf("Auvia" to "")))
        assertTrue(runCatching { VoicePrefs(pronunciations = mapOf("word" to "\n")) }.isFailure)
    }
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

    @Test fun speakingAndPreviewsKeepAMovingEnvelope() {
        val quiet = voiceEnergy(VoicePhase.SPEAK, 0f, 0f, 0f)
        val crest = voiceEnergy(VoicePhase.SPEAK, 1.5707964f, 0f, 0f)
        assertTrue(crest > quiet)
        assertTrue(voiceEnergy(VoicePhase.SPEAK, 0f, 1f, 1f) > crest)
        assertTrue(voiceEnergy(VoicePhase.PREVIEW, 0f, 0f, 0f) != voiceEnergy(VoicePhase.PREVIEW, 1.2f, 0f, 0f))
        assertTrue(voiceEnergy(VoicePhase.LISTEN, 0f, 2f, 0f) <= 1f)
    }

    @Test fun everyVisualKeepsItsIdentityAcrossPhasesAndSpeakerOverrides() {
        for (look in VoiceLook.entries) {
            val saved = VoicePrefs(look = look).withOutput("device", VoicePrefs(voiceName = "android", look = VoiceLook.BARS))
            val restored = VoicePrefs.decode(saved.encode())
            for (speaker in listOf(restored, restored.forModel("device"), restored.previewOutput("supertonic:F1"))) {
                for (phase in VoicePhase.entries) {
                    for (trace in listOf(floatArrayOf(), floatArrayOf(.1f, .9f, .4f))) {
                        for (still in listOf(false, true)) {
                            val frame = requireNotNull(voiceVisualFrame(speaker, phase, 1.2f, .3f, .2f, trace, still))
                            assertEquals(look, frame.look)
                            assertTrue(frame.powerAt(.5f) in 0f..1f)
                        }
                    }
                }
            }
            assertNull(voiceVisualFrame(restored.copy(showVisual = false), VoicePhase.SPEAK, 0f, 1f, 1f,
                floatArrayOf(.8f), false))
        }
    }

    @Test fun speechTraceShapesEnergyWithoutReplacingVisualAndMotionReductionIgnoresTrace() {
        val prefs = VoicePrefs(look = VoiceLook.AURORA)
        val trace = floatArrayOf(0f, 1f)
        val speaking = requireNotNull(voiceVisualFrame(prefs, VoicePhase.SPEAK, 0f, .3f, 0f, trace, false))
        assertTrue(speaking.powerAt(0f) < speaking.powerAt(.5f))
        assertTrue(speaking.powerAt(.5f) < speaking.powerAt(1f))
        assertEquals(speaking.powerAt(0f), speaking.powerAt(-1f), 0f)
        assertEquals(speaking.powerAt(1f), speaking.powerAt(2f), 0f)
        val preview = requireNotNull(voiceVisualFrame(prefs, VoicePhase.PREVIEW, 0f, .3f, 0f, trace, false))
        assertEquals(preview.powerAt(0f), preview.powerAt(1f), 0f)
        val reduced = requireNotNull(voiceVisualFrame(prefs, VoicePhase.SPEAK, 0f, .3f, 0f, trace, true))
        assertEquals(.62f, reduced.powerAt(0f), 0f)
        assertEquals(.62f, reduced.powerAt(1f), 0f)
        val invalid = requireNotNull(voiceVisualFrame(prefs, VoicePhase.SPEAK, 0f, Float.NaN, Float.NaN,
            floatArrayOf(Float.NaN), false))
        assertTrue(invalid.powerAt(.5f).isFinite())
    }

    @Test fun speechFileBecomesTheSamplesThatWereStored() {
        val body = byteArrayOf(0, 0, 0, 64.toByte())
        val wav = wavFile(16_000, body)
        val clip = decodeSpeechWav(wav)
        assertEquals(16_000, clip.rate)
        assertEquals(2, clip.samples.size)
        assertEquals(0f, clip.samples[0], 0.001f)
        assertEquals(0.5f, clip.samples[1], 0.02f)
        assertEquals(1f, speechLevel(floatArrayOf(0.4f), 0, 1), 0.001f)
        val wave = rollWave(FloatArray(32) { 0.2f }, 0.9f)
        assertEquals(32, wave.size)
        assertEquals(0.2f, wave[0], 0.001f)
        assertEquals(0.9f, wave[31], 0.001f)
    }

    @Test fun speechFileValidatesFormatAndDownmixesStereo() {
        val stereo = wavFile(24000, byteArrayOf(0, 64, 0, 0), channels = 2)
        val mixed = decodeSpeechWav(stereo)
        assertEquals(1, mixed.samples.size)
        assertEquals(0.25f, mixed.samples[0], .001f)
        val floats = wavFile(24000, byteArrayOf(0, 0, 0, 63), bits = 32, format = 3)
        assertEquals(.5f, decodeSpeechWav(floats).samples.single(), .001f)
        val invalid = wavFile(24000, byteArrayOf(0, 0, 0, 63), bits = 32, format = 7)
        assertTrue(runCatching { decodeSpeechWav(invalid) }.isFailure)
        assertTrue(runCatching { decodeSpeechWav(stereo.copyOf(46)) }.isFailure)
    }

    private fun wavFile(rate: Int, pcm: ByteArray, channels: Int = 1, bits: Int = 16,
                        format: Int = 1): ByteArray {
        val data = ByteArray(44 + pcm.size)
        fun text(at: Int, value: String) { value.toByteArray().copyInto(data, at) }
        fun u16(at: Int, value: Int) { data[at] = value.toByte(); data[at + 1] = (value shr 8).toByte() }
        fun u32(at: Int, value: Int) {
            data[at] = value.toByte(); data[at + 1] = (value shr 8).toByte()
            data[at + 2] = (value shr 16).toByte(); data[at + 3] = (value shr 24).toByte()
        }
        text(0, "RIFF"); u32(4, 36 + pcm.size); text(8, "WAVE"); text(12, "fmt ")
        val block = channels * (bits / 8)
        u32(16, 16); u16(20, format); u16(22, channels); u32(24, rate)
        u32(28, rate * block); u16(32, block); u16(34, bits)
        text(36, "data"); u32(40, pcm.size)
        pcm.copyInto(data, 44)
        return data
    }
}
