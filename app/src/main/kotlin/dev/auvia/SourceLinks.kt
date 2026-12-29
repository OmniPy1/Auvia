package dev.auvia

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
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
    val links = remember(turn) { turn?.sourceLinks().orEmpty() }
    var show by remember(turn) { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val name = if (turn != null && turn.via == "On this phone") imageFileName(turn.answer) else null
    val display = remember(turn, partial) {
        when {
            turn == null -> streamingDisplay(partial)
            links.isEmpty() -> turn.answer
            else -> turn.answer.substringBeforeLast(SOURCES)
        }
    }
    when {
        name != null -> LocalPicture(java.io.File(context.filesDir, "pictures/" + name))
        turn == null && display.isBlank() -> ReplyDots()
        else -> ResponseText(display, settled = turn != null)
    }
    if (links.isEmpty()) return
    Text(links.mapNotNull { runCatching { Uri.parse(it).host }.getOrNull() }.distinct().joinToString(" · "),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
    TextButton(onClick = { show = true }) {
        Text(if (links.size == 1) "1 source" else links.size.toString() + " sources")
    }
    if (show) AuviaSheet({ show = false }) {
        SheetHeader({ show = false }) { Text("Sources") }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            if (failed) Text("No app could open this link.", color = MaterialTheme.colorScheme.error)
            links.forEach { link ->
                Row(Modifier.fillMaxWidth().softTap {
                    failed = runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE))
                    }.isFailure
                }.padding(14.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(Uri.parse(link).host.orEmpty(), style = MaterialTheme.typography.titleMedium)
                        Text(link, style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Rounded.OpenInNew, "Open in browser")
                }
            }
        }
    }
}
