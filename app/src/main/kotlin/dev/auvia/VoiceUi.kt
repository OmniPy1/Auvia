package dev.auvia

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
fun VoiceStatus(vm: AuviaModel) {
    val voice = vm.voice
    if (voice.status.isBlank() || voice.capturing) return
    if (voice.speaking) VoiceGraphic(vm.state.voice, VoicePhase.SPEAK, beat = voice.speechBeat, height = 42.dp)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(voice.status, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = voice::stop) { Text(if (voice.running) "Stop audio" else "Dismiss") }
    }
}

@Composable
fun MicButton(vm: AuviaModel) {
    val voice = vm.voice
    val local = LocalContext.current
    val supported = remember(voice) { voice.supportsDictation() }
    if (!supported) return
    var explain by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) explain = true
        else vm.notice = "Microphone access is off. Use the keyboard or allow it in Android settings."
    }
    DisposableEffect(voice) {
        onDispose { if (voice.capturing) voice.stop() }
    }
    IconButton(enabled = !vm.busy, onClick = { explain = true }) {
        Icon(Icons.Rounded.Mic, contentDescription = "Dictate on device")
    }
    if (explain) {
        val allowed = local.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        AlertDialog(
            onDismissRequest = { explain = false },
            title = { Text("Dictate on device") },
            text = {
                Text("The microphone is used for one spoken message. Android’s on-device recognizer processes your speech. Auvia keeps no audio. Review or delete the text in the draft before sending.")
            },
            confirmButton = {
                TextButton(enabled = !vm.busy, onClick = {
                    explain = false
                    if (allowed) {
                        voice.dictate(vm.state.voice) { spoken ->
                            val next = withTranscript(vm.draft, spoken)
                            if (next == null || vm.busy) vm.notice = "Dictation could not be appended. Your draft was preserved."
                            else vm.draft = next
                        }
                    } else permission.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text(if (allowed) "Start listening" else "Allow microphone") }
            },
            dismissButton = { TextButton(onClick = { explain = false }) { Text("Cancel") } }
        )
    }
    if (voice.capturing) {
        AlertDialog(
            onDismissRequest = voice::stop,
            title = { Text(voice.status) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (voice.listening && !voice.ending) {
                        VoiceGraphic(vm.state.voice, VoicePhase.LISTEN, level = voice.level, height = 114.dp)
                    } else if (voice.ending) ThinkingWave(vm.state.voice)
                    Text(voice.partial.ifBlank { "Speech will appear in your draft for review." })
                }
            },
            confirmButton = {
                TextButton(onClick = voice::finishCapture, enabled = !voice.ending) { Text("Finish") }
            },
            dismissButton = { TextButton(onClick = voice::stop) { Text("Discard") } }
        )
    }
}

@Composable
private fun VoicePicker(label: String, options: List<String>, choose: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }) { Text(label) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false },
            modifier = Modifier.heightIn(max = 320.dp)) {
            options.forEachIndexed { index, option ->
                DropdownMenuItem(text = { Text(option) }, onClick = {
                    open = false
                    choose(index)
                })
            }
        }
    }
}

@Composable
private fun VoiceStep(title: String, percent: Int, range: IntRange, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("$title · $percent%", Modifier.weight(1f))
        TextButton(enabled = percent > range.first, onClick = { change(maxOf(range.first, percent - 10)) }) {
            Text("−10")
        }
        TextButton(enabled = percent < range.last, onClick = { change(minOf(range.last, percent + 10)) }) {
            Text("+10")
        }
    }
}

@Composable
private fun VoiceOption(title: String, description: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = change)
        .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(description, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .76f))
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
fun VoiceControls(vm: AuviaModel) {
    val voice = vm.voice
    val prefs = vm.state.voice
    fun apply(next: VoicePrefs) {
        voice.stop()
        vm.update(vm.state.copy(voice = next))
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Conversation", style = MaterialTheme.typography.titleMedium)
        VoiceOption("Read replies aloud",
            "Speak completed regular chat replies while Auvia is open. People nearby may hear private messages.",
            prefs.readReplies) { apply(prefs.copy(readReplies = it)) }
        HorizontalDivider()
        VoiceOption("Live voice visual", "Show a visual while listening, generating and speaking.",
            prefs.showVisual) { vm.update(vm.state.copy(voice = prefs.copy(showVisual = it))) }
        if (prefs.showVisual) {
            VoicePicker("Visual · " + prefs.look.title, VoiceLook.entries.map { it.title }) { i ->
                vm.update(vm.state.copy(voice = prefs.copy(look = VoiceLook.entries[i])))
            }
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(if (LocalStyle.current.reduceMotion) "Preview · reduced motion" else "Visual preview · silent",
                        style = MaterialTheme.typography.labelMedium)
                    VoiceGraphic(prefs, VoicePhase.PREVIEW)
                }
            }
        }
        Text("Speech output", style = MaterialTheme.typography.titleMedium)
        Text("Synthetic speech uses the Android speech engine. Only voices marked for offline use are listed. Changing speaker, speed or pitch stops playback.")
        OutlinedButton(onClick = voice::refresh) { Text("Find installed voices") }
        if (voice.speakers.isNotEmpty() || prefs.voiceName.isNotEmpty()) {
            val available = voice.speakers
            val ids = listOf("") + available.map { it.id }
            val names = listOf("Device language") + available.map { it.locale.displayName + " · " + it.id }
            VoicePicker("Speaker · " + (names.getOrNull(ids.indexOf(prefs.voiceName)) ?: prefs.voiceName), names) {
                apply(prefs.copy(voiceName = ids[it]))
            }
        }
        VoiceStep("Speed", prefs.speed, 50..200) { apply(prefs.copy(speed = it)) }
        VoiceStep("Pitch", prefs.pitch, 70..130) { apply(prefs.copy(pitch = it)) }
        Button(onClick = { voice.read("Hello, this is Auvia. Your AI. Your models. Your rules.", prefs) }) {
            Text("Preview voice")
        }
        if (remember(voice) { voice.supportsDictation() }) {
            val tags = listOf("", "en-US", "en-GB", "es-US", "es-ES", "fr-FR", "de-DE", "it-IT",
                "hi-IN", "pt-BR", "ar-SA", "ja-JP", "ko-KR", "zh-CN")
            val names = tags.map { if (it.isEmpty()) "Device language" else Locale.forLanguageTag(it).displayName }
            VoicePicker("Dictation · " + (names.getOrNull(tags.indexOf(prefs.inputTag)) ?: prefs.inputTag), names) {
                apply(prefs.copy(inputTag = tags[it]))
            }
            Text("Dictation language is a request. Your device needs a compatible offline language pack.")
        } else {
            Text("On-device dictation is unavailable. Android 12 or newer and a compatible speech service are required.")
        }
    }
}
