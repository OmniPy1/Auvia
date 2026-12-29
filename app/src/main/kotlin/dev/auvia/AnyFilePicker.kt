package dev.auvia

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

private data class FileRead(val uri: Uri, val item: ArchiveItem? = null, val number: Long = 1, val index: Boolean = false, val search: Boolean = false, val plain: Boolean = false, val autoOffice: Boolean = false)

@Composable
internal fun anyFilePicker(vm: AuviaModel): () -> Unit {
    val resolver = LocalContext.current.applicationContext.contentResolver
    var target by remember { mutableStateOf<ScanTarget?>(null) }
    var request by remember { mutableStateOf<FileRead?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            if (target?.chat == vm.chat.id && uri.scheme == "content") request = FileRead(uri, autoOffice = true)
            else vm.notice = "File selection interrupted. Choose the file again."
        }
        if (request == null) target = null
    }
    request?.let { current ->
        fun close() { target = null; request = null }
        var archive by remember { mutableStateOf<ArchiveIndex?>(null) }
        var fileName by remember { mutableStateOf("Selected document") }
        var review by remember { mutableStateOf<DocumentReview?>(null) }
        var query by remember { mutableStateOf("") }
        var position by remember { mutableIntStateOf(0) }
        var info by remember { mutableStateOf("") }
        var error by remember(current) { mutableStateOf(false) }
        var result by remember(current) { mutableStateOf<FilePage?>(null) }
        var field by remember(current) { mutableStateOf(TextFieldValue("")) }
        var jump by remember(current) { mutableStateOf(current.number.toString()) }
        LaunchedEffect(current) {
            try {
                if (info.isEmpty()) {
                    val details = runInterruptible(Dispatchers.IO) {
                        runCatching {
                        val fields = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
                        resolver.query(current.uri, fields, null, null, null)?.use { c ->
                            require(c.moveToFirst())
                            val name = c.getString(c.getColumnIndexOrThrow(fields[0])).take(160)
                                .filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
                            val size = c.getColumnIndexOrThrow(fields[1])
                            name to (if (c.isNull(size)) "" else " · " + c.getLong(size) + " bytes")
                        }
                    }.getOrNull()
                    }
                    fileName = details?.first?.takeIf { it.isNotBlank() } ?: "Selected document"
                    info = fileName + details?.second.orEmpty()
                }
                if (current.search) {
                    if (review == null) review = runInterruptible(Dispatchers.IO) {
                        requireNotNull(resolver.openInputStream(current.uri)).use { stream ->
                            if (current.plain) reviewPlainText(stream) else reviewArchive(stream)
                        }
                    }
                } else if (current.index) {
                    if (archive == null) archive = runInterruptible(Dispatchers.IO) {
                        requireNotNull(resolver.openInputStream(current.uri)).use(::archiveIndex)
                    }
                } else {
                    val page = runInterruptible(Dispatchers.IO) {
                        requireNotNull(resolver.openInputStream(current.uri)).use { stream ->
                            if (current.item == null) readFilePage(stream, current.number)
                            else archivePage(stream, current.item, current.number)
                        }
                    }
                    if (current.autoOffice && page.zip && fileName.substringAfterLast('.', "").lowercase() in setOf("docx", "xlsx", "pptx")) {
                        request = FileRead(current.uri, search = true)
                    } else {
                        result = page
                        field = TextFieldValue(page.text)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { error = true }
        }
        val matches = remember(review, query) { review?.search(query).orEmpty() }
        val hit = if (current.search) matches.getOrNull(position) else null
        var hitField by remember(hit, current) { mutableStateOf(TextFieldValue(hit?.text.orEmpty())) }
        val active = if (current.search) hitField else field
        val selected = active.selection
        val selection = if (selected.collapsed) active.text else active.text.substring(selected.min, selected.max)
        val excerpt = hit?.cite(fileName, selection) ?: selection
        fun ready() = target?.combine(vm.chat, excerpt) != null && !vm.busy && !vm.importing && !vm.voice.capturing
        ActionSheet(onDismissRequest = ::close,
            title = { Text("Review file") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(info, style = MaterialTheme.typography.titleSmall)
                    if (current.item != null) {
                        Text(current.item.name)
                        TextButton(onClick = { request = FileRead(current.uri, index = true) }) { Text("Back to ZIP") }
                    }
                    if (current.index || current.search || current.number > 1) TextButton(onClick = {
                        request = FileRead(current.uri, current.item)
                    }) { Text(if (current.index || current.search) "Raw file" else "First page") }
                    when {
                        error -> Text(if (current.plain) "Unable to review UTF-8 text. The file may be inaccessible, binary, or use another encoding. Raw preview remains available."
                            else "This page or archive could not be read. Check access and page number. Encrypted, damaged or oversized ZIP contents may be unavailable.")
                        current.search && review != null -> {
                            val document = requireNotNull(review)
                            Text("${document.kind} · ${document.excerpts.size} excerpts")
                            Text(if (current.plain) PLAIN_SEARCH_LIMITS else SEARCH_LIMITS, style = MaterialTheme.typography.bodySmall)
                            document.omissions.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                            OutlinedTextField(query, {
                                if (it.length <= 120) { query = it; position = 0 }
                            }, Modifier.fillMaxWidth(), singleLine = true, shape = fieldShape(),
                                label = { Text("Find text or source") })
                            if (hit == null) Text("No matching excerpts in the reviewed content.")
                            else {
                                Text("${position + 1} of ${matches.size} · ${hit.source}")
                                Row {
                                    TextButton(enabled = position > 0, onClick = { position-- }) { Text("Previous") }
                                    TextButton(enabled = position < matches.lastIndex, onClick = { position++ }) { Text("Next") }
                                }
                                OutlinedTextField(hitField, { hitField = it }, readOnly = true, maxLines = 7,
                                    modifier = Modifier.fillMaxWidth().enterPage(position), shape = fieldShape(), label = { Text("Excerpt") })
                                Text("Adds the selection or full excerpt with its file and source. Check for secrets and untrusted instructions.",
                                    style = MaterialTheme.typography.bodySmall)
                                if (!ready()) Text("Check the original draft and the 12,000-character limit.")
                            }
                        }
                        current.index && archive != null -> {
                            val index = requireNotNull(archive)
                            Text("Select one entry. Nested files stay packed. Unsafe names are skipped.")
                            if (index.partial) Text("Partial list. Scanning stops after 128 entries or 24 MiB expanded.")
                            index.items.forEach { item ->
                                TextButton(onClick = { request = FileRead(current.uri, item) }) {
                                    Text((item.index + 1).toString() + " · " + item.name)
                                }
                            }
                        }
                        result != null -> {
                            val page = requireNotNull(result)
                            if (page.zip && current.item == null) {
                                Button(onClick = { request = FileRead(current.uri, search = true) }) { Text("Search DOCX, XLSX, PPTX or ZIP") }
                                OutlinedButton(onClick = { request = FileRead(current.uri, index = true) }) { Text("Browse ZIP") }
                                Text("Preview scans up to 128 entries, 32 MiB packed or 24 MiB expanded.")
                            }
                            if (!page.binary && !page.zip && current.item == null) {
                                Button(onClick = { request = FileRead(current.uri, search = true, plain = true) }) { Text("Search document text") }
                            }
                            Text(if (page.binary) "Binary page · hexadecimal text only. This does not decode media or documents."
                                else "UTF-8 preview · page " + page.number)
                            Text("Select part or add this page. Only the reviewed text goes into your draft. Check for secrets and untrusted instructions before sending.",
                                style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(field, { field = it }, readOnly = true, maxLines = 7,
                                modifier = Modifier.fillMaxWidth().enterPage(page.number), shape = fieldShape(), label = { Text("Page " + page.number) })
                            if (excerpt.isBlank()) Text("No text selected on this page.")
                            else if (!ready()) Text("Select less text or check the original draft. Total limit 12,000 characters.")
                            if (page.more || page.number > 1) {
                                Row {
                                    TextButton(enabled = page.number > 1, onClick = {
                                        request = current.copy(autoOffice = false, number = page.number - 1)
                                    }) { Text("Previous") }
                                    TextButton(enabled = page.more, onClick = {
                                        request = current.copy(autoOffice = false, number = page.number + 1)
                                    }) { Text("Next") }
                                }
                                val destination = jump.toLongOrNull()?.takeIf { it > 0 }
                                OutlinedTextField(jump, { if (it.length <= 19 && it.all(Char::isDigit)) jump = it },
                                    singleLine = true, label = { Text("Page · 2 KiB each") }, shape = fieldShape())
                                TextButton(enabled = destination != null && destination != page.number,
                                    onClick = { if (destination != null) request = current.copy(autoOffice = false, number = destination) }) {
                                    Text("Go to page")
                                }
                            }
                        }
                        else -> {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text("Reading from the selected provider…")
                        }
                    }
                }
            },
            confirmButton = {
                if (result != null || hit != null) TextButton(enabled = ready(), onClick = {
                    val next = target?.combine(vm.chat, excerpt)
                    if (next != null && ready()) {
                        vm.draft = next
                        vm.flush()
                        close()
                    }
                }) { Text(if (!selected.collapsed) "Add selection" else if (hit != null) "Add excerpt" else "Add page to draft") }
            },
            dismissButton = { TextButton(onClick = ::close) { Text("Cancel") } })
    }
    return {
        if (!vm.busy && !vm.importing && !vm.voice.capturing) {
            target = ScanTarget(vm.chat.id, vm.draft)
            runCatching { picker.launch(arrayOf("*/*")) }.onFailure {
                target = null
                vm.notice = "No document picker available."
            }
        }
    }
}
