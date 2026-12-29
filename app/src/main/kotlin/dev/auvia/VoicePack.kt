package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

@Composable
internal fun VoicePack(vm: AuviaModel, overrideKey: String?) {
    SpeechPack.entries.reversed().forEach { pack ->
        key(pack) { PackPanel(vm, overrideKey, pack) }
    }
}

@Composable
private fun PackPanel(vm: AuviaModel, overrideKey: String?, pack: SpeechPack) {
    val voice = vm.voice
    val installed = pack in voice.installedPacks
    val busy = voice.packProgress >= 0
    val uri = LocalUriHandler.current
    var confirm by remember { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(pack.title, style = MaterialTheme.typography.titleMedium)
            Text("10 neural voices · English · Offline", style = MaterialTheme.typography.bodyMedium)
            if (busy && voice.activePack == pack) {
                LinearProgressIndicator(progress = { voice.packProgress / 100f }, modifier = Modifier.fillMaxWidth())
                if (!installed) TextButton(onClick = voice::cancelPack) {
                    Text("Cancel download · " + voice.packProgress + "%")
                }
            } else {
                if (installed) TextButton(enabled = !busy, onClick = { confirm = true }) { Text("Remove voice pack") }
                else Button(enabled = !busy, onClick = { confirm = true }) { Text("Get voices · ${pack.megabytes} MB") }
            }
            if (voice.activePack == pack && voice.packMessage.isNotEmpty()) Text(voice.packMessage, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirm) {
        val remove = installed
        ActionSheet(onDismissRequest = { confirm = false }, scrollBody = true,
            title = { Text(if (remove) "Remove ${pack.title}?" else "Get ${pack.title}") },
            text = {
                Column {
                    if (remove) Text("Delete this pack and return its selections to Android speech.")
                    else {
                        Text("Download about ${pack.megabytes} MB from Hugging Face. No account or API key. Replies stay on this device for speech. Starts with voice F1.")
                        TextButton(onClick = {
                            runCatching { openOnline { uri.openUri(pack.licenseUrl) } }
                                .onFailure { vm.notice = if (networkPolicy.offline) OFFLINE_NOTICE else "Could not open the license. Check your browser." }
                        }) { Text("Read OpenRAIL-M and Attachment A") }
                        Text("By continuing you agree to these terms, including use restrictions.")
                    }
                }
            }, confirmButton = {
                Button(onClick = {
                    confirm = false
                    val before = vm.state.voice
                    voice.installPack(remove, pack) {
                        val now = vm.state.voice
                        if (remove) vm.update(vm.state.copy(voice = now.withoutNeuralVoices(pack)))
                        else if (now == before) {
                            val first = now.forModel(overrideKey).copy(voiceName = pack.prefix + "F1", speed = 100, pitch = 100)
                            vm.update(vm.state.copy(voice = now.withOutput(overrideKey, first).usedSpeaker(first.voiceName)))
                        } else vm.notice = "Voices installed. Select one in Voice settings."
                    }
                }) { Text(if (remove) "Remove" else "Agree and download") }
            }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
    }
}

internal fun VoicePrefs.withoutNeuralVoices(pack: SpeechPack = SpeechPack.CLASSIC) = copy(
    voiceName = if (voiceName.startsWith(pack.prefix)) "" else voiceName,
    modelVoices = modelVoices.mapValues { (_, value) ->
        if (value.id.startsWith(pack.prefix)) value.copy(id = "") else value
    }
)
