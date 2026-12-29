package dev.auvia

import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReplyFlowTest {
    @Test fun completeLocalAnswerArrivesInBoundedPhrases() = runBlocking {
        val frames = mutableListOf<String>()
        val text = "There were many different kinds of dinosaurs. ".repeat(20)
        assertEquals(text, pacedReply(false, { frames.add(it) }) { text })
        assertTrue(frames.size in 10..26)
        assertTrue(frames.zipWithNext().all { (old, next) -> next.startsWith(old) && next.length > old.length })
        assertEquals(text, frames.last())
        frames.clear()
        assertEquals(text, pacedReply(true, { frames.add(it) }) { text })
        assertTrue(frames.isEmpty())
    }

    @Test fun stepsKeepWordsAndEmojiTogether() {
        val sentence = "The weather is calm today. It is 47 degrees."
        assertEquals("The weather is calm ", sentence.take(nextPhrase(sentence,0,false)))
        val long = "a".repeat(15) + "🌿" + "b".repeat(50)
        assertEquals(17, nextPhrase(long,0,false))
        assertEquals(0, nextPhrase("Thu",0,false))
    }

    @Test fun burstEndsWithCompleteMessage() = runBlocking {
        val answer = "Today is 2026-12-28. The total is 123.45. 🌿"
        val frames = mutableListOf<String>()
        val result = pacedReply(false,{ frames.add(it) }) { emit ->
            for (n in 1..answer.length) emit(answer.take(n))
            answer
        }
        assertEquals(answer,result)
        assertEquals(answer,frames.last())
        assertTrue(frames.zipWithNext().all { it.second.startsWith(it.first) })
    }

    @Test fun proseKeepsDatesAndNumbers() {
        assertEquals("At 5:34 on 2026-12-28",inlineText(cleanProse("At **5:34** on *2026-12-28*"),Color.Blue).text)
        assertEquals("Total 12.34", spokenText("- **Total** 12.34[1]"))
        assertEquals(true, mediaBlock("https://example.org/clip.mp4")?.video)
        assertNull(mediaBlock("http://example.org/clip.mp4"))
    }

    @Test fun setupAndVoicePreferences() {
        assertFalse(VoicePrefs.decode(JSONObject()).voiceAutoSend)
        assertFalse(VoicePrefs().voiceAutoSend)
        assertTrue(VoicePrefs.decode(VoicePrefs(voiceAutoSend = true).encode()).voiceAutoSend)
        assertFalse(VoicePrefs.decode(JSONObject().put("voiceAutoSend",false)).voiceAutoSend)
        assertFalse(VoicePrefs.decode(VoicePrefs(voiceBrowser = false).encode()).voiceBrowser)
        val dock = DockPrefs(tabs = setupItems, labels = false)
        assertEquals(6,dock.tabs.map { it.mark }.distinct().size)
        assertEquals(setupTabs.size,dock.tabs.size)
    }

    @Test fun voiceSearchRequiresCompletedSearchAndCitations() {
        val req = Request(Route.OPENAI,Route.OPENAI.fixedOrigin,"example","search news")
        val body = JSONObject(webQueryBody(req))
        assertEquals(req.prompt,body.getString("input"))
        assertFalse(body.getBoolean("store"))
        assertFalse(body.has("history") || body.has("key"))
        val raw = """{"status":"completed","output":[{"type":"web_search_call","status":"completed"},{"type":"message","role":"assistant","content":[{"type":"output_text","text":"Result","annotations":[{"url":"https://example.org/news"}]}]}]}"""
        assertEquals("Result" + SOURCES + "https://example.org/news",readSearchResult(raw,Route.OPENAI).text)
        assertThrows(Exception::class.java) { readSearchResult(raw.replace("annotations","other"),Route.OPENAI) }
        assertThrows(Exception::class.java) { readSearchResult(raw.replace("web_search_call","other"),Route.OPENAI) }
    }
}
