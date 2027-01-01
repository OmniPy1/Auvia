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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.SecureFlagPolicy
import kotlin.math.roundToInt
import kotlinx.coroutines.*

@android.annotation.TargetApi(34)
@Composable
internal fun LivePanel(vm: AuviaModel, configure: (Place) -> Unit) {
    val context = LocalContext.current
    val thread = remember { vm.chat.id }
    val route = remember { vm.chatReasoningKey }
    val original = remember { vm.liveTarget() }
    var realtime by remember { mutableStateOf(false) }
    var automatic by remember { mutableStateOf(false) }
    var options by remember { mutableStateOf<List<LiveTarget>?>(null) }
    val hint = remember { vm.draft.take(512) }
    LaunchedEffect(automatic) {
        options = if (automatic) vm.savedLiveTargets() else null
    }
    val active = LiveCall.ticket != null
    val source = LiveCall.source
    val colors = liveColors()
    val primary = colors.first.toArgb()
    val accent = colors.second.toArgb()
    val still = LocalStyle.current.reduceMotion || !vm.state.voice.showVisual
    val updateColors = LiveCall.updateColors
    LaunchedEffect(active, updateColors, primary, accent, still) {
        if (active) updateColors?.invoke(primary, accent, still)
    }
    var region by remember { mutableStateOf(PhotoRegion()) }
    var editingRegion by remember { mutableStateOf(false) }
    var pointer by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    var captions by remember { mutableStateOf(vm.state.voice.liveTranscript) }
    var error by remember { mutableStateOf("") }
    var front by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(vm.liveEntry) }
    val suggestion = remember(options, selected) {
        pickLiveTarget(options.orEmpty(), original, selected != LiveSource.VOICE, hint)
    }
    val target = LiveCall.nativeTarget ?: LiveCall.bridge?.target ?: when {
        automatic -> suggestion ?: original
        realtime -> original.copy(model = RealtimeWire.model)
        else -> original
    }
    val explicitRealtime = target.openAiLive && original.route == Route.OPENAI && target.host == original.host &&
        target.model == RealtimeWire.model && !automatic && vm.liveTarget() == original
    val native = target.native
    val destination = if (target.local) vm.localName else target.label
    var images by remember(target) { mutableStateOf(false) }
    var minutes by remember { mutableIntStateOf(liveSessionOptions.first()) }
    DisposableEffect(Unit) { onDispose { vm.liveEntry = LiveSource.VOICE } }
    var menu by remember(active) { mutableStateOf(false) }
    var details by remember(active) { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    var requestTicket by remember { mutableStateOf<String?>(null) }
    val camera = selected == LiveSource.CAMERA
    val voiceOnly = selected == LiveSource.VOICE
    val permissions = if (camera) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.CAMERA)
        else arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
    fun granted() = permissions.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } &&
        context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true
    val localReady = !target.local || if (vm.state.autoLocalModel) vm.liveLocalChoice("") != null
        else vm.state.weightId.isNotBlank() && vm.localStatus == "Ready"
    val canSee = native || images || !networkPolicy.offline
    val dictation = remember(native) { native || vm.voice.supportsDictation() }
    fun eligible() = vm.loaded && !vm.temporary && !vm.busy && !vm.importing && (!vm.voice.running || LiveCall.bridge != null) &&
        !vm.keyBusy && localReady && dictation && (active || voiceOnly || canSee) && (!automatic || active || suggestion != null) &&
        (explicitRealtime || vm.liveDestinationValid(target, original)) &&
        target.ready((target != original && !explicitRealtime) || vm.hasKey, vm.webReady, networkPolicy.offline, vm.state.freeOnly) &&
        vm.chat.id == thread && route == vm.chatReasoningKey && vm.attachment == null
    fun close() {
        LiveCall.end()
        LiveCall.status = ""
        vm.livePanel = false
    }
    fun start(grant: Intent?) {
        if (!eligible() || (!voiceOnly && !canSee) || !granted() || requestTicket != LiveCall.ticket ||
            (selected == LiveSource.SCREEN) != (grant != null) ||
            (selected == LiveSource.SCREEN && pointer && !Settings.canDrawOverlays(context))) {
            error = "Access changed. Review your selection."
            return
        }
        LiveCall.requestedRegion = if (selected == LiveSource.SCREEN && editingRegion) region else PhotoRegion()
        error = ""
        menu = false
        if (LiveCall.ticket != null) {
            LiveCall.switchSource?.invoke(selected, grant, pointer)
            return
        }
        val id = java.util.UUID.randomUUID().toString()
        vm.clearContinuity()
        LiveCall.source = selected
        LiveCall.minimized = false
        LiveCall.nativeTarget = target.takeIf { native }
        LiveCall.bridge = if (native) null else SelectedLive(vm, target, id, images)
        LiveCall.ticket = id
        LiveCall.status = "Starting…"
        runCatching {
            context.startForegroundService(Intent(context, ScreenReviewService::class.java)
                .setAction("start").putExtra("ticket", id).putExtra("grant", grant)
                .putExtra("voiceOnly", voiceOnly).putExtra("primary", primary).putExtra("accent", accent)
                .putExtra("still", still).putExtra("camera", camera).putExtra("pointer", !voiceOnly && !camera && pointer)
                .putExtra("selectedModel", !native).putExtra("explicitNativeLive", native)
                .putExtra("durationMinutes", liveSessionMinutes(minutes)))
        }.onFailure { LiveCall.end(); LiveCall.status = "Android could not start sharing." }
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (waiting && selected == LiveSource.SCREEN && result.resultCode == Activity.RESULT_OK && result.data != null)
            start(result.data)
        else error = "Screen sharing cancelled."
        waiting = false
    }
    fun proceed() {
        if (selected != LiveSource.SCREEN) start(null)
        else runCatching {
            waiting = true
            val manager = requireNotNull(context.getSystemService(MediaProjectionManager::class.java))
            consent.launch(manager.createScreenCaptureIntent())
        }.onFailure { waiting = false; error = "Screen capture unavailable." }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        waiting = false
        if (granted() && requestTicket == LiveCall.ticket && eligible()) proceed()
        else error = "Check microphone, notifications and camera access for this mode."
    }
    val scope = rememberCoroutineScope()
    var photo by remember(active) { mutableStateOf<ByteArray?>(null) }
    var photoRegion by remember(photo) { mutableStateOf(PhotoRegion()) }
    var editPhoto by remember(photo) { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val expected = requestTicket
        if (uri == null || uri.scheme != "content") waiting = false
        else scope.launch {
            try {
                val image = withContext(Dispatchers.IO) {
                    shrinkJpeg(requireNotNull(context.contentResolver.openInputStream(uri)).use {
                        profileBytes(it, 16 * 1024 * 1024)
                    })
                }
                if (expected != null && expected == LiveCall.ticket && eligible() && menu) photo = image
            } catch (_: Exception) { error = "Choose a smaller JPEG, PNG or WebP." }
            finally { waiting = false }
        }
    }
    fun pickPhoto() {
        if (waiting || !eligible() || LiveCall.ticket == null) return
        if (!canSee) { error = "Photo analysis is unavailable offline."; return }
        // Never project the gallery or keep the camera running behind the picker.
        if (LiveCall.source != LiveSource.VOICE)
            LiveCall.switchSource?.invoke(LiveSource.VOICE, null, false)
        if (LiveCall.source != LiveSource.VOICE || LiveCall.ticket == null) return
        selected = LiveSource.VOICE
        requestTicket = LiveCall.ticket
        photo = null
        error = ""
        waiting = true
        runCatching { picker.launch("image/*") }.onFailure {
            waiting = false
            error = "Photos unavailable."
        }
    }
    val available = eligible()
    val foreground = vm.foreground
    val overlayAllowed = foreground && Settings.canDrawOverlays(context)
    LaunchedEffect(active, available) {
        if (active && !available) {
            LiveCall.end()
            LiveCall.status = "Session stopped because the chat or connection changed."
        }
    }
    DisposableEffect(Unit) { onDispose { LiveCall.end() } }
    if (active && LiveCall.minimized) {
        MiniLive(vm.foreground, front, colors, vm.state.voice.showVisual,
            expand = { LiveCall.minimized = false }, end = { close() })
        return
    }
    val ms = LocalStyle.current.transitionMs
    fun toggleDetails() {
        menu = false
        photo = null
        details = !details
    }
    LiveSurface(active, menu || details, close = { close() }, back = {
        when {
            waiting -> Unit
            menu || details -> { menu = false; details = false; photo = null }
            else -> LiveCall.minimized = true
        }
    }) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).animateContentSize(tween(ms)).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!active || details || menu) Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (!active) "Auvia Live" else when {
                    LiveCall.switchSource == null -> LiveCall.status
                    LiveCall.paused -> "Video paused"
                    source == LiveSource.SCREEN && LiveCall.requestedRegion != PhotoRegion() -> "Sharing selected area"
                    source == LiveSource.SCREEN -> "Sharing screen"
                    source == LiveSource.CAMERA -> "Camera on"
                    else -> LiveCall.status
                } + if (active && LiveCall.muted) " · Muted" else "",
                    Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                if (active) IconButton(enabled = !waiting, onClick = {
                    photo = null
                    details = false
                    menu = false
                    LiveCall.minimized = true
                }) { Icon(Icons.Rounded.KeyboardArrowDown, "Minimize call") }
                if (!active) IconButton(enabled = !waiting, onClick = { toggleDetails() }) {
                    Icon(Icons.Rounded.Tune, "Call options")
                }
                if (!active) IconButton(onClick = { close() }) { Icon(Icons.Rounded.Close, "Close") }
            }
            if (details) {
                LiveColorsPicker()
                if (active) {
                    if (LiveCall.switchSource != null) LiveAudioRoutes()
                    VoiceOption("Captions", "Show both sides of this call.", captions) { captions = it }
                    if (source == LiveSource.CAMERA) TextButton(onClick = { front = !front }) { Text("Switch lens") }
                }
                if (!active) {
                    Text("Call time limit", style = MaterialTheme.typography.labelLarge)
                    SectionTabs(liveSessionOptions.map { "$it min" }, liveSessionOptions.indexOf(minutes),
                        enabled = !waiting) { minutes = liveSessionOptions[it] }
                    Text("Long calls may lose earlier context or end sooner at provider limits.",
                        style = MaterialTheme.typography.bodySmall)
                }
                Text("$destination · No previous chat history sent. Use the notification to mute or end.",
                    style = MaterialTheme.typography.bodySmall)
            }
            if (active && source == LiveSource.CAMERA && !LiveCall.paused && vm.foreground) {
                key(front) { LiveLens(front) { LiveCall.end(); error = "Camera unavailable. Call ended." } }
            }
            if (active && !menu && !details) {
                val words = LiveCall.spoken
                val reply = LiveCall.caption
                if (source != LiveSource.VOICE) Row(Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(when {
                        LiveCall.paused -> "Video paused"
                        source == LiveSource.CAMERA -> "Camera on"
                        LiveCall.requestedRegion != PhotoRegion() -> "Sharing selected area"
                        else -> "Sharing screen"
                    }, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    if (source == LiveSource.CAMERA && !LiveCall.paused)
                        TextButton(onClick = { front = !front }) { Text("Switch lens") }
                    IconButton(onClick = { LiveCall.minimized = true }) {
                        Icon(Icons.Rounded.KeyboardArrowDown, "Minimize call")
                    }
                }
                if (!native && !LiveCall.muted && LiveCall.status in setOf("Thinking", "Speaking")) {
                    TextButton(enabled = !waiting, onClick = {
                        LiveCall.bridge?.interruptTurn()
                    }) { Text("Interrupt and talk") }
                }
                if (captions && (words.isNotBlank() || reply.isNotBlank())) {
                    val scroll = rememberScrollState()
                    LaunchedEffect(words, reply) { scroll.scrollTo(scroll.maxValue) }
                    Column(Modifier.heightIn(max = 108.dp).verticalScroll(scroll)) {
                        if (words.isNotBlank()) Text(words, color = MaterialTheme.colorScheme.primary)
                        if (reply.isNotBlank()) Text(reply)
                    }
                }
                if (vm.draft.isBlank() && remember(words) { livePhoneCommand(words) != null }) {
                    OutlinedButton(onClick = { close(); vm.reviewLiveCommand(words) }) {
                        Text("End and review phone action")
                    }
                }
            }
            if (!active && LiveCall.status.isNotBlank()) Text(LiveCall.status)
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            if (!active || menu) {
                if (!active) {
                    if (!original.local && !vm.state.freeOnly && !networkPolicy.offline && !waiting) {
                        val modes = if (original.route == Route.OPENAI && original.host == Route.OPENAI.fixedOrigin && !original.openAiLive)
                            listOf("Selected", "Auto", "Realtime") else listOf("Selected model", "Auto")
                        SectionTabs(modes, if (automatic) 1 else if (realtime) 2 else 0) {
                            if (automatic != (it == 1)) options = null
                            automatic = it == 1
                            realtime = it == 2
                            error = ""
                            images = false
                        }
                    }
                    Text(if (automatic && suggestion == null) "Auto · Up to $minutes minutes" else "$destination · Up to $minutes minutes")
                    Text(when {
                        automatic && suggestion == null -> "Choose a saved provider with a valid key."
                        target.route == Route.OPENROUTER -> "OpenRouter forwards spoken text, the last exchange and any shared images to an inference provider. Charges may apply."
                        target.openAiLive -> "OpenAI receives live audio for replies and transcription. API charges apply."
                        native -> "Live audio goes to your selected model. API charges may apply."
                        target.local -> "On-device speech and replies. Auto uses installed models only."
                        else -> "Spoken text and the last exchange go to ${target.host}. API charges may apply."
                    }, style = MaterialTheme.typography.bodySmall)
                    if (!native && target.route.photoRequestSupported)
                        VoiceOption("Share images", "Send a frame with each visual question. Requires a vision model.", images) { if (!waiting) images = it }
                }
                if (active) {
                    LiveShareTray(selected, photo != null, !waiting && foreground, select = {
                        selected = it
                        error = ""
                        photo = null
                    }, photos = { pickPhoto() })
                    if (source != LiveSource.VOICE && selected != source) {
                        TextButton(onClick = {
                            LiveCall.switchSource?.invoke(LiveSource.VOICE, null, false)
                            menu = false
                        }) { Text("Stop video and keep talking") }
                    }
                } else SectionTabs(listOf("Voice", "Screen", "Camera"), selected.ordinalForTabs(), enabled = !waiting) {
                    selected = listOf(LiveSource.VOICE, LiveSource.SCREEN, LiveSource.CAMERA)[it]
                    error = ""
                    photo = null
                }
                if (!native && !images && (!voiceOnly || menu))
                    Text("Text recognition only. No image is sent. Unavailable in strict offline mode.", style = MaterialTheme.typography.bodySmall)
                if (!voiceOnly && native) Text(if (camera)
                    "${target.route.label} receives one camera frame per second. Leaving stops the camera."
                    else "${target.route.label} receives one frame per second. Share one app to keep other apps private. Avoid passwords and notifications.",
                    style = MaterialTheme.typography.bodySmall)
                if (selected == LiveSource.SCREEN && !waiting && (!active || source != selected)) {
                    TextButton(onClick = {
                        editingRegion = !editingRegion
                        if (editingRegion) region = PhotoRegion(.1f, .18f, .9f, .85f)
                    }) { Text(if (editingRegion) "Use full capture" else "Share a selected area") }
                    if (editingRegion) {
                        RegionGuide(region)
                        PhotoRegionControls(region) { region = it }
                        Text("Only the highlighted area is sent. It stays at the same percentages when the view rotates.",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    VoiceOption("Floating pointer", "Tap to return. Drag to point on a whole-screen share.", pointer) { pointer = it }
                }
                if (!available || (!voiceOnly && !canSee)) {
                    val offline = networkPolicy.offline
                    val reason = when {
                        vm.temporary -> "Return to a regular chat to start Live."
                        vm.attachment != null -> "Remove the pending attachment before starting Live."
                        vm.busy || vm.importing || vm.keyBusy -> "Waiting for the current task to finish."
                        automatic && options == null -> "Checking saved models…"
                        automatic && suggestion == null -> "No eligible saved online model. Choose Selected model."
                        !voiceOnly && !canSee -> "Visual analysis is unavailable offline. Choose Voice."
                        !localReady -> "Select or install an offline chat model for Live."
                        !dictation -> "On-device speech recognition is unavailable. Check your speech language pack."
                        offline && !target.local -> "Strict offline mode is on. Choose an installed model or change Privacy settings."
                        (target == original || explicitRealtime) && target.route.direct && !vm.hasKey -> "Save a key for the selected provider."
                        target.route.direct && vm.state.freeOnly -> "Unverified charges are blocked."
                        !target.local && target.model.isBlank() -> "Select a chat model first."
                        target.route == Route.WEBUI && !vm.webReady -> "Connect to your Open WebUI server."
                        else -> "Close and reopen Live after changing chats or models."
                    }
                    Text(reason, style = MaterialTheme.typography.bodyMedium)
                    if (!vm.temporary && vm.attachment == null && !vm.busy && !vm.importing && !vm.keyBusy) {
                        OutlinedButton(onClick = {
                            close()
                            configure(if (offline) Place.PRIVACY else Place.PROVIDERS)
                        }) { Text(if (offline) "Privacy settings" else "Online model settings") }
                    }
                }
                else if (active && source == selected && voiceOnly) {
                    val image = photo
                    if (image != null) {
                        PhotoPreview(image, photoRegion)
                        TextButton(enabled = !waiting, onClick = {
                            editPhoto = !editPhoto
                            photoRegion = PhotoRegion()
                        }) { Text(if (editPhoto) "Use whole photo" else "Crop photo") }
                        if (editPhoto && !waiting) PhotoRegionControls(photoRegion) { photoRegion = it }
                        Button(enabled = !waiting, onClick = {
                            val crop = photoRegion
                            val ticket = requestTicket
                            waiting = true
                            scope.launch {
                                try {
                                    val jpeg = withContext(Dispatchers.Default) { croppedPhoto(image, crop) }
                                    if (ticket != null && ticket == LiveCall.ticket && photo === image && vm.foreground &&
                                        eligible() && LiveCall.photo?.invoke(jpeg) == true) {
                                        photo = null
                                        menu = false
                                        error = ""
                                    } else error = "Photo could not be sent. Try again."
                                } catch (_: Exception) { error = "Could not prepare photo." }
                                finally { waiting = false }
                            }
                        }) { Text(if (native) "Send photo" else "Use with next question") }
                    }
                } else if (active && source == selected) {
                    TextButton(onClick = {
                        LiveCall.switchSource?.invoke(LiveSource.VOICE, null, false)
                        menu = false
                    }) { Text("Stop video and keep talking") }
                } else if (!voiceOnly && !camera && pointer && !overlayAllowed) {
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + context.packageName))) }
                            .onFailure { error = "Overlay settings unavailable. Turn the pointer off." }
                    }) { Text("Allow display over apps") }
                } else Button(modifier = Modifier.fillMaxWidth(), enabled = foreground && !waiting, onClick = {
                    requestTicket = LiveCall.ticket
                    if (granted()) proceed() else {
                        waiting = true
                        ask.launch(permissions)
                    }
                }) { Text(when {
                    camera -> "Start live video"
                    !voiceOnly -> "Start screen sharing"
                    active -> "Continue with voice only"
                    else -> "Start voice call"
                }) }
            }
        }
        if (!active && vm.state.voice.showVisual) {
            VoiceEdge(Modifier.fillMaxWidth().height(44.dp).clip(CircleShape), colors, level = 0f)
        }
        if (active) VoiceBar(vm.state.voice.showVisual, colors, if (native) null else vm.voice.level) {
            IconButton(enabled = LiveCall.switchSource != null && !waiting, onClick = {
                menu = !menu
                details = false
                selected = source
                photo = null
                error = ""
            }) { Icon(if (menu) Icons.Rounded.ExpandLess else Icons.Rounded.Add, "Sharing options") }
            if (source == LiveSource.VOICE) {
                IconButton(enabled = LiveCall.switchSource != null && !waiting, onClick = {
                    menu = true
                    details = false
                    selected = LiveSource.CAMERA
                    photo = null
                    error = ""
                }) { Icon(Icons.Rounded.PhotoCamera, "Camera options") }
                IconButton(enabled = LiveCall.switchSource != null && !waiting, onClick = {
                    menu = true
                    details = false
                    selected = LiveSource.SCREEN
                    photo = null
                    error = ""
                }) { Icon(Icons.Rounded.Smartphone, "Screen sharing options") }
            } else IconButton(onClick = { LiveCall.control?.invoke("pause") }) {
                Icon(if (LiveCall.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    if (LiveCall.paused) "Resume video" else "Pause video")
            }
            Box(Modifier.weight(1f).heightIn(min = 48.dp)
                .semantics { contentDescription = "Call options" }
                .softTap(enabled = !waiting) { toggleDetails() }, contentAlignment = Alignment.Center) {
                Text(when {
                    LiveCall.switchSource == null -> "Connecting…"
                    LiveCall.muted -> "Muted"
                    details -> "Done"
                    else -> if (native) "Auvia Live" else LiveCall.status
                }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            }
            IconButton(onClick = { LiveCall.control?.invoke("mute") }, enabled = LiveCall.control != null) {
                Icon(if (LiveCall.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, if (LiveCall.muted) "Unmute" else "Mute")
            }
            IconButton(onClick = { close() }) { Icon(Icons.Rounded.Close, "End call") }
        }
    }
}

internal class MiniPosition : PopupPositionProvider {
    private var offset by mutableStateOf(IntOffset(0, 0))
    private var placed = IntOffset.Zero
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
        layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width).coerceAtLeast(0)
        val maxY = (windowSize.height - popupContentSize.height).coerceAtLeast(0)
        placed = IntOffset((maxX + offset.x).coerceIn(0, maxX), offset.y.coerceIn(0, maxY))
        origin = maxX
        return placed
    }
    private var origin = 0
    fun move(x: Float, y: Float) {
        offset = IntOffset(placed.x - origin + x.roundToInt(), placed.y + y.roundToInt())
    }
}

