package dev.auvia

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.io.File
import java.time.ZonedDateTime

internal data class ReminderDraft(val at: Long, val text: String)

internal fun reminderDraft(text: String, now: ZonedDateTime = ZonedDateTime.now()): ReminderDraft? {
    if (text.length !in 1..220 || text.any { it == '\n' || it == '\r' || it == '\t' }) return null
    val input = withoutLead(text)
    if (input.contains("://") || input.contains("http", true)) return null
    val later = Regex("""(?i)^(?:please\s+)?check on this later$""").matches(input)
    if (later) return ReminderDraft(now.plusHours(2).toInstant().toEpochMilli(), "Check on what you were doing")
    val wait = Regex("""(?i)^(?:please\s+)?remind me in\s+(\d{1,3})\s+(minute|minutes|hour|hours)\s+(?:to\s+)?(.{1,140})$""").find(input)
    if (wait != null) {
        val count = wait.groupValues[1].toIntOrNull() ?: return null
        val hours = wait.groupValues[2].startsWith("hour", true)
        if (hours && count !in 1..48) return null
        if (!hours && count !in 1..1440) return null
        val note = cleanReminder(wait.groupValues[3]) ?: return null
        val whenAt = if (hours) now.plusHours(count.toLong()) else now.plusMinutes(count.toLong())
        return ReminderDraft(whenAt.toInstant().toEpochMilli(), note)
    }
    val clock = Regex("""(?i)^(?:please\s+)?remind me(\s+tomorrow)?\s+at\s+(\d{1,2})(?::(\d{2}))?\s*(a\.?m\.?|p\.?m\.?)?\s+(?:to\s+)?(.{1,140})$""").find(input)
        ?: return null
    val tomorrow = clock.groupValues[1].isNotBlank()
    val hour = clockHour(clock.groupValues[2].toInt(), clock.groupValues[4]) ?: return null
    val minute = clock.groupValues[3].toIntOrNull() ?: 0
    if (minute !in 0..59) return null
    val note = cleanReminder(clock.groupValues[5]) ?: return null
    val base = if (tomorrow) now.plusDays(1) else now
    var whenAt = base.withHour(hour).withMinute(minute).withSecond(0).withNano(0)
    if (!whenAt.isAfter(now)) whenAt = whenAt.plusDays(1)
    return ReminderDraft(whenAt.toInstant().toEpochMilli(), note)
}

private fun cleanReminder(raw: String): String? {
    val text = raw.trim().trimEnd('.', '!', '?')
    if (text.length !in 1..140 || text.any { it.isISOControl() }) return null
    return text
}

private fun clockHour(hour: Int, meridian: String): Int? {
    val mark = meridian.lowercase().replace(".", "").trim()
    if (mark.isEmpty()) return hour.takeIf { it in 0..23 }
    if (hour !in 1..12) return null
    return when (mark) {
        "am" -> if (hour == 12) 0 else hour
        "pm" -> if (hour == 12) 12 else hour + 12
        else -> null
    }
}

private const val REMINDER_FILE = "auvia-reminders.txt"
private const val BRIEF_FILE = "auvia-brief.txt"

internal fun scheduleReminder(context: Context, draft: ReminderDraft) {
    val id = (draft.at xor draft.text.hashCode().toLong()).toInt()
    val intent = Intent(context, ReminderReceiver::class.java)
        .putExtra("text", draft.text).putExtra("id", id)
    val pending = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    arm(context, draft.at, pending)
    val file = File(context.filesDir, REMINDER_FILE)
    val kept = file.takeIf { it.exists() }?.readLines().orEmpty().filter { line ->
        line.substringBefore('\t').toLongOrNull()?.let { it > System.currentTimeMillis() } == true
    }
    val next = (kept + (draft.at.toString() + "\t" + id + "\t" + draft.text)).takeLast(20)
    file.writeText(next.joinToString("\n"))
    runCatching { refreshBriefReminder(context) }
    runCatching { ShortcutWidget.refreshAll(context) }
}

internal fun nextReminderLine(context: Context): String {
    val now = System.currentTimeMillis()
    val next = File(context.filesDir, REMINDER_FILE).takeIf { it.exists() }?.readLines().orEmpty()
        .mapNotNull { line ->
            val parts = line.split('\t', limit = 3)
            val at = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            val text = parts.getOrNull(2).orEmpty()
            if (at > now && text.isNotBlank()) at to text else null
        }.minByOrNull { it.first } ?: return ""
    return "Next reminder · " + next.second
}

