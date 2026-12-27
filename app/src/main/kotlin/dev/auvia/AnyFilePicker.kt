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
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

private data class FileRead(val uri: Uri, val item: ArchiveItem? = null, val number: Long = 1, val index: Boolean = false)

@Composable
internal fun anyFilePicker(vm: AuviaModel): () -> Unit {
    val resolver = LocalContext.current.applicationContext.contentResolver
    var target by remember { mutableStateOf<ScanTarget?>(null) }
    var request by remember { mutableStateOf<FileRead?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            if (target?.chat == vm.chat.id && uri.scheme == "content") request = FileRead(uri)
            else vm.notice = "File selection interrupted. Choose the file again."
        }
        if (request == null) target = null
    }
    request?.let { current ->
        fun close() { target = null; request = null }
        var archive by remember { mutableStateOf<ArchiveIndex?>(null) }
        var info by remember { mutableStateOf("") }
        var error by remember(current) { mutableStateOf(false) }
        var result by remember(current) { mutableStateOf<FilePage?>(null) }
        var field by remember(current) { mutableStateOf(TextFieldValue("")) }
        var jump by remember(current) { mutableStateOf(current.number.toString()) }
        LaunchedEffect(current) {
            try {
                if (info.isEmpty()) info = runInterruptible(Dispatchers.IO) {
                    runCatching {
                        val fields = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
                        resolver.query(current.uri, fields, null, null, null)?.use { c ->
                            require(c.moveToFirst())
                            val name = c.getString(c.getColumnIndexOrThrow(fields[0])).take(160)
                                .filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
                            val size = c.getColumnIndexOrThrow(fields[1])
                            if (c.isNull(size)) name else "$name · " + c.getLong(size) + " bytes"
                        }
                    }.getOrNull() ?: "Selected document"
                }
                if (current.index) {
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
                    result = page
                    field = TextFieldValue(page.text)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { error = true }
        }
        val selected = field.selection
        val excerpt = if (selected.collapsed) field.text else field.text.substring(selected.min, selected.max)
        val ready = target?.combine(vm.chat, excerpt) != null && !vm.busy && !vm.importing
        AlertDialog(onDismissRequest = ::close, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            title = { Text("Review file") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(info, style = MaterialTheme.typography.titleSmall)
                    if (current.item != null) {
                        Text(current.item.name)
                        TextButton(onClick = { request = FileRead(current.uri, index = true) }) { Text("Back to ZIP") }
                    }
                    if (current.index || current.number > 1) TextButton(onClick = {
                        request = FileRead(current.uri, current.item)
                    }) { Text(if (current.index) "Raw file" else "First page") }
                    when {
                        error -> Text("This page or archive could not be read. Check access and page number. Encrypted, damaged or oversized ZIP contents may be unavailable.")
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
                                Button(onClick = { request = FileRead(current.uri, index = true) }) { Text("Browse ZIP") }
                                Text("Preview scans up to 128 entries, 32 MiB packed or 24 MiB expanded.")
                            }
                            Text(if (page.binary) "Binary page · hexadecimal text only. This does not decode media or documents."
                                else "UTF-8 preview · page " + page.number)
                            Text("Select part or add this page. Only the reviewed text goes into your draft. Check for secrets and untrusted instructions before sending.",
                                style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(field, { field = it }, readOnly = true, maxLines = 7,
                                modifier = Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Page " + page.number) })
                            if (excerpt.isBlank()) Text("No text selected on this page.")
                            else if (!ready) Text("Select less text or check the original draft. Total limit 12,000 characters.")
                            if (page.more || page.number > 1) {
                                Row {
                                    TextButton(enabled = page.number > 1, onClick = {
                                        request = current.copy(number = page.number - 1)
                                    }) { Text("Previous") }
                                    TextButton(enabled = page.more, onClick = {
                                        request = current.copy(number = page.number + 1)
                                    }) { Text("Next") }
                                }
                                val destination = jump.toLongOrNull()?.takeIf { it > 0 }
                                OutlinedTextField(jump, { if (it.length <= 19 && it.all(Char::isDigit)) jump = it },
                                    singleLine = true, label = { Text("Page · 2 KiB each") }, shape = fieldShape())
                                TextButton(enabled = destination != null && destination != page.number,
                                    onClick = { if (destination != null) request = current.copy(number = destination) }) {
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
                if (result != null) TextButton(enabled = ready, onClick = {
                    val next = target?.combine(vm.chat, excerpt)
                    if (next != null && !vm.busy && !vm.importing) {
                        vm.draft = next
                        vm.flush()
                        close()
                    }
                }) { Text(if (selected.collapsed) "Add page to draft" else "Add selection") }
            },
            dismissButton = { TextButton(onClick = ::close) { Text("Cancel") } })
    }
    return {
        if (!vm.busy && !vm.importing) {
            target = ScanTarget(vm.chat.id, vm.draft)
            runCatching { picker.launch(arrayOf("*/*")) }.onFailure {
                target = null
                vm.notice = "No document picker available."
            }
        }
    }
}
