package dev.auvia

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.rounded.*
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import kotlin.math.sin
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
import androidx.compose.ui.platform.testTag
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
    ChatWakeIndicator(vm)
    if (voice.status.isBlank() || voice.capturing || voice.sessionVisible || voice.previewing) return
    if (voice.speaking || voice.paused) VoiceGraphic(vm.effectiveVoice(), VoicePhase.SPEAK, level = voice.level,
        beat = voice.speechBeat, trace = voice.trace, height = 76.dp, paused = voice.paused)
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(voice.status, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall)
        if (voice.canPause) TextButton(onClick = voice::togglePause) { Text(if (voice.paused) "Resume" else "Pause") }
        TextButton(onClick = voice::stop) { Text(if (voice.running) "Stop audio" else "Dismiss") }
    }
}

@Composable
internal fun TalkButton(vm: AuviaModel, sent: () -> Unit, configureModels: () -> Unit) {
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
    var choice by remember(thread) { mutableStateOf<VoiceDraftChoice?>(null) }

    fun available() = !vm.livePanel && vm.foreground && vm.loaded && !vm.busy && !vm.importing && !vm.listing &&
        vm.chat.id == thread && vm.lookup == null && vm.pending == null && vm.pendingPhone == null &&
        vm.pendingReminder == null && vm.pendingFacts.isEmpty() && !vm.requestPicture && !vm.pictureBusy
    fun localReady() = vm.localOnly && vm.localStatus == "Ready" && !vm.temporary &&
        vm.attachment == null && !vm.keyBusy
    fun destination() = if (vm.localOnly)
        VoiceDestination(Route.DEVICE, vm.state.weightId, autoLocal = vm.state.autoLocalModel)
        else VoiceDestination(vm.state.provider, vm.model.trim(), vm.serverHost)
    fun authorized() = !vm.temporary && vm.attachment == null && !vm.keyBusy &&
        destination().authorized(localReady(),
            !vm.state.freeOnly && vm.state.provider.accepts(vm.serverHost) &&
                vm.model.trim().matches(Regex("[a-zA-Z0-9._:/~-]{1,128}")) && when {
                vm.state.provider.direct -> vm.hasKey
                vm.state.provider == Route.WEBUI -> vm.webReady
                else -> validOrigin(vm.serverHost)
            }, vm.state.voice.voiceAutoSend, networkPolicy.offline)
    val direct = authorized() && vm.draft.isBlank()

    fun closeSheet() {
        vm.allowVoiceContext(false)
        muted = false
        handsFree = false
        voice.setHandsFreeInterrupt(false)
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
        val selected = destination()
        val offline = vm.localOnly
        val clean = vm.attachment == null && !vm.temporary
        fun sameModel() = selected == destination()
        original = before
        reply = null
        voice.sessionVisible = true
        voice.dictate(vm.state.voice) { spoken ->
            val next = withTranscript("", spoken)
            if (!voice.sessionVisible || !available() || vm.draft != before || next == null) {
                closeSheet()
                vm.notice = "Couldn’t insert speech. Your draft was preserved."
                return@dictate
            }
            if (before.isNotBlank()) {
                closeSheet()
                choice = VoiceDraftChoice(before, next) { clean && sameModel() }
                return@dictate
            }
            vm.draft = next
            val separateTool = independentQuestion(next)
            // Inference checks availability itself. Nano can be installed even when
            // the Models screen has never been opened to verify its status.
            if (!clean || !sameModel() || vm.temporary || vm.attachment != null ||
                (!separateTool && !offline && vm.keyBusy)) {
                closeSheet()
                vm.notice = "Speech added to your draft. Review and tap send."
                return@dictate
            }
            // Ordinary online questions can stay in the conversation only under the existing
            // auto-send policy. Any resulting approval UI still takes precedence below.
            if (offline || (authorized() && canAutoSendVoice(vm.state.voice.voiceAutoSend, next)))
                reply = SpokenReply(thread, selected, next, vm.chat.turns.size, voice.completedPlaybacks)
            else closeSheet()
            sent()
            // Only the final transcript of this unchanged, foreground capture can use voice auto-send.
            vm.prepareVoice(next)
            if (vm.lookup != null || vm.pending != null || vm.pendingPhone != null || vm.pendingReminder != null ||
                vm.pendingFacts.isNotEmpty() || vm.requestPicture || (!vm.busy && !voice.running)) closeSheet()
        }
    }
    choice?.let { captured ->
        VoiceDraftSheet(vm, captured, canUse = { available() && captured === choice },
            dismiss = { choice = null }, sent = sent)
    }
    ChatWake(vm, available() && choice == null && !unavailable) {
        focus.clearFocus()
        listen()
    }
    LaunchedEffect(voice.cutIn) {
        if (voice.cutIn) {
            voice.consumeCut()
            val interruptedTurn = reply
            if (voice.sessionVisible && handsFree && available() && authorized() &&
                interruptedTurn != null && interruptedTurn.current(vm.chat, destination())) listen()
            else if (voice.sessionVisible) closeSheet()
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
            if (event == Lifecycle.Event.ON_PAUSE) {
                vm.clearContinuity()
                choice = null
                endSession()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            endSession()
        }
    }

    val turn = reply
    LaunchedEffect(turn, voice.sessionVisible, vm.foreground, vm.busy, voice.running,
        voice.completedPlaybacks, handsFree, direct, muted, destination(), vm.state.voice.voiceAutoSend, vm.state.voice.replyGap) {
        if (!voice.sessionVisible) return@LaunchedEffect
        if (!vm.foreground) {
            endSession()
            return@LaunchedEffect
        }
        if (muted || vm.busy || voice.running || voice.cutIn) return@LaunchedEffect
        if (voice.status.isNotBlank()) {
            handsFree = false
            voice.setHandsFreeInterrupt(false)
            return@LaunchedEffect
        }
        fun canResume() = turn != null && turn === reply && voice.sessionVisible &&
            !voice.running && available() && turn.canListenAgain(vm.chat, destination(),
                handsFree, vm.foreground, authorized(), voice.playbackCompleted, voice.completedPlaybacks)
        if (canResume()) {
            kotlinx.coroutines.delay(vm.state.voice.replyGap.millis)
            if (canResume()) {
                listen()
                return@LaunchedEffect
            }
        }
        closeSheet()
    }
    val interruptionAuthorized = handsFree && !muted && available() && authorized() && voice.sessionVisible &&
        turn != null && turn.current(vm.chat, destination())
    LaunchedEffect(interruptionAuthorized) { voice.setHandsFreeInterrupt(interruptionAuthorized) }

    if (!vm.busy) FilledIconButton(enabled = available(), colors = IconButtonDefaults.filledIconButtonColors(
        containerColor = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary), onClick = {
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
        text = {
            Text("Dictation requires Android 12 or later and an on-device speech recognizer.")
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                VoiceLiveButtons(true) { source ->
                    unavailable = false
                    vm.openLive(source)
                }
            }
        },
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
    var showText by remember(thread) { mutableStateOf(vm.state.voice.liveTranscript) }
    val phase = when {
        voice.capturing && !voice.ending -> VoicePhase.LISTEN
        voice.speaking || voice.paused -> VoicePhase.SPEAK
        else -> VoicePhase.THINK
    }
    val inactive = muted || interrupted || voice.paused
    var options by remember(thread) { mutableStateOf(false) }
    AuviaSheet({ endSession() }, useThemeBackground = true) {
        val visual = vm.state.voice.showVisual
        Column(Modifier.fillMaxWidth().animateContentSize(tween(LocalStyle.current.transitionMs)),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = { options = !options }) { Icon(Icons.Rounded.Tune, "Voice options") }
            }
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                VoiceLiveButtons(!vm.busy && !vm.importing && !voice.ending) { source ->
                    endSession()
                    vm.openLive(source)
                }
            }
            else Text("Live camera and screen sharing require Android 14 or later.",
                style = MaterialTheme.typography.bodySmall)
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 260.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (options) {
                    TextButton(onClick = { showText = !showText }) {
                        Text(if (showText) "Hide text" else "Show text")
                    }
                    LiveColorsPicker()
                    if (muted && available() && vm.attachment == null && !vm.temporary) {
                        Text("Choose a model or change thinking before resuming.",
                            style = MaterialTheme.typography.bodySmall)
                        ChatModelMenu(vm, { endSession(); configureModels() }, Modifier, showLabel = true)
                        if (!vm.localOnly) Text(vm.state.provider.label + " · " + vm.serverHost +
                            " · Online requests may cost money.", style = MaterialTheme.typography.bodySmall)
                    }
                }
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
                        muted -> Unit
                        voice.capturing && !vm.localOnly && vm.state.voice.voiceAutoSend &&
                            vm.draft.isBlank() && vm.attachment == null && !vm.temporary ->
                            Text(vm.state.provider.label + " · Auto-send · Charges may apply", style = MaterialTheme.typography.labelMedium)
                        voice.capturing && !direct -> Text("Dictating to draft", style = MaterialTheme.typography.labelMedium)
                        voice.monitoringInterrupt -> Text("Listening on headset", style = MaterialTheme.typography.labelMedium)
                        else -> Unit
                    }
                    if (options && !interrupted && ((voice.capturing && direct) || turn != null)) {
                        if (!vm.localOnly && vm.useHistory && vm.state.voice.voiceAutoSend) {
                            VoiceOption("Share recent turns", "Let ${vm.model} at ${vm.serverHost} receive up to six recent text or voice exchanges already made with it in this chat. Ends when voice closes.",
                                vm.voiceGrant == destination()) { vm.allowVoiceContext(it) }
                        }
                        VoiceOption("Hands-free", if (vm.localOnly)
                            "Listen again after replies. On a headset, sustained sound can interrupt playback."
                            else "Auto-send follow-ups. Charges may apply. Headset sound can interrupt.", handsFree) {
                            handsFree = it
                            if (!it) voice.setHandsFreeInterrupt(false)
                        }
                    }
                }
                ChatVoiceBar(vm.effectiveVoice(), visual && !inactive, phase, voice.level, voice.speechBeat, voice.trace) {
                    if (voice.capturing || muted) {
                        FilledTonalIconButton(onClick = {
                            if (muted) listen() else {
                                muted = true
                                vm.allowVoiceContext(false)
                                handsFree = false
                                voice.setHandsFreeInterrupt(false)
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
                                Text(if (direct || (vm.state.voice.voiceAutoSend && vm.draft.isBlank() &&
                                    vm.attachment == null && !vm.temporary)) "Finish and ask" else "Finish")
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
                                    authorized() && turn.current(vm.chat, destination()) && available()) listen()
                            }) { Text("Interrupt and talk") }
                        }
                    }
                    VoiceEnd { endSession() }
                }
        }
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
            if (detail.isNotBlank()) {
                val motion = LocalStyle.current.transitionMs
                AnimatedContent(detail, Modifier.weight(1f), transitionSpec = {
                    fadeIn(tween(motion)) togetherWith fadeOut(tween(motion))
                }, label = "Voice choice") { value ->
                    Text(value, Modifier.fillMaxWidth(), maxLines = 2, textAlign = TextAlign.End,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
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
internal fun VoiceOption(title: String, description: String, checked: Boolean, change: (Boolean) -> Unit) {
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
                VoiceOption("Ask by voice", "Send final speech to your model or a live lookup. Online auto-send omits history unless you enable recent turns in voice mode. Charges may apply. Recognized sensitive requests still ask for review. With location permission, weather or nearby searches may send rounded coordinates to Open-Meteo or OpenStreetMap. Turn off for review.",
                    prefs.voiceAutoSend) { apply(prefs.copy(voiceAutoSend = it)) }
                if (prefs.voiceAutoSend) VoiceOption("Search in browser",
                    "When your model has no built-in web search, open spoken web searches in Google. Turn off to keep them in your draft.",
                    prefs.voiceBrowser) { apply(prefs.copy(voiceBrowser = it)) }
                VoicePicker("Hands-free reply gap · " + prefs.replyGap.title, ReplyGap.entries.map { it.title }) { i ->
                    apply(prefs.copy(replyGap = ReplyGap.entries[i]))
                }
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
                            Text(if (LocalStyle.current.reduceMotion) "Preview · reduced motion" else "Silent preview · keeps moving",
                                modifier = Modifier.testTag("voice-visual-preview"), style = MaterialTheme.typography.labelMedium)
                            VoiceGraphic(vm.effectiveVoice(), VoicePhase.PREVIEW)
                        }
                    }
                }
                if (voice.supportsDictation()) {
                    ChatWakeOption(vm)
                    Text("Dictation", style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    VoiceOption("Auto-stop dictation",
                        "Ask Android to finish after ${if (prefs.longPauses) 5 else 3} seconds without new words or audible activity. The recognizer may finish sooner.",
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
                val neural = SpeechPack.fromId(output.voiceName) != null
                PersonalVoiceControls(vm, output) { next ->
                    apply(prefs.withOutput(if (custom) key else null, next)
                        .copy(personalTone = next.personalTone, readReplies = next.readReplies))
                }
                val available = voice.speakers
                if (voice.installedPacks.isNotEmpty() || available.isNotEmpty() || output.voiceName.isNotEmpty()) {
                    val neuralStyles = SpeechPack.entries.reversed().filter { it in voice.installedPacks }
                        .flatMap { pack -> NeuralVoice.ids.map { pack to it } }
                    val ids = neuralStyles.map { (pack, id) -> pack.prefix + id } + listOf("") + available.map { it.id }
                    val names = neuralStyles.map { (pack, id) -> "${pack.title} $id · Neural · ${pack.languages.size} languages" } + listOf("Auto · device language") + available.map {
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
                        val now = vm.state.voice
                        apply(now.withOutput(if (custom) key else null, output.previewOutput(id)).usedSpeaker(id))
                    }
                    fun preview(index: Int) {
                        if (vm.foreground && !voice.sessionVisible && !voice.capturing) {
                            val previewOutput = output.previewOutput(ids[index])
                            voice.preview(voicePreview(previewOutput), previewOutput)
                        }
                    }
                    DisposableEffect(voice) {
                        onDispose { if (voice.previewing) voice.stop() }
                    }
                    if (voice.installedPacks.isNotEmpty() || available.isNotEmpty()) androidx.compose.runtime.key(vm.currentSpeakerKey(), ids) {
                        SpeakerDeck(names, ids.indexOf(output.voiceName), output, voice,
                            { index -> preview(index) },
                            { index -> choose(ids[index]) })
                    }
                    VoicePicker("Speaker · " + (names.getOrNull(ids.indexOf(output.voiceName)) ?: if (output.voiceName == PERSONAL_VOICE) "My Voice" else output.voiceName), names) {
                        choose(ids[it])
                        preview(it)
                    }
                    if (output.voiceName.isEmpty()) {
                        val auto = pickSpeaker(available, "", Locale.getDefault())
                        Text(if (auto == null) "No matching voice. Choose an installed speaker."
                            else "Auto selected · " + names[ids.indexOf(auto.id)], style = MaterialTheme.typography.bodySmall)
                    }
                }
                var libraryOpen by remember { mutableStateOf(false) }
                OutlinedButton(onClick = { libraryOpen = true }) { Text("Browse voice library") }
                if (libraryOpen) VoiceLibrarySheet(vm, output, { libraryOpen = false }) { chosen ->
                    val now = vm.state.voice
                    apply(now.withOutput(if (custom) key else null, chosen).usedSpeaker(chosen.voiceName))
                }
                SpeechPack.fromId(output.voiceName)?.let { pack ->
                    val languages = pack.languages
                    val names = languages.map { Locale.forLanguageTag(it).displayLanguage }
                    val current = pack.outputLanguage(output.neuralLanguage)
                    VoicePicker("Speech language · " + Locale.forLanguageTag(current).displayLanguage, names) {
                        changeOutput(output.copy(neuralLanguage = languages[it]))
                    }
                    Text("Choose the language of the reply. This controls pronunciation and does not translate text.",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (output.voiceName != PERSONAL_VOICE) VoiceStep("Speed", output.speed, if (neural) 70..160 else 50..200) { changeOutput(output.copy(speed = it)) }
                if (!neural && output.voiceName != PERSONAL_VOICE) VoiceStep("Pitch", output.pitch, 70..130) { changeOutput(output.copy(pitch = it)) }
                VoicePack(vm, key.takeIf { custom })
                AdditionalSpeechEngines(vm)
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
                        runCatching { openOnline { installer.launch(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA).setPackage(pkg)) } }
                            .onFailure { vm.notice = "Open Android speech settings to manage language packs." }
                    }) { Text("Install voice data in Android") }
                }
                var advanced by rememberSaveable { mutableStateOf(false) }
                TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Hide sample" else "Custom sample") }
                if (advanced) {
                    var sample by remember(output.voiceName, output.neuralLanguage) { mutableStateOf(voicePreview(output)) }
                    OutlinedTextField(sample, { sample = it.take(320) }, Modifier.fillMaxWidth(), shape = fieldShape(),
                        label = { Text("Voice sample") }, maxLines = 4)
                    Button(enabled = sample.isNotBlank(), onClick = { voice.preview(applyPronunciations(sample, prefs.pronunciations), output) }) {
                        Text("Preview voice")
                    }
                }
                PronunciationControls(prefs, voice.previewing, apply = { apply(it) }) { sample ->
                    voice.preview(sample, output)
                }
                if (advanced && voice.previewing) TextButton(onClick = voice::stop) { Text("Stop sample") }
                TextButton(onClick = { changeOutput(output.copy(voiceName = "", speed = 100, pitch = 100, neuralLanguage = "en")) }) {
                    Text("Reset speaker, language, speed and pitch")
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
private fun SpeakerDeck(names: List<String>, selected: Int, sample: VoicePrefs, voice: VoiceController,
                        preview: (Int) -> Unit, select: (Int) -> Unit) {
    val pager = rememberPagerState(initialPage = selected.coerceAtLeast(0)) { names.size }
    val scope = rememberCoroutineScope()
    val motionMs = LocalStyle.current.transitionMs
    val reduced = motionMs == 0
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(selected) {
        if (selected < 0 || selected == pager.currentPage) return@LaunchedEffect
        if (reduced) pager.scrollToPage(selected) else pager.animateScrollToPage(selected, animationSpec = tween(motionDuration(motionMs, MotionKind.VOICE), easing = motionSettle))
    }
    val dragging by pager.interactionSource.collectIsDraggedAsState()
    var dragOrigin by remember { mutableIntStateOf(-1) }
    // Never auto-play on entry, restore, pack installation or a programmatic settings change.
    LaunchedEffect(dragging, pager.isScrollInProgress) {
        if (dragging) {
            dragOrigin = pager.settledPage
            if (voice.previewing) voice.stop()
        } else if (!pager.isScrollInProgress && dragOrigin >= 0) {
            val changed = pager.settledPage != dragOrigin
            dragOrigin = -1
            if (changed) preview(pager.settledPage)
        }
    }
    Text(if (voice.previewing) voice.status else "Swipe to preview a voice",
        style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val edge = minOf(maxWidth * .50f, 204.dp)
        HorizontalPager(state = pager, contentPadding = PaddingValues(horizontal = (maxWidth - edge) / 2),
            pageSpacing = 14.dp, modifier = Modifier.fillMaxWidth()) { page ->
            val active = pager.currentPage == page
            val ring by animateFloatAsState(when {
                selected == page -> 1f
                active -> .55f
                else -> .16f
            }, if (reduced) snap() else tween(motionMs, easing = motionSubtle),
                label = "Voice ring")
            Surface(Modifier.size(edge).graphicsLayer {
                val delta = pager.currentPage - page + pager.currentPageOffsetFraction
                val distance = delta.absoluteValue.coerceAtMost(1f)
                if (!reduced) {
                    val scale = 1f - distance * .06f
                    scaleX = scale
                    scaleY = scale
                    translationY = distance * 3.dp.toPx()
                }
                alpha = 1f - .22f * distance
            }.softTap(onClickLabel = if (active) "Preview voice" else "Center and preview voice") {
                if (active) preview(page)
                else scope.launch {
                    if (voice.previewing) voice.stop()
                    if (reduced) pager.scrollToPage(page) else pager.animateScrollToPage(page, animationSpec = tween(motionDuration(motionMs, MotionKind.VOICE), easing = motionSettle))
                    if (pager.settledPage == page) preview(page)
                }
            }, shape = RoundedCornerShape(20), color = colors.surfaceContainer,
                border = BorderStroke((1f + ring).dp, colors.primary.copy(alpha = .14f + .46f * ring))) {
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0f to Color.Transparent, .72f to Color.Transparent,
                    1f to colors.primary.copy(alpha = if (active) .16f else .02f)
                ))) {
                    val name = names[page].substringBefore(" · ")
                    if (sample.showVisual) {
                        val live = active && voice.previewing && (voice.speaking || voice.paused)
                        Column(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            // Keep the waveform in its own measured region. Long voice names
                            // and larger text must not overlap the selected animation.
                            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center) {
                                if (maxHeight > 0.dp) {
                                    VoiceGraphic(sample, if (live) VoicePhase.SPEAK else VoicePhase.PREVIEW,
                                        level = if (live) voice.level else 0f, beat = if (live) voice.speechBeat else 0,
                                        trace = if (live) voice.trace else FloatArray(0), height = maxHeight,
                                        paused = !active || (live && voice.paused))
                                }
                            }
                            Text(name, Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
                                style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Text(name, Modifier.align(Alignment.Center).padding(12.dp),
                            style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    val page = pager.currentPage
    val count = minOf(names.size, 5)
    val first = (page - count / 2).coerceIn(0, names.size - count)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        repeat(count) {
            val here = it + first == page
            val grow by animateFloatAsState(if (here) 1f else 0f,
                if (reduced) snap() else tween((motionMs * 3 / 4).coerceAtLeast(1), easing = motionImmediate),
                label = "Voice page")
            Box(Modifier.size(width = (6 + 10 * grow).dp, height = 6.dp)
                .background(colors.onSurface.copy(alpha = .24f + .76f * grow), CircleShape))
        }
    }
    val detail = names[page].substringAfter(" · ")
    AnimatedContent(detail, Modifier.fillMaxWidth(), transitionSpec = {
        if (reduced) fadeIn(snap()) togetherWith fadeOut(snap())
        else (fadeIn(tween(motionMs, easing = motionSubtle)) +
            slideInVertically(tween(motionMs, easing = motionSubtle)) { it / 5 }) togetherWith
            (fadeOut(tween((motionMs * 2 / 3).coerceAtLeast(1), easing = motionImmediate)) +
                slideOutVertically(tween((motionMs * 2 / 3).coerceAtLeast(1), easing = motionImmediate)) { -it / 5 })
    }, label = "Voice detail") { line ->
        Text(line, Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly) {
        Text("${page + 1} / ${names.size}", style = MaterialTheme.typography.labelMedium)
        TextButton(enabled = !pager.isScrollInProgress, onClick = {
            if (voice.previewing) voice.stop() else preview(page)
        }) { Text(if (voice.previewing) "Stop" else "Preview") }
        TextButton(enabled = selected != page && !pager.isScrollInProgress,
            onClick = { select(page) }) { Text(if (selected == page) "Selected" else "Use voice") }
    }
}

@Composable
private fun PronunciationControls(prefs: VoicePrefs, playing: Boolean, apply: (VoicePrefs) -> Unit, preview: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    var term by rememberSaveable { mutableStateOf("") }
    var sound by rememberSaveable { mutableStateOf("") }
    val saved = prefs.pronunciations
    val matching = saved.keys.firstOrNull { it.equals(term.trim(), true) }
    val valid = validPronunciation(term.trim(), sound.trim()) && (matching != null || saved.size < 32)
    TextButton(onClick = { open = !open }) { Text(if (open) "Hide pronunciation dictionary" else "Pronunciation dictionary") }
    if (!open) return
    Text("Changes only spoken replies. The written answer stays unchanged.", style = MaterialTheme.typography.bodySmall)
    saved.entries.forEach { (word, pronunciation) ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(word, style = MaterialTheme.typography.labelLarge)
                Text(pronunciation, style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { term = word; sound = pronunciation }) { Text("Edit") }
            TextButton(onClick = { apply(prefs.copy(pronunciations = saved - word)) }) { Text("Remove") }
        }
    }
    OutlinedTextField(term, { term = it.take(48) }, Modifier.fillMaxWidth(), label = { Text("Word or phrase") }, singleLine = true)
    OutlinedTextField(sound, { sound = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Speak as") }, singleLine = true)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = valid, onClick = {
            apply(prefs.copy(pronunciations = (saved - (matching ?: term.trim())) + (term.trim() to sound.trim())))
            term = ""; sound = ""
        }) { Text("Save") }
        TextButton(enabled = !playing && sound.isNotBlank(), onClick = { preview(sound.trim()) }) { Text("Preview") }
    }
}


@Composable
internal fun VoiceLiveButtons(enabled: Boolean, start: (LiveSource) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Live video" to LiveSource.CAMERA, "Share screen" to LiveSource.SCREEN).forEach { (name, source) ->
            Row(Modifier.weight(1f).heightIn(min = 48.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.shapes.large)
                .softTap(enabled) { start(source) }.padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(if (source == LiveSource.CAMERA) Icons.Rounded.PhotoCamera else Icons.Rounded.Smartphone,
                    null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                Text(name, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
internal fun ChatVoiceBar(prefs: VoicePrefs, visual: Boolean, phase: VoicePhase, level: Float, beat: Int,
                          trace: FloatArray, controls: @Composable RowScope.() -> Unit) {
    val wave: (@Composable () -> Unit)? = if (prefs.look == VoiceLook.GLOW) null else {
        { VoiceGraphic(prefs, phase, level = level, beat = beat, trace = trace, height = 56.dp, expanded = true) }
    }
    VoiceBar(visual && prefs.showVisual, liveColors(), level.coerceIn(0f, 1f), waveform = wave, content = controls)
}
