package dev.auvia

import androidx.compose.ui.graphics.toArgb
import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy

@android.annotation.TargetApi(34)
@Composable
internal fun LivePanel(vm: AuviaModel) {
    val context = LocalContext.current
    val thread = remember { vm.chat.id }
    val route = remember { vm.chatReasoningKey }
    var pointer by remember { mutableStateOf(false) }
    var captions by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf("") }
    val primary = MaterialTheme.colorScheme.primary.toArgb()
    val accent = MaterialTheme.colorScheme.tertiary.toArgb()
    var voiceOnly by remember { mutableStateOf(true) }
    var camera by remember { mutableStateOf(false) }
    var front by remember { mutableStateOf(false) }
    val permissions = if (camera) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.CAMERA)
        else arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
    fun granted() = permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } &&
        context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true
    fun eligible() = vm.loaded && !vm.temporary && !vm.busy && !vm.importing && !vm.voice.running &&
        !vm.localOnly && !networkPolicy.offline && !vm.state.freeOnly && !vm.keyBusy && vm.hasKey &&
        vm.state.provider == Route.GEMINI && vm.serverHost == Route.GEMINI.fixedOrigin &&
        vm.chat.id == thread && route == vm.chatReasoningKey && vm.attachment == null
    fun close() {
        LiveCall.end()
        LiveCall.status = ""
        vm.livePanel = false
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        error = if (granted()) "" else "Microphone and notification access are required."
    }
    var waiting by remember { mutableStateOf(false) }
    fun start(grant: Intent?) {
        val id = java.util.UUID.randomUUID().toString()
        vm.clearContinuity()
        LiveCall.cameraMode = camera
        LiveCall.ticket = id
        LiveCall.status = "Starting…"
        runCatching {
            context.startForegroundService(Intent(context, ScreenReviewService::class.java)
                .setAction("start").putExtra("ticket", id).putExtra("grant", grant)
                .putExtra("voiceOnly", voiceOnly).putExtra("primary", primary).putExtra("accent", accent)
                .putExtra("camera", camera).putExtra("pointer", !voiceOnly && !camera && pointer))
        }.onFailure { LiveCall.end(); LiveCall.status = "Android could not start sharing." }
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { response ->
        val grant = response.data
        val requested = waiting
        waiting = false
        if (!requested || response.resultCode != Activity.RESULT_OK || grant == null) {
            error = "Sharing cancelled."
        } else if (!eligible() || !granted() || LiveCall.ticket != null ||
            (pointer && !Settings.canDrawOverlays(context))) {
            error = "Session settings changed. Review and start again."
        } else {
            start(grant)
        }
    }
    val foreground = vm.foreground
    val active = LiveCall.ticket != null
    val available = eligible()
    LaunchedEffect(active, available) {
        if (active && !available) {
            LiveCall.end()
            LiveCall.status = "Session stopped because the chat or connection changed."
        }
    }
    DisposableEffect(Unit) { onDispose { LiveCall.end() } }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = !active, securePolicy = SecureFlagPolicy.SecureOn)) {
        Surface(modifier = if (active) Modifier.fillMaxSize() else Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Auvia Live", style = MaterialTheme.typography.headlineSmall)
                if (!active) Text("Google · " + LiveWire.model, color = MaterialTheme.colorScheme.primary)
                if (active) {
                    androidx.compose.ui.viewinterop.AndroidView(
                        factory = { ctx ->
                            object : android.view.View(ctx) {
                                private val tide = LiveTide()
                                override fun onDraw(canvas: android.graphics.Canvas) {
                                    tide.draw(canvas, width, height, primary, accent)
                                    postInvalidateOnAnimation()
                                }
                            }
                        }, modifier = Modifier.fillMaxWidth().height(if (camera) 96.dp else 220.dp)
                    )
                    Text(when {
                        voiceOnly -> "Voice only"
                        LiveCall.paused -> "Video paused"
                        camera -> "Camera on"
                        else -> "Sharing your screen"
                    } + if (LiveCall.muted) " · Mic muted" else " · Mic on")
                }
                if (LiveCall.status.isNotBlank()) Text(LiveCall.status)
                if (!active) {
                    SectionTabs(listOf("Voice", "Screen", "Camera"),
                        if (voiceOnly) 0 else if (camera) 2 else 1, enabled = !waiting) {
                        voiceOnly = it == 0
                        camera = it == 2
                    }
                    if (voiceOnly) Text("Up to 3 minutes. Google receives microphone audio only. API charges and Google’s data policies apply. No chat history is added.")
                    else Text("Separate Gemini Live call · 3 minutes maximum. Google receives microphone audio and about one " +
                        (if (camera) "camera" else "screen") + " image per second. API charges and Google’s data policies apply. No chat history is added.")
                    if (voiceOnly) Text("Use the notification to mute or end the call.") else if (camera) {
                        Text("Leaving Auvia ends a camera call.")
                    } else {
                        Text("Choose one app in Android’s picker when possible. For the whole screen, hide notifications and avoid passwords or private messages. The top 12% and bottom 6% are masked. Other sensitive details may still be visible.")
                    }
                    if (!voiceOnly) Text("Mute, pause video or end from the notification. Review phone actions here. Auvia cannot tap other apps.")
                    if (!available) Text("Choose Google Gemini in Online models, save a key with Live access, allow unverified charges and remove any attachment. Local and other models stay separate.")
                    else {
                        if (!camera && !voiceOnly) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text("Floating voice bubble · tap to return, drag to point", Modifier.weight(1f))
                            Switch(pointer, { pointer = it }, enabled = !waiting)
                        }
                        if (!voiceOnly && !camera && pointer) Text("Use whole-screen sharing for the ring to align. Drag it beside the control you mean. It cannot tap other apps.")
                        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                        if (!foreground) Text("Return to Auvia to continue.") else if (!voiceOnly && !camera && pointer && !Settings.canDrawOverlays(context)) {
                            TextButton(onClick = {
                                runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + context.packageName))) }
                                    .onFailure { error = "Overlay settings unavailable. Turn the pointer off." }
                            }) { Text("Allow display over apps") }
                        } else if (!granted()) {
                            Button(onClick = { ask.launch(permissions) }) { Text(if (camera) "Allow camera, mic and controls" else "Allow microphone and controls") }
                        } else Button(enabled = vm.foreground && !waiting, onClick = {
                            if (eligible() && granted()) runCatching {
                                if (camera || voiceOnly) {
                                    start(null)
                                    return@runCatching
                                }
                                waiting = true
                                val manager = requireNotNull(context.getSystemService(MediaProjectionManager::class.java))
                                consent.launch(manager.createScreenCaptureIntent())
                            }.onFailure { waiting = false; error = "Screen capture unavailable." }
                        }) { Text(if (voiceOnly) "Start voice call" else if (camera) "Start live camera call" else "Choose screen and start call") }
                    }
                    TextButton(onClick = { close() }) { Text("Close") }
                } else {
                    Button(onClick = { close() }, modifier = Modifier.fillMaxWidth()) { Text(if (voiceOnly) "End call" else "End call and sharing") }
                    if (camera && !LiveCall.paused && vm.foreground) {
                        key(front) { LiveLens(front) { LiveCall.end(); error = "Camera unavailable. Call ended." } }
                        TextButton(onClick = { front = !front }) { Text("Switch lens") }
                    }
                    Row {
                        TextButton(onClick = { LiveCall.control?.invoke("mute") }) {
                            Text(if (LiveCall.muted) "Unmute" else "Mute")
                        }
                        if (!voiceOnly) TextButton(onClick = { LiveCall.control?.invoke("pause") }) {
                            Text(if (LiveCall.paused) "Resume video" else "Pause video")
                        }
                    }
                    TextButton(onClick = { captions = !captions }) { Text(if (captions) "Hide captions" else "Show captions") }
                    val words = LiveCall.spoken
                    if (captions && words.isNotBlank()) Text("You · " + words)
                    if (captions && LiveCall.caption.isNotBlank()) Text(LiveCall.caption)
                    if (captions && vm.draft.isBlank() && remember(words) { livePhoneCommand(words) != null }) {
                        OutlinedButton(onClick = {
                            close()
                            vm.reviewLiveCommand(words)
                        }) { Text("End and review phone action") }
                    }
                }
            }
        }
    }
}
