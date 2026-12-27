package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal fun Workspace.contextStyle(privateChat: Boolean): String {
    val instructions = persona?.style.orEmpty()
    if (!localOnly || privateChat || !useSummary || summary.isBlank()) return instructions
    return listOf(instructions, "Personal context supplied by the user:\n" + summary)
        .filter(String::isNotBlank).joinToString("\n\n")
}

@Composable
internal fun PersonalContext(vm: AuviaModel, go: (Place) -> Unit) {
    val saved = vm.state
    var draft by vm.summaryDraft
    val text = draft ?: saved.summary
    var deleting by remember { mutableStateOf(false) }
    Text("About you", style = MaterialTheme.typography.titleLarge)
    Text("Write the details you want your on-device assistant to use. Auvia will not build a profile from past chats.")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Use saved memory", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(saved.useSummary, { vm.update(vm.state.copy(useSummary = it)) },
            enabled = saved.summary.isNotBlank() && !vm.busy,
            modifier = Modifier.semantics { contentDescription = "Use saved memory" })
    }
    Text(when {
        saved.summary.isBlank() -> "Save a summary to enable memory."
        !saved.useSummary -> "Off · Your saved summary stays out of new prompts."
        !saved.localOnly || vm.temporary -> "Paused · Only regular on-device chats use the summary."
        else -> "On · New on-device questions include the saved summary."
    }, color = MaterialTheme.colorScheme.primary)
    Text("Answers may quote these details. Review chat history before switching providers or sharing a conversation.",
        style = MaterialTheme.typography.bodyMedium)
    OutlinedTextField(text, { if (it.length <= 1500) draft = it }, Modifier.fillMaxWidth(),
        shape = fieldShape(), label = { Text("Memory summary") }, minLines = 3, maxLines = 7,
        supportingText = { Text(text.length.toString() + " / 1500") })
    Button(enabled = !vm.busy && text.isNotBlank() && text.trim() != saved.summary,
        onClick = { vm.update(vm.state.copy(summary = text.trim())); draft = null }) { Text("Save summary") }
    if (draft != null) TextButton(onClick = { draft = null }) { Text("Discard edits") }
    if (saved.summary.isNotBlank()) TextButton(enabled = !vm.busy, onClick = { deleting = true }) { Text("Delete summary") }
    HorizontalDivider()
    Text("Data and preferences", style = MaterialTheme.typography.titleMedium)
    ToolLine(Place.IDENTITY) { go(Place.IDENTITY) }
    ToolLine(Place.GITHUB) { go(Place.GITHUB) }
    ToolLine(Place.NOTES) { go(Place.NOTES) }
    if (deleting) ActionSheet(scrollBody = true, onDismissRequest = { deleting = false }, title = { Text("Delete saved summary?") },
        text = { Text("Memory will switch off. Earlier answers and exported copies stay unchanged.") },
        confirmButton = { TextButton(onClick = {
            vm.update(vm.state.copy(summary = "", useSummary = false))
            draft = null
            deleting = false
        }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } })
}
