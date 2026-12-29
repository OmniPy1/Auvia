package dev.auvia

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.CalendarContract.Events
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
    MAP, EVENT, SMS, EMAIL, TIMERS, ALARM
}

// Only the fields in the review are eligible for transfer. There is no recipient,
// account, attachment or chat reference in this type.
internal fun alarmProblem(heading: String, body: String): String? {
    val parts = heading.split(':')
    val hour = parts.getOrNull(0)?.toIntOrNull()
    val minute = parts.getOrNull(1)?.toIntOrNull()
    return when {
        parts.size != 2 || hour !in 0..23 || minute !in 0..59 -> "Use an hour from 0 to 23 and a minute from 0 to 59."
        body.length > 80 || body.any { it.isISOControl() } -> "Keep the label to one line of 80 characters."
        else -> null
    }
}

internal fun alarmDraft(hour: Int, minute: Int, label: String) =
    PhoneDraft(PhoneAction.ALARM, label, "%02d:%02d".format(hour, minute))

internal fun alarmFields(heading: String, body: String): AlarmFields {
    val parts = heading.split(':')
    return AlarmFields(parts[0].toInt(), parts[1].toInt(), body)
}

internal data class AlarmFields(val hour: Int, val minute: Int, val label: String, val skipUi: Boolean = true)

internal data class PhoneDraft(val action: PhoneAction, val body: String, val heading: String = "", val beginMillis: Long = 0L) {
    val problem: String? get() = when {
        action == PhoneAction.TIMERS -> null
        action == PhoneAction.ALARM -> alarmProblem(heading, body)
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
                if (beginMillis > 0) {
                    putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginMillis)
                    putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, beginMillis + 3_600_000)
                }
            }
            PhoneAction.SMS -> Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).putExtra("sms_body", body)
            PhoneAction.EMAIL -> Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
                putExtra(Intent.EXTRA_TEXT, body)
                if (heading.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, heading)
            }
            PhoneAction.TIMERS -> Intent(AlarmClock.ACTION_SHOW_TIMERS)
            PhoneAction.ALARM -> {
                val fields = alarmFields(heading, body)
                Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, fields.hour)
                    putExtra(AlarmClock.EXTRA_MINUTES, fields.minute)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, fields.skipUi)
                    if (fields.label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, fields.label)
                }
            }
        }
    }
}

internal fun saveDeviceEvent(context: Context, draft: PhoneDraft): String? {
    if (networkPolicy.offline) return OFFLINE_NOTICE // Calendar providers may sync remotely.
    if (draft.action != PhoneAction.EVENT || draft.problem != null || draft.beginMillis <= 0) return "Add a time before saving."
    if (context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
        return "Calendar access was not allowed."
    }
    return runCatching {
        val resolver = context.contentResolver
        val calendarId = resolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID),
            CalendarContract.Calendars.VISIBLE + "=1",
            null,
            CalendarContract.Calendars._ID + " ASC"
        )?.use { if (it.moveToFirst()) it.getLong(0) else -1L } ?: -1L
        if (calendarId < 0) return "No visible calendar on this phone."
        val values = ContentValues().apply {
            put(Events.CALENDAR_ID, calendarId)
            put(Events.TITLE, draft.heading)
            if (draft.body.isNotBlank()) put(Events.DESCRIPTION, draft.body)
            put(Events.DTSTART, draft.beginMillis)
            put(Events.DTEND, draft.beginMillis + 3_600_000L)
            put(Events.EVENT_TIMEZONE, java.util.TimeZone.getDefault().id)
        }
        resolver.insert(Events.CONTENT_URI, values) ?: return "The calendar did not save the event."
        null
    }.getOrElse { "The calendar did not save the event." }
}

