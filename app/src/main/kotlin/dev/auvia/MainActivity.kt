package dev.auvia

import android.os.Bundle
import android.view.WindowManager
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
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        setContent { WorkspaceScreen(vm) }
    }
    override fun onStop() {
        if (!isChangingConfigurations) vm.stopVoice()
        super.onStop()
    }
}

private val colors = listOf(Color(0xFFC2B3DC), Color(0xFFD4A8BA), Color(0xFFA8C8E1), Color(0xFFB1C8B1), Color(0xFF8FCAC0))
private val labels = listOf("Chat", "Notes", "Activity", "Studio")
private val icons = listOf(Icons.Rounded.Forum, Icons.Rounded.Bookmarks, Icons.Rounded.Timeline, Icons.Rounded.Tune)

@Composable
private fun WorkspaceScreen(vm: AuviaModel) {
    val state = vm.state
    val accent by animateColorAsState(colors[state.palette], label = "Accent")
    val base by animateColorAsState(if (state.black) Color.Black else Color(0xFF151519), label = "Canvas")
    var page by rememberSaveable { mutableIntStateOf(0) }
    val histories = listOf(rememberLazyListState(), rememberLazyListState(), rememberLazyListState(), rememberLazyListState())
    BackHandler(page != 0) { page = 0 }
    MaterialTheme(colorScheme = darkColorScheme(
        background = base, surface = base, primary = accent, secondary = Color(0xFF8FCAC0),
        onPrimary = Color(0xFF211F27), onSurface = Color(0xFFF5EFE4), onBackground = Color(0xFFF5EFE4),
        surfaceVariant = Color(0xFF24242C), secondaryContainer = accent.copy(alpha = .21f),
        onSecondaryContainer = accent
    )) {
        Surface(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.safeDrawingPadding().imePadding()) {
                val wide = maxWidth >= 680.dp
                Row(Modifier.fillMaxSize()) {
                    if (wide) NavigationRail {
                        Spacer(Modifier.height(24.dp))
                        labels.forEachIndexed { i, title ->
                            NavigationRailItem(page == i, { page = i },
                                { Icon(icons[i], null) }, label = { Text(title) })
                        }
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(Modifier.weight(1f).widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 20.dp)) {
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Image(painterResource(R.drawable.auvia), null, Modifier.size(44.dp))
                                Text("Auvia", Modifier.weight(1f).padding(start = 6.dp),
                                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                                if (vm.busy) Button(onClick = vm::stop) { Text("Stop") }
                                else TextButton(onClick = { page = 3 }) {
                                    Text(if (vm.localOnly) "On device" else "Ollama")
                                }
                            }
                            if (vm.storage.isNotEmpty() && vm.storage != "Saving locally…") {
                                Text(vm.storage, color = MaterialTheme.colorScheme.secondary)
                                if (vm.loaded) TextButton(onClick = { vm.update(state) }) { Text("Retry save") }
                            }
                            if (vm.notice.isNotBlank()) {
                                TextButton(onClick = { vm.notice = "" }) { Text(vm.notice + "   Dismiss") }
                            }
                            if (vm.loaded) when (page) {
                                0 -> Chat(vm, histories[0]) { page = 3 }
                                1 -> Notes(vm, histories[1]) { page = 0 }
                                2 -> ActivityLog(vm, histories[2])
                                else -> Appearance(vm, histories[3]) { page = 0 }
                            }
                        }
                        if (!wide) NavigationBar(windowInsets = WindowInsets(0,0,0,0)) {
                            labels.forEachIndexed { i, title ->
                                NavigationBarItem(page == i, { page = i }, { Icon(icons[i], null) },
                                    label = { Text(title) })
                            }
                        }
                    }
                }
            }
            vm.pending?.let { request ->
                AlertDialog(onDismissRequest = vm::dismiss, title = { Text("Review this request") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(request.origin + "/api/chat", color = accent)
                            Text("Model · " + request.model)
                            Text("The server receives the text below. Its cost, retention and onward processing are unknown. Only use a trusted server.")
                            HorizontalDivider(Modifier.padding(vertical = 12.dp))
                            Text(request.prompt)
                        }
                    }, confirmButton = { Button(onClick = vm::confirm) { Text("Send once") } },
                    dismissButton = { TextButton(onClick = vm::dismiss) { Text("Cancel") } })
            }
        }
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.headlineMedium,
    fontWeight = FontWeight.Medium)

