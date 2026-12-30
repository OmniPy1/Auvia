package dev.auvia

import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ShortcutSecurityTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun unsignedLaunchCannotInsertADraftOrStartInference() {
        val vm = ui.runOnIdle { ViewModelProvider(ui.activity)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded }
        val originalLaunch = ui.runOnIdle { ui.activity.intent }
        try {
            ui.runOnIdle {
                vm.open(privateChat = true)
                vm.draft = ""
                val forged = Intent(ui.activity, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(ShortcutWidget.ACTION, "bubble-ask")
                    .putExtra(ShortcutWidget.PLACE, "CHAT")
                    .putExtra(BubbleService.DRAFT, "unauthorized synthetic text")
                assertNull(ShortcutLaunch.read(ui.activity, forged))
                val signed = ShortcutLaunch.sign(ui.activity, Intent(forged).putExtra(ShortcutWidget.ACTION, "bubble"))
                assertEquals("bubble", ShortcutLaunch.read(ui.activity, signed)?.action)
                signed.putExtra(BubbleService.DRAFT, "altered")
                assertNull(ShortcutLaunch.read(ui.activity, signed))
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(ui.activity, forged)
                assertEquals("", ui.activity.requestedAction)
                assertEquals("", ui.activity.requestedDraft)
                assertSame(originalLaunch, ui.activity.intent)
            }
            ui.waitForIdle()
            ui.runOnIdle {
                assertTrue(vm.temporary)
                assertEquals("", vm.draft)
                assertFalse(vm.busy)
                assertNull(vm.pending)
                val valid = ShortcutLaunch.sign(ui.activity, Intent(ui.activity, MainActivity::class.java)
                    .putExtra(ShortcutWidget.ACTION, "bubble")
                    .putExtra(ShortcutWidget.PLACE, "CHAT")
                    .putExtra(BubbleService.DRAFT, "authorized synthetic text"))
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(ui.activity, valid)
                assertSame(originalLaunch, ui.activity.intent)
            }
            ui.waitUntil(10000) { ui.runOnIdle { vm.draft == "authorized synthetic text" } }
            ui.runOnIdle { assertFalse(vm.busy); assertNull(vm.pending) }
        } finally { ui.runOnIdle { vm.open() } }
    }
}
