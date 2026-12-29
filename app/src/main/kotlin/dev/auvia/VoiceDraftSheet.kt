package dev.auvia

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Neither the typed draft nor an attachment can enter an automatic spoken request. */
internal class VoiceDraftChoice(val before: String, val spoken: String, val routeUnchanged: () -> Boolean) {
    val appended = withTranscript(before, spoken)
}

@Composable
internal fun VoiceDraftSheet(
    vm: AuviaModel,
    capture: VoiceDraftChoice,
    canUse: () -> Boolean,
    dismiss: () -> Unit,
    sent: () -> Unit
) {
    fun current() = canUse() && vm.draft == capture.before && !vm.voice.running
    fun separate() = current() && !vm.temporary && vm.attachment == null &&
        !vm.keyBusy && capture.routeUnchanged()

    ActionSheet(onDismissRequest = dismiss, title = { Text("Keep your draft separate?") },
        scrollBody = true, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(capture.spoken, style = MaterialTheme.typography.bodyLarge)
                if (separate()) {
                    Text("Ask just these words in a new chat. Your draft stays in this conversation.")
                    Button(onClick = {
                        if (!separate()) return@Button
                        val previous = vm.chat.id
                        dismiss()
                        vm.open()
                        if (vm.chat.id != previous && vm.draft.isEmpty()) {
                            vm.draft = capture.spoken
                            sent()
                            vm.prepareVoice(capture.spoken)
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("Ask in new chat") }
                }
                val combined = capture.appended
                if (combined != null) {
                    OutlinedButton(onClick = {
                        if (current()) vm.draft = combined
                        dismiss()
                    }, enabled = current(), modifier = Modifier.fillMaxWidth()) {
                        Text("Add to draft for review")
                    }
                } else Text("The combined draft would exceed 12,000 characters.")
            }
        }, confirmButton = { TextButton(onClick = dismiss) { Text("Keep original draft") } })
}
