package dev.auvia

import android.Manifest
import android.content.Intent
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch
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
    LaunchedEffect(voice) { if (!voice.running && voice.speakers.isEmpty()) voice.refresh() }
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
        val key = vm.currentSpeakerKey()
        val output = prefs.forModel(key)
        val custom = key != null && key in prefs.modelVoices
        fun changeOutput(next: VoicePrefs) = apply(prefs.withOutput(if (custom) key else null, next))
        if (key != null) {
            val model = if (vm.localOnly) vm.localName else vm.state.provider.label + " · " + vm.model
            VoiceOption("Customize for this model", model + if (custom)
                " · Turning this off removes its speaker, pitch and speed override."
                else " · Edits below affect every model using the shared voice.", custom) { on ->
                apply(if (on) prefs.withOutput(key, prefs) else prefs.copy(modelVoices = prefs.modelVoices - key))
            }
        } else Text("Editing the shared voice. Choose a model to save a separate voice for it.")
        Text("Android supplies offline speech. Auto prefers your language and region, then the highest quality reported by the engine. Preview it to hear the actual sound.")
        OutlinedButton(onClick = voice::refresh) { Text("Find installed voices") }
        val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (!voice.running) voice.refresh()
        }
        voice.installPackage?.let { pkg ->
            OutlinedButton(onClick = {
                voice.stop()
                runCatching { installer.launch(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(pkg)) }
                    .onFailure { vm.notice = "Open Android speech settings to manage language packs." }
            }) { Text("Install voice data in Android") }
        }
        val available = voice.speakers
        if (available.isNotEmpty() || output.voiceName.isNotEmpty()) {
            val ids = listOf("") + available.map { it.id }
            val names = listOf("Auto · device language") + available.map {
                val rating = when (it.quality) {
                    Voice.QUALITY_VERY_HIGH -> "Very high"
                    Voice.QUALITY_HIGH -> "High"
                    Voice.QUALITY_NORMAL -> "Standard"
                    Voice.QUALITY_LOW -> "Low"
                    Voice.QUALITY_VERY_LOW -> "Very low"
                    else -> "Unrated"
                }
                it.locale.displayName + " · " + rating + " · " + it.id
            }
            if (available.isNotEmpty()) androidx.compose.runtime.key(vm.currentSpeakerKey(), ids) {
                SpeakerDeck(names, ids.indexOf(output.voiceName), voice::stop,
                    { index -> voice.read("Hello, this is Auvia. How can I help today?", output.copy(voiceName = ids[index])) },
                    { index -> changeOutput(output.copy(voiceName = ids[index])) })
            }
            VoicePicker("Speaker · " + (names.getOrNull(ids.indexOf(output.voiceName)) ?: output.voiceName), names) {
                changeOutput(output.copy(voiceName = ids[it]))
            }
            if (output.voiceName.isEmpty()) {
                val auto = pickSpeaker(available, "", Locale.getDefault())
                Text(if (auto == null) "No matching voice. Choose an installed speaker."
                    else "Auto selected · " + names[ids.indexOf(auto.id)], style = MaterialTheme.typography.bodySmall)
            }
        }
        VoiceStep("Speed", output.speed, 50..200) { changeOutput(output.copy(speed = it)) }
        VoiceStep("Pitch", output.pitch, 70..130) { changeOutput(output.copy(pitch = it)) }
        var sample by remember { mutableStateOf("Hello, this is Auvia. What would you like to work on today?") }
        OutlinedTextField(sample, { sample = it.take(320) }, Modifier.fillMaxWidth(), shape = fieldShape(),
            label = { Text("Voice sample") }, maxLines = 4)
        Button(enabled = sample.isNotBlank(), onClick = { voice.read(sample, output) }) {
            Text("Preview voice")
        }
        TextButton(onClick = { changeOutput(output.copy(voiceName = "", speed = 100, pitch = 100)) }) {
            Text("Reset speaker, speed and pitch")
        }
        HorizontalDivider()
        Text("Speech input", style = MaterialTheme.typography.titleMedium)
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

@Composable
private fun SpeakerDeck(names: List<String>, selected: Int, stop: () -> Unit,
                        preview: (Int) -> Unit, select: (Int) -> Unit) {
    val pager = rememberPagerState(initialPage = selected.coerceAtLeast(0)) { names.size }
    val scope = rememberCoroutineScope()
    val reduced = LocalStyle.current.reduceMotion
    LaunchedEffect(selected) {
        if (selected >= 0 && selected != pager.currentPage) pager.scrollToPage(selected)
    }
    LaunchedEffect(pager.isScrollInProgress) { if (pager.isScrollInProgress) stop() }
    Text("Swipe to explore installed voices", style = MaterialTheme.typography.labelMedium)
    HorizontalPager(state = pager, contentPadding = PaddingValues(horizontal = 36.dp), pageSpacing = 10.dp) { page ->
        Surface(Modifier.fillMaxWidth().graphicsLayer {
            val delta = (pager.currentPage - page + pager.currentPageOffsetFraction).absoluteValue.coerceAtMost(1f)
            if (!reduced) { scaleX = 1f - delta * .08f; scaleY = scaleX }
        }.clickable {
            if (pager.currentPage == page) preview(page)
            else scope.launch { if (reduced) pager.scrollToPage(page) else pager.animateScrollToPage(page) }
        }, shape = MaterialTheme.shapes.extraLarge, color = if (selected == page)
            MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(16.dp).heightIn(min = 120.dp), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(names[page].substringBefore(" · "), style = MaterialTheme.typography.titleMedium)
                Text(names[page].substringAfter(" · "), style = MaterialTheme.typography.bodySmall, maxLines = 3,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(if (selected == page) "Selected · Tap to listen" else "Tap to listen",
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text("${pager.currentPage + 1} / ${names.size}")
        TextButton(onClick = stop) { Text("Stop") }
        TextButton(enabled = selected != pager.currentPage, onClick = { select(pager.currentPage) }) { Text("Use voice") }
    }
}