@Composable
private fun MiniLive(foreground: Boolean, front: Boolean, colors: Pair<Color, Color>,
                     visual: Boolean, expand: () -> Unit, end: () -> Unit) {
    val position = remember { MiniPosition() }
    Popup(popupPositionProvider = position, properties = PopupProperties(
        focusable = false, dismissOnClickOutside = false, securePolicy = SecureFlagPolicy.Inherit)) {
        Surface(Modifier.padding(8.dp).width(172.dp), shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) {
            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().pointerInput(position) {
                    detectDragGestures { change, delta ->
                        change.consume()
                        position.move(delta.x, delta.y)
                    }
                }, contentAlignment = Alignment.Center) {
                    if (visual) VoiceEdge(Modifier.fillMaxWidth().height(48.dp), colors)
                    Text(when {
                        LiveCall.paused -> "Video paused"
                        LiveCall.source == LiveSource.SCREEN -> "Sharing screen"
                        LiveCall.cameraMode -> "Camera on"
                        else -> if (LiveCall.bridge == null) "Auvia Live" else LiveCall.status
                    }, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.labelLarge)
                }
                if (LiveCall.cameraMode && foreground && !LiveCall.paused) {
                    LiveLens(front, compact = true) {
                        LiveCall.switchSource?.invoke(LiveSource.VOICE, null, false) ?: LiveCall.end()
                        expand()
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    IconButton(onClick = expand) { Icon(Icons.Rounded.ExpandLess, "Expand call") }
                    IconButton(onClick = { LiveCall.control?.invoke("mute") }) {
                        Icon(if (LiveCall.muted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            if (LiveCall.muted) "Unmute" else "Mute")
                    }
                    VoiceEnd(end)
                }
            }
        }
    }
}