internal fun phoneCommand(text: String): PhoneDraft? {
    if (text.length !in 1..400 || text.any { it == '\n' || it == '\r' }) return null
    val input = withoutLead(text)
    if (input.contains("://") || input.contains("http", ignoreCase = true)) return null
    val alarm = Regex(
        """(?i)^(?:please\s+)?(?:set|create|add)\s+(?:an?\s+)?alarm\s+(?:for\s+)?(\d{1,2})(?::(\d{2}))?\s*(a\.?m\.?|p\.?m\.?)?(?:\s+(?:called|named|labeled|labelled)\s+(.{1,80}))?$"""
    ).find(input)
    if (alarm != null) {
        val hour = alarm.groupValues[1].toIntOrNull() ?: return null
        val minute = alarm.groupValues[2].toIntOrNull() ?: 0
        val clock = alarmHour(hour, alarm.groupValues[3]) ?: return null
        if (minute !in 0..59) return null
        val label = alarm.groupValues[4].trim()
        if (label.length > 80 || label.any { it.isISOControl() }) return null
        return alarmDraft(clock, minute, label)
    }
    val calendar = Regex(
        """(?i)^(?:please\s+)?(?:add|put|create|schedule)\s+(?:this\s+)?(?:on|to|in)\s+(?:my\s+|the\s+)?calendar(?:\s+event)?\s*[:\-]?\s*(.*)$"""
    ).find(input)
    if (calendar != null) {
        val rest = calendar.groupValues[1].trim()
        val leading = Regex("""(?i)^tomorrow\s+at\s+(\d{1,2})(?::(\d{2}))?\s*(a\.?m\.?|p\.?m\.?)?(?:\s+(.{1,80}))?$""").find(rest)
        val trailing = Regex("""(?i)^(.{1,160}?)\s+at\s+(\d{1,2})(?::(\d{2}))?\s*(a\.?m\.?|p\.?m\.?)?\s+tomorrow$""").find(rest)
        val timed = Regex("""(?i)^(.{1,160}?)\s+(tomorrow\s+)?at\s+(\d{1,2})(?::(\d{2}))?\s*(a\.?m\.?|p\.?m\.?)?$""").find(rest)
        val event = when {
            leading != null -> calendarEvent(leading.groupValues[4].ifBlank { "Event" }, true, leading.groupValues[1], leading.groupValues[2], leading.groupValues[3])
            trailing != null -> calendarEvent(trailing.groupValues[1], true, trailing.groupValues[2], trailing.groupValues[3], trailing.groupValues[4])
            timed != null -> calendarEvent(timed.groupValues[1], timed.groupValues[2].isNotBlank(), timed.groupValues[3], timed.groupValues[4], timed.groupValues[5])
            else -> null
        }
        return event ?: PhoneDraft(PhoneAction.EVENT, "", rest.take(200))
    }
    val texting = Regex(
        """(?i)^(?:please\s+)?(?:text\s+(?:this|that)|send\s+(?:a\s+)?text(?:\s+(?:this|that))?)\s*:\s*(.+)$"""
    ).find(input) ?: return null
    val message = texting.groupValues[1].trim()
    if (message.isEmpty() || message.length > 1000 || message.any { it.isISOControl() }) return null
    return PhoneDraft(PhoneAction.SMS, message)
}

private fun calendarEvent(title: String, tomorrow: Boolean, hourText: String, minuteText: String, meridian: String): PhoneDraft? {
    var name = title.trim()
    var nextDay = tomorrow
    if (!nextDay && name.equals("tomorrow", true)) {
        nextDay = true
        name = "Event"
    }
    val hour = alarmHour(hourText.toIntOrNull() ?: return null, meridian) ?: return null
    val minute = minuteText.toIntOrNull() ?: 0
    if (minute !in 0..59 || name.isBlank() || name.length > 200) return null
    val now = java.time.ZonedDateTime.now()
    val base = if (nextDay) now.plusDays(1) else now
    var whenAt = base.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
    if (!whenAt.isAfter(now)) whenAt = whenAt.plusDays(1)
    return PhoneDraft(PhoneAction.EVENT, "", name, whenAt.toInstant().toEpochMilli())
}

private fun alarmHour(hour: Int, meridian: String): Int? {
    val mark = meridian.lowercase().replace(".", "").trim()
    if (mark.isEmpty()) return hour.takeIf { it in 0..23 }
    if (hour !in 1..12) return null
    return when (mark) {
        "am" -> if (hour == 12) 0 else hour
        "pm" -> if (hour == 12) 12 else hour + 12
        else -> null
    }
}

internal fun PhoneAction.preview(draft: String): PhoneDraft {
    if (this == PhoneAction.TIMERS) return PhoneDraft(this, "")
    if (this == PhoneAction.ALARM) return alarmDraft(7, 30, "")
    if (this == PhoneAction.EVENT) {
        val first = draft.lineSequence().first()
        if (first.isNotBlank() && first.length <= 200 && first.none { it.isISOControl() }) {
            return PhoneDraft(this, draft.removePrefix(first).removePrefix("\r").removePrefix("\n"), first)
        }
    }
    return PhoneDraft(this, draft)
}

