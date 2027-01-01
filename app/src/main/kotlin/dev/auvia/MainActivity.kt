package dev.auvia

import kotlinx.coroutines.flow.first

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    companion object { private val refreshedShortcuts = java.util.concurrent.atomic.AtomicBoolean(false) }
    internal val motionMeter = MotionMeter()
    private val vm: AuviaModel by viewModels()
    private var privacyLocked by mutableStateOf(false)
    private var credentialOpen = false
    private var unlockAction: (() -> Unit)? = null
    internal var privacyError by mutableStateOf("")
        private set
    private val credentials = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        credentialOpen = false
        val action = unlockAction
        unlockAction = null
        if (result.resultCode == RESULT_OK && action != null) {
            action()
            privacyLocked = false
            vm.foreground = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
    }
    @Suppress("DEPRECATION")
    internal fun authenticate(action: () -> Unit = {}) {
        if (credentialOpen) return
        val manager = getSystemService(android.app.KeyguardManager::class.java)
        val intent = manager?.createConfirmDeviceCredentialIntent("Unlock Auvia", "Use your phone’s screen lock")
        if (intent == null) {
            privacyError = "Set up a secure screen lock in Android Settings first."
            return
        }
        privacyError = ""
        unlockAction = action
        credentialOpen = true
        runCatching { credentials.launch(intent) }.onFailure {
            credentialOpen = false
            unlockAction = null
            privacyError = "Device authentication is unavailable."
        }
    }
    internal fun refreshRecentsPrivacy() {
        if (android.os.Build.VERSION.SDK_INT >= 33)
            setRecentsScreenshotEnabled(!PrivacySettings.locked(this))
    }

    var requestedPlace by mutableStateOf<Place?>(null)
        private set
    var requestedAction by mutableStateOf("")
        private set
    var requestedChat by mutableStateOf("")
        private set
    var requestedDraft by mutableStateOf("")
        private set
    private fun readPlace(intent: android.content.Intent?) {
        val fields = ShortcutLaunch.read(this, intent)
        requestedPlace = fields?.place?.let { name -> Place.entries.firstOrNull { it.name == name } }
        requestedAction = fields?.action.orEmpty()
        requestedChat = fields?.chat.orEmpty()
        requestedDraft = fields?.draft.orEmpty()
        runCatching {
            intent?.removeExtra(ShortcutWidget.PLACE)
            intent?.removeExtra(ShortcutWidget.ACTION)
            intent?.removeExtra(ShortcutWidget.CHAT)
            intent?.removeExtra(BubbleService.DRAFT)
            intent?.removeExtra(ShortcutLaunch.SIGNATURE)
        }
    }

    private fun receiveAndroidShare(intent: android.content.Intent?) {
        if (intent?.action != android.content.Intent.ACTION_SEND) return
        val share = decodeAndroidShare(intent)
        if (share == null) vm.notice = "Unsupported or unavailable Android share. Choose one plain-text item or supported image."
        else if (vm.androidShare == null) vm.androidShare = share
        else vm.notice = "A share is already waiting for review. Discard it before sharing again."
        // Do not replace the launcher intent or replay a payload on recreation.
        runCatching {
            intent.removeExtra(android.content.Intent.EXTRA_TEXT)
            intent.removeExtra(android.content.Intent.EXTRA_STREAM)
            intent.clipData = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readPlace(intent)
        if (savedInstanceState == null) receiveAndroidShare(intent)
        if (refreshedShortcuts.compareAndSet(false, true)) ShortcutWidget.refreshPrivacy(this)
        privacyLocked = PrivacySettings.locked(this)
        refreshRecentsPrivacy()
        setContent {
            val reduced = rememberSystemReducedMotion()
            CompositionLocalProvider(LocalSystemReducedMotion provides reduced) {
                if (privacyLocked) AuviaTheme(vm.state) { LockedAuvia(privacyError) { authenticate() } }
                else SetupHost(vm) {
                    WorkspaceScreen(vm, requestedPlace, requestedAction, requestedChat, requestedDraft) { clearWidgetRequest() }
                }
            }
        }
    }
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        // Consume each incoming shortcut once. Keep the original launch intent so an
        // external sender cannot replace the activity's identity or replay extras on recreation.
        readPlace(intent)
        receiveAndroidShare(intent)
    }
    internal fun enforceOfflineMode() = vm.enforceOfflineMode()
    override fun onResume() {
        super.onResume()
        window.decorView.post { DisplayPreferences.apply(this) }
        vm.foreground = !privacyLocked
    }
    override fun onPause() {
        motionMeter.stop()
        if (LiveCall.cameraMode && LiveCall.ticket != null) {
            LiveCall.switchSource?.invoke(LiveSource.VOICE, null, false) ?: LiveCall.end()
        }
        vm.foreground = false
        if (vm.teamBusy) vm.stop()
        super.onPause()
    }
    private fun clearWidgetRequest() {
        requestedPlace = null
        requestedAction = ""
        requestedChat = ""
        requestedDraft = ""
    }
    override fun onStop() {
        if (PrivacySettings.locked(this) && !credentialOpen) {
            LiveCall.end()
            vm.livePanel = false
            privacyLocked = true
            vm.androidShare = null
            vm.foreground = false
            vm.stop()
        }
        vm.flush()
        if (LiveCall.bridge == null && (!isChangingConfigurations || vm.voice.capturing)) vm.stopVoice()
        super.onStop()
    }
}

