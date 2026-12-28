package dev.auvia

import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract.Events
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal enum class PhoneAction {
    MAP, EVENT, SMS, EMAIL, TIMERS
}

// Only the fields in the review are eligible for transfer. There is no recipient,
// account, attachment or chat reference in this type.
internal data class PhoneDraft(val action: PhoneAction, val body: String, val heading: String = "") {
    val problem: String? get() = when {
        action == PhoneAction.TIMERS -> null
        heading.length > 200 || heading.any { it.isISOControl() } -> "Use one line of up to 200 characters."
        action == PhoneAction.EVENT && heading.isBlank() -> "Enter an event title."
        action != PhoneAction.EVENT && body.isBlank() -> "Enter some text first."
        body.length > 12000 || '\u0000' in body -> "Use up to 12,000 characters of plain text."
        action == PhoneAction.MAP && body.length > 500 -> "Shorten the search to 500 characters."
        else -> null
    }

    fun intent(): Intent {
        require(problem == null)
        return when (action) {
            PhoneAction.MAP -> Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(body)))
            PhoneAction.EVENT -> Intent(Intent.ACTION_INSERT, Events.CONTENT_URI).apply {
                putExtra(Events.TITLE, heading)
                if (body.isNotBlank()) putExtra(Events.DESCRIPTION, body)
            }
            PhoneAction.SMS -> Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", body)
            PhoneAction.EMAIL -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
                putExtra(Intent.EXTRA_TEXT, body)
                if (heading.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, heading)
            }
            PhoneAction.TIMERS -> Intent(AlarmClock.ACTION_SHOW_TIMERS)
        }
    }
}

internal fun PhoneAction.preview(draft: String): PhoneDraft {
    if (this == PhoneAction.TIMERS) return PhoneDraft(this, "")
    if (this == PhoneAction.EVENT) {
        val first = draft.lineSequence().first()
        if (first.isNotBlank() && first.length <= 200 && first.none { it.isISOControl() }) {
            return PhoneDraft(this, draft.removePrefix(first).removePrefix("\r").removePrefix("\n"), first)
        }
    }
    return PhoneDraft(this, draft)
}

@Composable
internal fun PhoneActions(vm: AuviaModel, close: () -> Unit) {
    val context = LocalContext.current
    val thread = vm.chat.id
    val source = vm.draft
    var review by remember(thread, source) { mutableStateOf<PhoneDraft?>(null) }
    var error by remember { mutableStateOf("") }
    val fields = review
    if (fields == null) {
        AuviaSheet(close) {
            SheetHeader(close) { Text("Phone actions") }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Review a copy of your draft before opening another app. Your original stays in chat.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PhoneAction.entries.forEach { action ->
                    SheetAction(action.label, action.icon) { review = action.preview(source) }
                }
            }
        }
        return
    }
    val action = fields.action
    val problem = fields.problem
    ActionSheet(onDismissRequest = close, scrollBody = true, title = { Text(action.label) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(when (action) {
                    PhoneAction.MAP -> "The maps app may send this search to its provider."
                    PhoneAction.EVENT -> "Choose the date, time and calendar in the calendar app before saving."
                    PhoneAction.SMS -> "Choose a recipient and send in your messaging app."
                    PhoneAction.EMAIL -> "Choose recipients and send in your email app."
                    PhoneAction.TIMERS -> "Set the duration and start the timer in your clock app. No draft text is shared."
                })
                if (action == PhoneAction.EVENT || action == PhoneAction.EMAIL) {
                    OutlinedTextField(fields.heading, { review = fields.copy(heading = it); error = "" },
                        Modifier.fillMaxWidth(), singleLine = true, shape = fieldShape(),
                        label = { Text(if (action == PhoneAction.EVENT) "Event title" else "Subject (optional)") })
                }
                if (action != PhoneAction.TIMERS) {
                    OutlinedTextField(fields.body, { review = fields.copy(body = it); error = "" },
                        Modifier.fillMaxWidth().testTag("phone-body"), minLines = 2, maxLines = 6, shape = fieldShape(),
                        label = { Text(when (action) {
                            PhoneAction.MAP -> "Place or address"
                            PhoneAction.EVENT -> "Notes (optional)"
                            else -> "Message"
                        }) })
                    Text("Only these fields go to the other app. It may save or sync them.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (problem != null || error.isNotEmpty()) Text(problem ?: error, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancel") } },
        confirmButton = {
            Button(enabled = problem == null && vm.foreground && !vm.voice.running, onClick = {
                if (review != fields || thread != vm.chat.id || source != vm.draft || !vm.foreground ||
                    vm.busy || vm.importing || vm.voice.running) return@Button
                try {
                    context.startActivity(fields.intent())
                    review = null
                    close()
                } catch (_: Exception) {
                    error = "Couldn’t open a compatible app. Your draft is still in chat."
                }
            }) {
                Text(when (action) {
                    PhoneAction.MAP -> "Open maps"
                    PhoneAction.EVENT -> "Open calendar"
                    PhoneAction.SMS -> "Open messages"
                    PhoneAction.EMAIL -> "Open email"
                    PhoneAction.TIMERS -> "Open timers"
                })
            }
        })
}

private val PhoneAction.label: String get() = when (this) {
    PhoneAction.MAP -> "Search maps"
    PhoneAction.EVENT -> "Draft a calendar event"
    PhoneAction.SMS -> "Draft a text message"
    PhoneAction.EMAIL -> "Draft an email"
    PhoneAction.TIMERS -> "View timers"
}

private val PhoneAction.icon: ImageVector get() = when (this) {
    PhoneAction.MAP -> Icons.Rounded.Place
    PhoneAction.EVENT -> Icons.Rounded.Event
    PhoneAction.SMS -> Icons.Rounded.Sms
    PhoneAction.EMAIL -> Icons.Rounded.Email
    PhoneAction.TIMERS -> Icons.Rounded.Timer
}
