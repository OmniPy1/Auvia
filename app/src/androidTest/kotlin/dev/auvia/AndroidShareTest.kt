package dev.auvia

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AndroidShareTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun sharedTextIsReviewedAndNeverSentAutomatically() {
        val vm = ui.runOnIdle { ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded && vm.foreground }
        val saved = ui.runOnIdle { vm.state }
        val initial = ui.runOnIdle { vm.chat }
        try {
            ui.runOnIdle {
                vm.androidShare = decodeAndroidShare(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "Synthetic share fixture"))
            }
            ui.onNodeWithText("Review shared text").assertExists()
            ui.runOnIdle {
                assertEquals(initial.draft, vm.draft)
                assertEquals(initial.turns, vm.chat.turns)
                assertFalse(vm.busy)
            }
            ui.onNodeWithText("Add to draft").performClick()
            ui.runOnIdle {
                assertEquals(listOf(initial.draft, "Synthetic share fixture").filter(String::isNotBlank).joinToString("\n\n"), vm.draft)
                assertEquals(initial.turns, vm.chat.turns)
                assertFalse(vm.busy)
                assertNull(vm.androidShare)
            }
        } finally {
            ui.runOnIdle { vm.androidShare = null; vm.update(saved) }
            ui.waitUntil(60000) { vm.storage != "Saving locally…" }
            ui.runOnIdle { assertEquals("", vm.storage) }
        }
    }

    @Test fun parserRejectsMultipleItemsUnsupportedTypesAndUnsafeText() {
        val multi = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "one")
        multi.clipData = ClipData.newPlainText("first", "one").apply { addItem(ClipData.Item("two")) }
        assertNull(decodeAndroidShare(multi))
        assertNull(decodeAndroidShare(Intent(Intent.ACTION_SEND_MULTIPLE).setType("text/plain")))
        assertNull(decodeAndroidShare(Intent(Intent.ACTION_SEND).setType("application/octet-stream")))
        assertNull(decodeAndroidShare(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "bad\u0000text")))
        assertNull(decodeAndroidShare(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "x".repeat(12001))))
    }

    @Test fun imageShareRequiresSingleContentUriAndReadGrant() {
        val uri = Uri.parse("content://example.provider/test.png")
        val intent = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
        assertNull(decodeAndroidShare(intent))
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertEquals(AndroidShare.Image(uri), decodeAndroidShare(intent))
        intent.clipData = ClipData.newRawUri("different", Uri.parse("content://example.provider/other.png"))
        assertNull(decodeAndroidShare(intent))
        assertNull(decodeAndroidShare(Intent(Intent.ACTION_SEND).setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, Uri.parse("file:///data/local/tmp/test.png"))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)))
    }
}