@Composable
private fun WorkspaceScreen(vm: AuviaModel, requested: Place?, action: String, chatId: String, bubbleDraft: String, clearRequest: () -> Unit) {
    val state = vm.state
    var page by rememberSaveable { mutableStateOf(state.dock.start) }
    var initialized by rememberSaveable { mutableStateOf(false) }
    var library by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vm.loaded, requested, action, chatId, bubbleDraft) {
        if (!vm.loaded) return@LaunchedEffect
        if (requested == null && action.isBlank() && chatId.isBlank()) {
            if (!initialized) {
                page = vm.state.dock.start
                initialized = true
            }
            return@LaunchedEffect
        }
        when {
            chatId.isNotBlank() -> {
                vm.openSaved(chatId)
                page = Place.CHAT
            }
            action == "projects" -> page = Place.PROJECTS
            action == "voice" -> page = Place.VOICE
            action == "chats" -> {
                page = Place.CHAT
                library = true
            }
            action == "camera" || action == "photos" || action == "files" -> {
                page = Place.CHAT
                vm.captureRequest = action
            }
            action == "ask" -> {
                vm.open(null)
                page = Place.CHAT
            }
            action == "bubble" -> {
                page = Place.CHAT
                if (bubbleDraft.isNotBlank() && vm.draft.isBlank() && !vm.busy) vm.draft = bubbleDraft
                else if (bubbleDraft.isNotBlank()) vm.notice = "The bubble text stayed out because a draft is already open."
            }
            action == "bubble-ask" -> {
                page = Place.CHAT
                if (bubbleDraft.isBlank()) vm.notice = "Type a question in the bubble first."
                else if (vm.busy || vm.draft.isNotBlank()) vm.notice = "The bubble text stayed out because a draft is already open."
                else {
                    vm.draft = bubbleDraft
                    vm.prepare()
                }
            }
            requested != null -> page = requested
        }
        initialized = true
        clearRequest()
    }
    LaunchedEffect(vm.androidShare, vm.loaded, vm.foreground, vm.busy, vm.importing) {
        if (vm.androidShare != null && vm.loaded && vm.foreground && !vm.busy && !vm.importing) {
            page = Place.CHAT
            library = false
            initialized = true
        }
    }
    var fromStudio by rememberSaveable { mutableStateOf(false) }
    var travel by remember { mutableIntStateOf(0) }
    var searching by rememberSaveable(vm.chat.id) { mutableStateOf(false) }
    var searchDrawer by rememberSaveable { mutableStateOf(false) }
    var hover by remember { mutableStateOf<Shortcut?>(null) }
    val focus = LocalFocusManager.current
    val panels = rememberSaveableStateHolder()
    val chatList = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun open(next: Place, nested: Boolean = false) {
        focus.clearFocus()
        fromStudio = nested && next != Place.CHAT
        val tabs = state.dock.tabs.map { it.place }
        travel = if (page in tabs && next in tabs) tabs.indexOf(next).compareTo(tabs.indexOf(page)) else 0
        page = next
    }
    fun drawer(search: Boolean) {
        if (!vm.loaded || vm.busy || vm.importing) return
        focus.clearFocus()
        searchDrawer = search
        library = true
    }
    fun returnToDraft() {
        open(Place.CHAT)
        scope.launch { chatList.scrollToItem(0) }
    }
    BackHandler(page != Place.CHAT) { open(if (fromStudio) Place.STUDIO else Place.CHAT) }
    AuviaTheme(state) {
        val accent = MaterialTheme.colorScheme.primary
        Surface(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.safeDrawingPadding().imePadding()) {
                val showDock = vm.loaded && !LiveCall.expanded && !(state.dock.fullChat && page == Place.CHAT)
                val layout = adaptiveLayout(maxWidth.value, maxHeight.value,
                    LocalDensity.current.fontScale * state.appearance.typePercent / 100f, page == Place.CHAT)
                val wide = layout.rail
                // Only hide navigation when the IME occupies bottom space.
                // A floating or hardware IME can report visibility with zero overlap.
                val ime = WindowInsets.ime
                val density = LocalDensity.current
                val keyboard by remember(ime, density) {
                    derivedStateOf { ime.getBottom(density) > 0 }
                }
                val compact = layout.compact
                Row(Modifier.fillMaxSize()) {
                    if (wide && showDock) Box(Modifier.align(Alignment.CenterVertically).testTag("adaptive-side-dock")) {
                        FloatingDock(true, page, state.dock, onHover = { hover = it }) { open(it) }
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(Modifier.weight(1f).widthIn(max = layout.contentWidth.dp).fillMaxWidth()) {
                            WorkspaceHeader(vm, page, compact, back = { open(if (fromStudio) Place.STUDIO else Place.CHAT) },
                                library = { drawer(it) }, open = { open(it) }, find = {
                                    searching = true
                                    scope.launch { chatList.scrollToItem(0) }
                                }, jump = { index ->
                                    searching = false
                                    vm.finding = ""
                                    scope.launch {
                                        withFrameNanos { }
                                        chatList.scrollToItem(index.coerceIn(0, vm.chat.turns.size))
                                    }
                                })
                            Column(Modifier.heightIn(max = this@BoxWithConstraints.maxHeight * .24f)
                                .verticalScroll(rememberScrollState())) {
                                if (vm.storage.isNotEmpty() && vm.storage != "Saving locally…") {
                                    Text(vm.storage, color = MaterialTheme.colorScheme.secondary)
                                    if (vm.loaded) TextButton(onClick = { vm.update(state) }) { Text("Retry save") }
                                }
                                if (vm.notice.isNotBlank()) {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Text(vm.notice, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary)
                                        IconButton(onClick = { vm.notice = "" }) { Icon(Icons.Rounded.Close, "Dismiss") }
                                    }
                                }
                                VoiceStatus(vm)
                            }
                            // Give the whole rendered surface a fresh identity. Retain only the
                            // destination's saveable state, never the previous page's drawing layers.
                            val destination = page
                            if (vm.loaded) key(destination) {
                                PageSurface(destination, state.dock, hover, !keyboard && !library && !vm.voice.running,
                                    open = { open(it) }, drawer = { drawer(false) }) {
                                    panels.SaveableStateProvider(destination.name) {
                                        val arriving = LocalArrivalTarget.current != null
                                        val skipEntry = remember { arriving }
                                        val body = Modifier.fillMaxSize()
                                        Column(if (skipEntry) body else body.enterPage(destination, travel = travel)) {
                                            val list = rememberLazyListState()
                                            when (destination) {
                                                Place.CHAT -> Chat(vm, chatList, searching, { searching = it }) { open(it) }
                                                Place.PROJECTS -> ProjectHub(vm) { returnToDraft() }
                                                Place.WORKFLOWS -> WorkflowStudio(vm)
                                                Place.TOOLS -> Workbenches(vm) { returnToDraft() }
                                                Place.CENTER -> CommandCenter(vm, list) { open(it) }
                                                Place.NOTES -> Notes(vm, list) { returnToDraft() }
                                                Place.ACTIVITY -> ActivityLog(vm, list) { open(Place.CHAT) }
                                                Place.STUDIO -> StudioHome(vm, list) { open(it, true) }
                                                Place.LAYOUT -> NavigationEditor(vm, list)
                                                else -> ToolScreen(vm, list, destination) { open(it) }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        // While the dock is hidden, keep its footprint only where the
                        // keyboard has not covered it yet. Avoid a one-frame overshoot.
                        var dockPixels by remember(state.dock, density) { mutableIntStateOf(0) }
                        val navInsets = WindowInsets.navigationBars
                        if (!wide && keyboard && showDock && page == Place.CHAT) {
                            Spacer(Modifier.layout { measurable, constraints ->
                                val overlap = (ime.getBottom(this) - navInsets.getBottom(this)).coerceAtLeast(0)
                                val reserved = (dockPixels - overlap).coerceIn(0, constraints.maxHeight)
                                val child = measurable.measure(constraints.copy(minHeight = reserved, maxHeight = reserved))
                                layout(child.width, reserved) { child.placeRelative(0, 0) }
                            })
                        }
                        if (!wide && !keyboard && showDock) {
                            val fill = if (page == Place.CHAT) MaterialTheme.colorScheme.surfaceContainerLow
                                else MaterialTheme.colorScheme.surface
                            Box(Modifier.fillMaxWidth().background(fill).onSizeChanged { dockPixels = it.height }, contentAlignment = Alignment.Center) {
                                FloatingDock(false, page, state.dock, onHover = { hover = it }) { open(it) }
                            }
                        }
                    }
                }
            }
            // The secure Live window and action sheets must inherit the workspace palette.
            if (Build.VERSION.SDK_INT >= 34 && vm.livePanel) LivePanel(vm) { open(it) }
            vm.liveCommand?.let { command -> PhoneActions(vm, command) { vm.liveCommand = null } }
            if (library) ConversationLibrary(vm, searchOnOpen = searchDrawer, close = { library = false }, go = { library = false; open(it) }) {
                library = false
                returnToDraft()
            }
            vm.lookup?.let { LookupSheet(vm, it) }
            if (vm.pendingFacts.isNotEmpty()) ActionSheet(onDismissRequest = { vm.pendingFacts = emptyList() },
                title = { Text("Save to memory?") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Only regular on-device chats use saved facts. Nothing is sent.")
                        Text("Project: ${vm.pendingFactsProject.ifBlank { "All projects" }} · Persona: ${vm.pendingFactsPersona.ifBlank { "All personas" }}")
                        vm.pendingFacts.forEach { Text(it) }
                    }
                },
                confirmButton = { Button(onClick = { vm.saveFacts(vm.pendingFacts) }) { Text("Save") } },
                dismissButton = { TextButton(onClick = { vm.pendingFacts = emptyList() }) { Text("Not now") } })
            val reminderContext = LocalContext.current.applicationContext
            var queuedReminder by remember { mutableStateOf<ReminderDraft?>(null) }
            val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                val reminder = queuedReminder
                queuedReminder = null
                if (reminder == null) return@rememberLauncherForActivityResult
                if (granted) {
                    scheduleReminder(reminderContext, reminder)
                    vm.pendingReminder = null
                    vm.notice = "Reminder queued on this phone."
                } else vm.notice = "Notifications are off. The reminder was not queued."
            }
            vm.pendingReminder?.let { reminder ->
                ActionSheet(onDismissRequest = { vm.pendingReminder = null }, title = { Text("Set this reminder?") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(reminder.text + "\n\n" + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                                .format(java.util.Date(reminder.at)) + "\n\nAuvia only posts a notification. The draft is not changed. Android may delay it until exact alarms are allowed.")
                            if (Build.VERSION.SDK_INT >= 31) {
                                val alarms = reminderContext.getSystemService(android.app.AlarmManager::class.java)
                                if (alarms != null && !alarms.canScheduleExactAlarms()) {
                                    val screen = LocalContext.current
                                    TextButton(onClick = {
                                        val intent = android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                                            .setData(android.net.Uri.parse("package:" + reminderContext.packageName))
                                        runCatching { screen.startActivity(intent) }
                                            .onFailure { vm.notice = "Exact alarms stay in Android settings." }
                                    }) { Text("Allow exact alarms") }
                                }
                            }
                        }
                    },
                    confirmButton = { Button(onClick = {
                        val needs = Build.VERSION.SDK_INT >= 33 &&
                            reminderContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        if (needs) {
                            queuedReminder = reminder
                            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            scheduleReminder(reminderContext, reminder)
                            vm.pendingReminder = null
                            vm.notice = "Reminder queued on this phone."
                        }
                    }) { Text("Set reminder") } },
                    dismissButton = { TextButton(onClick = { vm.pendingReminder = null }) { Text("Cancel") } })
            }
            vm.uploadedPrompt?.let { request ->
                ActionSheet(onDismissRequest = { vm.decideUpload(false) }, scrollBody = true,
                    title = { Text("Send message with uploaded file?") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(request.origin + request.route.chatPath)
                            Text("The file has already been uploaded. Send this text and the file reference to " + request.model + "?")
                            Text(request.prompt)
                        }
                    },
                    confirmButton = { Button(onClick = { vm.decideUpload(true) }) { Text("Send once") } },
                    dismissButton = { TextButton(onClick = { vm.decideUpload(false) }) { Text("Cancel message") } })
            }
            vm.pending?.let { request ->
                ActionSheet(onDismissRequest = vm::dismiss, title = { Text("Review this request") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(request.origin + request.route.chatPath, color = accent)
                            Text("Model · " + request.model)
                            val warnings = remember(request) { outboundWarnings(request.prompt) }
                            if (warnings.isNotEmpty()) Text(
                                "Review before sharing · Possible " + warnings.joinToString(", ") +
                                    ". Cancel to edit or remove private details.",
                                color = MaterialTheme.colorScheme.error
                            )
                            Text(request.reasoningDescription)
                            if (request.nativeEffort != null) Text("Higher effort may take longer and use more tokens.")
                            if (request.route == Route.WEBUI) {
                                Text("Uses the session API key for this Open WebUI server.")
                                vm.attachment?.let { file ->
                                    Text("Upload entire file · " + file.label, color = accent)
                                    Text(file.host + "/api/v1/files/")
                                    Text("You will confirm the message separately after the upload.")
                                    Text("All bytes including hidden data will be sent to the server for indexing. It may forward data and retain copies even on failure. Remove uploads in Open WebUI. The model can receive excerpts. Charges may apply.")
                                }
                            }
                            if (request.route.direct) {
                                if (request.route == Route.OPENROUTER) Text("OpenRouter forwards your input to an inference provider. Automatic fallback is disabled.")
                                Text("Send once to " + request.route.label + " using its saved key. Usage charges may apply.")
                            }
                            Text("Review the exact message below, including any history and instructions. The destination may retain it.")
                            Text(routeAdvice(vm.localOnly, vm.state.freeOnly, looksPrivate(request.prompt), vm.localStatus == "Ready"),
                                color = MaterialTheme.colorScheme.primary)
                            HorizontalDivider(Modifier.padding(vertical = 12.dp))
                            Text(request.prompt)
                        }
                    }, confirmButton = { Button(onClick = vm::confirm) { Text(if (request.attachmentId != null) "Upload file only" else "Send once") } },
                    dismissButton = { TextButton(onClick = vm::dismiss) { Text("Cancel") } })
            }
        }
    }
}

