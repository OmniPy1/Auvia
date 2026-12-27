package dev.auvia

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.io.InputStream
import java.io.InputStreamReader

internal fun readTextSelection(stream: InputStream): String {
    val reader = InputStreamReader(stream, Charsets.UTF_8.newDecoder())
    val buffer = CharArray(12001)
    var length = 0
    while (length < buffer.size) {
        val n = reader.read(buffer, length, buffer.size - length)
        if (n < 0) break
        length += n
    }
    require(length in 1..12000)
    return String(buffer, 0, length).trim().also { require(it.isNotBlank() && '\u0000' !in it) }
}

@Composable
internal fun Composer(vm: AuviaModel, settings: () -> Unit) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !vm.busy && !vm.importing) {
            val threadId = vm.chat.id
            vm.importing = true
            vm.viewModelScope.launch {
                try {
                    val text = withContext(Dispatchers.IO) {
                        require(uri.scheme == "content")
                        requireNotNull(resolver.openInputStream(uri)).use(::readTextSelection)
                    }
                    val next = listOf(vm.draft, text).filter(String::isNotBlank).joinToString("\n\n")
                    require(threadId == vm.chat.id && next.length <= 12000 && !vm.busy)
                    vm.draft = next
                    vm.notice = "Text inserted. Check the contents before sending."
                } catch (_: Exception) {
                    vm.notice = "Couldn’t insert this file. Choose UTF-8 text that fits in 12,000 characters with your draft."
                } finally { vm.importing = false }
            }
        }
    }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val window = vm.window()
    val canEdit = !vm.busy && !vm.importing
    Panel {
        OutlinedTextField(vm.draft, { if (it.length <= 12000) vm.draft = it }, Modifier.fillMaxWidth(), shape = fieldShape(),
            readOnly = !canEdit, minLines = if (expanded) 6 else 2, maxLines = if (expanded) 15 else 5,
            placeholder = { Text("Ask a question or paste a draft…") },
            trailingIcon = {
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(if (expanded) Icons.Rounded.UnfoldLess else Icons.Rounded.UnfoldMore,
                        if (expanded) "Collapse composer" else "Expand composer")
                }
            })
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wrap = maxWidth < 278.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale *
                vm.state.appearance.typePercent > 120f
            @Composable fun Actions() {
                IconButton(onClick = { picker.launch(arrayOf("text/plain","text/markdown","text/csv")) },
                    enabled = canEdit) { Icon(Icons.Rounded.AttachFile, "Insert text file") }
                MicButton(vm)
                TextButton(onClick = settings, enabled = canEdit) { Text("Model") }
            }
            @Composable fun Submit() {
                if (!vm.busy) {
                    Button(onClick = vm::prepare, enabled = canEdit && !vm.listing && vm.draft.isNotBlank()) {
                        Text(if (vm.localOnly) "Ask" else "Review")
                    }
                }
            }
            if (wrap) {
                Column {
                    Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) { Actions() }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { Submit() }
                }
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Actions()
                    Spacer(Modifier.weight(1f))
                    Submit()
                }
            }
        }
        val model = if (vm.localOnly) "Gemini Nano" else vm.model.ifBlank { "Set up Ollama" }
        Text(listOfNotNull(vm.state.persona?.name, model, if (vm.temporary) "Unsaved" else "Autosaved locally")
            .joinToString("  ·  "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        if (vm.chat.turns.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(vm.useHistory, { vm.useHistory = it }, enabled = canEdit)
                Text("Include recent context" + if (window == null) "" else
                    " · " + window.count + " included, " + window.omitted + " omitted",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (vm.draft.isNotBlank() && window == null) Text("Shorten your draft or assistant style to fit.")
        if (vm.importing) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
internal fun ConversationLibrary(vm: AuviaModel, close: () -> Unit, selected: () -> Unit) {
    var deleting by remember { mutableStateOf<Conversation?>(null) }
    var editing by remember { mutableStateOf<Conversation?>(null) }
    val chats = vm.state.chats.filter { it.matches(vm.searchChats.trim()) }.sortedByDescending { it.pinned }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Conversations", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
                    IconButton(onClick = close) { Icon(Icons.Rounded.Close, "Close library") }
                }
                OutlinedTextField(vm.searchChats, { vm.searchChats = it.take(160) }, Modifier.fillMaxWidth(), shape = fieldShape(),
                    label = { Text("Search chats and folders") }, singleLine = true)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(onClick = { vm.open(); selected() }) { Text("New chat") }
                    TextButton(onClick = { vm.open(privateChat = true); selected() }) { Text("Temporary chat") }
                }
                Text(if (vm.temporary) "Opening another chat discards your temporary messages."
                    else "Temporary chats are excluded from Auvia’s saved history. Server policies still apply.",
                    style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(12.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(chats, key = { it.id }) { c ->
                        Panel {
                            Text(c.label, Modifier.fillMaxWidth().clickable { vm.open(c); selected() },
                                style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(c.folder.ifBlank { null }, if (c.draft.isNotEmpty()) "Draft" else null,
                                c.turns.size.toString() + " answers").joinToString("  ·  "))
                            Row(Modifier.horizontalScroll(rememberScrollState())) {
                                TextButton(onClick = { vm.open(c); selected() }) { Text("Open") }
                                TextButton(onClick = {
                                    vm.update(vm.state.copy(chats = vm.state.chats.map { if (it.id == c.id) it.copy(pinned = !it.pinned) else it }))
                                }) { Text(if (c.pinned) "Unpin" else "Pin") }
                                TextButton(onClick = { editing = c }) { Text("Organize") }
                                TextButton(onClick = { deleting = c }) { Text("Delete") }
                            }
                        }
                    }
                }
            }
        }
    }
    deleting?.let { c ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete this chat?") },
            text = { Text("Removes this conversation and draft from this device. Other branches, exported copies and remote data are unaffected.") },
            confirmButton = { TextButton(onClick = { vm.remove(c); deleting = null }) { Text("Delete chat") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep") } })
    }
    editing?.let { c ->
        AlertDialog(onDismissRequest = { editing = null }, title = { Text("Organize conversation") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(c.title, { editing = c.copy(title = it.take(90)) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Title") })
                    OutlinedTextField(c.folder, { editing = c.copy(folder = it.take(50)) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Folder") })
                }
            }, confirmButton = {
                TextButton(onClick = {
                    vm.update(vm.state.copy(chats = vm.state.chats.map { if (it.id == c.id) c else it }))
                    editing = null
                }) { Text("Save") }
            })
    }
}

@Composable
internal fun IdentityControls(vm: AuviaModel) {
    var name by vm.profileName
    var greeting by vm.profileGreeting
    var style by vm.profileStyle
    Text("Assistant identity", style = MaterialTheme.typography.titleLarge)
    Text("Active · " + (vm.state.persona?.name ?: "Auvia"))
    Text("Only the response style joins your prompt. A profile grants no access.")
    TextButton(enabled = !vm.busy, onClick = { vm.update(vm.state.copy(chosen = "")) }) { Text("Use Auvia") }
    vm.state.personas.forEach { person ->
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(enabled = !vm.busy, onClick = { vm.update(vm.state.copy(chosen = person.name)) }) { Text(person.name) }
            TextButton(onClick = { name = person.name; greeting = person.greeting; style = person.style }) { Text("Edit") }
            TextButton(enabled = !vm.busy, onClick = {
                vm.update(vm.state.copy(personas = vm.state.personas - person,
                    chosen = if (vm.state.chosen == person.name) "" else vm.state.chosen))
            }) { Text("Remove") }
        }
    }
    OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Assistant name") })
    OutlinedTextField(greeting, { greeting = it.take(110) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Greeting") })
    OutlinedTextField(style, { style = it.take(700) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Response style") }, maxLines = 5)
    val exists = vm.state.personas.any { it.name == name.trim() }
    Button(enabled = name.isNotBlank() && !vm.busy && (exists || vm.state.personas.size < 12),
        onClick = {
            vm.savePersona(Persona(name.trim(), greeting.trim(), style.trim()))
            name = ""; greeting = ""; style = ""
        }) { Text(if (exists) "Update and select" else "Save and select") }
}

@Composable
internal fun ShareResponse(text: String) {
    val context = LocalContext.current
    TextButton(onClick = {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(intent, "Share response"))
    }) { Text("Share") }
}

@Composable
internal fun ExportChat(vm: AuviaModel) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val writer = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri: Uri? ->
        val text = vm.exportBuffer
        vm.exportBuffer = null
        if (uri != null && text != null) vm.viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    require(uri.scheme == "content")
                    requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(text.toByteArray()) }
                }.isSuccess
            }
            vm.notice = if (saved) "Exported chat as plain Markdown." else "Export failed. Your original chat is intact."
        }
    }
    TextButton(onClick = { vm.exportBuffer = vm.chat.transcript(); writer.launch("Auvia-chat.md") }) { Text("Export") }
}
