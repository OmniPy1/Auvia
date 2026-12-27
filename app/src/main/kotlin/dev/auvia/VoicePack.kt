package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

@Composable
internal fun VoicePack(vm: AuviaModel, overrideKey: String?) {
    val voice = vm.voice
    val uri = LocalUriHandler.current
    var confirm by remember { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Supertonic 2", style = MaterialTheme.typography.titleMedium)
            Text("10 neural voices · English · Offline", style = MaterialTheme.typography.bodyMedium)
            if (voice.packProgress >= 0) {
                LinearProgressIndicator(progress = { voice.packProgress / 100f }, modifier = Modifier.fillMaxWidth())
                if (!voice.packReady) TextButton(onClick = voice::cancelPack) {
                    Text("Cancel download · " + voice.packProgress + "%")
                }
            } else {
                if (voice.packReady) TextButton(onClick = { confirm = true }) { Text("Remove voice pack") }
                else Button(onClick = { confirm = true }) { Text("Get voices · 267 MB") }
            }
            if (voice.packMessage.isNotEmpty()) Text(voice.packMessage, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirm) {
        val remove = voice.packReady
        ActionSheet(onDismissRequest = { confirm = false }, scrollBody = true,
            title = { Text(if (remove) "Remove voices?" else "Get Supertonic 2") },
            text = {
                Column {
                    if (remove) Text("Delete this pack and return its selections to Android speech.")
                    else {
                        Text("Download about 267 MB from Hugging Face. No account or API key. Replies stay on this device for speech. Starts with voice F1.")
                        TextButton(onClick = {
                            runCatching { uri.openUri(NeuralVoice.licenseUrl) }
                                .onFailure { vm.notice = "Could not open the license. Check your browser." }
                        }) { Text("Read OpenRAIL-M and Attachment A") }
                        Text("By continuing you agree to these terms, including use restrictions.")
                    }
                }
            }, confirmButton = {
                Button(onClick = {
                    confirm = false
                    val before = vm.state.voice
                    voice.installPack(remove) {
                        val now = vm.state.voice
                        if (remove) vm.update(vm.state.copy(voice = now.withoutNeuralVoices()))
                        else if (now == before) {
                            val first = now.forModel(overrideKey).copy(voiceName = "supertonic:F1", speed = 100, pitch = 100)
                            vm.update(vm.state.copy(voice = now.withOutput(overrideKey, first)))
                        } else vm.notice = "Voices installed. Select one in Voice settings."
                    }
                }) { Text(if (remove) "Remove" else "Agree and download") }
            }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
    }
}

internal fun VoicePrefs.withoutNeuralVoices() = copy(
    voiceName = if (voiceName.startsWith("supertonic:")) "" else voiceName,
    modelVoices = modelVoices.mapValues { (_, value) ->
        if (value.id.startsWith("supertonic:")) value.copy(id = "") else value
    }
)
