package dev.auvia

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable
internal fun HubMarketplace(vm: AuviaModel, enabled: Boolean, install: (DownloadModel) -> Unit) {
    var show by remember { mutableStateOf(false) }
    OutlinedButton(enabled = enabled, onClick = { show = true }) { Text("Explore more offline models") }
    if (!show) return
    val scope = rememberCoroutineScope()
    val client = remember { HubMarketplaceClient() }
    val handler = LocalUriHandler.current
    var query by remember { mutableStateOf("") }
    var searched by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<HubListing>?>(null) }
    var details by remember { mutableStateOf<HubDetails?>(null) }
    var budget by remember { mutableLongStateOf(-1L) }
    var fitOnly by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    fun online() = enabled && vm.foreground && vm.localOnly && !networkPolicy.offline &&
        !vm.deviceModels.installing && !vm.busy && !vm.importing
    fun close() {
        job?.cancel()
        show = false
    }
    LaunchedEffect(vm.foreground, vm.localOnly, networkPolicy.offline) {
        if (!vm.foreground || !vm.localOnly || networkPolicy.offline) job?.cancel()
    }
    fun runRequest(block: suspend () -> Unit) {
        if (!online() || busy) return
        busy = true
        status = ""
        job = scope.launch {
            try { block() }
            catch (cancelled: CancellationException) { status = "Request cancelled."; throw cancelled }
            catch (_: Exception) { status = "Catalog unavailable or unsupported metadata. Try again or import a trusted GGUF manually." }
            finally { busy = false; job = null }
        }
    }
    fun viewRepo(repo: String) = runRequest {
        val next = client.details(repo)
        val bytes = withContext(Dispatchers.IO) { vm.deviceModels.budgetBytes() }
        currentCoroutineContext().ensureActive()
        if (online()) { details = next; budget = bytes }
    }
    val selected = details
    ActionSheet(onDismissRequest = ::close, scrollBody = true,
        title = { Text(if (selected == null) "Offline model marketplace" else selected.listing.repo) },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (networkPolicy.offline) Text(OFFLINE_NOTICE)
                if (selected == null) {
                    Text("Search public GGUF repositories on Hugging Face. Only the search terms go online; no chats, account keys or files.")
                    OutlinedTextField(query, { query = it.take(120) }, Modifier.fillMaxWidth(),
                        label = { Text("Search model name or family") }, singleLine = true, enabled = !busy)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        featuredHubSearches.forEach { family ->
                            AuviaChip(query == family, { if (!busy) query = family }, family, enabled = !busy)
                        }
                    }
                    Button(enabled = online() && !busy && hubQueryValid(query), onClick = {
                        val ask = query.trim()
                        runRequest {
                            val found = client.search(ask)
                            currentCoroutineContext().ensureActive()
                            if (online()) { rows = found; searched = ask }
                        }
                    }) { Text("Search Hugging Face") }
                    if (rows == null) {
                        Text("Featured models", style = MaterialTheme.typography.titleMedium)
                        featuredHubModels.forEach { model ->
                            key(model.repo) {
                                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                        Text(model.name, style = MaterialTheme.typography.titleSmall)
                                        Text(model.description, style = MaterialTheme.typography.bodySmall)
                                        Text(model.repo, style = MaterialTheme.typography.labelSmall)
                                        TextButton(enabled = online() && !busy, onClick = { viewRepo(model.repo) }) {
                                            Text("View model files")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (rows != null) Text("${rows.orEmpty().size} matches for “$searched” · up to $HUB_RESULTS public repositories")
                    rows.orEmpty().forEach { row ->
                        key(row.repo) {
                            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text(row.repo, style = MaterialTheme.typography.titleSmall)
                                    Text(listOfNotNull(row.license?.let { "License: $it" }, row.task, row.downloads?.let { "$it catalog downloads" }).joinToString(" · ")
                                        .ifBlank { "More information available from the model card." }, style = MaterialTheme.typography.bodySmall)
                                    TextButton(enabled = online() && !busy, onClick = {
                                        viewRepo(row.repo)
                                    }) { Text("View model files") }
                                }
                            }
                        }
                    }
                } else {
                    Text(selected.reason)
                    Text("License: " + (selected.listing.license ?: "not reported"), style = MaterialTheme.typography.bodyMedium)
                    Text("Revision " + selected.revision.take(12) + " · " + (selected.listing.task ?: "Task not reported"),
                        style = MaterialTheme.typography.bodySmall)
                    selected.parameters?.let { Text("Catalog reports $it parameters", style = MaterialTheme.typography.bodySmall) }
                    selected.context?.let { Text("Catalog context: $it tokens; Auvia uses its own smaller device context.", style = MaterialTheme.typography.bodySmall) }
                    TextButton(enabled = online(), onClick = {
                        runCatching { openOnline { handler.openUri("https://huggingface.co/" + selected.listing.repo) } }
                            .onFailure { status = "Could not open model card." }
                    }) { Text("Read model card and license") }
                    var showAll by remember(selected) { mutableStateOf(false) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = fitOnly, onClick = { fitOnly = !fitOnly }, label = { Text("Within phone budget") })
                    }
                    Text(if (budget >= 0) "Current file budget: ${budget / 1_000_000} MB. This is not a RAM or speed guarantee."
                        else "Phone file budget unavailable.", style = MaterialTheme.typography.bodySmall)
                    Text("Only single-file text GGUF with size and SHA-256 metadata can install. Vision adapters, split files and gated models are excluded. Auvia tests the load before selecting it.",
                        style = MaterialTheme.typography.bodySmall)
                    val files = selected.files.filter { !fitOnly || (budget >= 0 && it.bytes <= budget) }
                    if (files.isEmpty()) Text("No eligible files match this filter.")
                    (if (showAll) files else files.take(8)).forEach { file ->
                        val item = selected.download(file)
                        val already = vm.deviceModels.installed.any { it.id == file.sha256 }
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(file.name, style = MaterialTheme.typography.titleSmall)
                                Text("${(file.bytes + 999_999L) / 1_000_000L} MB · ${file.quant} · ${file.sha256.take(12)}",
                                    style = MaterialTheme.typography.bodySmall)
                                when {
                                    already -> Text("Installed", style = MaterialTheme.typography.labelMedium)
                                    item == null -> Text("Direct installation unavailable.", style = MaterialTheme.typography.bodySmall)
                                    file.bytes > budget -> Text("Over current file budget.", style = MaterialTheme.typography.bodySmall)
                                    else -> TextButton(enabled = online() && !busy, onClick = {
                                        close()
                                        install(item)
                                    }) { Text("Review download") }
                                }
                            }
                        }
                    }
                    if (files.size > 8) TextButton(onClick = { showAll = !showAll }) { Text(if (showAll) "Show fewer files" else "Show all ${files.size} files") }
                }
                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick = { job?.cancel() }) { Text("Cancel request") }
                }
                if (status.isNotBlank()) Text(status)
            }
        }, confirmButton = { TextButton(onClick = { if (selected == null) close() else details = null }) {
            Text(if (selected == null) "Done" else "Back to results")
        } })
}