internal data class SavedReminder(val at: Long, val id: Int, val text: String)

internal fun savedReminders(context: Context): List<SavedReminder> {
    val now = System.currentTimeMillis()
    return File(context.filesDir, REMINDER_FILE).takeIf { it.exists() }?.readLines().orEmpty().mapNotNull { line ->
        val parts = line.split('\t', limit = 3)
        val at = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        val id = parts.getOrNull(1)?.toIntOrNull() ?: return@mapNotNull null
        val text = parts.getOrNull(2).orEmpty()
        if (at > now && text.isNotBlank()) SavedReminder(at, id, text) else null
    }.sortedBy { it.at }
}

internal fun cancelReminder(context: Context, id: Int) {
    val intent = Intent(context, ReminderReceiver::class.java)
    val pending = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    context.getSystemService(AlarmManager::class.java)?.cancel(pending)
    pending.cancel()
    val file = File(context.filesDir, REMINDER_FILE)
    if (file.exists()) {
        val kept = file.readLines().filterNot { it.split('\t').getOrNull(1)?.toIntOrNull() == id }
        file.writeText(kept.joinToString("\n"))
    }
    runCatching { refreshBriefReminder(context) }
    runCatching { ShortcutWidget.refreshAll(context) }
}

internal fun writtenBrief(day: String, hour: Int, lines: List<String>): String {
    val whenText = if (hour in 0..23) "Morning brief at $hour:00." else "The morning notification is off."
    val body = lines.map { it.trim() }.filter { it.isNotEmpty() }.take(6)
    return (listOf(day.trim(), whenText) + body).filter { it.isNotEmpty() }.joinToString("\n")
        .ifBlank { "Nothing is pinned yet. Pin a fact or confirm a forecast to fill the brief." }
}

internal fun writeBrief(context: Context, state: Workspace) {
    val forecast = ForecastBoard.read(context).line
    val pins = state.facts.filter { it.enabled && it.pinned }.map { it.text }
    val shared = if (pins.isNotEmpty()) emptyList() else state.facts.filter { it.enabled && it.persona.isBlank() }.map { it.text }
    val lines = (pins + shared + listOf(forecast, nextReminderLine(context))).filter { it.isNotBlank() }.take(6)
    val file = File(context.filesDir, BRIEF_FILE)
    val (oldHour, oldAt) = briefHeader(file.takeIf { it.exists() }?.readLines()?.firstOrNull())
    val hour = state.morningHour
    if (hour !in 0..23) {
        armMorning(context, -1)
        file.writeText("-1\n" + lines.joinToString("\n"))
        return
    }
    val now = System.currentTimeMillis()
    val pending = hour == oldHour && oldAt > now - BRIEF_GRACE
    val at = if (pending) oldAt else nextMorningMillis(hour)
    if (!pending && at > now) armMorningAt(context, at)
    file.writeText(hour.toString() + "\t" + at + "\n" + lines.joinToString("\n"))
}

private fun refreshBriefReminder(context: Context) {
    val file = File(context.filesDir, BRIEF_FILE)
    if (!file.exists()) return
    val lines = file.readLines()
    if (lines.isEmpty()) return
    val body = lines.drop(1).filterNot { it.startsWith("Next reminder") }
    val next = (body + listOf(nextReminderLine(context))).filter { it.isNotBlank() }.take(6)
    file.writeText(lines.first() + "\n" + next.joinToString("\n"))
}

internal fun armMorning(context: Context, hour: Int) {
    if (hour !in 0..23) {
        val pending = morningPending(context)
        context.getSystemService(AlarmManager::class.java)?.cancel(pending)
        return
    }
    armMorningAt(context, nextMorningMillis(hour))
}

private fun armMorningAt(context: Context, at: Long) {
    arm(context, at, morningPending(context))
}

private fun morningPending(context: Context): PendingIntent {
    val intent = Intent(context, MorningReceiver::class.java)
    return PendingIntent.getBroadcast(context, 42, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}

private fun nextMorningMillis(hour: Int, now: ZonedDateTime = ZonedDateTime.now()): Long {
    var whenAt = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)
    if (!whenAt.isAfter(now)) whenAt = whenAt.plusDays(1)
    return whenAt.toInstant().toEpochMilli()
}

