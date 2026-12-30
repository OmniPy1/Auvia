package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

@Composable
internal fun VoicePack(vm: AuviaModel, overrideKey: String?) {
    val policy = vm.state.voice.unmeteredVoiceDownloads
    VoiceOption("Unmetered voice downloads only", "Stop large voice-pack downloads if your connection becomes metered. Turn off to permit mobile data.", policy) {
        if (vm.voice.packProgress >= 0) vm.notice = "Cancel the active voice download before changing this setting."
        else vm.update(vm.state.copy(voice = vm.state.voice.copy(unmeteredVoiceDownloads = it)))
    }
    SpeechPack.entries.reversed().forEach { pack ->
        key(pack) { PackPanel(vm, overrideKey, pack) }
    }
}

@Composable
private fun PackPanel(vm: AuviaModel, overrideKey: String?, pack: SpeechPack) {
    val voice = vm.voice
    val installed = pack in voice.installedPacks
    val damaged = pack in voice.damagedPacks
    val busy = voice.packProgress >= 0
    val uri = LocalUriHandler.current
    var confirm by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(pack.title, style = MaterialTheme.typography.titleMedium)
            Text("10 neural voices · ${pack.languages.size} languages · Offline · ${pack.megabytes} MB", style = MaterialTheme.typography.bodyMedium)
            if (busy && voice.activePack == pack) {
                if (voice.packChecking || voice.packRemoving) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(if (voice.packChecking) "Checking files…" else "Removing pack…")
                } else {
                    LinearProgressIndicator(progress = { voice.packProgress / 100f }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = voice::cancelPack) {
                        Text("Cancel download · " + voice.packProgress + "%")
                    }
                }
            } else {
                if (damaged) Text("Files need repair. Your voice selection is preserved.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (!installed) Button(enabled = !busy, onClick = { remove = false; confirm = true }) {
                    Text(if (damaged) "Download again · ${pack.megabytes} MB" else "Get voices · ${pack.megabytes} MB")
                }
                if (installed) TextButton(enabled = !busy, onClick = { voice.verifyPack(pack) }) { Text("Verify voice files") }
                if (installed || damaged) TextButton(enabled = !busy, onClick = { remove = true; confirm = true }) {
                    Text("Remove voice pack")
                }
            }
            if (voice.activePack == pack && voice.packMessage.isNotEmpty()) Text(voice.packMessage, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (confirm) {
        ActionSheet(onDismissRequest = { confirm = false }, scrollBody = true,
            title = { Text(if (remove) "Remove ${pack.title}?" else "Get ${pack.title}") },
            text = {
                Column {
                    if (remove) Text("Delete this pack and return its selections to Android speech.")
                    else {
                        Text("Download about ${pack.megabytes} MB from Hugging Face. No account or API key. Replies stay on this device for speech.")
                        if (vm.state.voice.unmeteredVoiceDownloads) Text("Requires an unmetered network.")
                        if (damaged) Text("The existing files are kept until a verified replacement is ready.")
                        else Text("Starts with voice F1.")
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
                    val removePack = remove
                    val before = vm.state.voice
                    voice.installPack(removePack, pack, before.unmeteredVoiceDownloads) {
                        val now = vm.state.voice
                        if (removePack) vm.update(vm.state.copy(voice = now.withoutNeuralVoices(pack)))
                        else if (damaged) vm.notice = "Voice pack repaired. Your voice selections were kept."
                        else if (now == before) {
                            val first = now.forModel(overrideKey).previewOutput(pack.prefix + "F1").copy(speed = 100, pitch = 100)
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
