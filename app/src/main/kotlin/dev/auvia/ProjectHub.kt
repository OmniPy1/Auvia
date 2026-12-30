package dev.auvia

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*

internal enum class ProjectScope(val title: String) {
    ALL("All text"), TITLES("Titles"), MESSAGES("Messages"), NOTES("Notes")
}

internal data class ProjectHits(val chats: List<Conversation>, val notes: List<String>)

// null selects all folders. The empty string selects only unfiled chats.
// Notes are global and never become inferred members of a project.
internal fun projectSearch(state: Workspace, folder: String?, raw: String,
                           scope: ProjectScope, pinned: Boolean): ProjectHits {
    val query = raw.trim()
    val notes = if (folder == null && !pinned && (scope == ProjectScope.ALL || scope == ProjectScope.NOTES))
        state.notes.filter { it.contains(query, true) } else emptyList()
    val chats = state.chats.filter { c ->
        (folder == null || folder == c.folder) && (!pinned || c.pinned) && when (scope) {
            ProjectScope.ALL -> c.matches(query)
            ProjectScope.TITLES -> c.label.contains(query, true)
            ProjectScope.MESSAGES -> c.draft.contains(query, true) ||
                c.turns.any { it.question.contains(query, true) || it.answer.contains(query, true) }
            ProjectScope.NOTES -> false
        }
    }.sortedByDescending { it.pinned }
    return ProjectHits(chats, notes)
}

internal fun validProjectName(name: String) = name.length in 1..50 &&
    name == name.trim() && name.none { it.isISOControl() }

internal fun renameProject(state: Workspace, folder: String, name: String): Workspace? {
    if (folder.isEmpty() || name == folder || !validProjectName(name)) return null
    if (folder !in state.knowledgeProjectNames() ||
        state.knowledgeProjectNames().any { it != folder && it.equals(name, true) }) return null
    val brief = state.projectBriefs[folder]
    val moved = if (brief == null) state.projectBriefs else state.projectBriefs - folder + (name to brief)
    return state.copy(projectBriefs = moved,
        chats = state.chats.map { if (it.folder == folder) it.copy(folder = name) else it },
        facts = state.facts.map { if (it.project == folder) it.copy(project = name) else it },
        projectKnowledge = state.projectKnowledge.map { if (it.project == folder) it.copy(project = name) else it })
}

internal fun projectText(chats: List<Conversation>, folder: String, drafts: Boolean): String {
    val members = chats.filter { it.folder == folder && (drafts || it.turns.isNotEmpty()) }
    require(folder.isNotEmpty() && members.isNotEmpty())
    return buildString {
        appendLine("Auvia · " + folder)
        for (c in members) {
            // Avoid label and transcript(), which may include a draft or endpoint URL.
            appendLine()
            appendLine(c.title.ifBlank { "Conversation" })
            c.turns.forEach {
                appendLine("\nYou\n" + it.question)
                appendLine("\nAssistant\n" + it.answer)
            }
            if (drafts && c.draft.isNotBlank()) appendLine("\nUnsent draft\n" + c.draft)
        }
    }
}

private enum class ProjectAction(val label: String) {
    NEW("Start a project"), RENAME("Rename project"), MOVE("Move current chat"),
    INSERT("Add note to draft"), EXPORT("Export project")
}

