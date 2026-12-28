package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal data class ConnectorInfo(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val status: String,
    val scopes: String
)

internal val knownConnectors = listOf(
    ConnectorInfo("github", "GitHub", "Development", "Read-only identity and recent repository names. Fine-grained token, encrypted on device.", "Partial — available", "repo metadata"),
    ConnectorInfo("drive", "Google Drive", "Storage", "List and read files (future). Requires OAuth with least-privilege scopes.", "Coming — owner OAuth setup needed", "drive.readonly"),
    ConnectorInfo("gmail", "Gmail", "Communication", "Read messages or drafts (future). Explicit approval before any send.", "Coming — owner OAuth setup needed", "gmail.readonly"),
    ConnectorInfo("calendar", "Google Calendar", "Productivity", "Read events or create drafts (future). Approval before writes.", "Coming — owner OAuth setup needed", "calendar.readonly"),
    ConnectorInfo("weather", "Open-Meteo", "Live data", "Current weather forecasts. No account required.", "Available", "none")
)

@Composable
fun ConnectorsDirectory(vm: AuviaModel) {
    var expanded by remember { mutableStateOf<String?>(null) }
    Text("Connectors", style = MaterialTheme.typography.titleLarge)
    Text("Searchable directory of supported services. Built-in and experimental. No credentials are stored until you explicitly connect. Writes always require approval.")
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(knownConnectors.size) { i ->
            val c = knownConnectors[i]
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(c.name, style = MaterialTheme.typography.titleMedium)
                    Text(c.category + " · " + c.status)
                    Text(c.description)
                    TextButton(onClick = { expanded = if (expanded == c.id) null else c.id }) {
                        Text(if (expanded == c.id) "Hide details" else "Details & connect")
                    }
                    if (expanded == c.id) {
                        Text("Required scopes: " + c.scopes)
                        if (c.id == "github") {
                            GitHubControls(vm)
                        } else if (c.id == "weather") {
                            Text("Weather is available in Chat by asking for the forecast. No connection step required.")
                        } else {
                            Text("Full connection requires registered OAuth client and owner approval. Scaffold only for now. Contact support to enable.")
                        }
                    }
                }
            }
        }
    }
}
