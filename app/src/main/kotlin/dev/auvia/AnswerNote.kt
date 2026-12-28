package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Edit a copy. The original message, citation URLs and future model history are unchanged. */
@Composable
internal fun AnswerNote(vm: AuviaModel, turn: Turn, close: () -> Unit) {
    var text by rememberSaveable(turn) { mutableStateOf(turn.answer) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    fun dismiss() {
        if (text != turn.answer) confirm = true else close()
    }
    AuviaSheet({ dismiss() }, allowClose = text == turn.answer) {
        SheetHeader({ dismiss() }, animateClose = false) { Text("Edit a copy") }
        if (confirm) {
            Text("Discard your changes? The answer in chat will stay the same.")
            Row {
                TextButton(onClick = { confirm = false }) { Text("Keep editing") }
                TextButton(onClick = close) { Text("Discard") }
            }
        } else {
            SectionTabs(listOf("Edit", "Preview"), if (preview) 1 else 0) { preview = it == 1 }
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).enterPage(preview)) {
                if (preview) ResponseText(text) else OutlinedTextField(
                    text, { if (it.length <= maxOf(4000, turn.answer.length)) text = it },
                    modifier = Modifier.fillMaxWidth(), shape = fieldShape(), minLines = 4, maxLines = 10,
                    label = { Text("Markdown") })
            }
            Text(when {
                vm.state.notes.size >= 50 -> "Notes is full. Remove a note to make room."
                text.length > 4000 -> "Shorten by " + (text.length - 4000) + " characters to save a note."
                else -> text.length.toString() + " / 4,000  ·  Original answer stays in chat"
            }, style = MaterialTheme.typography.bodySmall)
            Button(enabled = text.isNotBlank() && text.length <= 4000 && vm.state.notes.size < 50 && !vm.temporary,
                onClick = {
                    vm.update(vm.state.copy(notes = listOf(text.trim()) + vm.state.notes))
                    vm.notice = "Added to Notes."
                    close()
                }) { Text("Save to Notes") }
        }
    }
}