@Composable
internal fun ProjectHub(vm: AuviaModel, chat: () -> Unit) {
    val list = rememberLazyListState()
    val state = vm.state
    val groups = remember(state.chats, state.projectKnowledge) {
        state.knowledgeProjectNames().associateWith { folder -> state.chats.count { it.folder == folder } }
    }
    var selected by remember { mutableStateOf<String?>(null) }
    val folder = selected?.takeIf { it in groups }
    var input by remember { mutableStateOf("") }
    var scope by remember { mutableStateOf(ProjectScope.ALL) }
    var pinned by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    var action by remember { mutableStateOf<ProjectAction?>(null) }
    var name by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var includeDrafts by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Conversation?>(null) }
    var pending by remember { mutableStateOf<Pair<List<Conversation>,Boolean>?>(null) }
    var writing by remember { mutableStateOf(false) }
    val canChange = vm.loaded && !vm.busy && !vm.importing && !writing && pending == null
    val canSwitch = canChange && !vm.temporary
    val resolver = LocalContext.current.applicationContext.contentResolver
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val batch = pending
        pending = null
        if (uri != null && batch == null) vm.notice = "Export interrupted. Choose the project again."
        if (uri != null && batch != null) vm.viewModelScope.launch {
            writing = true
            try {
                withContext(Dispatchers.IO) {
                    require(uri.scheme == "content")
                    val text = projectText(batch.first, batch.first.first().folder, batch.second)
                    requireNotNull(resolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(text) }
                }
                vm.notice = "Project saved as plain text."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                vm.notice = "Export failed. Discard any incomplete copy. Original chats are intact."
            } finally { writing = false }
        }
    }
    fun choose(next: String?) {
        selected = next
        scope = ProjectScope.ALL
        input = ""
        pinned = false
    }
    fun begin(kind: ProjectAction) {
        name = if (kind == ProjectAction.RENAME) folder.orEmpty() else ""
        includeDrafts = false
        target = vm.chat
        action = kind
    }

    // Clear stale hits immediately when narrowing scope. Search on a worker thread.
    val hits by key(state.chats, state.notes, folder, input, scope, pinned) {
        produceState<ProjectHits?>(null) {
            val query = input
            val mode = scope
            val onlyPinned = pinned
            if (query.isNotBlank()) delay(125)
            value = withContext(Dispatchers.Default) { projectSearch(state, folder, query, mode, onlyPinned) }
        }
    }
    val result = hits
    LazyColumn(state = list, modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(state.dock.gap.dp),
        contentPadding = PaddingValues(vertical = 12.dp)) {
        item {
            AuviaPanel {
                Text("Projects", style = MaterialTheme.typography.titleLarge)
                Text("Projects use your conversation folders. Each chat keeps its own context.",
                    style = MaterialTheme.typography.bodyMedium)
                Box {
                    OutlinedButton(onClick = { picker = true }) {
                        Text(when (folder) {
                            null -> "All projects"
                            "" -> "Unfiled chats"
                            else -> "Project · " + folder
                        } + "  ▾", maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(picker, { picker = false }, Modifier.heightIn(max = 340.dp)) {
                        DropdownMenuItem(text = { Text("All projects") }, onClick = { picker = false; choose(null) })
                        groups.forEach { (label, count) ->
                            DropdownMenuItem(text = {
                                Text((if (label.isEmpty()) "Unfiled chats" else "Project · " + label) + " · " + count)
                            }, onClick = { picker = false; choose(label) })
                        }
                    }
                }
                if (vm.temporary) Text("Return to a regular chat before opening or creating saved chats.")
                Button(enabled = canSwitch, onClick = {
                    if (folder.isNullOrEmpty()) begin(ProjectAction.NEW)
                    else { vm.open(Conversation(folder = folder)); chat() }
                }) { Text(if (folder.isNullOrEmpty()) "Start a project" else "New chat here") }
                if (!folder.isNullOrEmpty()) {
                    ProjectBrief(vm, folder, canChange && state.chats.any { it.folder == folder })
                    ProjectKnowledgePanel(vm, folder, canSwitch, chat)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton(enabled = canChange, onClick = { begin(ProjectAction.RENAME) }) { Text("Rename") }
                        TextButton(enabled = canChange, onClick = { begin(ProjectAction.EXPORT) }) { Text("Export") }
                        if (vm.chat.folder != folder && state.chats.any { it.id == vm.chat.id }) {
                            TextButton(enabled = canSwitch, onClick = { begin(ProjectAction.MOVE) }) { Text("Move current chat") }
                        }
                    }
                }
            }
        }
        item {
            OutlinedTextField(input, { input = it.take(180) }, Modifier.fillMaxWidth(), singleLine = true,
                shape = fieldShape(), label = { Text(if (folder == null) "Search all projects and notes" else "Search these chats") })
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProjectScope.entries.filter { it != ProjectScope.NOTES || folder == null }.forEach { mode ->
                    AuviaChip(scope == mode, {
                        scope = mode
                        if (mode == ProjectScope.NOTES) pinned = false
                    }, mode.title)
                }
            }
            if (scope != ProjectScope.NOTES) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(pinned, { pinned = it })
                Text("Pinned chats only")
            }
            Text(when {
                result == null -> "Searching locally…"
                result.chats.isEmpty() && result.notes.isEmpty() -> "No matches. Change your search or filters."
                else -> listOfNotNull(if (scope != ProjectScope.NOTES) result.chats.size.toString() + " chats" else null,
                    if (result.notes.isNotEmpty()) result.notes.size.toString() + " global notes" else null).joinToString(" · ")
            }, style = MaterialTheme.typography.labelLarge)
        }
        if (result != null) {
            items(result.chats, key = { "project:" + it.id }) { c ->
                AuviaPanel {
                    Text(c.label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(c.folder.ifEmpty { "Unfiled" }, c.turns.size.toString() + " answers",
                        if (c.pinned) "Pinned" else null, if (c.draft.isNotEmpty()) "Draft" else null).joinToString(" · "))
                    TextButton(enabled = canSwitch, onClick = {
                        vm.state.chats.firstOrNull { it.id == c.id }?.let { vm.open(it); chat() }
                    }) { Text("Open chat") }
                }
            }
            if (result.notes.isNotEmpty()) item { Text("Global notes", style = MaterialTheme.typography.titleMedium) }
            items(result.notes) { value ->
                AuviaPanel {
                    Text(value, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    TextButton(enabled = canChange, onClick = { note = value; begin(ProjectAction.INSERT) }) {
                        Text("Review for insertion")
                    }
                }
            }
        }
    }

    action?.let { kind ->
        val dest = name.trim()
        val current = target
        val project = folder.orEmpty()
        val members = state.chats.filter { it.folder == project }
        val combined = listOf(current?.draft.orEmpty(), note).filter(String::isNotBlank).joinToString("\n\n")
        val allowed = canChange && when (kind) {
            ProjectAction.NEW -> canSwitch && validProjectName(dest) && groups.keys.none { it.equals(dest, true) }
            ProjectAction.RENAME -> renameProject(state, project, dest) != null
            ProjectAction.MOVE -> canSwitch && project.isNotEmpty() && current != null && current == vm.chat && current in state.chats
            ProjectAction.INSERT -> current == vm.chat && note in state.notes && combined.length in 1..12000
            ProjectAction.EXPORT -> project.isNotEmpty() && members.any { includeDrafts || it.turns.isNotEmpty() }
        }
        ActionSheet(onDismissRequest = { action = null }, title = { Text(kind.label) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (kind) {
                        ProjectAction.NEW, ProjectAction.RENAME -> {
                            Text(if (kind == ProjectAction.NEW) "Create a project with its first chat."
                                else "Change the folder for all " + members.size + " chats in “" + project + "”, including filtered chats and saved project knowledge.")
                            OutlinedTextField(name, { name = it.take(50) }, Modifier.fillMaxWidth(),
                                shape = fieldShape(), singleLine = true, label = { Text("Unique project name") })
                        }
                        ProjectAction.MOVE -> Text("Move “" + current?.label + "” into “" + project +
                            "”? The old folder stays available if it has saved project knowledge. Messages stay intact.")
                        ProjectAction.INSERT -> {
                            Text("Append to “" + current?.label + "”? Nothing will be sent.")
                            Text(note)
                            if (combined.length > 12000) Text("Shorten the draft first to fit within 12,000 characters.")
                        }
                        ProjectAction.EXPORT -> {
                            Text("Save “" + project + "” as unencrypted text. This includes chat titles and messages across the whole project, regardless of filters. Global notes are excluded.")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(includeDrafts, { includeDrafts = it })
                                Text("Include unsent drafts")
                            }
                            Text("Chats to export · " + members.count { includeDrafts || it.turns.isNotEmpty() })
                            if (!allowed) Text("No completed chats. Include drafts or cancel.")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = allowed, onClick = {
                    action = null
                    when (kind) {
                        ProjectAction.NEW -> {
                            choose(dest)
                            vm.open(Conversation(folder = dest))
                            chat()
                        }
                        ProjectAction.RENAME -> renameProject(vm.state, project, dest)?.let {
                            vm.update(it)
                            choose(dest)
                        }
                        ProjectAction.MOVE -> if (current != null && current == vm.chat && current in vm.state.chats) {
                            vm.update(vm.state.copy(chats = vm.state.chats.map { if (it == current) it.copy(folder = project) else it }))
                        }
                        ProjectAction.INSERT -> if (current == vm.chat && note in vm.state.notes && !vm.busy && !vm.importing) {
                            vm.draft = combined
                            vm.flush()
                            chat()
                        }
                        ProjectAction.EXPORT -> {
                            pending = members to includeDrafts
                            runCatching { save.launch("Auvia-project.txt") }.onFailure {
                                pending = null
                                vm.notice = "No compatible document picker available."
                            }
                        }
                    }
                }) { Text(if (kind == ProjectAction.EXPORT) "Choose destination" else "Confirm") }
            }, dismissButton = { TextButton(onClick = { action = null }) { Text("Cancel") } })
    }
}

