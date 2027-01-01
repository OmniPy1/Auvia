package dev.auvia

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

class RealtimeWireTest {
    @Test fun nativeAudioRequiresExactProviderAndModel() {
        val choice = LiveTarget(Route.OPENAI, Route.OPENAI.fixedOrigin, RealtimeWire.model)
        assertTrue(choice.native)
        assertEquals("wss://api.openai.com/v1/realtime?model=" + choice.model, RealtimeWire.endpoint(choice))
        for (bad in listOf(choice.copy(host = "https://example.com"), choice.copy(route = Route.CUSTOM),
                choice.copy(model = "gpt-realtime&other=1"), choice.copy(model = "gpt-4.1"))) {
            assertFalse(bad.native)
            assertTrue(runCatching { RealtimeWire.endpoint(bad) }.isFailure)
        }
    }
    @Test fun sessionAndMediaUseDifferentEvents() {
        val input = JSONObject(RealtimeWire.setup()).getJSONObject("session").getJSONObject("audio").getJSONObject("input")
        assertEquals(24000, input.getJSONObject("format").getInt("rate"))
        assertTrue(input.getJSONObject("turn_detection").getBoolean("interrupt_response"))
        val bytes = byteArrayOf(1, 2)
        val audio = JSONObject(RealtimeWire.packet(false, bytes))
        assertEquals("input_audio_buffer.append", audio.getString("type"))
        assertArrayEquals(bytes, Base64.getDecoder().decode(audio.getString("audio")))
        val image = JSONObject(RealtimeWire.packet(true, bytes)).getJSONObject("item").getJSONArray("content").getJSONObject(0)
        assertEquals("input_image", image.getString("type"))
        assertEquals("data:image/jpeg;base64,AQI=", image.getString("image_url"))
        assertEquals("input_audio_buffer.clear", JSONObject(RealtimeWire.clear()).getString("type"))
        assertTrue(runCatching { RealtimeWire.packet(false, byteArrayOf(1)) }.isFailure)
    }
    @Test fun interruptionTrimsOnlyUnplayedAudioAndRejectsLatePackets() {
        val session = RealtimePlayback()
        val frame = JSONObject().put("response_id", "first").put("item_id", "item").put("content_index", 0)
            .put("delta", Base64.getEncoder().encodeToString(ByteArray(4800)))
        assertNull(session.chunk(frame, 0))
        session.begin("first")
        assertEquals(4800, session.chunk(frame, 100)!!.size)
        val trim = JSONObject(requireNotNull(session.interrupt(1300)))
        assertEquals("item", trim.getString("item_id"))
        assertEquals(50, trim.getInt("audio_end_ms"))
        assertNull(session.interrupt(1300))
        session.begin("second")
        assertNull(session.chunk(frame, 0))
        session.chunk(frame.put("response_id", "second").put("item_id","next"), 0)
        assertNull(session.interrupt(2400))
    }
}
