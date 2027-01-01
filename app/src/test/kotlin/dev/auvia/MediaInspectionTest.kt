package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class MediaInspectionTest {
    @Test fun automaticPreviewUsesOnlyValidVideoSamples() {
        val clip = MediaInspection(1001L, true, true, null, null, null, null, null)
        assertEquals(600L, clip.initialPreviewMs())
        assertEquals(0L, clip.copy(durationMs = 1L).initialPreviewMs())
        assertNull(clip.copy(video = false).initialPreviewMs())
        assertNull(clip.copy(durationMs = null).initialPreviewMs())
        assertNull(clip.copy(durationMs = Long.MAX_VALUE).initialPreviewMs())
    }

    @Test fun distinguishesMediaTypesAndExtensions() {
        assertTrue(likelyMedia("audio/wav", "file"))
        assertTrue(likelyMedia("application/octet-stream", "Lecture.MP4"))
        assertTrue(likelyMedia(null, "interview.opus"))
        assertFalse(likelyMedia("application/pdf", "report.pdf"))
        assertFalse(likelyMedia("text/plain", "clip.mp4.txt"))
    }

    @Test fun framePositionsAreBoundedUniqueAndNeverRequestAfterTheEnd() {
        assertEquals(emptyList<Long>(), framePositions(null))
        assertEquals(emptyList<Long>(), framePositions(Long.MAX_VALUE))
        assertEquals(emptyList<Long>(), framePositions(0))
        assertEquals(listOf(0L), framePositions(1L))
        assertEquals(listOf(0L, 1L, 2L), framePositions(3L))
        assertEquals(listOf(0L, 200L, 400L, 600L, 800L, 1000L), framePositions(1001L))
    }

    @Test fun jumpAcceptsMillisecondPrecisionOnlyWithinDuration() {
        assertEquals(12345L, mediaPositionSeconds("12.345", 13000L))
        assertEquals(100L, mediaPositionSeconds("0.1", 1000L))
        assertEquals(0L, mediaPositionSeconds("0", 1L))
        assertNull(mediaPositionSeconds("1.000", 1000L))
        assertNull(mediaPositionSeconds("1.0001", 5000L))
        assertNull(mediaPositionSeconds("-1", 5000L))
        assertNull(mediaPositionSeconds("1e2", 500000L))
        assertNull(mediaPositionSeconds("1", null))
    }

    @Test fun metadataNeverClaimsSpeechOrVisualUnderstanding() {
        val audio = MediaInspection(1000, false, true, null, null, null, 128000, "audio/mpeg")
        assertTrue(audio.positions.isEmpty())
        assertTrue(audio.summary().contains("Duration: 0:01.000"))
        assertTrue(audio.summary().contains("have not been transcribed or interpreted"))
        assertEquals("1:01:01.456", mediaTime(3_661_456))
    }
}
