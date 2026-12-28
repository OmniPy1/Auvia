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
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.rounded.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import android.provider.Settings
import android.net.Uri
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.absoluteValue
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.Locale

@Composable
fun VoiceStatus(vm: AuviaModel) {
    val voice = vm.voice
    if (voice.status.isBlank() || voice.capturing || voice.sessionVisible) return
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
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val thread = vm.chat.id
    var muted by remember(thread) { mutableStateOf(false) }
    var handsFree by remember(thread) { mutableStateOf(false) }
    var reply by remember(thread) { mutableStateOf<SpokenReply?>(null) }
    var original by remember(thread) { mutableStateOf("") }

    fun available() = vm.foreground && vm.loaded && !vm.busy && !vm.importing && !vm.listing &&
        vm.chat.id == thread && vm.lookup == null && vm.pending == null
    fun localReady() = vm.localOnly && vm.localStatus == "Ready" && !vm.temporary &&
        vm.attachment == null && !vm.keyBusy
    val direct = localReady() && vm.draft.isBlank()

    fun closeSheet() {
        muted = false
        handsFree = false
        reply = null
        original = ""
        voice.sessionVisible = false
    }
    fun endSession() {
        if (!voice.sessionVisible) return
        val generating = reply != null && vm.busy && vm.chat.id == thread
        closeSheet()
        if (generating) vm.stop() else voice.stop()
    }
    fun listen() {
        if (!available() || voice.capturing) return
        muted = false
        val before = vm.draft
        val route = vm.state.provider
        val offline = vm.localOnly
        val model = if (offline) vm.state.weightId else vm.model
        val host = vm.serverHost
        val clean = before.isBlank() && vm.attachment == null && !vm.temporary
        val askLocal = clean && localReady()
        original = before
        reply = null
        voice.sessionVisible = true
        voice.dictate(vm.state.voice) { spoken ->
            val next = withTranscript(before, spoken)
            if (!voice.sessionVisible || !available() || vm.draft != before || next == null) {
                closeSheet()
                vm.notice = "Couldn’t insert speech. Your draft was preserved."
                return@dictate
            }
            vm.draft = next
            val unchanged = offline == vm.localOnly && if (offline) model == vm.state.weightId
                else route == vm.state.provider && model == vm.model && host == vm.serverHost
            val separateTool = independentQuestion(next)
            if (!clean || !unchanged || vm.temporary || vm.attachment != null ||
                (!separateTool && (vm.keyBusy || (offline && (!askLocal || !localReady()))))) {
                closeSheet()
                vm.notice = "Speech added to your draft. Review and tap send."
                return@dictate
            }
            if (offline) reply = SpokenReply(thread, model, next, vm.chat.turns.size, voice.completedPlaybacks)
            else closeSheet()
            sent()
            // Keep cloud review and live lookup approvals in their normal sheets.
            vm.prepare(spokenTurn = true)
            if (vm.lookup != null || vm.pending != null || (!vm.busy && !voice.running)) closeSheet()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        // Permission can return after navigation or recreation. Never queue a future mic start.
        vm.notice = if (allowed) "Microphone ready. Tap the waveform to talk."
            else "To talk, allow microphone access in Android settings."
    }
    DisposableEffect(voice, lifecycle, thread) {
        // A pause/resume pair can happen between frames, before Compose observes foreground=false.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) endSession()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            endSession()
        }
    }

    val turn = reply
    LaunchedEffect(turn, voice.sessionVisible, vm.foreground, vm.busy, voice.running,
        voice.completedPlaybacks, handsFree, direct, muted) {
        if (!voice.sessionVisible) return@LaunchedEffect
        if (!vm.foreground) {
            endSession()
            return@LaunchedEffect
        }
        if (muted || vm.busy || voice.running) return@LaunchedEffect
        if (voice.status.isNotBlank()) {
            handsFree = false
            return@LaunchedEffect
        }
        fun canResume() = turn != null && turn === reply && voice.sessionVisible &&
            !voice.running && available() && turn.canListenAgain(vm.chat, vm.state.weightId,
                handsFree, vm.foreground, localReady(), voice.playbackCompleted, voice.completedPlaybacks)
        if (canResume()) {
            kotlinx.coroutines.delay(450)
            if (canResume()) {
                listen()
                return@LaunchedEffect
            }
        }
        closeSheet()
    }

    if (!vm.busy) FilledIconButton(enabled = available(), colors = IconButtonDefaults.filledIconButtonColors(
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
        val ink = LocalContentColor.current
        Canvas(Modifier.size(24.dp).semantics { contentDescription = "Talk to Auvia" }) {
            val unit = size.width / 6f
            val heights = listOf(.09f, .87f, 2.15f, 1.12f, .10f)
            heights.forEachIndexed { i, h ->
                val x = center.x + (i - 2) * unit
                drawLine(ink, Offset(x, center.y - unit * h), Offset(x, center.y + unit * h),
                    strokeWidth = unit * .40f, cap = StrokeCap.Round)
            }
        }
    }
    if (unavailable) ActionSheet(onDismissRequest = { unavailable = false }, scrollBody = true,
        title = { Text("Voice input unavailable") },
        text = { Text("This device needs Android 12 or later and an on-device speech recognizer. You can still type or use your keyboard’s voice input.") },
        confirmButton = { TextButton(onClick = { unavailable = false }) { Text("Got it") } })

    if (!voice.sessionVisible) return
    val interrupted = !voice.running && !vm.busy && voice.status.isNotBlank()
    val playing = turn != null && voice.running && !voice.capturing
    val canRecover = interrupted && voice.unfinished.isNotBlank()
    val title = when {
        muted -> "Microphone muted"
        vm.busy -> "Thinking…"
        canRecover -> "No final transcript"
        interrupted -> "Voice stopped"
        voice.status.isNotBlank() -> voice.status
        handsFree -> "Listening again shortly…"
        else -> "Voice conversation"
    }
    val showText = vm.state.voice.liveTranscript
    val phase = when {
        voice.capturing && !voice.ending -> VoicePhase.LISTEN
        voice.speaking -> VoicePhase.SPEAK
        else -> VoicePhase.THINK
    }
    val inactive = muted || interrupted || voice.paused
    Dialog(onDismissRequest = { endSession() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).enterPage("voice")) {
            if (vm.state.voice.showVisual) VoiceGlow(phase, inactive, voice)
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    if (!inactive) VoiceGraphic(vm.effectiveVoice(), phase, level = voice.level,
                        beat = voice.speechBeat, height = 104.dp)
                    if (showText && turn != null && !interrupted) {
                        Surface(Modifier.align(Alignment.End), shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                            Text(turn.question, Modifier.padding(14.dp), style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                    val words = when {
                        canRecover && showText -> voice.unfinished
                        interrupted -> voice.status
                        !showText -> ""
                        voice.capturing -> voice.partial
                        vm.busy -> vm.partial
                        else -> voice.caption
                    }
                    if (words.isNotBlank()) {
                        val scroll = rememberScrollState()
                        val live = !interrupted && (voice.capturing || vm.busy)
                        LaunchedEffect(words, live) { scroll.scrollTo(if (live) scroll.maxValue else 0) }
                        Text(words, Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(scroll),
                            style = readingStyle())
                    }
                    when {
                        canRecover -> Text("These words may be incomplete. You can keep them in your draft for review. Nothing was sent.")
                        interrupted -> Unit
                        muted -> Text("Tap the microphone to start a new phrase.")
                        voice.capturing && direct -> Text("Auvia will answer aloud. Live lookups need approval.")
                        voice.capturing -> Text(when {
                            vm.draft.isNotBlank() || vm.temporary || vm.attachment != null ->
                                "Speech will go into your draft for review."
                            vm.localOnly -> "Time and lookups work here. Other requests go into your draft until a model is ready."
                            else -> "Review before sending online. Auvia will read the answer aloud."
                        })
                        else -> Text("Microphone off", style = MaterialTheme.typography.labelMedium)
                    }
                    if (!interrupted && ((voice.capturing && direct) || turn != null)) {
                        VoiceOption("Hands-free", "Listen again after each spoken local reply until you stop.", handsFree) {
                            handsFree = it
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 12.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically) {
                    if (voice.capturing || muted) {
                        FilledTonalIconButton(onClick = {
                            if (muted) listen() else {
                                muted = true
                                handsFree = false
                                voice.stop()
                            }
                        }, enabled = !voice.ending) {
                            Icon(if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                if (muted) "Resume listening" else "Mute and discard this phrase")
                        }
                    }
                    if (voice.canPause) FilledTonalIconButton(onClick = voice::togglePause) {
                        Icon(if (voice.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            if (voice.paused) "Resume" else "Pause")
                    }
                    Box(Modifier.weight(1f, fill = false)) {
                        when {
                            voice.capturing -> Button(onClick = voice::finishCapture, enabled = voice.listening && !voice.ending) {
                                Text(if (direct) "Finish and ask" else "Finish")
                            }
                            canRecover -> Button(onClick = {
                                val draft = withTranscript(original, voice.unfinished)
                                if (available() && original == vm.draft && draft != null) {
                                    vm.draft = draft
                                    vm.notice = "Unfinished speech added. Review it before sending."
                                } else vm.notice = "Couldn’t insert speech. Your draft was preserved."
                                endSession()
                            }) { Text("Keep in draft") }
                            interrupted && turn == null -> Button(onClick = { handsFree = false; listen() }) { Text("Try again") }
                            playing && direct -> Button(onClick = {
                                if (voice.sessionVisible && voice.running && !voice.capturing && reply === turn &&
                                    localReady() && vm.draft.isBlank() && available()) listen()
                            }) { Text("Interrupt and talk") }
                        }
                    }
                    FilledIconButton(onClick = { endSession() },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.onSurface,
                            contentColor = MaterialTheme.colorScheme.surface)) {
                        Icon(Icons.Rounded.Close, if (voice.capturing) "Discard and close" else "End voice")
                    }
                }
            }
        }
    }
}

@Composable
private fun VoiceGlow(phase: VoicePhase, inactive: Boolean, voice: VoiceController) {
    val style = LocalStyle.current
    if (style.highContrast) return
    val color by animateColorAsState(when (phase) {
        VoicePhase.LISTEN -> Color(0xff789bd8)
        VoicePhase.SPEAK -> Color(0xffde805f)
        else -> MaterialTheme.colorScheme.primary
    }, tween(style.transitionMs), label = "Voice light")
    val power = animateFloatAsState(when {
        inactive -> 0f
        style.reduceMotion -> .35f
        else -> .35f + voice.level * .65f
    }, tween(style.transitionMs), label = "Voice energy")
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Brush.radialGradient(listOf(color.copy(alpha = .46f * power.value), Color.Transparent),
            Offset(center.x, size.height), minOf(size.width, size.height) * (.57f + power.value * .25f)))
    }
}

@Composable
private fun VoicePicker(label: String, options: List<String>, choose: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        VoiceRow(label.substringBefore(" · "), label.substringAfter(" · ", "")) { open = true }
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
private fun VoiceRow(title: String, detail: String = "", action: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().softTap(onClick = action).heightIn(min = 58.dp).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (detail.isNotBlank()) Text(detail, Modifier.weight(1f), maxLines = 2,
                textAlign = TextAlign.End, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Rounded.ChevronRight, contentDescription = null)
        }
    }
}

