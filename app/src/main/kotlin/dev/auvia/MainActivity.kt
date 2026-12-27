package dev.auvia

import android.os.Bundle
import kotlinx.coroutines.launch
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    private val vm: AuviaModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { WorkspaceScreen(vm) }
    }
    override fun onResume() {
        super.onResume()
        vm.foreground = true
    }
    override fun onPause() {
        vm.foreground = false
        super.onPause()
    }
    override fun onStop() {
        vm.flush()
        if (!isChangingConfigurations || vm.voice.capturing) vm.stopVoice()
        super.onStop()
    }
}

@Composable
private fun WorkspaceScreen(vm: AuviaModel) {
    val state = vm.state
    var page by rememberSaveable { mutableStateOf(Place.CHAT) }
    var fromStudio by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val panels = rememberSaveableStateHolder()
    val chatList = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var library by rememberSaveable { mutableStateOf(false) }
    fun open(next: Place, nested: Boolean = false) {
        focus.clearFocus()
        fromStudio = nested && next != Place.CHAT
        page = next
    }
    fun returnToDraft() {
        open(Place.CHAT)
        scope.launch { chatList.scrollToItem(0) }
    }
    BackHandler(page != Place.CHAT) { open(if (fromStudio) Place.STUDIO else Place.CHAT) }
    fun toModel() { open(Place.MODELS) }
    val window = LocalActivity.current?.window
    SideEffect {
        window?.let {
            if (state.secureWindow) it.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            else it.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
    AuviaTheme(state) {
        val accent = MaterialTheme.colorScheme.primary
        Surface(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.safeDrawingPadding().imePadding()) {
                val wide = maxWidth >= 680.dp
                val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                val compact = maxHeight < 410.dp || maxWidth < 360.dp ||
                    LocalDensity.current.fontScale * state.appearance.typePercent > 125f
                if (page == Place.CHAT && vm.chat.turns.isEmpty() && !vm.busy) {
                    Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(
                        0f to Color.Transparent,
                        .56f to Color.Transparent,
                        .94f to accent.copy(alpha = .105f),
                        1f to MaterialTheme.colorScheme.secondary.copy(alpha = .075f)
                    )))
                }
                Row(Modifier.fillMaxSize()) {
                    if (wide && vm.loaded) Box(Modifier.align(Alignment.CenterVertically)) {
                        FloatingDock(true, page, state.dock) { open(it) }
                    }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Column(Modifier.weight(1f).widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = state.dock.margin.dp)) {
                            Row(Modifier.fillMaxWidth().padding(vertical = if (compact) 0.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (page != Place.CHAT) IconButton(onClick = { open(if (fromStudio) Place.STUDIO else Place.CHAT) }) {
                                    Icon(Icons.Rounded.ArrowBack, "Back")
                                } else IconButton(onClick = { library = true }, enabled = vm.loaded && !vm.busy && !vm.importing) {
                                    Icon(Icons.Rounded.Menu, "Conversations")
                                }
                                if (page == Place.CHAT) ChatModelMenu(vm, { toModel() }, Modifier.weight(1f))
                                else Text(if (page == Place.STUDIO) "Settings" else page.title,
                                    Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.SemiBold)
                                if (vm.busy) IconButton(onClick = vm::stop) { Icon(Icons.Rounded.Stop, "Stop request") }
                                if (page == Place.CHAT && !compact && !vm.busy && !vm.temporary) {
                                    IconButton(enabled = vm.loaded && !vm.importing, onClick = { vm.open(); returnToDraft() }) {
                                        Icon(Icons.Rounded.Edit, "Start new chat")
                                    }
                                }
                                if (page != Place.STUDIO) IconButton(enabled = vm.loaded, onClick = { open(Place.STUDIO) }) {
                                    Icon(Icons.Rounded.Settings, "All tools and settings")
                                }
                                if (page == Place.CHAT || page == Place.STUDIO) ProfileMenu(vm) { open(it) }
                            }
                            Column(Modifier.heightIn(max = this@BoxWithConstraints.maxHeight * .24f)
                                .verticalScroll(rememberScrollState())) {
                                if (vm.storage.isNotEmpty() && vm.storage != "Saving locally…") {
                                    Text(vm.storage, color = MaterialTheme.colorScheme.secondary)
                                    if (vm.loaded) TextButton(onClick = { vm.update(state) }) { Text("Retry save") }
                                }
                                if (vm.notice.isNotBlank()) {
                                    TextButton(onClick = { vm.notice = "" }) { Text(vm.notice + "   Dismiss") }
                                }
                                VoiceStatus(vm)
                            }
                            if (vm.loaded) panels.SaveableStateProvider(page.name) {
                                val list = rememberLazyListState()
                                when (page) {
                                    Place.CHAT -> Chat(vm, chatList, { open(it) }) { library = true }
                                    Place.PROJECTS -> ProjectHub(vm) { returnToDraft() }
                                    Place.TOOLS -> Workbenches(vm) { returnToDraft() }
                                    Place.CENTER -> CommandCenter(vm, list) { open(it) }
                                    Place.NOTES -> Notes(vm, list) { returnToDraft() }
                                    Place.ACTIVITY -> ActivityLog(vm, list)
                                    Place.STUDIO -> StudioHome(vm, list) { open(it, true) }
                                    Place.LAYOUT -> NavigationEditor(vm, list)
                                    else -> ToolScreen(vm, list, page) { open(it) }
                                }
                            }
                        }
                        if (!wide && !keyboard && vm.loaded) FloatingDock(false, page, state.dock) { open(it) }
                    }
                }
            }
            if (library) ConversationLibrary(vm, close = { library = false }, go = { library = false; open(it) }) {
                library = false
                returnToDraft()
            }
            vm.pending?.let { request ->
                AlertDialog(onDismissRequest = vm::dismiss, title = { Text("Review this request") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Text(request.origin + request.route.chatPath, color = accent)
                            Text("Model · " + request.model)
                            if (request.route == Route.WEBUI) {
                                Text("Uses the session API key for this Open WebUI server.")
                                vm.attachment?.let { file ->
                                    Text("Upload entire file · " + file.label, color = accent)
                                    Text(file.host + "/api/v1/files/")
                                    Text("All bytes including hidden data will be sent to the server for indexing. It may forward data and retain copies even on failure. Remove uploads in Open WebUI. The model can receive excerpts. Charges may apply.")
                                }
                            }
                            if (request.route == Route.ROUTER) {
                                val offer = vm.offers.find { it.id == request.model }
                                Text(offer?.rates.orEmpty(), color = accent)
                                Text("Uses your saved OpenRouter key. The prompt goes to OpenRouter and its selected provider. Listed rates cap routing for text, up to 2,048 output tokens. Additional fees and provider retention may apply. Check your key’s spending limit.")
                            }
                            Text("The server receives the exact text below, including any selected history and assistant instructions. Its cost, retention and onward processing are unknown. Only use a trusted server.")
                            HorizontalDivider(Modifier.padding(vertical = 12.dp))
                            Text(request.prompt)
                        }
                    }, confirmButton = { Button(onClick = vm::confirm) { Text(if (request.attachmentId != null) "Upload and send once" else if (request.route == Route.ROUTER && vm.offers.find { it.id == request.model }?.free != true) "Approve paid request" else "Send once") } },
                    dismissButton = { TextButton(onClick = vm::dismiss) { Text("Cancel") } })
            }
        }
    }
}