@Composable
internal fun PhoneActions(vm: AuviaModel, start: PhoneDraft? = null, close: () -> Unit) {
    val context = LocalContext.current
    val thread = vm.chat.id
    val source = vm.draft
    var review by remember(thread, source, start) { mutableStateOf(start) }
    var error by remember { mutableStateOf("") }
    val calendarPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val current = review
        if (granted[Manifest.permission.READ_CALENDAR] == true && granted[Manifest.permission.WRITE_CALENDAR] == true && current != null) {
            val problem = saveDeviceEvent(context, current)
            if (problem == null) {
                vm.notice = "Saved on a calendar on this phone."
                close()
            } else error = problem
        } else error = "Calendar access was not allowed. You can still open the calendar app."
    }
    val fields = review
    if (fields == null) {
        AuviaSheet(close) {
            SheetHeader(close) { Text("Phone actions") }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Alarms and timers open the clock app. Messages, mail, maps and events review a copy before another app opens. Your chat draft stays here.",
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
                    PhoneAction.EVENT -> "Choose the date, time and calendar in the calendar app before saving. Or save one hour on a calendar already on this phone. That does not sign in to Google."
                    PhoneAction.SMS -> "Choose a recipient and send in your messaging app."
                    PhoneAction.EMAIL -> "Choose recipients and send in your email app."
                    PhoneAction.TIMERS -> "Set the duration and start the timer in your clock app. No draft text is shared."
                    PhoneAction.ALARM -> "The clock app saves this alarm. If it still shows a confirmation, save it there. The chat draft is not shared."
                })
                if (action == PhoneAction.ALARM) {
                    val hour = fields.heading.substringBefore(':').toIntOrNull() ?: 7
                    val minute = fields.heading.substringAfter(':').toIntOrNull() ?: 30
                    OutlinedTextField(hour.toString(), { raw ->
                        raw.filter(Char::isDigit).take(2).toIntOrNull()?.let { next ->
                            review = alarmDraft(next.coerceIn(0, 23), minute, fields.body)
                            error = ""
                        }
                    }, Modifier.fillMaxWidth(), singleLine = true, shape = fieldShape(), label = { Text("Hour, 0–23") })
                    OutlinedTextField(minute.toString(), { raw ->
                        raw.filter(Char::isDigit).take(2).toIntOrNull()?.let { next ->
                            review = alarmDraft(hour, next.coerceIn(0, 59), fields.body)
                            error = ""
                        }
                    }, Modifier.fillMaxWidth(), singleLine = true, shape = fieldShape(), label = { Text("Minute, 0–59") })
                    OutlinedTextField(fields.body, { review = alarmDraft(hour, minute, it.take(80)); error = "" },
                        Modifier.fillMaxWidth(), singleLine = true, shape = fieldShape(), label = { Text("Label (optional)") })
                }
                if (action == PhoneAction.EVENT || action == PhoneAction.EMAIL) {
                    OutlinedTextField(fields.heading, { review = fields.copy(heading = it); error = "" },
                        Modifier.fillMaxWidth(), singleLine = true, shape = fieldShape(),
                        label = { Text(if (action == PhoneAction.EVENT) "Event title" else "Subject (optional)") })
                }
                if (action != PhoneAction.TIMERS && action != PhoneAction.ALARM) {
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
                if (action == PhoneAction.EVENT) {
                    Text(if (fields.beginMillis > 0) "Save writes one event on a calendar already on this phone. It does not sign in to Google."
                        else "This phrase has no time, so nothing is invented. Open the calendar app to pick the time.")
                    Button(enabled = fields.beginMillis > 0 && problem == null && vm.foreground && !vm.voice.running, onClick = {
                        val current = review ?: return@Button
                        if (context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
                            context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) {
                            val failed = saveDeviceEvent(context, current)
                            if (failed == null) {
                                vm.notice = "Saved on a calendar on this phone."
                                close()
                            } else error = failed
                        } else calendarPermission.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                    }) { Text("Save on this phone") }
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
                    if (fields.action in setOf(PhoneAction.MAP, PhoneAction.SMS, PhoneAction.EMAIL, PhoneAction.EVENT)) networkPolicy.requireOnline()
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
                    PhoneAction.ALARM -> "Set alarm"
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
    PhoneAction.ALARM -> "Set an alarm"
}

private val PhoneAction.icon: ImageVector get() = when (this) {
    PhoneAction.MAP -> Icons.Rounded.Place
    PhoneAction.EVENT -> Icons.Rounded.Event
    PhoneAction.SMS -> Icons.Rounded.Sms
    PhoneAction.EMAIL -> Icons.Rounded.Email
    PhoneAction.TIMERS -> Icons.Rounded.Timer
    PhoneAction.ALARM -> Icons.Rounded.Alarm
}
