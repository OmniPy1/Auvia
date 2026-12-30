package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class MotionPolicyTest {
    @Test fun systemMotionNeverOverwritesUserPreference() {
        val original = Appearance()
        assertFalse(original.reduceMotion)
        assertEquals(original, effectiveAppearance(original, false))
        assertEquals(0, effectiveAppearance(original, true).transitionMs)
        assertEquals(original, effectiveAppearance(original, false))
        assertEquals(0, effectiveAppearance(original.copy(reduceMotion = true), false).transitionMs)
    }

    @Test fun actualWindowControlsRailAndCompactLayout() {
        assertEquals(AdaptiveLayout(false, false, 760), adaptiveLayout(412f, 800f, 1f, true))
        assertEquals(AdaptiveLayout(true, true, 760), adaptiveLayout(640f, 360f, 1f, true))
        assertEquals(AdaptiveLayout(true, false, 880), adaptiveLayout(1100f, 800f, 1f, false))
        assertEquals(AdaptiveLayout(true, true, 760), adaptiveLayout(800f, 600f, 1.6f, true))
        assertFalse(adaptiveLayout(350f, 400f, 1f, true).rail)
    }

    @Test fun rightToLeftPreviewFollowsActualTabPosition() {
        assertEquals(-150f, dockPreviewOffset(0f, 4, 400, false), 0f)
        assertEquals(150f, dockPreviewOffset(0f, 4, 400, true), 0f)
        assertEquals(-150f, dockPreviewOffset(3f, 4, 400, true), 0f)
        assertEquals(0f, dockPreviewOffset(Float.NaN, 4, 400, false), 0f)
    }
}