@Composable
private fun Title(text: String) = Text(text, style = MaterialTheme.typography.headlineMedium,
    fontWeight = FontWeight.Medium)

@Composable
private fun Chat(vm: AuviaModel, list: LazyListState, search: Boolean, setSearch: (Boolean) -> Unit, go: (Place) -> Unit) {
    val chat = vm.chat
    val turns = chat.turns
    val scope = rememberCoroutineScope()
    val still = LocalStyle.current.reduceMotion
    val showLatest by remember(list) {
        derivedStateOf { list.canScrollBackward }
    }
    fun top() { scope.launch { list.scrollToItem(0) } }
    fun jumpToLatest() {
        scope.launch {
            if (still) list.scrollToItem(0) else list.animateScrollToItem(0)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val available = maxHeight
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (turns.isEmpty() && !vm.busy && vm.partial.isBlank()) {
                    Welcome(vm)
                } else {
                    ConversationFeed(vm, list, search, setSearch) { top() }
                    // In the reversed list item zero is newest. Keep the list
                    // anchor under the user's control when an answer is streaming.
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showLatest && !search && vm.finding.isBlank(),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp),
                        enter = fadeIn(tween(if (still) 0 else 150)),
                        exit = fadeOut(tween(if (still) 0 else 120))
                    ) {
                        FilledTonalIconButton(onClick = { jumpToLatest() }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Rounded.ArrowDownward, "Jump to latest")
                        }
                    }
                }
            }
            if (LiveCall.expanded) {
                Spacer(Modifier.height(96.dp))
            } else Column(Modifier.fillMaxWidth().heightIn(max = (available * .6f).coerceAtLeast(96.dp))
                .verticalScroll(rememberScrollState())) {
                if (!vm.busy && !vm.temporary) InterruptedReplies(vm)
                Composer(vm, go) { top() }
            }
        }
    }
}

