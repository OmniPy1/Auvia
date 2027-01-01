package dev.auvia

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection

class LiveCallTest {
    @Test fun liveAccentTracksEveryStaticThemeAndPalette() {
        for (finish in Finish.entries) for (i in pastels.indices) {
            val scheme = staticColors(finish, finish == Finish.BLACK, i)
            assertEquals(scheme.primary, livePalette(scheme, -1).first)
            assertEquals(scheme.primary, livePalette(scheme, 99).first)
            val light = finish == Finish.LIGHT || finish == Finish.WARM
            val palette = if (light) inks else pastels
            val chosen = (i + 1) % palette.size
            assertEquals(androidx.compose.ui.graphics.Color(palette[chosen]), livePalette(scheme, chosen).first)
        }
    }

    @Test fun switchingSourcesCannotExceedOneImagePerSecond() {
        val clock = VideoClock()
        assertTrue(clock.accept(100L))
        assertFalse(clock.accept(100L))
        assertFalse(clock.accept(1099L))
        assertTrue(clock.accept(1100L))
    }

    @Test fun compactCallStaysReachableAcrossDragAndResize() {
        val bubble = MiniPosition()
        fun place(w: Int, h: Int) = bubble.calculatePosition(IntRect(0, 0, 0, 0),
            IntSize(w, h), LayoutDirection.Ltr, IntSize(120, 80))
        assertEquals(IntOffset(180, 0), place(300, 400))
        bubble.move(-550f, 500f)
        assertEquals(IntOffset(0, 320), place(300, 400))
        assertEquals(IntOffset(0, 0), place(100, 70))
        bubble.move(48f, 13f)
        assertEquals(IntOffset(0, 0), place(100, 70))
    }

    @Test fun pcmMeterUsesSignedLittleEndianAndOnlyTheWrittenSlice() {
        val pcm = byteArrayOf(0, 0, 0x42, 0x0b, 0xbe.toByte(), 0xf4.toByte(), 0, -128)
        assertEquals(0f, pcmStrength(pcm, 0, 2), .0001f)
        assertEquals(2882f / 5500f, pcmStrength(pcm, 2, 4), .0001f)
        assertEquals(1f, pcmStrength(pcm, 6, 2), .0001f)
        assertEquals(0f, pcmStrength(pcm, 6, 1), .0001f)
    }

    @Test fun screenRegionExcludesUnselectedPixelsAndRowPadding() {
        val raw = ByteBuffer.wrap(ByteArray(76) { it.toByte() })
        val center = PhotoRegion(.25f, .25f, .75f, .75f)
        val packed = packedRgba(raw, 4, 4, 20, center)
        assertArrayEquals(((24..31) + (44..51)).map { it.toByte() }.toByteArray(), packed.array())
        assertEquals(0, raw.position())
        assertEquals(76, raw.limit())
        assertEquals(PhotoBounds(25, 50, 75, 150), center.bounds(100, 200))
        assertEquals(PhotoBounds(50, 25, 150, 75), center.bounds(200, 100))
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
        assertTrue(setup.getJSONObject("contextWindowCompression").has("slidingWindow"))
        assertFalse(setup.has("tools"))
        assertFalse(setup.has("history"))
    }
    @Test fun mutingFlushesOnlySentAudioAndRejectsStaleReadsAfterResume() {
        val gate = LiveMicGate()
        val events = mutableListOf<String>()
        val first = requireNotNull(gate.beginRead())
        gate.setMuted(true) { events += "end" }
        assertTrue(events.isEmpty())
        assertNull(gate.beginRead())
        gate.setMuted(false) { fail("Unmute must not flush") }
        assertFalse(gate.deliver(first) { fail("Stale mic read"); true })
        val resumed = requireNotNull(gate.beginRead())
        assertTrue(gate.deliver(resumed) { events += "audio"; true })
        gate.setMuted(true) { events += "end" }
        gate.setMuted(true) { fail("Repeated mute must not flush") }
        assertEquals(listOf("audio", "end"), events)
        gate.setMuted(false) { fail("Unmute must not flush") }
        assertFalse(gate.deliver(resumed) { fail("Pre-mute mic read"); true })
        assertFalse(gate.deliver(requireNotNull(gate.beginRead())) { false })
        gate.setMuted(true) { fail("Unsent audio must not flush") }
    }

    @Test fun liveDurationIsExplicitAndBounded() {
        assertEquals(3, liveSessionMinutes(-1))
        assertEquals(3, liveSessionMinutes(0))
        assertEquals(3, liveSessionMinutes(Int.MAX_VALUE))
        for (minutes in listOf(3, 10, 30)) assertEquals(minutes, liveSessionMinutes(minutes))
    }

    @Test fun liveErrorsIdentifyAccessAndQuotaWithoutEchoingServerText() {
        assertTrue(liveFailureMessage(401).contains("API key"))
        assertTrue(liveFailureMessage(403).contains("permissions"))
        assertTrue(liveFailureMessage(429).contains("quota"))
        assertTrue(liveFailureMessage(null, "RESOURCE_EXHAUSTED").contains("quota"))
        assertTrue(liveFailureMessage(404).contains("model"))
        assertFalse(liveFailureMessage(null, "private-provider-message").contains("private-provider-message"))
    }

    @Test fun microphoneEndPacketHasNoAudioOrVideo() {
        val input = JSONObject(LiveWire.audioStreamEnd()).getJSONObject("realtimeInput")
        assertTrue(input.getBoolean("audioStreamEnd"))
        assertEquals(1, input.length())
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
