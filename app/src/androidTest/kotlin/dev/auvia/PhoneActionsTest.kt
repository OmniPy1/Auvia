package dev.auvia

import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract.Events
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PhoneIntentTest {
    @Test fun textIsDataAndNeverAnAddressOrExtraRecipient() {
        val text = "test@example.org?bcc=other&body=private#end"
        val email = PhoneAction.EMAIL.preview(text).copy(heading = "Hello").intent()
        assertEquals(Intent.ACTION_SENDTO, email.action)
        assertEquals("mailto:", email.dataString)
        assertEquals(text, email.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("Hello", email.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(setOf(Intent.EXTRA_TEXT, Intent.EXTRA_SUBJECT), email.extras?.keySet())
        val sms = PhoneAction.SMS.preview(text).intent()
        assertEquals(Intent.ACTION_SENDTO, sms.action)
        assertEquals("smsto:", sms.dataString)
        assertEquals(text, sms.getStringExtra("sms_body"))
        assertEquals(setOf("sms_body"), sms.extras?.keySet())
    }

    @Test fun mapEncodesEntireQueryAndTimerNeverGetsIt() {
        val text = "Café & Museum #2?x=7\n+1"
        val geo = PhoneAction.MAP.preview(text).intent()
        assertEquals(Intent.ACTION_VIEW, geo.action)
        assertEquals("geo:0,0?q=" + Uri.encode(text), geo.dataString)
        assertNull(geo.data?.fragment)
        assertNull(geo.extras)
        val clock = PhoneAction.TIMERS.preview(text).intent()
        assertEquals(AlarmClock.ACTION_SHOW_TIMERS, clock.action)
        assertNull(clock.data)
        assertNull(clock.extras)
    }

    @Test fun calendarOpensAnEditorWithoutPickingGuestsOrADate() {
        val event = PhoneAction.EVENT.preview("Meet\nDining hall").intent()
        assertEquals(Intent.ACTION_INSERT, event.action)
        assertEquals(Events.CONTENT_URI, event.data)
        assertEquals("Meet", event.getStringExtra(Events.TITLE))
        assertEquals("Dining hall", event.getStringExtra(Events.DESCRIPTION))
        assertEquals(setOf(Events.TITLE, Events.DESCRIPTION), event.extras?.keySet())
    }
}

class PhoneActionsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun editingThenCancellingDoesNotChangeTheChat() {
        lateinit var vm: AuviaModel
        ui.activityRule.scenario.onActivity { vm = ViewModelProvider(it)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded && vm.foreground }
        ui.runOnIdle { vm.open(privateChat = true); vm.draft = "My original draft" }
        ui.onNodeWithContentDescription("Add or use a tool").performClick()
        ui.onNodeWithText("Tools").performClick()
        ui.onNodeWithText("Phone actions").performScrollTo().performClick()
        ui.onNodeWithText("Draft an email").performScrollTo().performClick()
        val body = ui.onNodeWithTag("phone-body")
        body.assertTextContains("My original draft")
        body.performTextClearance()
        ui.onNodeWithText("Open email").assertIsNotEnabled()
        body.performTextInput("Edited copy")
        ui.onNodeWithText("Open email").assertIsEnabled()
        ui.onNodeWithText("Cancel").performClick()
        ui.runOnIdle {
            assertEquals("My original draft", vm.draft)
            assertTrue(vm.chat.turns.isEmpty())
        }
    }
}