@Composable
private fun VoiceStep(title: String, percent: Int, range: IntRange, change: (Int) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(if (percent == 100) "Normal" else "$percent%", color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(enabled = percent > range.first, onClick = { change(maxOf(range.first, percent - 10)) }) {
                Text("−10")
            }
            TextButton(enabled = percent < range.last, onClick = { change(minOf(range.last, percent + 10)) }) {
                Text("+10")
            }
        }
    }
}

@Composable
private fun VoiceOption(title: String, description: String, checked: Boolean, change: (Boolean) -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().softSwitch(checked, change)
            .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f).padding(end = 12.dp, top = 4.dp, bottom = 4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .76f))
            }
            Switch(checked, onCheckedChange = null)
        }
    }
}

@Composable
fun VoiceControls(vm: AuviaModel) {
    val voice = vm.voice
    val prefs = vm.state.voice
    val context = LocalContext.current
    LaunchedEffect(voice) { if (!voice.running && voice.speakers.isEmpty()) voice.refresh() }
    fun apply(next: VoicePrefs) {
        voice.stop()
        vm.update(vm.state.copy(voice = next))
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        SectionTabs(listOf("Conversation", "Voices", "Language"), tab) {
            if (tab != it) voice.stop()
            tab = it
        }
        Column(Modifier.fillMaxWidth().enterPage(tab), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (tab == 0) {
                Text("Voice mode", style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                VoiceOption("Read replies aloud",
                    "Also speak typed replies while the app is open. Others may hear them.",
                    prefs.readReplies) { apply(prefs.copy(readReplies = it)) }
                VoiceOption("Show live transcript", "See your words and replies during a voice conversation.",
                    prefs.liveTranscript) { apply(prefs.copy(liveTranscript = it)) }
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
                            VoiceGraphic(vm.effectiveVoice(), VoicePhase.PREVIEW)
                        }
                    }
                }
                if (voice.supportsDictation()) {
                    Text("Dictation", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    VoiceOption("Auto-stop dictation",
                        "Finish after ${if (prefs.longPauses) 5 else 3} seconds without new words. Android may end sooner or omit partial results.",
                        prefs.autoStop) { apply(prefs.copy(autoStop = it)) }
                    VoiceOption("Longer pauses", "Ask Android to wait longer between phrases. Support varies.",
                        prefs.longPauses) { apply(prefs.copy(longPauses = it)) }
                    VoiceOption("Play sound effects", "Play a system click on final recognition if touch sounds are enabled.",
                        prefs.soundEffects) { apply(prefs.copy(soundEffects = it)) }
                }
                VoiceRow("Privacy settings") {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)))
                    }.onFailure { vm.notice = "Open Auvia in Android settings to review permissions." }
                }
            }
            if (tab == 1) {
                val key = vm.currentSpeakerKey()
                val output = prefs.forModel(key)
                val custom = key != null && key in prefs.modelVoices
                fun changeOutput(next: VoicePrefs) = apply(prefs.withOutput(if (custom) key else null, next))
                val neural = output.voiceName.startsWith("supertonic:")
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
                    fun choose(id: String) = changeOutput(output.previewOutput(id))
                    if (voice.packReady || available.isNotEmpty()) androidx.compose.runtime.key(vm.currentSpeakerKey(), ids) {
                        SpeakerDeck(names, ids.indexOf(output.voiceName), voice,
                            { index -> voice.read("Hello, this is Auvia. How can I help today?", output.previewOutput(ids[index])) },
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
        }
        TextButton(onClick = { voice.refresh(); tab = 1 }) { Text("Find installed voices") }
    }
}

