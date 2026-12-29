package dev.auvia

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal enum class ConnectorKind { READY, ACCOUNT, BLOCKED }

internal data class ConnectorEntry(
    val id: String,
    val name: String,
    val category: String,
    val detail: String,
    val kind: ConnectorKind,
    val scopes: String
)

internal fun connectorCatalog() = listOf(
    ConnectorEntry("github", "GitHub", "Development",
        "Fine-grained token stored in the device keystore. Lists your account and repositories. No writes.",
        ConnectorKind.ACCOUNT, "read:user, public repository metadata"),
    ConnectorEntry("weather", "Open-Meteo", "Live",
        "Current conditions from Open-Meteo. No account. Figures come from the response, not from a guess.",
        ConnectorKind.READY, "none"),
    ConnectorEntry("clock", "Device clock", "Live",
        "Time and date stay on this device.",
        ConnectorKind.READY, "none"),
    ConnectorEntry("drive", "Google Drive", "Storage",
        "Read-only file search needs an OAuth client registered for this package. None is in this build.",
        ConnectorKind.BLOCKED, "drive.readonly"),
    ConnectorEntry("gmail", "Gmail", "Communication",
        "Reading mail needs an OAuth client. This build will not mark Gmail connected.",
        ConnectorKind.BLOCKED, "gmail.readonly"),
    ConnectorEntry("calendar", "Google Calendar", "Productivity",
        "Reading events needs an OAuth client. Creating events is not available.",
        ConnectorKind.BLOCKED, "calendar.readonly")
)

internal fun filterConnectors(items: List<ConnectorEntry>, query: String, category: String): List<ConnectorEntry> {
    val text = query.trim()
    return items.filter { item ->
        (category == "All" || item.category == category) &&
            (text.isEmpty() || (item.name + " " + item.category + " " + item.detail).contains(text, true))
    }
}

internal fun connectorStatus(entry: ConnectorEntry, githubLogin: String?): String = when {
    entry.id == "github" && !githubLogin.isNullOrBlank() -> "Connected as @$githubLogin"
    entry.kind == ConnectorKind.READY -> "Available"
    else -> "Not connected"
}

@Composable
internal fun ConnectorsDirectory(vm: AuviaModel, go: (Place) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("All") }
    var open by rememberSaveable { mutableStateOf("") }
    val login = vm.github.selected?.login ?: vm.github.identities.firstOrNull()?.login
    val catalog = connectorCatalog()
    val categories = listOf("All") + catalog.map { it.category }.distinct()
    val shown = filterConnectors(catalog, query, category)
    Text("Connectors", style = MaterialTheme.typography.titleLarge)
    Text("Accounts you connect here stay on this device. A service stays “Not connected” until a real check succeeds.")
    OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth().testTag("connector-search"),
        singleLine = true, label = { Text("Search connectors") })
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.forEach { name ->
            FilterChip(category == name, { category = name }, label = { Text(name) })
        }
    }
    if (shown.isEmpty()) Text("No matching connectors")
    shown.forEach { entry ->
        OutlinedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(entry.name, style = MaterialTheme.typography.titleMedium)
                Text(entry.category + " · " + connectorStatus(entry, login))
                Text(entry.detail)
                TextButton(onClick = { open = if (open == entry.id) "" else entry.id }) {
                    Text(if (open == entry.id) "Hide" else "Details")
                }
                if (open == entry.id) {
                    Text("Scopes: " + entry.scopes)
                    when (entry.id) {
                        "github" -> TextButton(onClick = { go(Place.GITHUB) }) { Text("Open GitHub connection") }
                        "weather" -> TextButton(onClick = { go(Place.CHAT) }) { Text("Ask in chat") }
                        "clock" -> Text("Used automatically when a question asks for the time.")
                        else -> Text("No OAuth client is registered for " + entry.name + ". There is no connect button because it would not reach the service.")
                    }
                }
            }
        }
    }
}
