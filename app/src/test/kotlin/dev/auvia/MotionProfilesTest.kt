package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class MotionProfilesTest {
    @Test fun distinctDestinationAndGestureProfiles() {
        assertEquals(MotionKind.CHAT, motionKind(Place.CHAT, false, 0))
        assertEquals(MotionKind.TAB, motionKind(Place.CHAT, false, 1))
        assertEquals(MotionKind.DRAWER, motionKind(Place.CHAT, true, 1))
        assertEquals(MotionKind.SETTINGS, motionKind(Place.PRIVACY, false, 0))
        assertEquals(MotionKind.VOICE, motionKind(Place.VOICE, false, 0))
        assertEquals(MotionKind.LIBRARY, motionKind(Place.NOTES, false, 0))
        assertEquals(MotionKind.STUDIO, motionKind(Place.STUDIO, false, 0))
        assertEquals(MotionKind.DATA, motionKind(Place.ACTIVITY, false, 0))
        assertEquals(MotionKind.TOOL, motionKind(Place.CONNECTORS, false, 0))
        assertEquals(MotionKind.SECTION, motionKind("other", false, 0))
        assertEquals(10, MotionKind.entries.map { motionFrame(it, 0f, 400f, 1) }.distinct().size)
    }

    @Test fun curvesAreBoundedAndNeverReverse() {
        for (kind in MotionKind.entries) {
            var previous = 0f
            for (i in 0..100) {
                val frame = motionEasing(kind).transform(i / 100f)
                assertTrue(frame in 0f..1f)
                assertTrue(frame >= previous - .0001f)
                previous = frame
            }
            assertEquals(1f, previous, .0001f)
        }
    }

    @Test fun speedAndReducedMotionApplyToEveryProfile() {
        for (kind in MotionKind.entries) {
            assertEquals(0, motionDuration(0, kind))
            assertTrue(motionDuration(120, kind) < motionDuration(360, kind))
            assertTrue(motionDuration(360, kind) <= 630)
        }
    }

    @Test fun framesRemainWithinStartAndEndBoundsAndMirrorRtl() {
        for (kind in MotionKind.entries) {
            val first = motionFrame(kind, 0f, 400f, 1)
            for (i in 0..100) {
                val frame = motionFrame(kind, i / 100f, 400f, 1)
                val rtl = motionFrame(kind, i / 100f, 400f, 1, true)
                assertTrue(frame.alpha in first.alpha..1f)
                assertTrue(kotlin.math.abs(frame.xDp) <= kotlin.math.abs(first.xDp))
                assertTrue(kotlin.math.abs(frame.yDp) <= kotlin.math.abs(first.yDp))
                assertEquals(-frame.xDp, rtl.xDp, .0001f)
                assertEquals(frame.yDp, rtl.yDp, .0001f)
            }
            val end = motionFrame(kind, 1f, 400f, 1)
            assertEquals(0f, end.xDp, .0001f)
            assertEquals(0f, end.yDp, .0001f)
            assertEquals(1f, end.alpha, .0001f)
            assertEquals(end, motionFrame(kind, Float.NaN, 400f, 1))
        }
    }
}