private fun briefHeader(line: String?): Pair<Int, Long> {
    if (line.isNullOrBlank()) return -1 to 0L
    val hour = line.substringBefore('\t').toIntOrNull() ?: return -1 to 0L
    val at = line.substringAfter('\t', "").toLongOrNull() ?: 0L
    return hour to at
}

private const val BRIEF_GRACE = 90L * 60L * 1000L

internal fun restoreAlarms(context: Context, resetMorning: Boolean = false) {
    if (resetMorning) {
        val file = File(context.filesDir, BRIEF_FILE)
        val lines = file.takeIf { it.exists() }?.readLines().orEmpty()
        val (hour, oldAt) = briefHeader(lines.firstOrNull())
        if (hour in 0..23) {
            val now = System.currentTimeMillis()
            val at = when {
                oldAt > now -> oldAt
                oldAt > now - BRIEF_GRACE -> now + 1500
                else -> nextMorningMillis(hour)
            }
            armMorningAt(context, at)
            file.writeText(hour.toString() + "\t" + at + "\n" + lines.drop(1).joinToString("\n"))
        } else armMorning(context, -1)
    }
    val now = System.currentTimeMillis()
    File(context.filesDir, REMINDER_FILE).takeIf { it.exists() }?.readLines().orEmpty().forEach { line ->
        val parts = line.split('\t', limit = 3)
        val at = parts.getOrNull(0)?.toLongOrNull() ?: return@forEach
        val id = parts.getOrNull(1)?.toIntOrNull() ?: return@forEach
        val text = parts.getOrNull(2).orEmpty()
        if (at > now && text.isNotBlank()) {
            val intent = Intent(context, ReminderReceiver::class.java).putExtra("text", text).putExtra("id", id)
            val pending = PendingIntent.getBroadcast(context, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            arm(context, at, pending)
        }
    }
}

private fun arm(context: Context, at: Long, pending: PendingIntent) {
    val alarm = context.getSystemService(AlarmManager::class.java) ?: return
    if (Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()) {
        try {
            alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            return
        } catch (_: SecurityException) {
            // The user can revoke exact alarms between checking and scheduling.
        }
    }
    alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
}

private fun notify(context: Context, id: Int, title: String, text: String): Boolean {
    if (Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
        return false
    }
    return runCatching {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        val channel = "auvia.reminders"
        manager.createNotificationChannel(NotificationChannel(channel, "Auvia reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, id, Intent(context, MainActivity::class.java)
            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notice = Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(text.lineSequence().first().take(140))
            .setStyle(Notification.BigTextStyle().bigText(text.take(600)))
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        manager.notify(id, notice)
        true
    }.getOrDefault(false)
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = intent.getStringExtra("text").orEmpty().ifBlank { return }
        val id = intent.getIntExtra("id", 715)
        notify(context, id, "Auvia reminder", text)
        val file = File(context.filesDir, REMINDER_FILE)
        if (file.exists()) {
            val kept = file.readLines().filterNot { it.split('\t').getOrNull(1)?.toIntOrNull() == id }
            file.writeText(kept.joinToString("\n"))
        }
        runCatching { refreshBriefReminder(context) }
        runCatching { ShortcutWidget.refreshAll(context) }
    }
}

class MorningReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val lines = File(context.filesDir, BRIEF_FILE).takeIf { it.exists() }?.readLines().orEmpty()
        val (hour, _) = briefHeader(lines.firstOrNull())
        if (hour !in 0..23) return
        val body = lines.drop(1).filter { it.isNotBlank() }.joinToString("\n").ifBlank { "Open Auvia for today’s brief." }
        notify(context, 716, "Morning brief", body)
        val file = File(context.filesDir, BRIEF_FILE)
        val (still, _) = briefHeader(file.takeIf { it.exists() }?.readLines()?.firstOrNull())
        if (still !in 0..23) return
        val next = nextMorningMillis(still)
        armMorningAt(context, next)
        val rest = file.readLines().drop(1)
        file.writeText(still.toString() + "\t" + next + "\n" + rest.joinToString("\n"))
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) restoreAlarms(context, resetMorning = true)
    }
}
