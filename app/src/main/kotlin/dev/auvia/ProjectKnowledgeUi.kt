package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ProjectKnowledgePanel(vm: AuviaModel, folder: String, enabled: Boolean, goToChat: () -> Unit) {
    var show by remember(folder) { mutableStateOf(false) }
    val state = vm.state
    val items = state.projectKnowledge.filter { it.project == folder }
    TextButton(enabled = enabled, onClick = { show = true }) {
        Text("Project knowledge · ${items.size}")
    }
    if (!show) return
    var question by remember(folder) { mutableStateOf("") }
    var selected by remember(folder, question) { mutableStateOf<Set<String>>(emptySet()) }
    var page by remember(folder, question) { mutableIntStateOf(0) }
    var detail by remember(folder) { mutableStateOf<ProjectKnowledgeItem?>(null) }
    var newWork by remember(folder) { mutableStateOf(false) }
    var title by remember(folder) { mutableStateOf("") }
    var body by remember(folder) { mutableStateOf("") }
    var delete by remember(folder) { mutableStateOf(false) }
    var clearHistory by remember(folder) { mutableStateOf(false) }
    var notice by remember(folder) { mutableStateOf("") }
    val results by produceState<List<ProjectKnowledgeItem>?>(null, state.projectKnowledge, folder, question) {
        value = null
        value = withContext(Dispatchers.Default) { state.knowledgeMatches(folder, question) }
    }
    val matches = results.orEmpty()
    val currentPage = page.coerceAtMost((matches.size - 1).coerceAtLeast(0) / 6)
    val item = detail
    fun allowed() = enabled && vm.loaded && vm.foreground && !vm.temporary && !vm.busy &&
        !vm.importing && !vm.voice.capturing && vm.attachment == null && folder in vm.state.knowledgeProjectNames()
    fun openItem(next: ProjectKnowledgeItem) {
        detail = next
        newWork = false
        title = next.title
        body = next.text
        delete = false
        clearHistory = false
        notice = ""
    }
    fun back() {
        detail = null
        newWork = false
        delete = false
        clearHistory = false
        notice = ""
    }
    fun apply(next: Workspace?) {
        if (next == null || !allowed()) notice = "Nothing changed. Check capacity or reopen the item."
        else {
            vm.update(next)
            notice = "Saved locally."
        }
    }
    val prompt = state.knowledgeDraft(folder, question, selected)
    val existingChat = vm.chat.folder == folder && vm.chat.id in state.chats.map { it.id }
    val append = if (existingChat && prompt != null)
        listOf(vm.draft, prompt).filter(String::isNotBlank).joinToString("\n\n") else prompt
    ActionSheet(onDismissRequest = { show = false }, scrollBody = true,
        title = { Text(if (newWork) "New work product" else if (item != null) item.title else "Project knowledge") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(folder, style = MaterialTheme.typography.labelMedium)
                when {
                    newWork -> {
                        Text("Save editable project text. Changes retain up to six prior versions; nothing is sent.")
                        OutlinedTextField(title, { title = it.take(160) }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
                        OutlinedTextField(body, { body = it.take(KNOWLEDGE_TEXT_LIMIT) }, Modifier.fillMaxWidth(), label = { Text("Work product") }, minLines = 4, maxLines = 10)
                    }
                    item != null -> {
                        Text(item.source, style = MaterialTheme.typography.labelMedium)
                        if (item.kind == KnowledgeKind.WORK) {
                            OutlinedTextField(body, { body = it.take(KNOWLEDGE_TEXT_LIMIT) }, Modifier.fillMaxWidth(),
                                label = { Text("Current version") }, minLines = 4, maxLines = 10)
                            Text("${item.history.past.size} previous · ${item.history.future.size} redo versions")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(enabled = allowed() && body == item.text && item.history.past.isNotEmpty(), onClick = {
                                    item.stepWork(false)?.let { next ->
                                        val updated = vm.state.replaceKnowledge(item, next)
                                        apply(updated)
                                        if (updated != null && allowed()) openItem(next)
                                    }
                                }) { Text("Undo") }
                                TextButton(enabled = allowed() && body == item.text && item.history.future.isNotEmpty(), onClick = {
                                    item.stepWork(true)?.let { next ->
                                        val updated = vm.state.replaceKnowledge(item, next)
                                        apply(updated)
                                        if (updated != null && allowed()) openItem(next)
                                    }
                                }) { Text("Redo") }
                            }
                            if (item.history != NoteRevisions() && !clearHistory) TextButton(enabled = allowed() && body == item.text,
                                onClick = { clearHistory = true }) { Text("Clear version history") }
                            if (clearHistory) {
                                Text("Remove previous and redo versions? The current text is kept.")
                                TextButton(enabled = allowed() && body == item.text, onClick = {
                                    val next = item.copy(history = NoteRevisions())
                                    val updated = vm.state.replaceKnowledge(item, next)
                                    apply(updated)
                                    if (updated != null && allowed()) openItem(next)
                                }) { Text("Confirm clear history") }
                            }
                        } else {
                            Text("Saved file excerpt · original source label")
                            Text(item.text)
                        }
                        if (!delete) TextButton(enabled = allowed(), onClick = { delete = true }) { Text("Remove from project") }
                        else {
                            Text("Remove this saved record and its version history? The original file and chats stay unchanged.")
                            TextButton(enabled = allowed(), onClick = {
                                val next = vm.state.replaceKnowledge(item, null)
                                if (next != null && allowed()) { vm.update(next); selected = selected - item.id; back() }
                                else notice = "Could not remove the record. Reopen the project."
                            }) { Text("Confirm removal") }
                        }
                    }
                    else -> {
                        Text("Saved excerpts and work products stay in this project, even if its last chat is removed. Add file excerpts from a regular chat in this folder using Files › Any file › Search document text.")
                        TextButton(enabled = allowed(), onClick = {
                            newWork = true; title = ""; body = ""; notice = ""
                        }) { Text("New work product") }
                        OutlinedTextField(question, { question = it.take(EVIDENCE_MAX_QUERY) }, Modifier.fillMaxWidth(),
                            label = { Text("Question to find relevant knowledge") }, maxLines = 3)
                        if (results == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else if (matches.isEmpty()) Text(if (items.isEmpty()) "No saved project knowledge yet." else "No matching excerpts. Try different terms.")
                        else {
                            Text("${selected.size} selected · up to $EVIDENCE_MAX_SELECTED")
                            matches.drop(currentPage * 6).take(6).forEach { entry ->
                                key(entry.id) {
                                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.Top) {
                                            Checkbox(entry.id in selected, { take ->
                                                selected = if (take) selected + entry.id else selected - entry.id
                                            }, enabled = entry.id in selected || selected.size < EVIDENCE_MAX_SELECTED)
                                            Column(Modifier.weight(1f)) {
                                                Text(entry.title, style = MaterialTheme.typography.titleSmall)
                                                Text(entry.source, style = MaterialTheme.typography.labelMedium)
                                                Text(if (entry.id in selected) entry.text else entry.text.take(240) + if (entry.text.length > 240) "…" else "")
                                                TextButton(onClick = { openItem(entry) }) { Text("Review") }
                                            }
                                        }
                                    }
                                }
                            }
                            if (matches.size > 6) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                TextButton(enabled = currentPage > 0, onClick = { page = currentPage - 1 }) { Text("Previous") }
                                TextButton(enabled = (currentPage + 1) * 6 < matches.size, onClick = { page = currentPage + 1 }) { Text("Next") }
                            }
                        }
                        if (selected.isNotEmpty()) {
                            Text("Only the selected current passages will be put in a draft. Review before sending; no request is made now.")
                            if (prompt == null || append == null || append.length > 12000) Text("Enter a question or reduce the selected text to fit the draft limit.")
                        }
                    }
                }
                if (notice.isNotBlank()) Text(notice, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }, confirmButton = {
            when {
                newWork -> Button(enabled = allowed() && title.isNotBlank() && body.isNotBlank(), onClick = {
                    val next = vm.state.newProjectWork(folder, title, body)
                    if (next != null && allowed()) { vm.update(next); back() }
                    else notice = "Could not save. Check the title, text and library capacity."
                }) { Text("Save work product") }
                item?.kind == KnowledgeKind.WORK -> Button(enabled = allowed() && body != item.text && body.isNotBlank(), onClick = {
                    val next = item.editWork(body)
                    val updated = next?.let { vm.state.replaceKnowledge(item, it) }
                    apply(updated)
                    if (updated != null && next != null && allowed()) openItem(next)
                }) { Text("Save new version") }
                item == null -> Button(enabled = allowed() && append != null && append.length <= 12000, onClick = {
                    val latest = vm.state.knowledgeDraft(folder, question, selected)
                    if (latest != null && latest == prompt && allowed()) {
                        if (vm.chat.folder == folder && vm.chat.id in vm.state.chats.map { it.id }) {
                            val combined = listOf(vm.draft, latest).filter(String::isNotBlank).joinToString("\n\n")
                            if (combined.length > 12000) { notice = "Draft is too long."; return@Button }
                            vm.draft = combined
                            vm.flush()
                        } else vm.open(Conversation(folder = folder, draft = latest))
                        show = false
                        goToChat()
                    } else notice = "The project or selected passages changed. Review again."
                }) { Text(if (existingChat) "Add to draft" else "Start project draft") }
                else -> Unit
            }
        }, dismissButton = {
            TextButton(onClick = { if (item != null || newWork) back() else show = false }) {
                Text(if (item != null || newWork) "Back" else "Close")
            }
        })
}
