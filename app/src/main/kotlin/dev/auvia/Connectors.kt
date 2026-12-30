package dev.auvia

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

internal enum class ConnectorKind { READY, ACCOUNT, CONFIGURABLE, BLOCKED }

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
        "Direct account verification, repository and code reads, issues, pull requests, branches, commits and Actions with exact request review.",
        ConnectorKind.ACCOUNT, "Repository-scoped fine-grained permissions, selected per operation"),
    ConnectorEntry("google", "Google", "Account",
        "Opens Google’s account popup on this device. Drive, Gmail and Calendar use that sign-in. No server is involved.",
        ConnectorKind.ACCOUNT, "email, profile, drive.readonly, gmail.readonly, calendar.readonly"),
    ConnectorEntry("mcp", "Remote MCP", "Tools",
        "Connect a user-configured HTTPS MCP server, list its tools and review every call. No automatic model access.",
        ConnectorKind.CONFIGURABLE, "Server-specific bearer token if required"),
    ConnectorEntry("brave", "Brave Search", "Search",
        "Optional direct web context for your selected AI, including local models.",
        ConnectorKind.CONFIGURABLE, "Search API key"),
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
        "Read-only file name search after this device signs into Google.",
        ConnectorKind.ACCOUNT, "drive.readonly"),
    ConnectorEntry("gmail", "Gmail", "Communication",
        "Search Gmail and review matching subjects. No messages sent or changed.",
        ConnectorKind.ACCOUNT, "gmail.readonly"),
    ConnectorEntry("calendar", "Google Calendar", "Productivity",
        "Search upcoming events on your primary calendar. No events created or changed.",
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
        entry.kind == ConnectorKind.CONFIGURABLE -> "Managed in Providers"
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
    DisposableEffect(vm.google) { onDispose { vm.google.clearRead() } }
    val catalog = connectorCatalog()
    val categories = listOf("All") + catalog.map { it.category }.distinct()
    val shown = filterConnectors(catalog, query, category)
    Text("Connectors", style = MaterialTheme.typography.titleLarge)
    Text("Accounts you connect here stay on this device. A service stays “Not connected” until a real check succeeds.")
    OutlinedTextField(query, { vm.google.clearRead(); query = it.take(80) }, Modifier.fillMaxWidth().testTag("connector-search"),
        singleLine = true, label = { Text("Search connectors") })
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.forEach { name ->
            AuviaChip(category == name, { vm.google.clearRead(); category = name }, name)
        }
    }
    ConnectorMarketPanel(vm, query, go)
    if (shown.isEmpty()) Text("No matching connectors")
    shown.forEach { entry ->
        Surface(
            Modifier.fillMaxWidth().enterPage(entry.id),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(entry.name, style = MaterialTheme.typography.titleMedium)
                Text(entry.category + " · " + if (entry.id == "brave") (if (vm.brave.ready) "Key saved" else "Not configured") else connectorStatus(entry, login, vm.google.email, vm.google.scopes, vm.google.fresh))
                Text(entry.detail)
                if (entry.id == "google" || entry.id == "drive" || entry.id == "gmail" || entry.id == "calendar") {
                    val readKind = GoogleReadKind.fromId(entry.id)
                    val ready = vm.google.email.isNotBlank() && vm.google.fresh &&
                        (readKind == null || readKind.scope in vm.google.scopes) && !networkPolicy.offline
                    if (!ready) {
                        Button(enabled = !vm.google.busy && !networkPolicy.offline, onClick = signIn) {
                            Text(if (vm.google.email.isNotBlank() && vm.google.fresh) "Authorize Google access" else "Sign in with Google")
                        }
                        Text("This opens Google’s account popup on this phone. It succeeds only after an Android OAuth client is registered for this install.",
                            style = MaterialTheme.typography.bodySmall)
                    } else if (readKind != null) {
                        if (open == entry.id) GoogleConnectorRead(vm.google, readKind)
                        else TextButton(onClick = { vm.google.clearRead(); open = entry.id }) { Text("Search " + readKind.title) }
                    } else {
                        TextButton(enabled = !vm.google.busy, onClick = vm.google::disconnect) { Text("Sign out on this device") }
                    }
                    if (!ready && entry.id == "google" && vm.google.email.isNotBlank()) {
                        TextButton(enabled = !vm.google.busy, onClick = vm.google::disconnect) { Text("Sign out on this device") }
                    }
                    if (entry.id == "google" && vm.google.status.isNotBlank() && !vm.google.status.contains("drive", true) && !vm.google.status.contains("gmail", true) && !vm.google.status.contains("calendar", true)) Text(vm.google.status)
                    if (entry.id != "google" && vm.google.status.contains(entry.id, true)) Text(vm.google.status)
                }
                TextButton(onClick = { vm.google.clearRead(); open = if (open == entry.id) "" else entry.id }) {
                    Text(if (open == entry.id) "Hide" else "Details")
                }
                if (open == entry.id) {
                    Text("Scopes: " + entry.scopes)
                    when (entry.id) {
                        "github" -> TextButton(onClick = { go(Place.GITHUB) }) { Text("Open GitHub connection") }
                        "brave" -> BraveSettings(vm.brave, vm.busy)
                        "mcp" -> TextButton(onClick = { go(Place.PROVIDERS) }) { Text("Open remote MCP setup") }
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


@Composable
private fun GoogleConnectorRead(session: GoogleSession, kind: GoogleReadKind) {
    // Account searches and their results are transient, never saved as workspace or UI state.
    var query by remember(kind, session.email, session.savedAt) { mutableStateOf("") }
    var review by remember(kind, session.email, session.savedAt) { mutableStateOf<GoogleReadApproval?>(null) }
    DisposableEffect(kind) { onDispose { session.clearRead() } }
    val cleaned = query.trim()
    val reading = session.reading?.kind == kind
    val grant = GoogleReadApproval(kind, "", session.email, session.savedAt)
    val available = !session.busy && !networkPolicy.offline &&
        grant.matches(session.email, session.savedAt, session.scopes, session.fresh)
    Text("Read only. Search terms are sent directly to Google. Only the first page of up to " +
        kind.limit + " results is shown. Nothing is sent to an AI model.", style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(query, {
        if (!session.busy) {
            session.clearRead()
            query = it.take(160)
        }
    }, Modifier.fillMaxWidth().testTag("google-query-" + kind.id),
        singleLine = true, enabled = !session.busy, label = { Text(kind.hint) },
        supportingText = { Text("Leave blank to list available items.") })
    Button(enabled = available && googleQueryValid(cleaned), onClick = {
        review = GoogleReadApproval(kind, cleaned, session.email, session.savedAt)
    }) { Text("Review search") }
    review?.let { approved ->
        ActionSheet(onDismissRequest = { review = null },
            title = { Text("Read " + kind.title + "?") },
            text = {
                Column {
                    Text("Account: " + approved.email)
                    Text(if (approved.query.isBlank()) "List available items without a search term."
                         else "Search: " + approved.query)
                    Text("Read only, up to " + kind.limit + " items from Google. No chat data, notes or files are attached.")
                }
            },
            confirmButton = {
                TextButton(enabled = available && approved.matches(session.email, session.savedAt,
                    session.scopes, session.fresh) && approved.query == cleaned, onClick = {
                    review = null
                    session.search(approved)
                }) { Text("Search once") }
            },
            dismissButton = { TextButton(onClick = { review = null }) { Text("Cancel") } })
    }
    if (reading) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        TextButton(onClick = session::clearRead) { Text("Stop search") }
    }
    if (session.readNotice.isNotBlank()) Text(session.readNotice, color = MaterialTheme.colorScheme.error)
    val found = session.readResult?.takeIf { it.approval.kind == kind &&
        it.approval.query == cleaned &&
        it.approval.matches(session.email, session.savedAt, session.scopes, session.fresh) && !networkPolicy.offline }
    if (found != null) {
        Text(if (found.rows.isEmpty()) "No results on this page." else "Results", style = MaterialTheme.typography.titleSmall)
        found.rows.forEach { row -> SelectionContainer { Text(row) } }
        TextButton(onClick = session::clearRead) { Text("Clear results") }
    }
}
