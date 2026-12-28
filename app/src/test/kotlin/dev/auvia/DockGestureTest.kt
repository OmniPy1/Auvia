package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class DockGestureTest {
    @Test fun fourIconsWithOptionalHighlightAndRestorableLabels() {
        val prefs = DockPrefs()
        assertFalse(prefs.labels)
        assertEquals(4, prefs.tabs.size)
        assertTrue(prefs.capsule)
        val custom = prefs.copy(capsule = false, labels = true, fullChat = true, haptics = false, start = Place.ACTIVITY)
        assertEquals(custom, DockPrefs.decode(custom.encode()))
        val previous = custom.encode().apply { remove("capsule"); remove("haptics"); remove("fullChat"); remove("start") }
        assertEquals(prefs.copy(labels = true), DockPrefs.decode(previous))
    }

    @Test fun tracksCentersEdgesAndMirroredOrdering() {
        for (count in 2..6) {
            for (i in 0 until count) {
                val center = 80f * i + 40f
                assertEquals(i.toFloat(), dockPosition(center, count * 80, count, false), .001f)
                assertEquals((count - 1 - i).toFloat(), dockPosition(center, count * 80, count, true), .001f)
            }
        }
        assertEquals(0f, dockPosition(-10f, 320, 4, false), .001f)
        assertEquals(3f, dockPosition(350f, 320, 4, false), .001f)
    }

    @Test fun flickCanNudgeAcrossBoundaryButNeverSkipOrLeaveBar() {
        assertEquals(1, dockRelease(1.3f, 0f, 4))
        assertEquals(2, dockRelease(1.3f, 5f, 4))
        assertEquals(1, dockRelease(1.7f, -40f, 4))
        assertEquals(3, dockRelease(3f, 40f, 4))
        assertEquals(0, dockRelease(0f, -40f, 4))
    }
}
