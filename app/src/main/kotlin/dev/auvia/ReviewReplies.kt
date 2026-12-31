package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
private fun ReviewDraft(vm: AuviaModel, label: String, text: String?, close: () -> Unit) {
    val reason = when {
        text == null -> "Too long for a single draft. Select a shorter excerpt."
        vm.draft.isNotBlank() -> "Keep or clear your existing draft first."
        vm.attachment != null -> "Remove the current attachment first."
        vm.importing || vm.busy || vm.voice.capturing -> "Finish the current activity first."
        else -> null
    }
    if (reason != null) Text(reason, style = MaterialTheme.typography.bodySmall)
    else Button(onClick = { vm.reviewAsDraft(requireNotNull(text)); close() }) { Text(label) }
}

@Composable
internal fun InterruptedReplies(vm: AuviaModel) {
    val items = vm.state.interrupted.filter { it.thread == vm.chat.id }
    if (items.isEmpty()) return
    var open by remember(vm.chat.id) { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("Review interrupted replies (" + items.size + ")") }
    if (!open) return
    AuviaSheet({ open = false }) {
        SheetHeader({ open = false }) { Text("Interrupted replies") }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("The last eight checkpoints are kept across chats. A provider may already have received the request. Nothing is resent automatically.")
            items.forEach { item ->
                key(item.id) {
                    HorizontalDivider()
                    Text(item.source, color = MaterialTheme.colorScheme.primary)
                    SelectionContainer {
                        Column {
                            Text(item.question, style = MaterialTheme.typography.titleMedium)
                            Text(item.fragment.ifBlank { "No reply text saved." })
                            if (item.fragment.length >= 31999) Text("Checkpoint limited to 32,000 characters.")
                        }
                    }
                    ReviewDraft(vm, "Restore question to draft", item.question) { open = false }
                    var confirm by remember { mutableStateOf(false) }
                    TextButton(onClick = { confirm = true }) { Text("Discard checkpoint") }
                    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
                        title = { Text("Discard saved fragment?") },
                        text = { Text("Your draft and completed messages will stay in this chat.") },
                        confirmButton = { TextButton(onClick = { vm.discardRecovery(item) }) { Text("Discard") } },
                        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Keep") } })
                }
            }
        }
    }
}

@Composable
internal fun CompareReplies(vm: AuviaModel, first: Int, close: () -> Unit) {
    val turns = vm.chat.turns
    val choices = remember(turns, first) { turns.indices.filter { it != first } }
    var offset by remember(choices) { mutableIntStateOf(choices.indexOf(first - 1).coerceAtLeast(0)) }
    val other = choices[offset]
    val draft = remember(turns, first, other) { synthesisDraft(turns[first], turns[other]) }
    AuviaSheet(close) {
        SheetHeader(close) { Text("Compare responses") }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(12.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = offset > 0, onClick = { offset-- }) { Text("Earlier") }
                TextButton(enabled = offset < choices.lastIndex, onClick = { offset++ }) { Text("Later") }
            }
            Row(Modifier.fillMaxWidth().height(300.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(first, other).forEach { index ->
                    key(index) {
                        val turn = turns[index]
                        Surface(Modifier.weight(1f).fillMaxHeight(), shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            SelectionContainer {
                                Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
                                    Text("#" + (index + 1) + " · " + turn.via, color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelMedium)
                                    Text(turn.question, style = MaterialTheme.typography.titleSmall)
                                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                                    Text(turn.answer)
                                }
                            }
                        }
                    }
                }
            }
            Text("Prepare both questions and answers for review in this chat. No request is sent yet.",
                Modifier.padding(vertical = 12.dp))
            ReviewDraft(vm, "Draft a synthesis", draft, close)
        }
    }
}

@Composable
internal fun ContextReview(vm: AuviaModel) {
    var expanded by remember(vm.chat.id) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) "Hide context" else "Review chat context")
    }
    if (!expanded) return
    val window = vm.window()
    if (window == null) {
        Text("This draft and its instructions do not fit. Shorten them before sending.")
        return
    }
    val budget = vm.currentBudget().characters
    val size = window.prompt.length
    LinearProgressIndicator(progress = { (size.toFloat() / budget).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth())
    Text("$size / $budget characters · " + window.count + " previous exchanges")
    Text("Auvia’s text budget for a regular chat message. Files, tool calls and voice requests are handled separately.",
        style = MaterialTheme.typography.bodySmall)
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text("Include chat history", Modifier.weight(1f))
        Switch(checked = vm.useHistory, enabled = !vm.busy && vm.pending == null,
            onCheckedChange = { vm.clearContinuity(); vm.useHistory = it })
    }
    if (window.omitted > 0) {
        Text("Excluded from this message · " + window.omitted + " earlier exchanges remain in chat")
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().heightIn(max = 144.dp)) {
            items(window.omitted) { index ->
                val turn = vm.chat.turns[index]
                Text("#" + (index + 1) + " · " + turn.question.take(140), maxLines = 3)
            }
        }
    }
    Text("Message preview", style = MaterialTheme.typography.titleMedium)
    SelectionContainer { Text(window.prompt, Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) }
}
