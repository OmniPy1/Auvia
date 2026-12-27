package dev.auvia

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Composer(vm: AuviaModel, go: (Place) -> Unit, sent: () -> Unit) {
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
    val scans = scanActions(vm)
    val anyFile = anyFilePicker(vm)
    val choosePdf = pdfPicker(vm)
    val upload = webFilePicker(vm)
    var expanded by rememberSaveable { mutableStateOf(false) }
    val window = vm.window()
    val canEdit = !vm.busy && !vm.importing
    var showHighlights by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val dock = vm.state.dock
    Surface(Modifier.fillMaxWidth(), color = colors.surfaceContainerHigh,
        shape = if (dock.fieldRadius < 0) MaterialTheme.shapes.extraLarge else fieldShape(),
        border = BorderStroke(1.dp, colors.outlineVariant)) {
        Column(Modifier.padding(horizontal = 5.dp, vertical = 4.dp)) {
                BasicTextField(value = vm.draft, onValueChange = { if (it.length <= 12000) vm.draft = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 13.dp).heightIn(min = 44.dp).semantics { contentDescription = "Message Auvia" },
                    readOnly = !canEdit, minLines = if (expanded) 4 else 1, maxLines = if (expanded) 12 else 4,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary), decorationBox = { inner ->
                        Box(Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                            if (vm.draft.isEmpty()) Text("Message Auvia", color = colors.onSurface.copy(alpha = .66f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            inner()
                        }
                    })
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { focus.clearFocus(); menu = true }, enabled = canEdit) {
                    Icon(Icons.Rounded.Add, "Add or use a tool")
                }
                ChatModelMenu(vm, { go(Place.MODELS) }, Modifier.weight(1f))
                if (!vm.busy) TalkButton(vm, sent)
                if (vm.busy) IconButton(onClick = vm::stop) {
                    Icon(Icons.Rounded.Stop, "Stop generating")
                } else if (vm.draft.isNotBlank()) {
                    FilledIconButton(onClick = { focus.clearFocus(); sent(); vm.prepare() },
                        enabled = canEdit && !vm.listing) {
                        Icon(if (vm.localOnly) Icons.Rounded.ArrowUpward else Icons.Rounded.Visibility,
                            if (vm.localOnly) "Send on device" else "Review remote request")
                    }
                }
            }
            vm.attachment?.let { file ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(file.label, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { vm.dismiss(); vm.attachment = null; vm.notice = "" }) { Text("Detach") }
                }
            }
            if (expanded) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { go(Place.MODELS) }, enabled = canEdit) {
                        Text(if (vm.localOnly) "On device" else "Review first", style = MaterialTheme.typography.labelMedium)
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(if (expanded) Icons.Rounded.UnfoldLess else Icons.Rounded.UnfoldMore,
                            if (expanded) "Collapse composer" else "Expand composer")
                    }
                }
            }
            if (vm.localOnly && !vm.temporary && vm.state.useSummary && vm.draft.isNotBlank()) {
                TextButton(onClick = { go(Place.MEMORY) }) { Text("Personal memory on") }
            }
            if (vm.chat.turns.isNotEmpty() && vm.draft.isNotBlank()) {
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
    if (menu) AuviaSheet({ menu = false }) {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        SheetHeader({ menu = false }, "Close attachments") { Text("Add to chat") }
        SectionTabs(listOf("Files", "Tools"), tab) { tab = it }
        key(tab) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).enterPage(tab)) {
                if (tab == 0) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Photos" to Icons.Rounded.PhotoLibrary, "Camera" to Icons.Rounded.PhotoCamera,
                            "Text file" to Icons.Rounded.Description).forEachIndexed { i, (title, icon) ->
                            Surface(modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.large,
                                color = colors.surface, onClick = {
                                    menu = false
                                    when (i) {
                                        0 -> scans.photos()
                                        1 -> scans.camera()
                                        else -> runCatching { picker.launch(arrayOf("text/plain","text/markdown","text/csv")) }
                                            .onFailure { vm.notice = "No document picker available." }
                                    }
                                }) {
                                Column(Modifier.padding(horizontal = 4.dp, vertical = 18.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(icon, null, tint = colors.primary)
                                    Text(title, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                    SheetAction("Any file", Icons.Rounded.AttachFile) { menu = false; anyFile() }
                    SheetAction("Scan PDF page", Icons.Rounded.PictureAsPdf) { menu = false; choosePdf() }
                    SheetAction(if (vm.canAttach) "Upload whole file" else "Set up whole-file uploads",
                        Icons.Rounded.CloudUpload) {
                        menu = false
                        if (vm.canAttach) upload() else go(Place.MODELS)
                    }
                    Text("Preview ZIPs and excerpts locally. Whole files require a trusted Open WebUI server and its size limits.",
                        Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    Text("Scan Latin text on device. Use trusted PDFs only. ML Kit sends diagnostics and usage to Google.",
                        Modifier.padding(horizontal = 12.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                } else {
                    SheetAction("Insert a note", Icons.Rounded.Description) { menu = false; go(Place.NOTES) }
                    SheetAction(if (expanded) "Collapse composer" else "Expand composer", Icons.Rounded.UnfoldMore) {
                        menu = false
                        expanded = !expanded
                    }
                    if (!vm.temporary && vm.draft.isNotBlank()) {
                        SheetAction("Find key sentences offline", Icons.Rounded.Search) { menu = false; showHighlights = true }
                    }
                    listOf(Place.TOOLS, Place.MODELS, Place.AGENTS, Place.LABS, Place.WORKFLOWS, Place.ACTIVITY).forEach { place ->
                        ToolLine(place) { menu = false; go(place) }
                    }
                }
            }
        }
    }
    if (showHighlights && vm.draft.isNotBlank() && !vm.temporary) AuviaSheet({ showHighlights = false }) {
        SheetHeader({ showHighlights = false }) { Text("Key sentences") }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            var filter by remember { mutableStateOf("") }
            Text("Ranked by word frequency on this device.")
            OutlinedTextField(filter, { filter = it.take(100) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Focus on a topic") })
            val passages = remember(vm.draft, filter) { highlights(vm.draft, filter) }
            if (passages.isEmpty()) Text("No matching sentences.")
            passages.forEach { item ->
                androidx.compose.foundation.text.selection.SelectionContainer { Text("[" + item.position + "]  " + item.text) }
            }
            val summary = passages.joinToString("\n") { it.text }
            Button(enabled = summary.length in 1..4000 && vm.state.notes.size < 50, onClick = {
                vm.update(vm.state.copy(notes = listOf(summary) + vm.state.notes))
                vm.notice = "Saved highlights to Notes."
                showHighlights = false
            }) { Text("Save highlights") }
        }
    }
}

@Composable
internal fun SheetAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
                         enabled: Boolean = true, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().softTap(enabled = enabled, onClick = action)
        .heightIn(min = 52.dp).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        val color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .38f)
        Icon(icon, null, tint = color)
        Text(label, color = color)
    }
}

@Composable
internal fun ConversationLibrary(vm: AuviaModel, close: () -> Unit, go: (Place) -> Unit, selected: () -> Unit) {
    var deleting by remember { mutableStateOf<Conversation?>(null) }
    var editing by remember { mutableStateOf<Conversation?>(null) }
    val chats = vm.state.chats.filter { it.matches(vm.searchChats.trim()) }.sortedByDescending { it.pinned }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
        var slide by remember { mutableFloatStateOf(0f) }
        Row(Modifier.fillMaxSize()) {
        Surface(Modifier.fillMaxHeight().fillMaxWidth(.89f).enterPage("library", drawer = true)
            .graphicsLayer { translationX = slide * direction }
            .draggable(orientation = Orientation.Horizontal,
                state = rememberDraggableState { dx -> slide = (slide + direction * dx).coerceAtMost(0f) },
                onDragStopped = { speed ->
                    if (slide < -80f * density.density || speed * direction < -850f * density.density) close()
                    slide = 0f
                }), shape = androidx.compose.foundation.shape.RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp)) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(18.dp)) {
                var search by rememberSaveable { mutableStateOf(vm.searchChats.isNotEmpty()) }
                var pinnedOnly by rememberSaveable { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Auvia", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    IconButton(onClick = { search = !search; if (!search) vm.searchChats = "" }) {
                        Icon(Icons.Rounded.Search, "Search conversations")
                    }
                    IconButton(onClick = close) { Icon(Icons.Rounded.Close, "Close library") }
                }
                if (search) OutlinedTextField(vm.searchChats, { vm.searchChats = it.take(160) }, Modifier.fillMaxWidth(),
                    shape = fieldShape(), label = { Text("Search chats and folders") }, singleLine = true)
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    if (!search) item {
                        listOf(Place.PROJECTS, Place.TOOLS, Place.AGENTS, Place.MODELS, Place.NOTES).forEach { place ->
                            Row(Modifier.fillMaxWidth().softTap { go(place) }.heightIn(min = 50.dp).padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                Icon(place.mark.vector, null)
                                Text(if (place == Place.LAYOUT) "Customize" else place.title)
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth().padding(start = 8.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (pinnedOnly) "Pinned chats" else "Recent chats", Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.secondary)
                            IconButton(onClick = { pinnedOnly = !pinnedOnly }) {
                                Icon(if (pinnedOnly) Icons.Rounded.PushPin else Icons.Rounded.FilterList,
                                    if (pinnedOnly) "Show all chats" else "Show pinned only")
                            }
                        }
                    }
                    val shown = chats.filter { !pinnedOnly || it.pinned }
                    if (shown.isEmpty()) item { Text("No conversations here yet.", Modifier.padding(10.dp)) }
                    items(shown, key = { it.id }) { c ->
                        var more by remember { mutableStateOf(false) }
                        Row(Modifier.fillMaxWidth().background(if (c.id == vm.chat.id) MaterialTheme.colorScheme.surfaceContainerHigh
                            else androidx.compose.ui.graphics.Color.Transparent, MaterialTheme.shapes.medium)
                            .softTap { vm.open(c); selected() }.padding(start = 8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val details = listOfNotNull(if (c.pinned) "Pinned" else null, c.folder.ifBlank { null },
                                    if (c.draft.isNotBlank()) "Draft" else null).joinToString(" · ")
                                if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodySmall)
                            }
                            Box {
                                IconButton(onClick = { more = true }) { Icon(Icons.Rounded.MoreHoriz, "Manage " + c.label) }
                                DropdownMenu(more, { more = false }) {
                                    DropdownMenuItem(text = { Text(if (c.pinned) "Unpin" else "Pin") }, onClick = {
                                        more = false
                                        vm.update(vm.state.copy(chats = vm.state.chats.map { if (it.id == c.id) it.copy(pinned = !it.pinned) else it }))
                                    })
                                    DropdownMenuItem(text = { Text("Organize") }, onClick = { more = false; editing = c })
                                    DropdownMenuItem(text = { Text("Delete") }, onClick = { more = false; deleting = c })
                                }
                            }
                        }
                    }
                }
                if (vm.temporary) Text("Opening a different chat discards temporary messages.", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { go(Place.STUDIO) }) { Icon(Icons.Rounded.Settings, "Settings") }
                    IconButton(onClick = { vm.open(privateChat = true); selected() }) { Icon(Icons.Rounded.Timer,"Temporary chat") }
                    Button(onClick = { vm.open(); selected() }) { Text("New chat") }
                }
            }
        }
        Box(Modifier.fillMaxHeight().weight(1f).clickable(onClickLabel = "Dismiss drawer", onClick = close))
        }
    }
    deleting?.let { c ->
        ActionSheet(scrollBody = true, onDismissRequest = { deleting = null }, title = { Text("Delete this chat?") },
            text = { Text("Removes this conversation and draft from this device. Other branches, exported copies and remote data are unaffected.") },
            confirmButton = { TextButton(onClick = { vm.remove(c); deleting = null }) { Text("Delete chat") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep") } })
    }
    editing?.let { c ->
        ActionSheet(onDismissRequest = { editing = null }, title = { Text("Organize conversation") },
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
    SheetAction("Share", Icons.Rounded.Share) {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(intent, "Share response"))
    }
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
    SheetAction("Export chat", Icons.Rounded.Download) { vm.exportBuffer = vm.chat.transcript(); writer.launch("Auvia-chat.md") }
}
