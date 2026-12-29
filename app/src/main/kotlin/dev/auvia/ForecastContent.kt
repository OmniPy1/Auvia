package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Forecast data from the validated local weather record, never another network request. */
@Composable
internal fun ForecastContent(weather: WeatherPresentation) {
    var expanded by rememberSaveable(weather.title, weather.detail) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    if (weather.forecast.size <= 1) {
        ResponseText(weather.body)
        return
    }
    val visible = if (expanded) weather.forecast else weather.forecast.take(4)
    visible.forEachIndexed { index, day ->
        if (index > 0) HorizontalDivider(color = colors.outlineVariant.copy(alpha = .6f))
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(day.date, style = MaterialTheme.typography.labelLarge)
            Text(day.condition, style = MaterialTheme.typography.bodyMedium)
            Text("High ${day.high}°F  ·  Low ${day.low}°F", style = MaterialTheme.typography.titleMedium)
            Text(day.precipitation?.let { "Up to $it% chance of precipitation" }
                ?: "Precipitation chance unavailable", style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
        }
    }
    if (weather.forecast.size > 4) {
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Show fewer days" else "Show all ${weather.forecast.size} days")
        }
    }
}
