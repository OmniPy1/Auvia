package dev.auvia

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
internal fun AnswerWithSources(turn: Turn?, partial: String = "") {
    val context = LocalContext.current
    val weather = remember(turn) {
        turn?.takeIf { it.via.startsWith("Open-Meteo") }?.let { weatherPresentation(it.answer) }
    }
    val links = remember(turn, weather) {
        if (weather != null) listOf("https://open-meteo.com/") else turn?.sourceLinks().orEmpty()
    }
    val evidence = remember(turn) { turn?.researchEvidence().orEmpty() }
    var show by remember(turn) { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val name = if (turn != null && turn.via == "On this phone") imageFileName(turn.answer) else null
    val display = remember(turn, partial) {
        when {
            turn == null -> streamingDisplay(partial)
            links.isEmpty() -> conversationalProse(turn.answer)
            else -> conversationalProse(sourceFreeAnswer(turn.answer))
        }
    }
    when {
        name != null -> LocalPicture(java.io.File(context.filesDir, "pictures/" + name))
        weather != null -> Surface(shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(weather.title, style = MaterialTheme.typography.titleLarge)
                if (weather.dateLabel.isNotEmpty()) Text(weather.dateLabel,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ForecastContent(weather)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { show = true }) { Text("Forecast details") }
                }
            }
        }
        turn == null && display.isBlank() -> ReplyDots()
        else -> ResponseText(display, settled = turn != null)
    }
    if (links.isEmpty()) return
    if (weather == null) TextButton(onClick = { show = true }) {
        Text(if (links.size == 1) "1 source" else links.size.toString() + " sources")
    }
    if (show) AuviaSheet({ show = false }) {
        SheetHeader({ show = false }) { Text(if (weather != null) "Forecast details" else "Sources") }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (weather != null) {
                Text(weather.detail, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider()
            }
            if (turn?.via == WEB_LABEL + RESEARCH_LABEL + "Imported copy") Text("Imported excerpts. No fresh verification was performed.")
            if (failed) Text("No app could open this link.", color = MaterialTheme.colorScheme.error)
            links.forEachIndexed { index, link ->
                Row(Modifier.fillMaxWidth().softTap {
                    failed = runCatching {
                        openOnline { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE)) }
                    }.isFailure
                }.padding(14.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text((if (turn?.via?.startsWith(WEB_LABEL + RESEARCH_LABEL) == true) "[${index + 1}] " else "") + Uri.parse(link).host.orEmpty(), style = MaterialTheme.typography.titleMedium)
                        Text(link, style = MaterialTheme.typography.bodySmall)
                        evidence.getOrNull(index)?.let { item ->
                            if (item.title.isNotBlank()) Text(item.title, style = MaterialTheme.typography.titleSmall)
                            Text(item.snippet, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Icon(Icons.Rounded.OpenInNew, "Open in browser")
                }
            }
        }
    }
}