@Composable
private fun ConversationFeed(vm: AuviaModel, list: LazyListState, search: Boolean, setSearch: (Boolean) -> Unit, top: () -> Unit) {
    val chat = vm.chat
    val turns = chat.turns
    var options by rememberSaveable(chat.id) { mutableStateOf<Int?>(null) }

    var compare by remember(chat.id) { mutableStateOf<Int?>(null) }
    if (!vm.temporary && !vm.busy) compare?.let { first ->
        if (first in turns.indices && turns.size > 1)
            CompareReplies(vm, first) { compare = null }
    }
    var note by rememberSaveable(chat.id) { mutableStateOf<Int?>(null) }
    if (!vm.temporary) note?.let { index ->
        turns.getOrNull(index)?.let { AnswerNote(vm, it) { note = null } }
    }
    options?.let { index ->
        turns.getOrNull(index)?.let { turn ->
            AuviaSheet({ options = null }) {
                SheetHeader({ options = null }) { Text("Response") }
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    SheetAction("Reuse question", Icons.Rounded.ContentCopy, vm.draft.isEmpty() && !vm.busy && !vm.importing) {
                        options = null; vm.draft = turn.question; top()
                    }
                    if (!vm.temporary) {
                        if (turns.size > 1) SheetAction("Compare responses", Icons.Rounded.CompareArrows, !vm.busy && !vm.importing) {
                            options = null
                            compare = index
                        }
                        SheetAction("Edit a copy in Notes", Icons.Rounded.EditNote, !vm.busy && !vm.importing) {
                            options = null
                            note = index
                        }
                        SheetAction("Edit in branch", Icons.Rounded.Edit, !vm.busy && !vm.importing) {
                            options = null; vm.fork(index, false); top()
                        }
                        SheetAction("Copy through this response", Icons.Rounded.ContentCopy, !vm.busy && !vm.importing) {
                            options = null
                            vm.open(chat.branch(index, edit = false))
                            top()
                        }
                        SheetAction("Regenerate", Icons.Rounded.Refresh, !vm.busy && !vm.importing) {
                            options = null; vm.fork(index, true); top()
                        }
                    }
                    Text(turn.via, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    ShareResponse(turn.answer)
                    HorizontalDivider()
                    SheetAction("Search this chat", Icons.Rounded.Search) { options = null; setSearch(true); top() }
                    ExportChat(vm)
                    SheetAction("Forget turn", Icons.Rounded.Delete, !vm.busy) { options = null; vm.forgetTurn(index) }
                    if (turn.milliseconds > 0) Text("First text " + turn.firstTextMs + " ms  ·  Total " + turn.milliseconds + " ms",
                        Modifier.padding(16.dp), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
    LazyColumn(state = list, reverseLayout = true, modifier = Modifier.fillMaxSize().testTag("conversation-feed"),
        verticalArrangement = Arrangement.spacedBy(vm.state.dock.gap.dp, Alignment.Bottom),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
        if (vm.benchmark.running) item(key = "benchmark") { Text(vm.benchmark.status) }
        else if (vm.teamBusy) item(key = "team") { Text(vm.teamStatus) }
        if (turns.isNotEmpty() && (search || vm.finding.isNotEmpty())) item(key = "search") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SearchPill(vm.finding, { vm.finding = it.take(150) }, "Search this chat", Modifier.weight(1f), autoFocus = true)
                TextButton(onClick = { setSearch(false); vm.finding = "" }) { Text("Done") }
            }
            if (vm.finding.isNotEmpty()) Text(turns.count {
                it.question.contains(vm.finding, true) || it.answer.contains(vm.finding, true)
            }.toString() + " matching turns", style = MaterialTheme.typography.labelMedium)
        }
        // A live answer and its saved version keep one list key and one media composition.
        val last = if (vm.liveAsk.isNotBlank()) turns.size else turns.lastIndex
        items(count = last + 1, key = { position -> chat.id + ":" + (last - position) }) { position ->
            val index = last - position
            val turn = turns.getOrNull(index)
            if (turn == null || turn.question.contains(vm.finding, true) || turn.answer.contains(vm.finding, true)) {
                Column(Modifier.fillMaxWidth().animateContentSize(replyMotion()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    UserLine(turn?.question ?: vm.liveAsk)
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (turn == null) vm.liveLabel else shortSource(turn.via),
                            modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (turn != null) {
                            IconButton(onClick = { vm.read(turn.answer) }) { Icon(Icons.Rounded.VolumeUp, "Read aloud") }
                            IconButton(onClick = { options = index }) { Icon(Icons.Rounded.MoreHoriz, "Response actions") }
                        }
                    }
                    AnswerWithSources(turn, if (turn == null) vm.partial else "")
                }
            }
        }
    }
}

@Composable
private fun replyMotion() = if (LocalStyle.current.reduceMotion) androidx.compose.animation.core.snap()
    else tween<IntSize>(110, easing = androidx.compose.animation.core.LinearOutSlowInEasing)

@Composable
private fun ColumnScope.UserLine(text: String) {
    Surface(Modifier.align(Alignment.End).widthIn(max = 340.dp),
        shape = RoundedCornerShape(22.dp, 22.dp, 8.dp, 22.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = .78f)) {
        SelectionContainer {
            Text(text, Modifier.padding(horizontal = 16.dp, vertical = 11.dp), style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
internal fun ReplyDots() {
    val still = LocalStyle.current.reduceMotion
    val shift = rememberInfiniteTransition(label = "reply").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "dots"
    ).value
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        repeat(3) { index ->
            val wave = if (still) .55f else kotlin.math.sin(((shift + index * .2f) * 6.2831855f).toDouble()).toFloat().coerceIn(0f, 1f)
            Box(Modifier.size(8.dp).background(
                MaterialTheme.colorScheme.primary.copy(alpha = if (still) .55f else .28f + .72f * wave),
                CircleShape))
        }
    }
}

@Composable
private fun Notes(vm: AuviaModel, list: LazyListState, openChat: () -> Unit) {
    var edit by vm.noteDraft
    var search by vm.searchQuery
    val notes = vm.state.notes
    val focus = LocalFocusManager.current
    var revealNewNote by remember { mutableStateOf(false) }
    val notesIme = WindowInsets.ime
    val notesDensity = LocalDensity.current
    LaunchedEffect(revealNewNote, notes.size) {
        if (revealNewNote && notes.isNotEmpty()) {
            // Wait for the lazy list to receive the saved row before positioning it.
            snapshotFlow { list.layoutInfo.totalItemsCount }.first { it >= 4 }
            list.scrollToItem(3) // Title, composer, search, then the newest note.
            if (notesIme.getBottom(notesDensity) > 0) {
                kotlinx.coroutines.withTimeoutOrNull(1500L) {
                    snapshotFlow { notesIme.getBottom(notesDensity) }.first { it == 0 }
                }
                list.scrollToItem(3)
            }
            revealNewNote = false
        }
    }
    var editing by remember { mutableIntStateOf(-1) }
    var before by remember { mutableStateOf("") }
    var revised by remember { mutableStateOf("") }
    var capturedNotes by remember { mutableStateOf<List<String>>(emptyList()) }
    var capturedHistory by remember { mutableStateOf<List<NoteRevisions>>(emptyList()) }
    var delete by remember { mutableIntStateOf(-1) }
    var clearHistory by remember { mutableStateOf(false) }
    var recover by remember { mutableIntStateOf(-1) }
    var clearLegacy by remember { mutableStateOf(false) }
    val canChange = vm.loaded && !vm.busy && !vm.importing
    fun capture(note: String) {
        before = note
        capturedNotes = vm.state.notes
        capturedHistory = vm.state.noteRevisions
    }
    fun unchanged(index: Int) = vm.state.notes == capturedNotes && vm.state.noteRevisions == capturedHistory && vm.state.notes.getOrNull(index) == before
    fun mutate(operation: (Workspace) -> Workspace): Boolean {
        if (!canChange) return false
        return runCatching { operation(vm.state) }.fold(
            onSuccess = { vm.update(it); true },
            onFailure = { vm.notice = "Could not update note. Try again or clear stored revision history to free space."; false }
        )
    }
    if (editing >= 0 && !clearHistory) {
        val isCurrent = unchanged(editing)
        val history = vm.state.noteHistoryRows().getOrNull(editing) ?: NoteRevisions()
        ActionSheet(onDismissRequest = { editing = -1 },
            title = { Text("Edit note") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(revised, { if (it.length <= maxOf(NOTE_CHARS, before.length)) revised = it }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Note text") }, maxLines = 7)
                    Text(if (isCurrent) "Existing copies in chats and exports stay unchanged." else "Notes have changed. Reopen the note.", style = MaterialTheme.typography.bodySmall)
                    if (history.past.isNotEmpty() || history.future.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(enabled = canChange && isCurrent && revised == before && history.past.isNotEmpty(), onClick = {
                                if (unchanged(editing) && mutate { it.undoNote(editing, before) }) { before = vm.state.notes[editing]; revised = before; capture(before) }
                            }) { Text("Undo saved edit") }
                            TextButton(enabled = canChange && isCurrent && revised == before && history.future.isNotEmpty(), onClick = {
                                if (unchanged(editing) && mutate { it.undoNote(editing, before, redo = true) }) { before = vm.state.notes[editing]; revised = before; capture(before) }
                            }) { Text("Redo saved edit") }
                        }
                        Text("Previous versions", style = MaterialTheme.typography.labelLarge)
                        history.past.forEachIndexed { index, previous ->
                            TextButton(enabled = canChange && isCurrent, onClick = { revised = previous }) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text("Revision ${index + 1}", style = MaterialTheme.typography.labelMedium)
                                    Text(previous, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        TextButton(enabled = canChange && isCurrent, onClick = { clearHistory = true }) { Text("Clear this note’s revision history") }
                    }
                    if (revised.length > NOTE_CHARS) Text("Shorten to $NOTE_CHARS characters to save changes.")
                }
            },
            confirmButton = {
                TextButton(enabled = canChange && isCurrent && validNoteText(revised.trim()) && revised.trim() != before, onClick = {
                    if (unchanged(editing) && mutate { it.editNote(editing, before, revised.trim()) }) editing = -1
                }) { Text("Save changes") }
            }, dismissButton = { TextButton(onClick = { editing = -1 }) { Text("Cancel") } })
    }
    if (clearHistory) ActionSheet(onDismissRequest = { clearHistory = false }, title = { Text("Clear revision history?") },
        text = { Text("This permanently removes previous and redo versions of this note. Its current text stays unchanged.") },
        confirmButton = { TextButton(enabled = canChange && unchanged(editing), onClick = {
            if (unchanged(editing) && mutate { it.clearNoteHistory(editing, before) }) {
                capture(before)
                clearHistory = false
            }
        }) { Text("Clear history") } }, dismissButton = { TextButton(onClick = { clearHistory = false }) { Text("Cancel") } })
    if (delete >= 0) ActionSheet(onDismissRequest = { delete = -1 }, title = { Text("Delete note?") },
        text = { Text("Delete this note and all of its saved revisions? Existing copies in chats and exported files stay unchanged.") },
        confirmButton = { TextButton(enabled = canChange && unchanged(delete), onClick = {
            if (unchanged(delete) && mutate { it.deleteNote(delete, before) }) delete = -1
        }) { Text("Delete permanently") } }, dismissButton = { TextButton(onClick = { delete = -1 }) { Text("Cancel") } })
    if (clearLegacy) ActionSheet(onDismissRequest = { clearLegacy = false }, title = { Text("Delete older unassigned versions?") },
        text = { Text("This deletes the unassigned recovery copies from an earlier app version. Current notes and their own revisions are not changed.") },
        confirmButton = { TextButton(enabled = canChange, onClick = {
            if (mutate { it.copy(notePast = emptyList()) }) clearLegacy = false
        }) { Text("Delete older versions") } }, dismissButton = { TextButton(onClick = { clearLegacy = false }) { Text("Cancel") } })
    if (recover >= 0) {
        val previous = vm.state.notePast.getOrNull(recover)
        ActionSheet(onDismissRequest = { recover = -1 }, title = { Text("Recover older version") },
            scrollBody = true, text = { Text(previous.orEmpty()) },
            confirmButton = { TextButton(enabled = canChange && previous != null && validNoteText(previous) && notes.size < NOTE_LIMIT, onClick = {
                if (previous != null && mutate { it.recoverLegacyNote(recover, previous) }) { recover = -1; search = ""; revealNewNote = true }
            }) { Text("Save as new note") } }, dismissButton = { TextButton(onClick = { recover = -1 }) { Text("Cancel") } })
    }
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(vm.state.dock.gap.dp)) {
        item { Title("Private notes") }
        item {
            Box(Modifier.enterPage("note-composer")) {
                AuviaPanel {
                    Text("Notes and their revisions stay on this device. Exports include current notes only.")
                    OutlinedTextField(edit, { edit = it.take(NOTE_CHARS) }, Modifier.fillMaxWidth(), shape = fieldShape(),
                        label = { Text("New note") }, maxLines = 6)
                    Button(enabled = canChange && validNoteText(edit.trim()) && notes.size < NOTE_LIMIT, onClick = {
                        if (mutate { it.addNote(edit.trim()) }) {
                            focus.clearFocus()
                            search = ""
                            revealNewNote = true
                            edit = ""
                        }
                    }) { Text("Save note  ·  " + notes.size + "/$NOTE_LIMIT") }
                }
            }
        }
        if (notes.isNotEmpty()) item {
            SearchPill(search, { search = it.take(160) }, "Search notes")
        }
        itemsIndexed(notes) { i, note ->
            if (note.contains(search, ignoreCase = true)) Box(Modifier.fillMaxWidth()) { AuviaPanel {
                SelectionContainer { Text(note) }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(enabled = !vm.busy && vm.draft.length + note.length < 12000, onClick = {
                        vm.draft = (vm.draft + "\n" + note).trim()
                        openChat()
                    }) { Text("Add to prompt") }
                    TextButton(enabled = canChange, onClick = {
                        capture(note)
                        revised = note
                        editing = i
                    }) { Text("Edit note") }
                    TextButton(enabled = canChange, onClick = {
                        capture(note)
                        delete = i
                    }) { Text("Delete note") }
                }
            } }
        }
        if (vm.state.notePast.isNotEmpty()) item {
            AuviaPanel {
                Text("Older recovery copies", style = MaterialTheme.typography.titleMedium)
                Text("Earlier Auvia versions did not track which note each revision came from. Recover one as a new note to avoid overwriting another note.", style = MaterialTheme.typography.bodySmall)
                vm.state.notePast.forEachIndexed { index, previous ->
                    TextButton(enabled = canChange, onClick = { recover = index }) {
                        Text(previous, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                TextButton(enabled = canChange, onClick = { clearLegacy = true }) { Text("Delete older recovery copies") }
            }
        }
    }
}

@Composable
private fun ActivityLog(vm: AuviaModel, list: LazyListState, openChat: () -> Unit) {
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(vm.state.dock.gap.dp),
        contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Box(Modifier.fillMaxWidth()) { ForecastCard(openChat) } }
        item { Box(Modifier.fillMaxWidth()) { AuviaPanel { BackgroundSkills(vm) } } }
        item {
            Box(Modifier.fillMaxWidth()) {
            AuviaPanel {
                Text(if (vm.benchmark.running) vm.benchmark.status else if (vm.teamBusy) "On-device team" else if (vm.busy) "Generating an answer" else "No active request")
                TeamResults(vm)
                Text("The latest 60 events are stored locally without prompt text.")
                if (vm.busy) Button(onClick = vm::stop) { Text("Stop request") }
                TextButton(enabled = vm.state.events.isNotEmpty() && !vm.busy,
                    onClick = { vm.update(vm.state.copy(events = emptyList())) }) { Text("Clear history") }
            }
            }
        }
        items(vm.state.events) { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun ToolScreen(vm: AuviaModel, list: LazyListState, page: Place, go: (Place) -> Unit) {
    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(vm.state.dock.gap.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
        item {
            if (page == Place.VOICE) VoiceControls(vm) else AuviaPanel {
                when (page) {
                    Place.MODELS -> ModelControls(vm, { go(Place.VOICE) }) { go(Place.CHAT) }
                    Place.PROVIDERS -> {
                        if (vm.localOnly) {
                            Text("On-device chat is active. Switch to Online to configure a provider. This sends nothing.")
                            Button(enabled = !vm.busy && !vm.keyBusy && !vm.listing, onClick = { vm.setLocal(false) }) {
                                Text("Online models")
                            }
                        } else OnlineControls(vm)
                        RemoteTools(vm)
                        Button(onClick = { go(Place.CHAT) }) { Text("Back to chat") }
                    }
                    Place.MEMORY -> PersonalContext(vm, go)
                    Place.IDENTITY -> IdentityControls(vm)
                    Place.AGENTS -> AgentStudio(vm)
                    Place.LABS -> LabsControls(vm)
                    Place.GITHUB -> GitHubControls(vm)
                    Place.CONNECTORS -> ConnectorsDirectory(vm, go)
                    Place.BENCHMARK -> BenchmarkControls(vm)
                    Place.BACKUPS -> { BackupControls(vm); LanSyncControls(vm) }
                    Place.PRIVACY -> PrivacyControls()
                    Place.DEVICE -> DevicePanel()
                    else -> error("Unexpected tool")
                }
            }
        }
    }
}

@Composable
private fun ModelControls(vm: AuviaModel, voice: () -> Unit, chat: () -> Unit) {
    SectionTabs(listOf("On device", "Online"), if (vm.localOnly) 0 else 1,
        enabled = !vm.busy && !vm.listing && !vm.keyBusy && !vm.deviceModels.installing) {
        if (vm.localOnly != (it == 0)) vm.setLocal(it == 0)
    }
    if (vm.localOnly) {
        Text("Offline · No server, sign-in or API key", color = MaterialTheme.colorScheme.primary)
        LocalCatalog(vm, chat)
    }
    if (vm.localOnly) {
        Text("Android AICore · No cloud fallback", style = MaterialTheme.typography.labelLarge)
        Text("Gemini Nano · " + vm.availability)
        if (vm.availability == "Ready" && (vm.state.autoLocalModel || vm.state.weightId.isNotEmpty())) {
            TextButton(onClick = { vm.useDevice("") }) { Text("Use Gemini Nano") }
        }
        OutlinedButton(enabled = !vm.probing && !vm.busy, onClick = { vm.checkDevice(false) }) {
            Text("Check availability")
        }
        if (vm.availability == "Download available") {
            Text("AICore may download a large model. Use Wi-Fi and check free space first.")
            Button(enabled = !vm.busy, onClick = { vm.checkDevice(true) }) { Text("Download model") }
        }
    } else {
        OnlineControls(vm)
    }
    ModelGuide(vm, voice)
    Button(onClick = chat) { Text("Back to chat") }
}
