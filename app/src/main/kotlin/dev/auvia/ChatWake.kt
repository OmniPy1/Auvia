package dev.auvia

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

// Require a standalone final phrase, never a mention inside another utterance.
private val chatWakePhrase = Regex("""hey,?\s+auvia[.!?]?""", RegexOption.IGNORE_CASE)
internal fun isChatWakePhrase(text: String) = chatWakePhrase.matches(text.trim())

@Composable
internal fun ChatWakeOption(vm: AuviaModel) {
    val context = LocalContext.current
    fun setWake(enabled: Boolean) {
        vm.voice.stop()
        vm.update(vm.state.copy(voice = vm.state.voice.copy(chatWake = enabled)))
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) setWake(true)
        else vm.notice = "Microphone access is needed for Hey Auvia."
    }
    VoiceOption("Hey Auvia", "Listen once on this phone for up to 12 seconds when you open a chat with an empty draft. Say “Hey Auvia” by itself. Wait for voice mode before asking your question.",
        vm.state.voice.chatWake) { enabled ->
        if (enabled && context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            permission.launch(Manifest.permission.RECORD_AUDIO)
        else setWake(enabled)
    }
}

@Composable
internal fun ChatWakeIndicator(vm: AuviaModel) {
    val voice = vm.voice
    if (!voice.awaitingWake) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(when {
            voice.ending -> "Checking phrase on device…"
            voice.listening -> "Listening for “Hey Auvia”"
            else -> "Opening microphone for “Hey Auvia”…"
        }, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { if (voice.awaitingWake) voice.stop() }) { Text("Stop listening") }
    }
}

/** One short on-device recognition attempt per chat visit. Never loop on timeout or silence. */
@Composable
internal fun ChatWake(vm: AuviaModel, available: Boolean, openVoice: () -> Unit) {
    if (!vm.state.voice.chatWake) return
    val thread = vm.chat.id
    val voice = vm.voice
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = LocalView.current
    val context = LocalContext.current
    val window = LocalWindowInfo.current
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    val latestOpen by rememberUpdatedState(openVoice)
    val latestAvailable by rememberUpdatedState(available)
    var paused by remember(thread) { mutableStateOf(false) }

    fun eligible() = !paused && latestAvailable && vm.foreground && vm.chat.id == thread &&
        vm.state.voice.chatWake && !vm.temporary && vm.draft.isEmpty() && vm.attachment == null &&
        !vm.busy && !vm.importing && !vm.keyBusy && !voice.sessionVisible &&
        (!voice.running || voice.awaitingWake) && keyboard.getBottom(density) == 0 && window.isWindowFocused

    fun active() = eligible() && view.hasWindowFocus() &&
        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    DisposableEffect(voice, thread, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                paused = true
                if (voice.awaitingWake) voice.stop()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (voice.awaitingWake) voice.stop()
        }
    }

    val ready = eligible()
    LaunchedEffect(thread, ready) {
        if (!ready && voice.awaitingWake) voice.stop()
    }
    // Only try on entry. Clearing a draft, ending a call or dismissing a sheet
    // later must never turn the microphone on.
    LaunchedEffect(thread) {
        if (vm.draft.isNotEmpty() || voice.running || vm.busy || vm.temporary) return@LaunchedEffect
        delay(450)
        if (!active() || voice.running || !voice.supportsDictation()) return@LaunchedEffect
        voice.dictate(vm.state.voice, wakeOnly = true) {
            // The recognizer has already stopped. A separate capture collects the question.
            if (active() && !voice.running) latestOpen()
        }
    }
}