@Composable
private fun SpeakerDeck(names: List<String>, selected: Int, voice: VoiceController,
                        preview: (Int) -> Unit, select: (Int) -> Unit) {
    val pager = rememberPagerState(initialPage = selected.coerceAtLeast(0)) { names.size }
    val scope = rememberCoroutineScope()
    val reduced = LocalStyle.current.reduceMotion
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(selected) {
        if (selected >= 0 && selected != pager.currentPage) pager.scrollToPage(selected)
    }
    LaunchedEffect(pager.isScrollInProgress) { if (pager.isScrollInProgress) voice.stop() }
    Text("Voice mode", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val edge = minOf(maxWidth * .50f, 204.dp)
        HorizontalPager(state = pager, contentPadding = PaddingValues(horizontal = (maxWidth - edge) / 2),
            pageSpacing = 14.dp, modifier = Modifier.fillMaxWidth()) { page ->
            val active = pager.currentPage == page
            Surface(Modifier.size(edge).graphicsLayer {
                val delta = (pager.currentPage - page + pager.currentPageOffsetFraction).absoluteValue.coerceAtMost(1f)
                if (!reduced) { scaleX = 1f - delta * .25f; scaleY = scaleX }
                alpha = 1f - .20f * delta
            }.softTap(onClickLabel = if (active) "Preview voice" else "Center voice") {
                if (active) preview(page)
                else scope.launch { if (reduced) pager.scrollToPage(page) else pager.animateScrollToPage(page) }
            }, shape = RoundedCornerShape(20), color = colors.surfaceContainer,
                border = BorderStroke(1.dp, colors.onSurface.copy(alpha = if (active) .27f else .12f))) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0f to Color.Transparent, .72f to Color.Transparent,
                    1f to colors.primary.copy(alpha = if (active) .16f else .02f)
                )).padding(12.dp), contentAlignment = Alignment.Center) {
                    Text(names[page].substringBefore(" · "), style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    val page = pager.currentPage
    val count = minOf(names.size, 5)
    val first = (page - count / 2).coerceIn(0, names.size - count)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        repeat(count) {
            Box(Modifier.size(6.dp).background(colors.onSurface.copy(alpha = if (it + first == page) 1f else .24f), CircleShape))
        }
    }
    Text(names[page].substringAfter(" · "), Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
        color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly) {
        Text("${page + 1} / ${names.size}", style = MaterialTheme.typography.labelMedium)
        TextButton(enabled = !pager.isScrollInProgress, onClick = {
            if (voice.running) voice.stop() else preview(page)
        }) { Text(if (voice.running) "Stop" else "Preview") }
        TextButton(enabled = selected != page && !pager.isScrollInProgress,
            onClick = { select(page) }) { Text(if (selected == page) "Selected" else "Use voice") }
    }
}
