package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal fun Workspace.contextStyle(privateChat: Boolean): String {
    val instructions = persona?.style.orEmpty()
    if (!localOnly || privateChat || !useSummary) return instructions
    val remembered = facts.filter { it.enabled }.joinToString("\n") { "• " + it.text }
    val memory = listOfNotNull(
        summary.takeIf { it.isNotBlank() }?.let { "Personal context supplied by the user:\n" + it },
        remembered.takeIf { it.isNotBlank() }?.let { "Saved facts supplied by the user:\n" + it }
    ).joinToString("\n\n")
    return listOf(instructions, memory).filter(String::isNotBlank).joinToString("\n\n")
}

@Composable
internal fun PersonalContext(vm: AuviaModel, go: (Place) -> Unit) {
    val saved = vm.state
    var draft by vm.summaryDraft
    val text = draft ?: saved.summary
    var deleting by remember { mutableStateOf(false) }
    var fact by rememberSaveable { mutableStateOf("") }
    val memoryReady = saved.summary.isNotBlank() || saved.facts.isNotEmpty()
    Text("About you", style = MaterialTheme.typography.titleLarge)
    Text("Write the details you want your on-device assistant to use. Auvia will not build a profile from past chats.")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Use saved memory", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(saved.useSummary, { vm.update(vm.state.copy(useSummary = it)) },
            enabled = memoryReady && !vm.busy,
            modifier = Modifier.semantics { contentDescription = "Use saved memory" })
    }
    Text(when {
        saved.summary.isBlank() && saved.facts.isEmpty() -> "Save a summary or a fact to enable memory."
        !saved.useSummary -> "Off · Saved memory stays out of new prompts."
        !saved.localOnly || vm.temporary -> "Paused · Only regular on-device chats use saved memory."
        else -> "On · New on-device questions include saved memory."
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
    Text("Saved facts", style = MaterialTheme.typography.titleMedium)
    Text("Each fact can be left out of new prompts or deleted. Earlier answers stay unchanged.")
    saved.facts.forEach { item ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(item.text, Modifier.weight(1f))
            Switch(item.enabled, { vm.update(saved.factEnabled(item.id, it)) }, enabled = !vm.busy,
                modifier = Modifier.semantics { contentDescription = "Use fact" })
            TextButton(enabled = !vm.busy, onClick = {
                val next = saved.withoutFact(item.id)
                vm.update(if (next.summary.isBlank() && next.facts.isEmpty()) next.copy(useSummary = false) else next)
            }) { Text("Delete") }
        }
    }
    if (saved.facts.size >= 24) Text("24 facts saved. Delete one before adding another.")
    OutlinedTextField(fact, { if (it.length <= 280) fact = it }, Modifier.fillMaxWidth(),
        shape = fieldShape(), label = { Text("Add a fact") }, singleLine = true,
        supportingText = { Text(fact.trim().length.toString() + " / 280") })
    Button(enabled = !vm.busy && fact.trim().isNotEmpty() && saved.facts.size < 24, onClick = {
        runCatching { saved.withFact(fact) }.getOrNull()?.let { next ->
            vm.update(next)
            fact = ""
        }
    }) { Text("Save fact") }
    HorizontalDivider()
    Text("Data and preferences", style = MaterialTheme.typography.titleMedium)
    ToolLine(Place.IDENTITY) { go(Place.IDENTITY) }
    ToolLine(Place.CONNECTORS) { go(Place.CONNECTORS) }
    ToolLine(Place.GITHUB) { go(Place.GITHUB) }
    ToolLine(Place.NOTES) { go(Place.NOTES) }
    if (deleting) ActionSheet(scrollBody = true, onDismissRequest = { deleting = false }, title = { Text("Delete saved summary?") },
        text = { Text(if (saved.facts.isEmpty()) "Memory will switch off. Earlier answers and exported copies stay unchanged."
            else "The summary is removed. Saved facts stay until you delete them.") },
        confirmButton = { TextButton(onClick = {
            val keep = vm.state.facts.isNotEmpty() && vm.state.useSummary
            vm.update(vm.state.copy(summary = "", useSummary = keep))
            draft = null
            deleting = false
        }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } })
}
