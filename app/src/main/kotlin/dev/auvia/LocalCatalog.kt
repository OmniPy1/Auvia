package dev.auvia

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

@Composable
internal fun LocalCatalog(vm: AuviaModel, chat: () -> Unit) {
    val library = vm.deviceModels
    val enabled = !library.installing && !vm.busy && !vm.listing && !vm.importing
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) vm.installDevice(null, it)
    }
    var deleting by remember { mutableStateOf<Installed?>(null) }
    var pending by remember { mutableStateOf<DownloadModel?>(null) }
    var dolphin by rememberSaveable { mutableStateOf(false) }
    var installedQuery by rememberSaveable { mutableStateOf("") }
    var catalogQuery by rememberSaveable { mutableStateOf("") }
    var smallestFirst by rememberSaveable { mutableStateOf(false) }
    var compare by remember { mutableStateOf(emptyList<DownloadModel>()) }
    val handler = LocalUriHandler.current
    Text(vm.localName + " · " + vm.localStatus, style = MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Auto-select an offline model")
            Text("Chooses only ready models on this phone. Never routes to an online provider.",
                style = MaterialTheme.typography.bodySmall)
            if (vm.state.autoLocalModel) vm.autoLocalChoice(vm.draft)?.let {
                Text(it.name + " · " + it.reason, style = MaterialTheme.typography.labelSmall)
            }
        }
        Switch(checked = vm.state.autoLocalModel, enabled = enabled,
            onCheckedChange = vm::useAutoDevice)
    }
    if (library.installing || library.status.isNotBlank()) {
        Text(library.status)
        if (library.installing) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = library::cancel) { Text("Cancel installation") }
        }
    }
    if (vm.localStatus == "Ready") Button(onClick = chat) { Text("Chat offline") }
    if (library.installed.isNotEmpty()) OutlinedTextField(installedQuery, { installedQuery = it.take(100) }, Modifier.fillMaxWidth(),
        label = { Text("Search installed models") }, singleLine = true)
    library.installed.filter { (it.name + " " + it.source?.repo.orEmpty()).contains(installedQuery.trim(), true) }.forEach { model ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(model.name)
                Text(model.mb.toString() + " MB · " + model.id.take(8), style = MaterialTheme.typography.bodySmall)
                model.source?.let { Text(it.repo + " · " + it.quant + " · " + it.license, style = MaterialTheme.typography.labelSmall) }
            }
            TextButton(enabled = enabled && (vm.state.autoLocalModel || vm.state.weightId != model.id), onClick = { vm.useDevice(model.id) }) {
                Text(if (!vm.state.autoLocalModel && vm.state.weightId == model.id) "Selected" else "Use")
            }
            TextButton(enabled = enabled, onClick = { deleting = model }) { Text("Remove") }
        }
    }
    Text("Download once, then chat offline", style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AuviaChip(!dolphin, { dolphin = false }, "Regular")
        AuviaChip(dolphin, { dolphin = true }, "Uncensored")
    }
    if (dolphin) Text("Dolphin is designed for user control. Responses vary and may contain sensitive content.",
        style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(catalogQuery, { catalogQuery = it.take(100) }, Modifier.fillMaxWidth(),
        label = { Text("Search this category offline") }, singleLine = true)
    FilterChip(selected = smallestFirst, onClick = { smallestFirst = !smallestFirst },
        label = { Text("Smallest download first") })
    val available = offlineCatalogMatches(localCatalog, catalogQuery, dolphin,
        library.installed.map { it.id }.toSet(), smallestFirst)
    if (available.isEmpty()) Text("No matching downloads in this category.")
    if (compare.isNotEmpty()) {
        Text("Compare downloads", style = MaterialTheme.typography.titleMedium)
        compare.forEach { candidate ->
            Text(candidate.name + " · " + candidate.mb + " MB · " + candidate.quantization +
                " · " + candidate.terms + "\n" + candidate.about)
        }
        if (compare.size == 2) Text("Download size difference: " +
            kotlin.math.abs(compare[0].mb - compare[1].mb) + " MB")
        TextButton(onClick = { compare = emptyList() }) { Text("Clear comparison") }
    }
    available.forEach { item ->
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium)
                    Text(item.about, style = MaterialTheme.typography.bodySmall)
                    FilterChip(selected = item in compare, enabled = item in compare || compare.size < 2,
                        onClick = { compare = if (item in compare) compare - item else compare + item },
                        label = { Text(if (item in compare) "Comparing" else "Compare") })
                    Text(item.mb.toString() + " MB · " + item.terms, style = MaterialTheme.typography.labelSmall)
                }
                TextButton(enabled = enabled, onClick = { pending = item }) { Text("Download") }
            }
        }
    }
    HubMarketplace(vm, enabled) { pending = it }
    Text("Already have a model?", style = MaterialTheme.typography.titleMedium)
    Text("Choose a trusted single-file text GGUF from this phone. Auvia copies and tests it. Some formats and chat templates are unsupported.",
        style = MaterialTheme.typography.bodySmall)
    OutlinedButton(enabled = enabled, onClick = { picker.launch(arrayOf("*/*")) }) { Text("Import GGUF") }
    HorizontalDivider()
    pending?.let { item ->
        ActionSheet(scrollBody = true, onDismissRequest = { pending = null },
            title = { Text(item.name) },
            text = { Column {
                Text((if (item.exactBytes != null) "Exact file size " + item.exactBytes + " bytes · about " else "About ") + item.mb + " MB · " + item.quantization + " · " + item.terms)
                if (item.fromHub) Text("Pinned revision " + item.revision + " · SHA-256 " + item.digest)
                Text("Downloads from " + item.repo + " on Hugging Face. Use Wi-Fi and keep Auvia open. No chats or keys are sent. Auvia verifies the file and tests it before selecting it.")
                TextButton(onClick = {
                    runCatching { openOnline { handler.openUri("https://huggingface.co/" + item.repo) } }
                        .onFailure { vm.notice = if (networkPolicy.offline) OFFLINE_NOTICE else "No browser available." }
                }) { Text("Model details and terms") }
            } },
            confirmButton = { TextButton(enabled = enabled && !networkPolicy.offline && vm.foreground, onClick = { pending = null; vm.installDevice(item,null) }) { Text("Download and use") } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } })
    }
    deleting?.let { model ->
        ActionSheet(scrollBody = true, onDismissRequest = { deleting = null }, title = { Text("Remove " + model.name + "?") },
            text = { Text("Keeps chats and original imports. If selected, the choice returns to Gemini Nano.") },
            confirmButton = { TextButton(enabled = enabled, onClick = {
                library.remove(model.id)
                if (vm.state.weightId == model.id && model !in library.installed) vm.useDevice("")
                deleting = null
            }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
}
