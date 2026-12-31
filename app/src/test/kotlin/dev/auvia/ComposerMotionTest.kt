package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class ComposerMotionTest {
    @Test fun collapseTracksKeyboardEvenWhenVisibilityArrivesLate() {
        assertEquals(1f, composerImeFraction(800, 800, 0, false), 0f)
        assertEquals(.5f, composerImeFraction(400, 800, 0, false), 0f)
        assertEquals(0f, composerImeFraction(0, 800, 0, true), 0f)
        assertEquals(.5f, composerImeFraction(400, 0, 800, true), 0f)
        assertEquals(1f, composerImeFraction(0, 0, 0, true), 0f)
        assertEquals(1f, composerImeFraction(500, 800, 500, true), 0f)
    }
    @Test fun keyboardAndExplicitExpansionAreIndependentOfDraftAndFocus() {
        assertFalse(composerExpanded(false, false))
        assertTrue(composerExpanded(true, false))
        assertFalse(composerExpanded(false, false))
        assertTrue(composerExpanded(false, true))
        assertTrue(composerExpanded(true, true))
    }
}