private fun LiveSource.ordinalForTabs() = when (this) {
    LiveSource.VOICE -> 0
    LiveSource.SCREEN -> 1
    LiveSource.CAMERA -> 2
}

@Composable
internal fun VoiceEnd(close: () -> Unit) {
    FilledIconButton(onClick = close, colors = IconButtonDefaults.filledIconButtonColors(
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer)) {
        Icon(Icons.Rounded.Close, "End call")
    }
}

// Read from the same composition as Chat. The live window has its own secure Android surface.
internal val LiveThemeEvidence = SemanticsPropertyKey<List<Int>>("LiveThemeColors")

@Composable
internal fun LiveSurface(active: Boolean, expanded: Boolean, close: () -> Unit, back: () -> Unit,
                        content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colors = liveColors()
    val evidence = Modifier.testTag("live-surface").semantics {
        this[LiveThemeEvidence] = listOf(scheme.background.toArgb(), colors.first.toArgb(), colors.second.toArgb())
    }
    if (!active) {
        AuviaSheet(close, useThemeBackground = true) {
            Column(evidence.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
        return
    }
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        Box(Modifier.fillMaxSize()) {
            Popup(alignment = Alignment.BottomCenter, onDismissRequest = back,
                properties = PopupProperties(focusable = true, dismissOnClickOutside = true,
                    securePolicy = SecureFlagPolicy.Inherit)) {
                val shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                val fill by animateColorAsState(if (expanded) scheme.surfaceContainer else scheme.background,
                    tween(LocalStyle.current.transitionMs), label = "Live surface")
                CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                    Column(evidence.widthIn(max = 560.dp).fillMaxWidth().navigationBarsPadding()
                        .clip(shape).background(fill).padding(horizontal = 18.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, content = content)
                }
            }
        }
    }
}

@Composable
private fun glowKey(): String {
    val style = LocalStyle.current
    return "glow-v2-" + style.finish.name + "-" + MaterialTheme.colorScheme.primary.toArgb()
}

@Composable
private fun glowIndex(): Int {
    val key = glowKey()
    val prefs = LocalContext.current.getSharedPreferences("voice_colors", 0)
    var index by remember(key) { mutableIntStateOf(prefs.getInt(key, -1)) }
    DisposableEffect(key, prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { store, changed ->
            if (changed == key || changed == null) index = store.getInt(key, -1)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return index
}

internal fun livePalette(scheme: ColorScheme, index: Int): Pair<Color, Color> {
    val palette = if (scheme.surface.luminance() > .5f) inks else pastels
    val primary = palette.getOrNull(index)?.let { Color(it) } ?: scheme.primary
    // Keep the moving highlight in the chosen hue instead of adding a fixed pink/blue stop.
    return primary to primary.copy(alpha = .68f).compositeOver(scheme.background)
}

@Composable
internal fun liveColors(): Pair<Color, Color> = livePalette(MaterialTheme.colorScheme, glowIndex())

@Composable
internal fun LiveColorsPicker() {
    val theme = LocalStyle.current.finish
    val key = glowKey()
    val selected = glowIndex()
    val prefs = LocalContext.current.getSharedPreferences("voice_colors", 0)
    val palette = if (MaterialTheme.colorScheme.surface.luminance() > .5f) inks else pastels
    Text("Voice glow · " + theme.title, style = MaterialTheme.typography.labelLarge)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        palette.forEachIndexed { i, color ->
            val name = accentNames[i]
            Box(Modifier.weight(1f).height(48.dp).semantics { contentDescription = name }
                .softChoice(selected == i, Role.RadioButton) {
                    prefs.edit().putInt(key, i).apply()
                }, contentAlignment = Alignment.Center) {
                if (selected == i) Box(Modifier.size(38.dp).border(2.dp, Color(color), CircleShape))
                Box(Modifier.size(28.dp).background(Color(color), CircleShape))
            }
        }
    }
    TextButton(onClick = { prefs.edit().remove(key).apply() }) {
        if (selected !in palette.indices) Icon(Icons.Rounded.Check, null)
        Text("Follow theme colors")
    }
}

@Composable
internal fun VoiceEdge(modifier: Modifier, colors: Pair<Color, Color>, level: Float? = null) {
    val tide = remember { LiveTide() }
    val still = LocalStyle.current.reduceMotion || !android.animation.ValueAnimator.areAnimatorsEnabled()
    val tick = if (still) null else rememberInfiniteTransition(label = "Voice edge")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(3000, easing = LinearEasing)), label = "Breathing")
    Canvas(modifier) {
        tide.draw(drawContext.canvas.nativeCanvas, size.width.toInt(), size.height.toInt(),
            colors.first.toArgb(), colors.second.toArgb(), still, level = level, clock = tick?.value)
    }
}


