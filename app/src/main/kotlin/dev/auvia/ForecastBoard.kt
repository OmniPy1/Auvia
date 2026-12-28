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
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun forecastBrief(answer: String): String =
    answer.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.take(2).joinToString(" · ").take(180)

internal data class SavedForecast(val line: String, val label: String, val lat: Double?, val lon: Double?)

internal object ForecastBoard {
    private const val PREFS = "auvia.widget"
    private const val WORK = "auvia.forecast.v1"

    fun read(context: Context): SavedForecast {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return SavedForecast(
            prefs.getString("line", "").orEmpty().take(180),
            prefs.getString("label", "").orEmpty().take(80),
            prefs.getString("lat", null)?.toDoubleOrNull(),
            prefs.getString("lon", null)?.toDoubleOrNull()
        )
    }

    fun remember(context: Context, place: WeatherPlace, answer: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("line", forecastBrief(answer))
            .putString("label", place.label.take(80))
            .putString("lat", place.lat.toString())
            .putString("lon", place.lon.toString())
            .commit()
        ShortcutWidget.refreshAll(context)
    }

    fun stop(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }
}

class ForecastWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        // Old installations may still have a queued periodic worker. Refresh only the cached display.
        ForecastBoard.stop(applicationContext)
        ShortcutWidget.refreshAll(applicationContext)
        return Result.success()
    }
}

@Composable
internal fun ForecastCard(openChat: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var saved by remember { mutableStateOf(ForecastBoard.read(context)) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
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
                Text("Refresh once to send the saved coordinates to Open-Meteo. There are no background requests.")
                Button(enabled = !busy, onClick = {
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
                TextButton(onClick = openChat) { Text("Use a different city") }
                TextButton(enabled = !busy, onClick = {
                    context.getSharedPreferences("auvia.widget", Context.MODE_PRIVATE).edit()
                        .remove("line").remove("lat").remove("lon").remove("label").apply()
                    saved = ForecastBoard.read(context)
                    scope.launch(Dispatchers.IO) { ShortcutWidget.refreshAll(context) }
                    note = "Saved widget forecast cleared."
                }) { Text("Clear saved forecast") }
            }
            if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall)
        }
    }
}
