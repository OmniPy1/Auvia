package dev.auvia

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class LiveCallTest {
    @Test fun pcmMeterUsesSignedLittleEndianAndOnlyTheWrittenSlice() {
        val pcm = byteArrayOf(0, 0, 0x42, 0x0b, 0xbe.toByte(), 0xf4.toByte(), 0, -128)
        assertEquals(0f, pcmStrength(pcm, 0, 2), .0001f)
        assertEquals(2882f / 5500f, pcmStrength(pcm, 2, 4), .0001f)
        assertEquals(1f, pcmStrength(pcm, 6, 2), .0001f)
        assertEquals(0f, pcmStrength(pcm, 6, 1), .0001f)
    }

    @Test fun stripsStridePaddingWithoutReadingPastFinalRow() {
        val source = ByteBuffer.wrap(byteArrayOf(0,1,2,3,4,0,0,5,6,7,8))
        source.position(1)
        val packed = packedRgba(source, 1, 2, 6)
        assertArrayEquals(byteArrayOf(1,2,3,4,5,6,7,8), packed.array())
        assertEquals(1, source.position())
        assertTrue(runCatching { packedRgba(source, 1, 3, 6) }.isFailure)
        assertTrue(runCatching { packedRgba(source, 2, 1, 4) }.isFailure)
    }
    @Test fun frameBudgetAndRotation() {
        assertEquals(720 to 1440, projectionSize(1080,2160))
        assertEquals(1440 to 720, projectionSize(2160,1080))
        assertEquals(640 to 480, projectionSize(640,480))
        assertTrue(currentFrame(1001,1000))
        assertFalse(currentFrame(4000,1000))
        assertFalse(currentFrame(500,1000))
    }
    @Test fun freshSessionUsesOnlyAudioResponsesAndNoActionTools() {
        val setup = JSONObject(LiveWire.setup()).getJSONObject("setup")
        assertEquals("models/gemini-live-1", setup.getString("model"))
        assertEquals("AUDIO", setup.getJSONObject("generationConfig").getJSONArray("responseModalities").getString(0))
        assertFalse(setup.has("tools"))
        assertFalse(setup.has("history"))
    }
    @Test fun distinctAudioAndImagePackets() {
        val data = byteArrayOf(0,1,2,3)
        val frame = JSONObject(LiveWire.packet(true,data)).getJSONObject("realtimeInput")
        assertFalse(frame.has("audio"))
        assertEquals("image/jpeg", frame.getJSONObject("video").getString("mimeType"))
        val audio = JSONObject(LiveWire.packet(false,data)).getJSONObject("realtimeInput")
        assertFalse(audio.has("video"))
        assertEquals("audio/pcm;rate=16000",audio.getJSONObject("audio").getString("mimeType"))
        assertEquals("AAECAw==",audio.getJSONObject("audio").getString("data"))
    }
    @Test fun repliesIgnoreTextAndNonAudio() {
        val message = JSONObject("""{"modelTurn":{"parts":[{"text":"ignore"},{"inlineData":{"mimeType":"image/jpeg","data":"1234"}},{"inlineData":{"mimeType":"audio/pcm;rate=24000","data":"AAECAw=="}}]}}""")
        assertArrayEquals(byteArrayOf(0,1,2,3), LiveWire.audio(message).single())
    }
    @Test fun spokenActionsNeedAnExplicitSupportedCommand() {
        assertNull(livePhoneCommand("Tap the button"))
        assertNull(livePhoneCommand("Visit https://example.com"))
        assertEquals(PhoneAction.ALARM, livePhoneCommand("Set an alarm for 7 am.")?.action)
    }
}
