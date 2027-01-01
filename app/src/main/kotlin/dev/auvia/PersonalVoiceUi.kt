package dev.auvia

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.Base64
import kotlinx.coroutines.*

@Composable
internal fun PersonalVoiceControls(vm: AuviaModel, output: VoicePrefs, select: (VoicePrefs) -> Unit) {
    val context = LocalContext.current.applicationContext
    val vault = remember(context) { personalRecord(context) }
    var saved by remember { mutableStateOf<Boolean?>(null) }
    var message by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var remaining by remember { mutableIntStateOf(10) }
    var job by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val voice = vm.voice
    val selected = output.voiceName == PERSONAL_VOICE
    val idle = vm.loaded && vm.foreground && !vm.busy && !vm.temporary && !vm.importing &&
        !voice.running && !voice.sessionVisible && LiveCall.ticket == null
    DisposableEffect(Unit) { onDispose { if (voice.previewing) voice.stop() } }
    LaunchedEffect(Unit) {
        try { saved = vault.read() != null }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = "Recording unavailable. Unlock this device and retry." }
    }
    LaunchedEffect(vm.foreground, vm.temporary, voice.running, LiveCall.ticket) {
        if (!vm.foreground || vm.temporary || voice.running || LiveCall.ticket != null) job?.cancel()
    }
    fun capture() {
        if (!idle || job != null || !vm.foreground) return
        remaining = 10
        message = ""
        job = scope.launch {
            try {
                val data = recordReference(context) { remaining = 10 - it }
                try {
                    ensureActive()
                    check(vm.foreground && !vm.temporary)
                    replaceReference(context, Base64.getEncoder().encodeToString(data))
                    saved = true
                    message = "Saved on this device. Try a preview."
                } finally { data.fill(0) }
            } catch (e: CancellationException) {
                message = "Recording stopped."
                throw e
            } catch (_: IllegalArgumentException) {
                message = "Too quiet or distorted. Try again at a comfortable distance."
            } catch (_: Exception) {
                message = "Could not save. Check microphone access and device storage."
            } finally { job = null }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        message = if (it) "Microphone ready. Tap Record when ready." else "Microphone permission denied."
    }
    AuviaPanel {
        Text("My Voice", style = MaterialTheme.typography.titleMedium)
        Text("English · On this device · Pocket TTS by Kyutai", style = MaterialTheme.typography.bodySmall)
        if (job != null) {
            Text("Recording · $remaining seconds left")
            LinearProgressIndicator(progress = { (10 - remaining) / 10f }, modifier = Modifier.fillMaxWidth())
            Text("It’s a good day to start something new. I like to think things through, ask questions, and find a simple way forward.")
            OutlinedButton(onClick = { job?.cancel() }) { Text("Cancel recording") }
        } else {
            if (saved == true) {
                Text(if (selected) "Selected for spoken replies. Native Live calls use their own voices."
                    else "Preview before selecting. Native Live calls use their own voices.")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(enabled = idle || voice.previewing, onClick = {
                        if (voice.previewing) voice.stop() else voice.preview(
                            "Here’s how I sound when I read a new reply. What should we work on next?",
                            output.copy(voiceName = PERSONAL_VOICE))
                    }) { Text(if (voice.previewing) "Stop" else "Preview") }
                    if (!selected) Button(enabled = idle, onClick = {
                        select(output.copy(voiceName = PERSONAL_VOICE, speed = 100, pitch = 100))
                    }) { Text("Use voice") }
                }
            }
            if (saved != null) TextButton(enabled = idle, onClick = {
                if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                    confirm = "record" else permission.launch(Manifest.permission.RECORD_AUDIO)
            }) { Text(if (saved == true) "Record again" else "Record my voice") }
            if (saved == true || selected) TextButton(enabled = idle, onClick = { confirm = "delete" }) {
                Text("Delete my voice")
            }
        }
        if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall)
    }
    if (confirm.isNotEmpty()) {
        val delete = confirm == "delete"
        ActionSheet(onDismissRequest = { confirm = "" }, scrollBody = true,
            title = { Text(if (delete) "Delete my voice?" else "Record your own voice?") },
            text = { Text(if (delete) "Removes the recording and clears My Voice selections across models."
                else "Speak naturally for ten seconds in a quiet room. Use only your own voice. The sample is encrypted on this device and excluded from sync. A successful recording replaces the previous sample.") },
            confirmButton = {
                Button(enabled = idle, onClick = {
                    confirm = ""
                    if (!delete) capture() else scope.launch {
                        try {
                            replaceReference(context, "")
                            saved = false
                            vm.update(vm.state.copy(voice = vm.state.voice.withoutPersonalVoice()))
                            message = "Recording deleted."
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { message = "Deletion failed. Unlock and retry." }
                    }
                }) { Text(if (delete) "Delete" else "Record") }
            }, dismissButton = { TextButton(onClick = { confirm = "" }) { Text("Cancel") } })
    }
}