@Composable
private fun ProjectBrief(vm: AuviaModel, folder: String, enabled: Boolean) {
    val saved = vm.state.projectBriefs[folder].orEmpty()
    var show by remember(folder) { mutableStateOf(false) }
    TextButton(enabled = enabled, onClick = { show = true }) {
        Text(if (saved.isBlank()) "Add project instructions" else "Edit project instructions")
    }
    if (show) {
        var draft by remember(folder) { mutableStateOf(saved) }
        ActionSheet(onDismissRequest = { show = false }, title = { Text("Project instructions") },
            scrollBody = true, text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(folder)
                    Text("Used in regular on-device chat in this folder only. Responses may quote these details. Deleting the last chat clears the instructions.")
                    OutlinedTextField(draft, { draft = it.take(2000) }, Modifier.fillMaxWidth(), minLines = 4,
                        label = { Text("Goals, facts and preferences") }, shape = fieldShape())
                    if (saved.isNotBlank()) TextButton(onClick = { draft = "" }) { Text("Clear text") }
                }
            }, confirmButton = {
                Button(enabled = enabled, onClick = {
                    val briefs = vm.state.projectBriefs
                    vm.update(vm.state.copy(projectBriefs = if (draft.isBlank()) briefs - folder else briefs + (folder to draft.trim())))
                    show = false
                }) { Text(if (draft.isBlank() && saved.isNotBlank()) "Delete instructions" else "Save") }
            }, dismissButton = { TextButton(onClick = { show = false }) { Text("Cancel") } })
    }
}
