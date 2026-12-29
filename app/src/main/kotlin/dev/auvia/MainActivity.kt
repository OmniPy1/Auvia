package dev.auvia

import android.os.Bundle
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private val vm: AuviaModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { WorkspaceScreen(vm) }
    }
    override fun onResume() {
        super.onResume()
        vm.foreground = true
    }
    override fun onPause() {
        vm.foreground = false
        super.onPause()
    }
    override fun onStop() {
        vm.flush()
        if (!isChangingConfigurations || vm.voice.capturing) vm.stopVoice()
        super.onStop()
    }
}

@Composable
private fun WorkspaceScreen(vm: AuviaModel) {
    val state = vm.state
    var page by rememberSaveable { mutableStateOf(Place.CHAT) }
    var initialized by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vm.loaded) {
        if (vm.loaded && !initialized) {
            page = vm.state.dock.start
            initialized = true
        }
    }
    var fromStudio by rememberSaveable { mutableStateOf(false) }
    var travel by remember { mutableIntStateOf(0) }
    var searching by rememberSaveable(vm.chat.id) { mutableStateOf(false) }
    var searchDrawer by rememberSaveable { mutableStateOf(false) }
    var hover by remember { mutableStateOf<Shortcut?>(null) }
    val focus = LocalFocusManager.current
    val panels = rememberSaveableStateHolder()
    val chatList = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var library by rememberSaveable { mutableStateOf(false) }
    fun open(next: Place, nested: Boolean = false) {
        focus.clearFocus()
        fromStudio = nested && next != Place.CHAT
        val tabs = state.dock.tabs.map { it.place }
        travel = if (page in tabs && next in tabs) tabs.indexOf(next).compareTo(tabs.indexOf(page)) else 0
        page = next
    }
    fun drawer(search: Boolean) {
        if (!vm.loaded || vm.busy || vm.importing) return
        focus.clearFocus()
        searchDrawer = search
        library = true
    }
    fun returnToDraft() {
        open(Place.CHAT)
        scope.launch { chatList.scrollToItem(0) }
    }
    BackHandler(page != Place.CHAT) { open(if (fromStudio) Place.STUDIO else Place.CHAT) }
    AuviaTheme(state) {
        val accent = MaterialTheme.colorScheme.primary
        Surface(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.safeDrawingPadding().imePadding()) {
                val showDock = vm.loaded && !(state.dock.fullChat && page == Place.CHAT)
                val wide = maxWidth >= 680.dp
                val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                val compact = maxHeight < 410.dp || maxWidth < 360.dp ||
                    LocalDensity.current.fontScale * state.appearance.typePercent > 125f
                Row(Modifier.fillMaxSize()) {
                    if (wide && showDock) Box(Modifier.align(Alignment.CenterVertically)) {
                        FloatingDock(true, page, state.dock, onHover = { hover = it }) { open(it) }
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(Modifier.weight(1f).widthIn(max = 760.dp).fillMaxWidth()) {
                            WorkspaceHeader(vm, page, compact, back = { open(if (fromStudio) Place.STUDIO else Place.CHAT) },
                                library = { drawer(it) }, open = { open(it) }, find = {
                                    searching = true
                                    scope.launch { chatList.scrollToItem(0) }
                                }, jump = { index ->
                                    searching = false
                                    vm.finding = ""
                                    scope.launch {
                                        withFrameNanos { }
                                        chatList.scrollToItem(index.coerceIn(0, vm.chat.turns.size))
                                    }
                                })
                            Column(Modifier.heightIn(max = this@BoxWithConstraints.maxHeight * .24f)
                                .verticalScroll(rememberScrollState())) {
                                if (vm.storage.isNotEmpty() && vm.storage != "Saving locally…") {
                                    Text(vm.storage, color = MaterialTheme.colorScheme.secondary)
                                    if (vm.loaded) TextButton(onClick = { vm.update(state) }) { Text("Retry save") }
                                }
                                if (vm.notice.isNotBlank()) {
                                    TextButton(onClick = { vm.notice = "" }) { Text(vm.notice + "   Dismiss") }
                                }
                                VoiceStatus(vm)
                            }
                            // Give the whole rendered surface a fresh identity. Retain only the
                            // destination's saveable state, never the previous page's drawing layers.
                            val destination = page
                            if (vm.loaded) key(destination) {
                                PageSurface(destination, state.dock, hover, !keyboard && !library && !vm.voice.running,
                                    open = { open(it) }, drawer = { drawer(false) }) {
                                    panels.SaveableStateProvider(destination.name) {
                                        Column(Modifier.fillMaxSize().enterPage(destination, travel = travel)) {
                                            val list = rememberLazyListState()
                                            when (destination) {
                                                Place.CHAT -> Chat(vm, chatList, searching, { searching = it }) { open(it) }
                                                Place.PROJECTS -> ProjectHub(vm) { returnToDraft() }
                                                Place.WORKFLOWS -> WorkflowStudio(vm)
                                                Place.TOOLS -> Workbenches(vm) { returnToDraft() }
                                                Place.CENTER -> CommandCenter(vm, list) { open(it) }
                                                Place.NOTES -> Notes(vm, list) { returnToDraft() }
                                                Place.ACTIVITY -> ActivityLog(vm, list)
                                                Place.STUDIO -> StudioHome(vm, list) { open(it, true) }
                                                Place.LAYOUT -> NavigationEditor(vm, list)
                                                else -> ToolScreen(vm, list, destination) { open(it) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        if (!wide && !keyboard && showDock) {
                            val fill = if (page == Place.CHAT) MaterialTheme.colorScheme.surfaceContainerLow
                                else MaterialTheme.colorScheme.surface
                            Box(Modifier.fillMaxWidth().background(fill), contentAlignment = Alignment.Center) {
                                FloatingDock(false, page, state.dock, onHover = { hover = it }) { open(it) }
                            }
                        }
                    }
                }
            }
            if (library) ConversationLibrary(vm, searchOnOpen = searchDrawer, close = { library = false }, go = { library = false; open(it) }) {
                library = false
                returnToDraft()
            }
            vm.lookup?.let { LookupSheet(vm, it) }
            vm.pending?.let { request ->
                ActionSheet(onDismissRequest = vm::dismiss, title = { Text("Review this request") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(request.origin + request.route.chatPath, color = accent)
                            Text("Model · " + request.model)
                            if (request.route == Route.WEBUI) {
                                Text("Uses the session API key for this Open WebUI server.")
                                vm.attachment?.let { file ->
                                    Text("Upload entire file · " + file.label, color = accent)
                                    Text(file.host + "/api/v1/files/")
                                    Text("All bytes including hidden data will be sent to the server for indexing. It may forward data and retain copies even on failure. Remove uploads in Open WebUI. The model can receive excerpts. Charges may apply.")
                                }
                            }
                            if (request.route == Route.ROUTER) {
                                val offer = vm.offers.find { it.id == request.model }
                                Text(offer?.rates.orEmpty(), color = accent)
                                Text("Uses your saved OpenRouter key. The prompt goes to OpenRouter and its selected provider. Listed rates cap routing for text, up to 2,048 output tokens. Additional fees and provider retention may apply. Check your key’s spending limit.")
                            }
                            if (request.route == Route.ROUTER) Text("Review the exact message, including any history and instructions.")
                            else Text("The server receives the exact text below, including any selected history and assistant instructions. Its cost, retention and onward processing are unknown. Only use a trusted server.")
                            HorizontalDivider(Modifier.padding(vertical = 12.dp))
                            Text(request.prompt)
                        }
                    }, confirmButton = { Button(onClick = vm::confirm) { Text(if (request.attachmentId != null) "Upload and send once" else if (request.route == Route.ROUTER && vm.offers.find { it.id == request.model }?.free != true) "Approve paid request" else "Send once") } },
                    dismissButton = { TextButton(onClick = vm::dismiss) { Text("Cancel") } })
            }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.headlineMedium,
    fontWeight = FontWeight.Medium)

@Composable
private fun Chat(vm: AuviaModel, list: LazyListState, search: Boolean, setSearch: (Boolean) -> Unit, go: (Place) -> Unit) {
    val chat = vm.chat
    val turns = chat.turns
    val scope = rememberCoroutineScope()
    fun top() { scope.launch { list.scrollToItem(0) } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val available = maxHeight
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (turns.isEmpty() && !vm.busy && vm.partial.isBlank()) {
                    Welcome(vm, go)
                } else {
                    ConversationFeed(vm, list, search, setSearch) { top() }
                }
            }
            Column(Modifier.fillMaxWidth().heightIn(max = (available * .6f).coerceAtLeast(96.dp))
                .verticalScroll(rememberScrollState())) {
                Composer(vm, go) { top() }
            }
        }
    }
}

@Composable
private fun ConversationFeed(vm: AuviaModel, list: LazyListState, search: Boolean, setSearch: (Boolean) -> Unit, top: () -> Unit) {
    val chat = vm.chat
    val turns = chat.turns
    var options by rememberSaveable(chat.id) { mutableStateOf<Int?>(null) }

    var note by rememberSaveable(chat.id) { mutableStateOf<Int?>(null) }
    if (!vm.temporary) note?.let { index ->
        turns.getOrNull(index)?.let { AnswerNote(vm, it) { note = null } }
    }
    options?.let { index ->
        turns.getOrNull(index)?.let { turn ->
            AuviaSheet({ options = null }) {
                SheetHeader({ options = null }) { Text("Response") }
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    SheetAction("Reuse question", Icons.Rounded.ContentCopy, vm.draft.isEmpty() && !vm.busy && !vm.importing) {
                        options = null; vm.draft = turn.question; top()
                    }
                    if (!vm.temporary) {
                        SheetAction("Edit a copy in Notes", Icons.Rounded.EditNote, !vm.busy && !vm.importing) {
                            options = null
                            note = index
                        }
                        SheetAction("Edit in branch", Icons.Rounded.Edit, !vm.busy && !vm.importing) {
                            options = null; vm.fork(index, false); top()
                        }
                        SheetAction("Regenerate", Icons.Rounded.Refresh, !vm.busy && !vm.importing) {
                            options = null; vm.fork(index, true); top()
                        }
                    }
                    ShareResponse(turn.answer)
                    HorizontalDivider()
                    SheetAction("Search this chat", Icons.Rounded.Search) { options = null; setSearch(true); top() }
                    ExportChat(vm)
                    SheetAction("Forget turn", Icons.Rounded.Delete, !vm.busy) { options = null; vm.forgetTurn(index) }
                    if (turn.milliseconds > 0) Text("First text " + turn.firstTextMs + " ms  ·  Total " + turn.milliseconds + " ms",
                        Modifier.padding(16.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    LazyColumn(state = list, reverseLayout = true, modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(vm.state.dock.gap.dp, Alignment.Bottom),
        contentPadding = PaddingValues(vertical = 8.dp)) {
        item(key = "stream") {
            if (vm.benchmark.running) Text(vm.benchmark.status)
            else if (vm.teamBusy) Text(vm.teamStatus)
            else if (vm.busy || vm.partial.isNotBlank()) Column {
                if (vm.busy) ThinkingWave(vm.state.voice)
                else Text("Incomplete · excluded from history", color = MaterialTheme.colorScheme.primary)
                if (vm.partial.isNotBlank()) ResponseText(vm.partial)
            }
        }
        if (turns.isNotEmpty() && (search || vm.finding.isNotEmpty())) item(key = "search") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SearchPill(vm.finding, { vm.finding = it.take(150) }, "Search this chat", Modifier.weight(1f), autoFocus = true)
                TextButton(onClick = { setSearch(false); vm.finding = "" }) { Text("Done") }
            }
            if (vm.finding.isNotEmpty()) Text(turns.count {
                it.question.contains(vm.finding, true) || it.answer.contains(vm.finding, true)
            }.toString() + " matching turns", style = MaterialTheme.typography.labelMedium)
        }
        itemsIndexed(turns.asReversed(), key = { index, _ -> chat.id + ":" + (turns.lastIndex - index) }) { position, turn ->
            val index = turns.lastIndex - position
            if (turn.question.contains(vm.finding, true) || turn.answer.contains(vm.finding, true)) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(Modifier.align(Alignment.End).wrapContentWidth(Alignment.End), shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.secondaryContainer) {
                        SelectionContainer { Text(turn.question, Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) }
                    }
                    Text(turn.via, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    AnswerWithSources(turn)
                    Row {
                        IconButton(onClick = { vm.read(turn.answer) }) { Icon(Icons.Rounded.VolumeUp, "Read aloud") }
                        IconButton(onClick = { options = index }) { Icon(Icons.Rounded.MoreHoriz, "Response actions") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Notes(vm: AuviaModel, list: LazyListState, openChat: () -> Unit) {
    var edit by vm.noteDraft
    var search by vm.searchQuery
    val notes = vm.state.notes
    val focus = LocalFocusManager.current
    var revealNewNote by remember { mutableStateOf(false) }
    LaunchedEffect(revealNewNote) {
        if (revealNewNote && notes.isNotEmpty()) {
            list.scrollToItem(3) // Title, composer, search, then the newest note.
            revealNewNote = false
        }
    }
    var editing by remember { mutableIntStateOf(-1) }
    var before by remember { mutableStateOf("") }
    var revised by remember { mutableStateOf("") }
    if (editing >= 0) {
        val unchanged = notes.getOrNull(editing) == before
        ActionSheet(onDismissRequest = { editing = -1 },
            title = { Text("Edit note") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(revised, { revised = it.take(4000) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Note text") }, maxLines = 7)
                    Text(if (unchanged) "Existing copies in chats and exports stay unchanged." else "Notes have changed. Reopen the note.")
                }
            },
            confirmButton = {
                TextButton(enabled = unchanged && revised.isNotBlank() && revised.trim() != before, onClick = {
                    if (vm.state.notes == notes && notes.getOrNull(editing) == before) {
                        vm.update(vm.state.copy(notes = notes.mapIndexed { i, item -> if (i == editing) revised.trim() else item }))
                        editing = -1
                    }
                }) { Text("Save changes") }
            }, dismissButton = { TextButton(onClick = { editing = -1 }) { Text("Cancel") } })
    }
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(vm.state.dock.gap.dp)) {
        item { Title("Private notes") }
        item {
            AuviaPanel {
                Text("Notes stay on this device. Add one to a prompt to use it with a model.")
                OutlinedTextField(edit, { edit = it.take(4000) }, Modifier.fillMaxWidth(), shape = fieldShape(),
                    label = { Text("New note") }, maxLines = 6)
                Button(enabled = edit.isNotBlank() && notes.size < 50, onClick = {
                    focus.clearFocus()
                    search = ""
                    vm.update(vm.state.copy(notes = listOf(edit.trim()) + notes))
                    revealNewNote = true
                    edit = ""
                }) { Text("Save note  ·  " + notes.size + "/50") }
            }
        }
        if (notes.isNotEmpty()) item {
            SearchPill(search, { search = it.take(160) }, "Search notes")
        }
        itemsIndexed(notes) { i, note ->
            if (note.contains(search, ignoreCase = true)) AuviaPanel {
                SelectionContainer { Text(note) }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(enabled = !vm.busy && vm.draft.length + note.length < 12000, onClick = {
                        vm.draft = (vm.draft + "\n" + note).trim()
                        openChat()
                    }) { Text("Add to prompt") }
                    TextButton(onClick = {
                        before = note
                        revised = note
                        editing = i
                    }) { Text("Edit note") }
                    TextButton(onClick = {
                        vm.update(vm.state.copy(notes = notes.filterIndexed { index, _ -> index != i }))
                    }) { Text("Delete note") }
                }
            }
        }
    }
}

@Composable
private fun ActivityLog(vm: AuviaModel, list: LazyListState) {
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(vm.state.dock.gap.dp)) {
        item { AuviaPanel { BackgroundSkills(vm) } }
        item {
            AuviaPanel {
                Text(if (vm.benchmark.running) vm.benchmark.status else if (vm.teamBusy) "On-device team" else if (vm.busy) "Generating an answer" else "No active request")
                TeamResults(vm)
                Text("The latest 60 events are stored locally without prompt text.")
                if (vm.busy) Button(onClick = vm::stop) { Text("Stop request") }
                TextButton(enabled = vm.state.events.isNotEmpty() && !vm.busy,
                    onClick = { vm.update(vm.state.copy(events = emptyList())) }) { Text("Clear history") }
            }
        }
        items(vm.state.events) { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun ToolScreen(vm: AuviaModel, list: LazyListState, page: Place, go: (Place) -> Unit) {
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(vm.state.dock.gap.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
        item {
            if (page == Place.VOICE) VoiceControls(vm) else AuviaPanel {
                when (page) {
                    Place.MODELS -> ModelControls(vm, { go(Place.VOICE) }) { go(Place.CHAT) }
                    Place.MEMORY -> PersonalContext(vm, go)
                    Place.IDENTITY -> IdentityControls(vm)
                    Place.AGENTS -> AgentStudio(vm)
                    Place.LABS -> LabsControls(vm)
                    Place.GITHUB -> GitHubControls(vm)
                    Place.CONNECTORS -> ConnectorsDirectory(vm, go)
                    Place.BENCHMARK -> BenchmarkControls(vm)
                    Place.BACKUPS -> BackupControls(vm)
                    Place.DEVICE -> DevicePanel()
                    else -> error("Unexpected tool")
                }
            }
        }
    }
}

@Composable
private fun ModelControls(vm: AuviaModel, voice: () -> Unit, chat: () -> Unit) {
    SectionTabs(listOf("On device", "Online"), if (vm.localOnly) 0 else 1,
        enabled = !vm.busy && !vm.listing && !vm.keyBusy && !vm.deviceModels.installing) {
        if (vm.localOnly != (it == 0)) vm.setLocal(it == 0)
    }
    if (vm.localOnly) {
        Text("Offline · No server, sign-in or API key", color = MaterialTheme.colorScheme.primary)
        LocalCatalog(vm, chat)
    }
    if (vm.localOnly) {
        Text("Android AICore · No cloud fallback", style = MaterialTheme.typography.labelLarge)
        Text("Gemini Nano · " + vm.availability)
        if (vm.availability == "Ready" && vm.state.weightId.isNotEmpty()) {
            TextButton(onClick = { vm.useDevice("") }) { Text("Use Gemini Nano") }
        }
        OutlinedButton(enabled = !vm.probing && !vm.busy, onClick = { vm.checkDevice(false) }) {
            Text("Check availability")
        }
        if (vm.availability == "Download available") {
            Text("AICore may download a large model. Use Wi-Fi and check free space first.")
            Button(enabled = !vm.busy, onClick = { vm.checkDevice(true) }) { Text("Download model") }
        }
    } else {
        val enabled = !vm.busy && !vm.listing && !vm.keyBusy && !vm.importing
        if (vm.state.provider == Route.ROUTER) {
            RouterMarket(vm, chat, voice)
            var advanced by remember { mutableStateOf(false) }
            TextButton(enabled = enabled, onClick = { advanced = true }) { Text("Advanced connections") }
            if (advanced) AuviaSheet({ advanced = false }) {
                SheetHeader({ advanced = false }) { Text("Custom connection") }
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Text("Only for an existing server. Switching clears the current model. Your OpenRouter key stays separate.")
                    listOf(Route.WEBUI, Route.OLLAMA, Route.LLAMA).forEach { route ->
                        SheetAction(route.label, Icons.Rounded.Settings, enabled) {
                            advanced = false
                            vm.switchProtocol(route)
                        }
                    }
                }
            }
            return
        }
        Text("Advanced · " + vm.state.provider.label, style = MaterialTheme.typography.titleMedium)
        Text("Switching clears the server address, session and model.", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(enabled = enabled, onClick = { vm.switchProtocol(Route.ROUTER) }) {
            Text("Use OpenRouter instead")
        }
        listOf(Route.WEBUI, Route.OLLAMA, Route.LLAMA).forEach { route ->
            Row(Modifier.fillMaxWidth().softTap(enabled = enabled) { vm.switchProtocol(route) },
                verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = vm.state.provider == route, onClick = null, modifier = Modifier.padding(12.dp))
                Text(route.label)
            }
        }
        if (vm.state.provider != Route.WEBUI) Text("Use a trusted private HTTPS server. Changing protocol clears the server and model. No credentials are sent. The endpoint and model are saved after a regular request.")
        OutlinedTextField(vm.origin, { vm.changeOrigin(it.take(256)) }, Modifier.fillMaxWidth(), shape = fieldShape(),
            label = { Text("HTTPS origin") }, singleLine = true, enabled = !vm.busy && !vm.listing,
            placeholder = { Text("https://your-server.example") })
        if (vm.state.provider == Route.WEBUI) WebKey(vm)
        OutlinedTextField(vm.model, { vm.model = it.take(128) }, Modifier.fillMaxWidth(), shape = fieldShape(),
            label = { Text("Installed model name") }, singleLine = true, enabled = !vm.busy && !vm.listing)
    }
    if (!vm.localOnly) {
        if (vm.state.provider == Route.WEBUI) Text("Discovery sends your session key to the selected server. No draft or file is included.")
        else Text("Discovery contacts this server without sending your draft. Listed models may use cloud processing. A protected server may require a key which this mode cannot supply.")
        if (vm.state.provider == Route.OLLAMA) {
            Text("For publisher-described uncensored models, look for dolphin-llama3 or dolphin-mistral on your server. Availability depends on installation.")
        }
        OutlinedButton(enabled = !vm.busy && !vm.listing && vm.origin.isNotBlank(), onClick = vm::discover) {
            Text(if (vm.listing) "Checking…" else "List server models")
        }
        if (vm.models.isNotEmpty()) {
            var menu by remember { mutableStateOf(false) }
            var search by remember { mutableStateOf("") }
            var group by remember { mutableStateOf(Listing.ALL) }
            OutlinedTextField(search, { search = it.take(128) }, Modifier.fillMaxWidth(),
                shape = fieldShape(), singleLine = true, label = { Text("Search server models") })
            ListingFilter(group) { group = it }
            val names = vm.models.filter { it.contains(search.trim(),true) && group.includes(taggedModel(it + " " + vm.descriptions[it].orEmpty())) }
            Box {
                Button(onClick = { menu = true }, enabled = !vm.busy && names.isNotEmpty()) { Text("Select model · " + names.size) }
                DropdownMenu(menu, { menu = false }, Modifier.heightIn(max = 300.dp)) {
                    names.forEach { name -> DropdownMenuItem(text = { Text(name) },
                        onClick = { vm.model = name; menu = false }) }
                }
            }
        }
    }
    ModelGuide(vm, voice)
    Button(onClick = chat) { Text("Back to chat") }
}
