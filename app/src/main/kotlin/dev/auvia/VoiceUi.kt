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
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.runtime.saveable.rememberSaveable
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
    if (voice.speaking) VoiceGraphic(vm.effectiveVoice(), VoicePhase.SPEAK, level = voice.level, beat = voice.speechBeat, height = 42.dp)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(voice.status, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall)
        if (voice.canPause) TextButton(onClick = voice::togglePause) { Text(if (voice.paused) "Resume" else "Pause") }
        TextButton(onClick = voice::stop) { Text(if (voice.running) "Stop audio" else "Dismiss") }
    }
}

@Composable
internal fun TalkButton(vm: AuviaModel, sent: () -> Unit) {
    val voice = vm.voice
    val context = LocalContext.current
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    var unavailable by remember { mutableStateOf(false) }
    var followUp by remember(vm.chat.id) { mutableStateOf(false) }
    var baseline by remember(vm.chat.id) { mutableIntStateOf(0) }
    val canStart = !vm.busy && !vm.importing && !vm.listing && vm.loaded
    val direct = vm.localOnly && vm.draft.isBlank() && vm.attachment == null && !vm.temporary &&
        vm.localStatus == "Ready"
    fun listen() {
        if (vm.busy || vm.importing || vm.listing || voice.capturing || !vm.foreground || vm.lookup != null || vm.pending != null) return
        baseline = voice.completedPlaybacks
        val thread = vm.chat.id
        val before = vm.draft
        val route = vm.state.provider
        val offline = vm.localOnly
        val model = if (offline) vm.localName else vm.model
        val clean = before.isBlank() && vm.attachment == null && !vm.temporary
        voice.dictate(vm.state.voice) { spoken ->
            val next = withTranscript(before, spoken)
            if (next == null || vm.busy || thread != vm.chat.id || vm.draft != before) {
                vm.notice = "Couldn’t insert speech. Your draft was preserved."
            } else {
                vm.draft = next
                val sameModel = offline == vm.localOnly &&
                    if (offline) model == vm.localName else route == vm.state.provider && model == vm.model
                if (clean && vm.foreground && sameModel && !vm.temporary && vm.attachment == null &&
                    !vm.importing && !vm.listing && !vm.keyBusy) {
                    sent()
                    vm.prepare(spokenTurn = true)
                    if (vm.lookup != null || !offline) followUp = false
                } else vm.notice = "Speech added to your draft. Review and tap send."
            }
        }
    }
    var awaitingMic by remember { mutableStateOf(false) }
    LaunchedEffect(awaitingMic, vm.foreground) {
        if (awaitingMic && vm.foreground) {
            awaitingMic = false
            listen()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) awaitingMic = true
        else vm.notice = "To talk, allow microphone access in Android settings."
    }
    DisposableEffect(voice) {
        onDispose { if (voice.capturing) voice.stop() }
    }
    // Resume only after successful playback in this visible, explicitly opted-in session.
    // Failure, manual stop, a lifecycle transition or a changed draft ends the loop.
    LaunchedEffect(followUp, vm.foreground, vm.busy, voice.running, voice.completedPlaybacks, direct) {
        if (!followUp) return@LaunchedEffect
        if (!vm.foreground) {
            followUp = false
            if (voice.capturing) voice.stop()
        } else if (!vm.busy && !voice.running) {
            if (voice.completedPlaybacks != baseline && direct && canStart) {
                kotlinx.coroutines.delay(300)
                if (vm.foreground && vm.draft.isBlank() && !voice.running && followUp) listen()
                else followUp = false
            } else followUp = false
        }
    }
    fun endSession() {
        followUp = false
        if (vm.busy) vm.stop() else voice.stop()
    }
    if (!vm.busy) FilledIconButton(enabled = canStart, colors = IconButtonDefaults.filledIconButtonColors(
        containerColor = MaterialTheme.colorScheme.onSurface,
        contentColor = MaterialTheme.colorScheme.surface), onClick = {
        focus.clearFocus()
        voice.stop()
        when {
            !voice.supportsDictation() -> unavailable = true
            context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> listen()
            else -> permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }) {
        Icon(Icons.Rounded.GraphicEq, "Talk to Auvia")
    }
    if (unavailable) ActionSheet(onDismissRequest = { unavailable = false }, scrollBody = true,
        title = { Text("Voice input unavailable") },
        text = { Text("This device needs Android 12 or later and an on-device speech recognizer. You can still type or use your keyboard’s voice input.") },
        confirmButton = { TextButton(onClick = { unavailable = false }) { Text("Got it") } })
    if (voice.capturing || followUp) {
        ActionSheet(onDismissRequest = { endSession() }, title = {
            Text(when {
                vm.busy -> "Thinking…"
                voice.status.isNotBlank() -> voice.status
                else -> "Voice conversation"
            })
        }, scrollBody = true,
            text = {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    when {
                        vm.busy || voice.ending -> ThinkingWave(vm.state.voice)
                        voice.capturing -> VoiceGraphic(vm.state.voice, VoicePhase.LISTEN, level = voice.level, height = 118.dp)
                        voice.speaking -> VoiceGraphic(vm.effectiveVoice(), VoicePhase.SPEAK, level = voice.level,
                            beat = voice.speechBeat, height = 118.dp)
                    }
                    if (voice.partial.isNotBlank()) Text(voice.partial, style = readingStyle())
                    if (voice.capturing && direct) {
                        if (!followUp) Text("Auvia will answer aloud when you finish.")
                        VoiceOption("Hands-free", "Listen again after each local reply until you end this session.", followUp) {
                            followUp = it
                        }
                    } else if (voice.capturing) Text(when {
                        vm.draft.isNotBlank() || vm.temporary || vm.attachment != null -> "Speech will go into your draft for review."
                        !vm.localOnly -> "Review the message before sending online. Auvia will read the answer aloud."
                        else -> "Auvia will ask when you finish. Live lookups need approval."
                    })
                    else if (followUp) {
                        Text("Microphone off · Listening resumes after the reply.")
                        if (voice.canPause) TextButton(onClick = voice::togglePause) {
                            Text(if (voice.paused) "Resume" else "Pause")
                        }
                    }
                }
            }, confirmButton = {
                if (voice.capturing) Button(onClick = voice::finishCapture, enabled = voice.listening && !voice.ending) {
                    Text(if (direct) "Finish and ask" else "Finish")
                }
                else if (followUp && voice.running && direct) Button(onClick = { voice.stop(); listen() }) {
                    Text("Interrupt and talk")
                }
            }, dismissButton = { TextButton(onClick = { endSession() }) {
                Text(if (followUp) "End session" else "Discard")
            } })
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
    Row(Modifier.fillMaxWidth().softSwitch(checked, change)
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
        var tab by rememberSaveable { mutableIntStateOf(0) }
        SectionTabs(listOf("Conversation", "Voices", "Language"), tab) {
            if (tab != it) voice.stop()
            tab = it
        }
        if (tab == 0) {
            Text("Tap the waveform in an empty chat for a spoken reply from a ready offline model. Other messages go to your draft.",
                style = MaterialTheme.typography.bodyMedium)
            VoiceOption("Read replies aloud",
                "Also speak typed replies while the app is open. Others may hear them.",
                prefs.readReplies) { apply(prefs.copy(readReplies = it)) }
            HorizontalDivider()
            if (voice.supportsDictation()) {
                VoiceOption("Longer pauses", "Ask Android to wait longer between phrases. Support varies.",
                    prefs.longPauses) { apply(prefs.copy(longPauses = it)) }
                HorizontalDivider()
            }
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
        }
        if (tab == 1) {
            val key = vm.currentSpeakerKey()
            val output = prefs.forModel(key)
            val custom = key != null && key in prefs.modelVoices
            fun changeOutput(next: VoicePrefs) = apply(prefs.withOutput(if (custom) key else null, next))
            val neural = output.voiceName.startsWith("supertonic:")
            VoicePack(vm, key.takeIf { custom })
            if (key != null) {
                val model = if (vm.localOnly) vm.localName else vm.state.provider.label + " · " + vm.model
                VoiceOption("Customize for this model", model + if (custom)
                    " · Off clears this override."
                    else " · Using shared settings.", custom) { on ->
                    apply(if (on) prefs.withOutput(key, prefs) else prefs.copy(modelVoices = prefs.modelVoices - key))
                }
            } else Text("Editing the shared voice. Choose a model to save a separate voice for it.")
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
            if (voice.packReady || available.isNotEmpty() || output.voiceName.isNotEmpty()) {
                val neuralIds = if (voice.packReady) NeuralVoice.ids else emptyList()
                val ids = neuralIds.map { "supertonic:$it" } + listOf("") + available.map { it.id }
                val names = neuralIds.map { "Supertonic $it · English · Neural" } + listOf("Auto · device language") + available.map {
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
                fun choose(id: String) {
                    changeOutput(if (id.startsWith("supertonic:")) output.copy(voiceName = id,
                        pitch = 100, speed = output.speed.coerceIn(70, 160)) else output.copy(voiceName = id))
                }
                if (voice.packReady || available.isNotEmpty()) androidx.compose.runtime.key(vm.currentSpeakerKey(), ids) {
                    SpeakerDeck(names, ids.indexOf(output.voiceName), voice::stop,
                        { index -> voice.read("Hello, this is Auvia. How can I help today?", output.copy(voiceName = ids[index])) },
                        { index -> choose(ids[index]) })
                }
                VoicePicker("Speaker · " + (names.getOrNull(ids.indexOf(output.voiceName)) ?: output.voiceName), names) {
                    choose(ids[it])
                }
                if (output.voiceName.isEmpty()) {
                    val auto = pickSpeaker(available, "", Locale.getDefault())
                    Text(if (auto == null) "No matching voice. Choose an installed speaker."
                        else "Auto selected · " + names[ids.indexOf(auto.id)], style = MaterialTheme.typography.bodySmall)
                }
            }
            VoiceStep("Speed", output.speed, if (neural) 70..160 else 50..200) { changeOutput(output.copy(speed = it)) }
            if (!neural) VoiceStep("Pitch", output.pitch, 70..130) { changeOutput(output.copy(pitch = it)) }
            var advanced by rememberSaveable { mutableStateOf(false) }
            TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Hide sample" else "Custom sample") }
            if (advanced) {
            var sample by remember { mutableStateOf("Hello, this is Auvia. What would you like to work on today?") }
            OutlinedTextField(sample, { sample = it.take(320) }, Modifier.fillMaxWidth(), shape = fieldShape(),
                label = { Text("Voice sample") }, maxLines = 4)
            Button(enabled = sample.isNotBlank(), onClick = { voice.read(sample, output) }) {
                Text("Preview voice")
            }
            }
            TextButton(onClick = { changeOutput(output.copy(voiceName = "", speed = 100, pitch = 100)) }) {
                Text("Reset speaker, speed and pitch")
            }
        }
        if (tab == 2) {
            if (remember(voice) { voice.supportsDictation() }) {
                val tags = listOf("", "en-US", "en-GB", "es-US", "es-ES", "fr-FR", "de-DE", "it-IT",
                    "hi-IN", "pt-BR", "ar-SA", "ja-JP", "ko-KR", "zh-CN")
                val names = tags.map { if (it.isEmpty()) "Device language" else Locale.forLanguageTag(it).displayName }
                VoicePicker("Dictation · " + (names.getOrNull(tags.indexOf(prefs.inputTag)) ?: prefs.inputTag), names) {
                    apply(prefs.copy(inputTag = tags[it]))
                }
                Text("Requires a matching offline language pack.")
            } else {
                Text("On-device dictation is unavailable. Android 12 or newer and a compatible speech service are required.")
            }
        }
        OutlinedButton(onClick = { voice.refresh(); tab = 1 }) { Text("Find installed voices") }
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
        }.softTap {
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
