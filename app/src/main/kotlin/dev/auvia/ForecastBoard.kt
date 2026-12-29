package dev.auvia

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import java.util.concurrent.TimeUnit
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun forecastBrief(answer: String): String =
    answer.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.take(2).joinToString(" · ").take(180)

internal data class SavedForecast(val line: String, val label: String, val lat: Double?, val lon: Double?, val updated: Long = 0L)

internal object ForecastBoard {
    private const val PREFS = "auvia.widget"
    private const val WORK = "auvia.forecast.v2"
    private const val OLD_WORK = "auvia.forecast.v1"

    fun read(context: Context): SavedForecast {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return SavedForecast(
            prefs.getString("line", "").orEmpty().take(180),
            prefs.getString("label", "").orEmpty().take(80),
            prefs.getString("lat", null)?.toDoubleOrNull(),
            prefs.getString("lon", null)?.toDoubleOrNull(),
            prefs.getLong("updated", 0L)
        )
    }

    @Synchronized fun remember(context: Context, place: WeatherPlace, answer: String) {
        val previous = read(context)
        if (previous.lat != place.lat || previous.lon != place.lon) stop(context)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("updated", System.currentTimeMillis())
            .putString("line", forecastBrief(answer))
            .putString("label", place.label.take(80))
            .putString("lat", place.lat.toString())
            .putString("lon", place.lon.toString())
            .commit()
        ShortcutWidget.refreshAll(context)
    }

    fun authorized(context: Context, saved: SavedForecast = read(context)): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return saved.lat != null && saved.lon != null && saved.lat in -90.0..90.0 && saved.lon in -180.0..180.0 &&
            saved.lat.toString() == prefs.getString("approvedLat", null) &&
            saved.lon.toString() == prefs.getString("approvedLon", null)
    }

    @Synchronized fun enable(context: Context, saved: SavedForecast): Boolean {
        if (networkPolicy.offline || saved.lat == null || saved.lon == null || !saved.lat.isFinite() || !saved.lon.isFinite() ||
            saved.lat !in -90.0..90.0 || saved.lon !in -180.0..180.0 || read(context) != saved) return false
        if (!context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("approvedLat", saved.lat.toString()).putString("approvedLon", saved.lon.toString()).commit()) return false
        val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true).build()
        val request = PeriodicWorkRequestBuilder<ForecastWorker>(6, TimeUnit.HOURS)
            .setInitialDelay(6, TimeUnit.HOURS).setConstraints(constraints).build()
        return runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
            true
        }.getOrElse {
            stop(context)
            false
        }
    }

    @Synchronized fun stop(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove("approvedLat").remove("approvedLon").commit()
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    fun retireLegacy(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(OLD_WORK)
    }

    // Keep the saved city fixed; a newer manual lookup or revocation wins.
    @Synchronized fun storeScheduled(context: Context, before: SavedForecast, answer: String) {
        if (networkPolicy.offline || !authorized(context, before) || read(context) != before) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("line", forecastBrief(answer)).putLong("updated", System.currentTimeMillis()).commit()
        ShortcutWidget.refreshAll(context)
    }
}

class ForecastWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val saved = ForecastBoard.read(applicationContext)
        if (networkPolicy.offline || !ForecastBoard.authorized(applicationContext, saved)) return Result.success()
        val place = WeatherPlace(saved.label, saved.lat ?: return Result.success(), saved.lon ?: return Result.success())
        val answer = try {
            Weather.forecast(place, 0)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return Result.success() // Leave the last forecast timestamp visible; try next scheduled interval.
        }
        ForecastBoard.storeScheduled(applicationContext, saved, answer)
        return Result.success()
    }
}

@Composable
internal fun ForecastCard(openChat: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var saved by remember { mutableStateOf(ForecastBoard.read(context)) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var scheduled by remember { mutableStateOf(ForecastBoard.authorized(context)) }
    var confirmSchedule by remember { mutableStateOf(false) }
    if (confirmSchedule) ActionSheet(onDismissRequest = { confirmSchedule = false },
        title = { Text("Refresh this city automatically?") },
        text = { Text("Every six hours Auvia may send the saved coordinates for " + saved.label +
            " to Open-Meteo. No chat or files are sent. Timing is controlled by Android and strict offline mode pauses requests.") },
        confirmButton = { Button(onClick = {
            scheduled = runCatching { ForecastBoard.enable(context, saved) }.getOrDefault(false)
            note = if (scheduled) "Automatic refresh enabled." else "Could not schedule this city."
            confirmSchedule = false
        }) { Text("Enable") } },
        dismissButton = { TextButton(onClick = { confirmSchedule = false }) { Text("Cancel") } })
    val scope = rememberCoroutineScope()
    AuviaPanel {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Home screen forecast", style = MaterialTheme.typography.titleMedium)
            if (saved.label.isBlank() || saved.lat == null || saved.lon == null) {
                Text("Ask for the weather in chat and confirm the city. That forecast can stay on the widget. Nothing is sent until you confirm.")
                Button(onClick = openChat) { Text("Ask in chat") }
            } else {
                Text(saved.label, color = MaterialTheme.colorScheme.primary)
                Text(saved.line.ifBlank { "No forecast line yet." })
                Text(if (saved.updated > 0) "Updated " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(saved.updated))
                    else "Update time unavailable.", style = MaterialTheme.typography.bodySmall)
                Text("Refresh once to send the saved coordinates to Open-Meteo.")
                Button(enabled = !busy && !networkPolicy.offline, onClick = {
                    if (networkPolicy.offline) { note = OFFLINE_NOTICE; return@Button }
                    val place = WeatherPlace(saved.label, saved.lat!!, saved.lon!!)
                    busy = true
                    note = ""
                    scope.launch {
                        val answer = withContext(Dispatchers.IO) {
                            runCatching { Weather.forecast(place, 0) }.getOrNull()
                        }
                        if (answer == null) note = "Couldn’t refresh this forecast. The saved city was kept."
                        else {
                            ForecastBoard.remember(context, place, answer)
                            saved = ForecastBoard.read(context)
                            note = "Widget updated from the confirmed city."
                        }
                        busy = false
                    }
                }) { Text(if (busy) "Refreshing" else "Refresh forecast") }
                TextButton(enabled = scheduled || !networkPolicy.offline, onClick = {
                    if (scheduled) {
                        ForecastBoard.stop(context)
                        scheduled = false
                        note = "Automatic refresh stopped."
                    } else confirmSchedule = true
                }) { Text(if (scheduled) "Stop automatic refresh" else "Refresh every six hours") }
                if (scheduled) Text("Scheduled for this city only. Android may delay refreshes.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = openChat) { Text("Use a different city") }
                TextButton(enabled = !busy, onClick = {
                    ForecastBoard.stop(context)
                    scheduled = false
                    context.getSharedPreferences("auvia.widget", Context.MODE_PRIVATE).edit()
                        .remove("line").remove("lat").remove("lon").remove("label").remove("updated").apply()
                    saved = ForecastBoard.read(context)
                    scope.launch(Dispatchers.IO) { ShortcutWidget.refreshAll(context) }
                    note = "Saved widget forecast cleared."
                }) { Text("Clear saved forecast") }
            }
            if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}