@Composable
private fun Chat(vm: AuviaModel, list: LazyListState, settings: () -> Unit) {
    val turns = vm.state.turns
    LaunchedEffect(turns.firstOrNull()) {
        if (turns.isNotEmpty() && !vm.busy && vm.draft.isEmpty() && list.firstVisibleItemIndex == 0) list.scrollToItem(0)
    }
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(vertical = 12.dp)) {
        item {
            Title(if (turns.isEmpty()) "What’s on your mind?" else "Ask something new")
            Text("Your AI. Your models. Your rules.", color = MaterialTheme.colorScheme.secondary)
        }
        item {
            Panel {
                OutlinedTextField(vm.draft, { vm.draft = it.take(12000) }, Modifier.fillMaxWidth(),
                    enabled = !vm.busy, minLines = 3, maxLines = 8,
                    placeholder = { Text("Write a question or draft an idea…") },
                    shape = RoundedCornerShape(18.dp))
                Text(if (vm.localOnly) "Gemini Nano • needs a supported, ready device"
                    else vm.model.ifBlank { "Choose an Ollama model" },
                    style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = settings, enabled = !vm.busy) { Text("Model") }
                    Button(onClick = vm::prepare, enabled = !vm.busy && vm.draft.isNotBlank()) {
                        Text(if (vm.localOnly) "Ask" else "Review")
                    }
                }
                if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Only this prompt is used. The latest 20 answers stay on this device.",
                    style = MaterialTheme.typography.bodySmall)
            }
        }
        if (vm.draft.isNotBlank()) item {
            var show by remember { mutableStateOf(false) }
            TextButton(onClick = { show = !show }) { Text(if (show) "Close highlights" else "Find key sentences offline") }
            if (show) {
                var filter by remember { mutableStateOf("") }
                Panel {
                    Text("Text Studio", style = MaterialTheme.typography.titleLarge)
                    Text("Sentence ranking by word frequency. No AI or network. Numbers refer to your draft.")
                    OutlinedTextField(filter, { filter = it.take(100) }, label = { Text("Focus on a topic") })
                    val passages = remember(vm.draft, filter) { highlights(vm.draft, filter) }
                    if (passages.isEmpty()) Text("No matching sentences.")
                    passages.forEach { item ->
                        SelectionContainer { Text("[" + item.position + "]  " + item.text) }
                    }
                    val summary = passages.joinToString("\n") { it.text }
                    Button(enabled = summary.length in 1..4000 && vm.state.notes.size < 50,
                        onClick = {
                            vm.update(vm.state.copy(notes = listOf(summary) + vm.state.notes))
                            vm.notice = "Saved highlights to Notes."
                        }) { Text("Save highlights") }
                }
            }
        }
        if (turns.isEmpty()) item {
            Text("Try a starting point", style = MaterialTheme.typography.titleMedium)
            listOf("Plan my week" to "Help me plan this week. My priorities are ",
                "Refine a draft" to "Make this draft clear and warm while preserving my meaning.\n",
                "Explore an idea" to "Give me three approaches to this problem and explain the tradeoffs.\n"
            ).forEach { (name, text) ->
                TextButton(onClick = { vm.draft = text }, enabled = vm.draft.isEmpty() && !vm.busy) { Text(name) }
            }
        }
        itemsIndexed(turns) { index, turn ->
            Panel {
                Text(turn.via, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(turn.question, fontWeight = FontWeight.Bold)
                SelectionContainer { Text(turn.answer) }
                Row {
                    TextButton(onClick = { vm.read(turn.answer) }) { Text("Read aloud") }
                    TextButton(onClick = vm::stopVoice) { Text("Stop audio") }
                }
                Row {
                    TextButton(enabled = vm.draft.isEmpty() && !vm.busy, onClick = { vm.draft = turn.question }) { Text("Reuse") }
                    TextButton(onClick = {
                        vm.stopVoice()
                        vm.update(vm.state.copy(turns = turns.filterIndexed { i, _ -> i != index }))
                    }) { Text("Forget turn") }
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
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { Title("Private notes") }
        item {
            Panel {
                Text("Notes stay on this device. Add one to a prompt to use it with a model.")
                OutlinedTextField(edit, { edit = it.take(4000) }, Modifier.fillMaxWidth(),
                    label = { Text("New note") }, maxLines = 6)
                Button(enabled = edit.isNotBlank() && notes.size < 50, onClick = {
                    vm.update(vm.state.copy(notes = listOf(edit.trim()) + notes))
                    edit = ""
                }) { Text("Save note  ·  " + notes.size + "/50") }
            }
        }
        if (notes.isNotEmpty()) item {
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Search notes") })
        }
        itemsIndexed(notes) { i, note ->
            if (note.contains(search, ignoreCase = true)) Panel {
                SelectionContainer { Text(note) }
                Row {
                    TextButton(enabled = !vm.busy && vm.draft.length + note.length < 12000, onClick = {
                        vm.draft = (vm.draft + "\n" + note).trim()
                        openChat()
                    }) { Text("Add to prompt") }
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
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Title("Activity") }
        item {
            Panel {
                Text(if (vm.busy) "Generating an answer" else "No active request")
                Text("The latest 60 events are stored locally without prompt text. This build runs no scheduled jobs.")
                if (vm.busy) Button(onClick = vm::stop) { Text("Stop request") }
                TextButton(enabled = vm.state.events.isNotEmpty() && !vm.busy,
                    onClick = { vm.update(vm.state.copy(events = emptyList())) }) { Text("Clear history") }
            }
        }
        items(vm.state.events) { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun Appearance(vm: AuviaModel, list: LazyListState, chat: () -> Unit) {
    val s = vm.state
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Title("Studio") }
        item {
            Panel {
                Text("Model", style = MaterialTheme.typography.titleLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("On-device generation only", Modifier.weight(1f))
                    Switch(vm.localOnly, { vm.localOnly = it }, enabled = !vm.busy)
                }
                if (vm.localOnly) {
                    Text("Use Gemini Nano through Android’s AICore service. Availability varies by device. There is no automatic cloud fallback.")
                    Text("Gemini Nano · " + vm.availability)
                    OutlinedButton(enabled = !vm.probing && !vm.busy, onClick = { vm.checkDevice(false) }) {
                        Text("Check availability")
                    }
                    if (vm.availability == "Download available") {
                        Text("AICore may download a large model. Use Wi-Fi and check free space first.")
                        Button(enabled = !vm.busy, onClick = { vm.checkDevice(true) }) { Text("Download model") }
                    }
                } else {
                    Text("Use a trusted Ollama server over HTTPS. No tokens or passwords. These fields last for this session.")
                    OutlinedTextField(vm.origin, { vm.origin = it.take(256) }, Modifier.fillMaxWidth(),
                        label = { Text("HTTPS origin") }, singleLine = true, enabled = !vm.busy,
                        placeholder = { Text("https://your-server.example") })
                    OutlinedTextField(vm.model, { vm.model = it.take(128) }, Modifier.fillMaxWidth(),
                        label = { Text("Installed model name") }, singleLine = true, enabled = !vm.busy)
                }
                Button(onClick = chat) { Text("Back to chat") }
            }
        }
        item {
            Panel {
                Text("Appearance", style = MaterialTheme.typography.titleLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("AMOLED black", Modifier.weight(1f))
                    Switch(s.black, { vm.update(s.copy(black = it)) })
                }
                listOf("Dusty lavender","Mauve","Powder blue","Sage","Teal").forEachIndexed { i, label ->
                    Row(Modifier.fillMaxWidth().clickable { vm.update(s.copy(palette = i)) },
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = i == s.palette, onClick = { vm.update(s.copy(palette = i)) })
                        Text(label, color = colors[i])
                    }
                }
            }
        }
        item {
            Text("Private test build  ·  0.1.0\nOne device workspace. No account sync or backup. Removing the app removes its local data. Read aloud uses the device speech engine for a short preview.")
        }
    }
}