@Composable
internal fun VoiceBar(visual: Boolean, colors: Pair<Color, Color>, level: Float? = null,
                      waveform: (@Composable () -> Unit)? = null,
                      content: @Composable RowScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val style = LocalStyle.current
    val shade = colors.first.copy(alpha = .085f).compositeOver(scheme.surfaceContainer)
    val ms = style.transitionMs
    val fill by animateColorAsState(shade, tween(ms), label = "Bar color")
    val rim by animateColorAsState(colors.first, tween(ms), label = "Bar highlight")
    Box(Modifier.fillMaxWidth().testTag("voice-control-bar").drawBehind {
        if (visual && !style.highContrast && size.minDimension > 0f) {
            val extra = 12.dp.toPx()
            drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(Color.Transparent, rim.copy(alpha = .16f), Color.Transparent),
                startY = -extra, endY = size.height + extra),
                topLeft = androidx.compose.ui.geometry.Offset(0f, -extra),
                size = androidx.compose.ui.geometry.Size(size.width, size.height + 2f * extra))
        }
    }, contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().clip(CircleShape).background(fill)
            .border(1.dp, rim.copy(alpha = if (style.highContrast) .8f else .24f), CircleShape)) {
            if (visual) {
                if (waveform == null) {
                    VoiceEdge(Modifier.matchParentSize().testTag("voice-edge").alpha(if (style.highContrast) .24f else .82f),
                        rim to colors.second, level)
                } else {
                    Box(Modifier.matchParentSize().alpha(if (style.highContrast) .22f else .56f),
                        contentAlignment = Alignment.Center) {
                        MaterialTheme(colorScheme = scheme.copy(primary = rim, secondary = colors.second)) {
                            waveform()
                        }
                    }
                }
            }
            CompositionLocalProvider(LocalContentColor provides scheme.onSurface) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
                    content = content)
            }
        }
    }
}

