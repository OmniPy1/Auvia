package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class ComposerMotionTest {
    @Test fun keyboardAndExplicitExpansionAreIndependentOfDraftAndFocus() {
        assertFalse(composerExpanded(false, false))
        assertTrue(composerExpanded(true, false))
        assertFalse(composerExpanded(false, false))
        assertTrue(composerExpanded(false, true))
        assertTrue(composerExpanded(true, true))
    }
}
