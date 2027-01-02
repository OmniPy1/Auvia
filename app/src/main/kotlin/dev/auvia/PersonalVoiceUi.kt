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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Base64
import kotlin.math.roundToInt
import kotlinx.coroutines.*

@Composable
private fun VoiceDial(label: String, value: Int, range: IntRange, enabled: Boolean, change: (Int) -> Unit) {
    Text("$label · $value%", style = MaterialTheme.typography.labelLarge)
    Slider(value.toFloat(), { change(it.roundToInt()) },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        enabled = enabled, valueRange = range.first.toFloat()..range.last.toFloat())
}

@Composable
internal fun PersonalVoiceControls(vm: AuviaModel, output: VoicePrefs, select: (VoicePrefs) -> Unit) {
    val context = LocalContext.current.applicationContext
    val vault = remember(context) { personalRecord(context) }
    val scope = rememberCoroutineScope()
    val voice = vm.voice
    val selected = output.voiceName == PERSONAL_VOICE
    var saved by remember { mutableStateOf<Boolean?>(null) }
    var draft by remember { mutableStateOf<ByteArray?>(null) }
    var message by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var duration by remember { mutableIntStateOf(30) }
    var elapsed by remember { mutableIntStateOf(0) }
    var job by remember { mutableStateOf<Job?>(null) }
    var writing by remember { mutableStateOf(false) }
    var pitch by remember(output.voiceName, output.pitch) { mutableIntStateOf(if (selected) output.pitch.coerceIn(80,120) else 100) }
    var speed by remember(output.voiceName, output.speed) { mutableIntStateOf(if (selected) output.speed.coerceIn(75,130) else 100) }
    var tone by remember(output.personalTone) { mutableIntStateOf(output.personalTone) }
    var auto by remember(output.readReplies) { mutableStateOf(output.readReplies) }
    var line by remember { mutableStateOf("Good morning! What would you like to work on today?") }
    var heardOriginal by remember(draft) { mutableStateOf(false) }
    var heardAI by remember(draft, pitch, speed, tone, line) { mutableStateOf(false) }
    val tuned = output.copy(voiceName = PERSONAL_VOICE, pitch = pitch, speed = speed,
        personalTone = tone, readReplies = auto)
    val idle = vm.loaded && vm.foreground && !vm.busy && !vm.temporary && !vm.importing &&
        !voice.running && !voice.sessionVisible && LiveCall.ticket == null && !writing
    fun discard() {
        draft?.fill(0)
        draft = null
    }
    DisposableEffect(Unit) { onDispose {
        if (voice.previewing) voice.stop()
        draft?.fill(0)
    } }
    LaunchedEffect(Unit) {
        try { saved = vault.read() != null }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = "Recording unavailable. Unlock this device and retry." }
    }
    LaunchedEffect(vm.foreground, vm.temporary, voice.running, LiveCall.ticket) {
        if (!vm.foreground || vm.temporary || voice.running || LiveCall.ticket != null) job?.cancel()
    }
    fun capture() {
        if (!idle || job != null) return
        elapsed = 0
        message = ""
        job = scope.launch {
            try {
                val data = recordReference(context, duration) { elapsed = it }
                if (!vm.foreground || vm.temporary) data.fill(0)
                else {
                    discard()
                    draft = data
                    message = "New take · Unsaved. Listen to both clips before saving."
                }
            } catch (e: CancellationException) {
                message = "Recording stopped."
                throw e
            } catch (_: IllegalArgumentException) {
                message = "Too quiet, clipped or too many pauses. Try again in a quiet room."
            } catch (_: Exception) {
                message = "Recording failed. Check microphone access and close other audio apps."
            } finally { job = null }
        }
    }
    fun commit(delete: Boolean) {
        writing = true
        scope.launch {
            try {
                if (delete) {
                    replaceReference(context, "")
                    discard()
                    saved = false
                    vm.update(vm.state.copy(voice = vm.state.voice.withoutPersonalVoice().copy(personalTone = 0)))
                    message = "Recording deleted."
                } else {
                    draft?.let {
                        val encoded = withContext(Dispatchers.Default) { Base64.getEncoder().encodeToString(it) }
                        replaceReference(context, encoded)
                        saved = true
                        discard()
                    }
                    select(tuned)
                    message = "My Voice saved for spoken replies."
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { message = "Could not update My Voice. Check device storage and retry." }
            finally { writing = false }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) confirm = "record" else message = "Microphone permission denied."
    }
    AuviaPanel {
        Text("My Voice", style = MaterialTheme.typography.titleMedium)
        Text("English · On device · Pocket TTS by Kyutai", style = MaterialTheme.typography.bodySmall)
        if (job != null) {
            Text("Recording · ${duration - elapsed} seconds left")
            LinearProgressIndicator(progress = { elapsed.toFloat() / duration }, modifier = Modifier.fillMaxWidth())
            Text("Good morning! What would you like to work on today? I was thinking we could take a walk before lunch. The air feels cool, and the sky looks beautiful. Do you remember the last time we went out there? I’d love to bring a camera this time. Let’s see what happens when we take the longer trail home.")
            OutlinedButton(onClick = { job?.cancel() }) { Text("Cancel recording") }
        } else {
            if (saved == true || draft != null) {
                Text(if (draft != null) "Compare this take" else if (selected) "Selected for spoken replies" else "Saved recording")
                if (voice.previewing) {
                    OutlinedButton(onClick = { voice.stop() }) { Text("Stop playback") }
                } else {
                    OutlinedButton(enabled = idle, onClick = {
                        voice.previewPersonal("", tuned, draft, true) { heardOriginal = true }
                    }) { Text(if (heardOriginal) "Replay recording" else "Play my recording") }
                }
                OutlinedTextField(value = line, onValueChange = { line = it.take(140) }, enabled = idle,
                    label = { Text("AI preview text") }, maxLines = 3, modifier = Modifier.fillMaxWidth())
                VoiceDial("Pitch", pitch, 80..120, idle) { pitch = it }
                VoiceDial("Tone · Warm to bright", tone, -50..50, idle) { tone = it }
                VoiceDial("Speed", speed, 75..130, idle) { speed = it }
                TextButton(enabled = idle, onClick = { pitch = 100; tone = 0; speed = 100 }) { Text("Reset sound") }
                OutlinedButton(enabled = idle && line.isNotBlank(), onClick = {
                    voice.previewPersonal(line.trim(), tuned, draft, false) { heardAI = true }
                }) { Text(if (heardAI) "Replay AI voice" else "Preview AI voice") }
                VoiceOption("Read replies aloud", "Applies to chat. Native Live calls use provider audio.", auto) { auto = it }
                if (draft != null && (!heardAI || !heardOriginal)) Text("Play both clips to the end to confirm the match.")
                Button(enabled = idle && (draft == null || heardOriginal && heardAI), onClick = { commit(false) }) {
                    Text(if (draft != null) "This sounds like me · Save and use" else "Apply My Voice")
                }
                if (draft != null) TextButton(enabled = idle, onClick = { discard(); message = "" }) { Text("Discard take") }
                if (voice.status.isNotEmpty()) Text(voice.status, style = MaterialTheme.typography.bodySmall)
            }
            if (saved != null) TextButton(enabled = idle, onClick = {
                if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                    confirm = "record" else permission.launch(Manifest.permission.RECORD_AUDIO)
            }) { Text(if (saved == true || draft != null) "Record again" else "Record my voice") }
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
            text = {
                if (delete) Text("Removes saved and unsaved recordings and clears My Voice selections across models.")
                else Column {
                    Text("Speak naturally in a quiet room. Use only your own voice. Your saved take stays on this device and is excluded from sync. A new take replaces it only after you approve.")
                    Text("Recording length · $duration seconds")
                    Slider(duration.toFloat(), { duration = it.roundToInt() }, valueRange = 10f..30f, steps = 3,
                        modifier = Modifier.semantics { contentDescription = "Recording length in seconds" })
                }
            },
            confirmButton = {
                Button(enabled = idle, onClick = {
                    confirm = ""
                    if (delete) commit(true) else capture()
                }) { Text(if (delete) "Delete" else "Record") }
            }, dismissButton = { TextButton(onClick = { confirm = "" }) { Text("Cancel") } })
    }
}