@Composable
internal fun LiveShareTray(selected: LiveSource, preview: Boolean, enabled: Boolean,
                           select: (LiveSource) -> Unit, photos: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val ms = LocalStyle.current.transitionMs
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Camera" to Icons.Rounded.PhotoCamera, "Screen share" to Icons.Rounded.Smartphone,
            "Photos" to Icons.Rounded.PhotoLibrary).forEachIndexed { index, (label, icon) ->
            val source = when (index) {
                0 -> LiveSource.CAMERA
                1 -> LiveSource.SCREEN
                else -> LiveSource.VOICE
            }
            val chosen = if (index == 2) preview else selected == source
            val fill by animateColorAsState(if (chosen) scheme.primaryContainer else scheme.background,
                if (ms == 0) snap() else tween(ms, easing = motionSubtle), label = "Share selection")
            val tint = if (chosen) scheme.onPrimaryContainer else scheme.onSurface
            Column(Modifier.weight(1f).heightIn(min = 80.dp).background(fill, MaterialTheme.shapes.large)
                .softChoice(chosen, Role.Button, enabled) {
                    if (index == 2) photos() else select(source)
                }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
                Icon(icon, null, tint = tint)
                Text(label, color = tint, style = MaterialTheme.typography.labelLarge,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}


@Composable
private fun RegionGuide(region: PhotoRegion) {
    val ink = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().height(84.dp).background(MaterialTheme.colorScheme.surfaceVariant,
        MaterialTheme.shapes.small)) {
        val left = region.left * size.width
        val top = region.top * size.height
        drawRect(ink.copy(alpha = .65f), androidx.compose.ui.geometry.Offset(left, top),
            androidx.compose.ui.geometry.Size(size.width * (region.right - region.left),
                size.height * (region.bottom - region.top)))
    }
}

@android.annotation.TargetApi(34)
@Composable
private fun LiveAudioRoutes() {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(android.media.AudioManager::class.java) } ?: return
    var routes by remember { mutableStateOf(manager.availableCommunicationDevices) }
    var selected by remember { mutableStateOf(manager.communicationDevice?.id) }
    var failed by remember { mutableStateOf(false) }
    DisposableEffect(manager) {
        val listener = android.media.AudioManager.OnCommunicationDeviceChangedListener { selected = it?.id }
        val devices = object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out android.media.AudioDeviceInfo>) {
                routes = manager.availableCommunicationDevices
            }
            override fun onAudioDevicesRemoved(removed: Array<out android.media.AudioDeviceInfo>) {
                routes = manager.availableCommunicationDevices
            }
        }
        manager.addOnCommunicationDeviceChangedListener(context.mainExecutor, listener)
        manager.registerAudioDeviceCallback(devices, android.os.Handler(android.os.Looper.getMainLooper()))
        onDispose {
            manager.removeOnCommunicationDeviceChangedListener(listener)
            manager.unregisterAudioDeviceCallback(devices)
        }
    }
    Text("Call audio", style = MaterialTheme.typography.labelLarge)
    routes.forEach { device ->
        val name = when (device.type) {
            android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
            android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
            android.media.AudioDeviceInfo.TYPE_BLE_HEADSET, android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth"
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET, android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones"
            else -> "Audio device"
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .softChoice(selected == device.id, Role.RadioButton) {
                failed = !runCatching { manager.setCommunicationDevice(device) }.getOrDefault(false)
            }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected == device.id, onClick = null)
            Text(name + " · " + device.productName.toString().take(36), Modifier.padding(start = 12.dp))
        }
    }
    if (failed) Text("Audio device unavailable.", color = MaterialTheme.colorScheme.error)
}
