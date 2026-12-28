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
    ConnectorEntry("google", "Google", "Account",
        "Opens Google’s account popup on this device. Drive, Gmail and Calendar use that sign-in. No server is involved.",
        ConnectorKind.ACCOUNT, "email, profile, drive.readonly, gmail.readonly, calendar.readonly"),
    ConnectorEntry("weather", "Open-Meteo", "Live",
        "Current conditions from Open-Meteo. No account. Figures come from the response, not from a guess.",
        ConnectorKind.READY, "none"),
    ConnectorEntry("wikipedia", "Wikipedia", "Live",
        "English Wikipedia summary after you confirm the topic. The page link is kept with the answer.",
        ConnectorKind.READY, "none"),
    ConnectorEntry("news", "Wikipedia news", "Live",
        "Today’s In the news after you confirm. Only the linked pages are shown.",
        ConnectorKind.READY, "none"),
    ConnectorEntry("hours", "OpenStreetMap", "Live",
        "Published opening hours after you confirm a place. Missing hours are not guessed.",
        ConnectorKind.READY, "none"),
    ConnectorEntry("clock", "Device clock", "Live",
        "Time and date stay on this device.",
        ConnectorKind.READY, "none"),
    ConnectorEntry("drive", "Google Drive", "Storage",
        "Read-only file search after this device signs into Google.",
        ConnectorKind.ACCOUNT, "drive.readonly"),
    ConnectorEntry("gmail", "Gmail", "Communication",
        "Read-only mail after this device signs into Google.",
        ConnectorKind.ACCOUNT, "gmail.readonly"),
    ConnectorEntry("calendar", "Google Calendar", "Productivity",
        "Read-only events after this device signs into Google.",
        ConnectorKind.ACCOUNT, "calendar.readonly")
)

internal fun filterConnectors(items: List<ConnectorEntry>, query: String, category: String): List<ConnectorEntry> {
    val text = query.trim()
    return items.filter { item ->
        (category == "All" || item.category == category) &&
            (text.isEmpty() || (item.name + " " + item.category + " " + item.detail).contains(text, true))
    }
}

internal fun connectorStatus(entry: ConnectorEntry, githubLogin: String?, googleEmail: String? = null, scopes: Set<String> = emptySet(), fresh: Boolean = true): String {
    val google = googleEmail?.takeIf { it.isNotBlank() }
    val signed = when (entry.id) {
        "google" -> google != null
        "drive" -> google != null && DRIVE_SCOPE in scopes
        "gmail" -> google != null && GMAIL_SCOPE in scopes
        "calendar" -> google != null && CALENDAR_SCOPE in scopes
        else -> false
    }
    return when {
        entry.id == "github" && !githubLogin.isNullOrBlank() -> "Connected as @$githubLogin"
        signed && google != null -> if (fresh) "Signed in as $google" else "Sign in again"
        entry.kind == ConnectorKind.READY -> "Available"
        else -> "Not connected"
    }
}

@Composable
internal fun ConnectorsDirectory(vm: AuviaModel, go: (Place) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("All") }
    var open by rememberSaveable { mutableStateOf("") }
    val login = vm.github.selected?.login ?: vm.github.identities.firstOrNull()?.login
    val signIn = rememberGoogleSignIn(vm.google)
    val catalog = connectorCatalog()
    val categories = listOf("All") + catalog.map { it.category }.distinct()
    val shown = filterConnectors(catalog, query, category)
    Text("Connectors", style = MaterialTheme.typography.titleLarge)
    Text("Accounts you connect here stay on this device. A service stays “Not connected” until a real check succeeds.")
    OutlinedTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth().testTag("connector-search"),
        singleLine = true, label = { Text("Search connectors") })
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.forEach { name ->
            AuviaChip(category == name, { category = name }, name)
        }
    }
    if (shown.isEmpty()) Text("No matching connectors")
    shown.forEach { entry ->
        Surface(
            Modifier.fillMaxWidth().enterPage(entry.id),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(entry.name, style = MaterialTheme.typography.titleMedium)
                Text(entry.category + " · " + connectorStatus(entry, login, vm.google.email, vm.google.scopes, vm.google.fresh))
                Text(entry.detail)
                if (entry.id == "google" || entry.id == "drive" || entry.id == "gmail" || entry.id == "calendar") {
                    val ready = vm.google.email.isNotBlank() && vm.google.fresh
                    if (!ready) {
                        Button(enabled = !vm.google.busy, onClick = signIn) { Text("Sign in with Google") }
                        Text("This opens Google’s account popup on this phone. It succeeds only after an Android OAuth client is registered for this install.",
                            style = MaterialTheme.typography.bodySmall)
                    } else if (entry.id != "google") {
                        Button(enabled = !vm.google.busy, onClick = { vm.google.readSample(entry.id) }) { Text("Read a sample") }
                    } else {
                        TextButton(enabled = !vm.google.busy, onClick = vm.google::disconnect) { Text("Sign out on this device") }
                    }
                    if (entry.id == "google" && vm.google.status.isNotBlank() && !vm.google.status.contains("drive", true) && !vm.google.status.contains("gmail", true) && !vm.google.status.contains("calendar", true)) Text(vm.google.status)
                    if (entry.id != "google" && vm.google.status.contains(entry.id, true)) Text(vm.google.status)
                }
                TextButton(onClick = { open = if (open == entry.id) "" else entry.id }) {
                    Text(if (open == entry.id) "Hide" else "Details")
                }
                if (open == entry.id) {
                    Text("Scopes: " + entry.scopes)
                    when (entry.id) {
                        "github" -> TextButton(onClick = { go(Place.GITHUB) }) { Text("Open GitHub connection") }
                        "google", "drive", "gmail", "calendar" -> Text("The sign-in button uses Google’s account popup on this device. Read-only until you approve the scopes.")
                        "weather", "wikipedia", "news", "hours" -> TextButton(onClick = { go(Place.CHAT) }) { Text("Ask in chat") }
                        "clock" -> Text("Used automatically when a question asks for the time.")
                        else -> Text("No OAuth client is registered for " + entry.name + ". There is no connect button because it would not reach the service.")
                    }
                }
            }
        }
    }
}
