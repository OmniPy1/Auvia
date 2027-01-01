package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class UiCohesionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun editorClearsButtonsBeforeGrowingAcrossThem() {
        val progress = mutableFloatStateOf(0f)
        compose.setContent {
            Box(Modifier.width(300.dp)) {
                ComposerLayout({ progress.floatValue }) {
                    Box(Modifier.size(48.dp).testTag("leading"))
                    Box(Modifier.height(72.dp).testTag("editor"))
                    Box(Modifier.size(100.dp, 48.dp).testTag("trailing"))
                }
            }
        }
        for (step in listOf(0f, .4f, .55f, .7f, .9f, 1f, .65f, 0f)) {
            compose.runOnIdle { progress.floatValue = step }
            val field = compose.onNodeWithTag("editor").fetchSemanticsNode().boundsInRoot
            for (tag in listOf("leading", "trailing")) {
                val button = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
                assertTrue("Editor overlaps $tag at $step",
                    field.right <= button.left || field.left >= button.right || field.bottom <= button.top)
            }
        }
    }

    @Test fun narrowRtlComposerStacksEvenWithKeyboardClosed() {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Box(Modifier.width(220.dp)) {
                    ComposerLayout({ 0f }) {
                        Box(Modifier.size(48.dp).testTag("leading"))
                        Box(Modifier.height(48.dp).testTag("editor"))
                        Box(Modifier.size(144.dp, 48.dp).testTag("trailing"))
                    }
                }
            }
        }
        val field = compose.onNodeWithTag("editor").fetchSemanticsNode().boundsInRoot
        val start = compose.onNodeWithTag("leading").fetchSemanticsNode().boundsInRoot
        val end = compose.onNodeWithTag("trailing").fetchSemanticsNode().boundsInRoot
        assertTrue(field.bottom <= start.top && field.bottom <= end.top)
        assertTrue(start.left >= end.right && field.width > end.width)
    }

    @Test fun layoutSwitchHasOneLabeledActionAcrossTheRow() {
        compose.setContent {
            var checked by remember { mutableStateOf(false) }
            MaterialTheme {
                Box(Modifier.width(220.dp)) {
                    LayoutSwitch("Show labels when they fit", checked, Modifier.testTag("dock-labels")) {
                        checked = it
                    }
                }
            }
        }
        compose.onAllNodes(isToggleable(), useUnmergedTree = true).assertCountEquals(1)
        val row = compose.onNodeWithTag("dock-labels")
        row.assertContentDescriptionEquals("Show labels when they fit")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assertHeightIsAtLeast(48.dp).assertIsOff()
        row.performTouchInput { click(centerLeft + androidx.compose.ui.geometry.Offset(8f, 0f)) }
        row.assertIsOn()
    }
}
