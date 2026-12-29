package dev.auvia

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NeuralTextTest {
    @Test fun phrasesHavePausesAndCleanLinks() {
        assertEquals(listOf("Hello!", "Read the guide and try it."),
            voiceSegments("**Hello!**  Read [the guide](https://example.org) & try it"))
        assertTrue(voiceSegments("   ").isEmpty())
        val sections = voiceSegments("A".repeat(400))
        assertTrue(sections.all { it.length <= 126 })
        assertEquals(400, sections.sumOf { s -> s.count { it == 'A' } })
    }

    @Test fun previewIsOneCompleteUtteranceAndLongAnswersStayBounded() {
        val preview = "Hello, this is Auvia. How can I help today?"
        assertEquals(listOf(preview), voiceUtterances(preview))
        val response = List(20) { preview }.joinToString(" ")
        val chunks = voiceUtterances(response)
        assertTrue(chunks.all { it.length <= 125 })
        assertEquals(response, chunks.joinToString(" "))
    }

    @Test fun styleDimensionsCheckedBeforeInference() {
        val json = JSONObject("""{"dims":[1,2,2],"data":[[[1,2],[3,4]]]}""")
        assertEquals(listOf(1f, 2f, 3f, 4f), voiceTensor(json).data.toList())
        json.getJSONArray("dims").put(1, 3)
        assertTrue(runCatching { voiceTensor(json) }.isFailure)
    }

    @Test fun multilingualSpeechUsesOnlyConfiguredModelTagsAndPreservesWords() {
        assertEquals(5, SpeechPack.CLASSIC.languages.size)
        assertEquals(31, SpeechPack.STUDIO.languages.size)
        assertEquals("<fr>Bonjour.</fr>", neuralTaggedText("Bonjour.", "fr"))
        assertTrue(runCatching { neuralTaggedText("<es>Hello.", "en") }.isFailure)
        assertTrue(runCatching { neuralTaggedText("Hello.", "bad>") }.isFailure)
        val japanese = voiceUtterances("こんにちは。今日は何をお手伝いしましょうか？", "ja")
        assertTrue(japanese.isNotEmpty())
        assertTrue(japanese.joinToString("").contains("こんにちは"))
        assertEquals("Hola, ¿en qué puedo ayudarte hoy?", voicePreview(VoicePrefs(
            voiceName = "supertonic:F1", neuralLanguage = "es")))
        assertTrue(studioVoiceLanguages.all { language ->
            voiceUtterances(voicePreview(VoicePrefs(voiceName = "supertonic3:F1", neuralLanguage = language)), language).isNotEmpty()
        })
    }
}
