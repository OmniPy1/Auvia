package dev.auvia

import kotlinx.coroutines.flow.first

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlin.math.roundToInt
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import java.io.InputStream
import java.io.InputStreamReader

internal fun readTextSelection(stream: InputStream): String {
    val reader = InputStreamReader(stream, Charsets.UTF_8.newDecoder())
    val buffer = CharArray(12001)
    var length = 0
    while (length < buffer.size) {
        val n = reader.read(buffer, length, buffer.size - length)
        if (n < 0) break
        length += n
    }
    require(length in 1..12000)
    return String(buffer, 0, length).trim().also { require(it.isNotBlank() && '\u0000' !in it) }
}

// The IME owns the default expansion, even if Android retains text focus.
// An explicitly enlarged editor can still be opened without a soft keyboard.
internal fun composerExpanded(imeVisible: Boolean, explicitlyExpanded: Boolean): Boolean =
    imeVisible || explicitlyExpanded

internal fun composerImeFraction(current: Int, source: Int, target: Int, visible: Boolean): Float {
    val full = maxOf(source, target)
    if (full <= 0) return if (visible) 1f else 0f
    if (source > 0 && target > 0) return 1f
    return (current.toFloat() / full).coerceIn(0f, 1f)
}

// Measure the same editor throughout the system keyboard transition.
@Composable
internal fun ComposerLayout(progressAtMeasure: () -> Float, content: @Composable () -> Unit) {
    Layout(content = content, modifier = Modifier.fillMaxWidth()) { children, bounds ->
        val loose = bounds.copy(minWidth = 0, minHeight = 0)
        val leading = children[0].measure(loose)
        val trailing = children[2].measure(loose.copy(maxWidth = bounds.maxWidth - leading.width))
        val gap = bounds.maxWidth - leading.width - trailing.width
        // Keep the same editor and cursor. Move the text clear of the buttons
        // before crossing their horizontal space, reversing that path on close.
        val motion = progressAtMeasure()
        val progress = if (gap < 98.dp.toPx() * fontScale) 1f else motion.coerceIn(0f, 1f)
        val vertical = (progress / .55f).coerceAtMost(1f)
        val horizontal = ((progress - .55f) / .45f).coerceIn(0f, 1f)
        val inset = (5.dp.toPx() * horizontal).roundToInt()
        val left = (leading.width * (1f - horizontal)).roundToInt() + inset
        val right = (trailing.width * (1f - horizontal)).roundToInt() + inset
        val textWidth = (bounds.maxWidth - left - right).coerceAtLeast(0)
        val field = children[1].measure(loose.copy(minWidth = textWidth, maxWidth = textWidth))
        val buttons = maxOf(leading.height, trailing.height)
        val compact = maxOf(field.height, buttons)
        val h = compact + ((field.height + buttons - compact) * vertical).roundToInt()
        layout(bounds.maxWidth, h) {
            val y = h - buttons
            leading.placeRelative(0, y + (buttons - leading.height) / 2)
            trailing.placeRelative(bounds.maxWidth - trailing.width, y + (buttons - trailing.height) / 2)
            field.placeRelative(left, ((compact - field.height) * (1f - vertical) / 2).roundToInt())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun Composer(vm: AuviaModel, go: (Place) -> Unit, sent: () -> Unit) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !vm.busy && !vm.importing) {
            val threadId = vm.chat.id
            vm.importing = true
            vm.viewModelScope.launch {
                try {
                    val text = withContext(Dispatchers.IO) {
                        require(uri.scheme == "content")
                        requireNotNull(resolver.openInputStream(uri)).use(::readTextSelection)
                    }
                    val next = listOf(vm.draft, text).filter(String::isNotBlank).joinToString("\n\n")
                    require(threadId == vm.chat.id && next.length <= 12000 && !vm.busy)
                    vm.draft = next
                    vm.notice = "Text inserted. Check the contents before sending."
                } catch (_: Exception) {
                    vm.notice = "Couldn’t insert this file. Choose UTF-8 text that fits in 12,000 characters with your draft."
                } finally { vm.importing = false }
            }
        }
    }
    val scans = scanActions(vm)
    AndroidShareReview(vm, scans)
    val anyFile = anyFilePicker(vm)
    val mediaFile = anyFilePicker(vm, mediaOnly = true)
    val choosePdf = pdfPicker(vm)
    val upload = webFilePicker(vm)
    LaunchedEffect(vm.captureRequest) {
        val request = vm.captureRequest
        if (request.isBlank()) return@LaunchedEffect
        vm.captureRequest = ""
        when (request) {
            "camera" -> scans.camera()
            "photos" -> scans.photos()
            "files" -> anyFile()
        }
    }
    var expanded by rememberSaveable(vm.chat.id) { mutableStateOf(false) }
    // An old disclosure must not reappear in a new draft or conversation.
    var details by rememberSaveable(vm.chat.id, vm.draft.isNotBlank()) { mutableStateOf(false) }
    val window = if (vm.draft.isBlank()) null else vm.window()
    val canEdit = !vm.busy && !vm.importing && !vm.pictureBusy
    var showHighlights by remember { mutableStateOf(false) }
    var phoneActions by remember(vm.chat.id, vm.draft, vm.foreground, canEdit) { mutableStateOf(false) }
    var showPicture by remember { mutableStateOf(false) }
    var menu by remember(vm.chat.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val dock = vm.state.dock
    val ms = LocalStyle.current.transitionMs
    var typing by remember { mutableStateOf(false) }
    // Read the visibility flag, not animated inset pixels, so the editor changes
    // structure once per keyboard transition. Focus can outlive IME dismissal.
    val ime = WindowInsets.ime
    val source = WindowInsets.imeAnimationSource
    val target = WindowInsets.imeAnimationTarget
    val density = androidx.compose.ui.platform.LocalDensity.current
    val imeVisible = WindowInsets.isImeVisible
    var wasEditingWithIme by remember(vm.chat.id) { mutableStateOf(false) }
    LaunchedEffect(vm.chat.id, imeVisible, typing, expanded) {
        if (imeVisible) {
            if (typing || expanded) wasEditingWithIme = true
        } else if (wasEditingWithIme) {
            snapshotFlow { ime.getBottom(density) }.first { it == 0 }
            wasEditingWithIme = false
            expanded = false
            if (typing) focus.clearFocus()
        }
    }
    val visibleDraft = if (vm.busy && vm.liveAsk == vm.draft) "" else vm.draft
    val expandedLayout = composerExpanded(imeVisible && typing, expanded)
    val manual = androidx.compose.animation.core.animateFloatAsState(
        if (expanded && !imeVisible) 1f else 0f, tween(ms * 3 / 4, easing = motionSettle),
        label = "Manual composer expansion")
    val progressAtMeasure: () -> Float = {
        val start = source.getBottom(density)
        val end = target.getBottom(density)
        val keyboard = if (typing || wasEditingWithIme || expandedLayout)
            composerImeFraction(ime.getBottom(density), start, end, imeVisible) else 0f
        maxOf(keyboard, manual.value)
    }
    val showModelLabel by remember(progressAtMeasure) {
        derivedStateOf { progressAtMeasure() >= 1f }
    }
    val followup = if (vm.attachment == null && visibleDraft.isNotBlank())
        followupWeather(visibleDraft, vm.chat.turns.lastOrNull()) else null
    val route = if (vm.attachment == null && visibleDraft.isNotBlank() && visibleDraft.length <= 512) {
        if (vm.useHistory && followup != null) {
            previewPath(
                if (validCity(followup.city)) "weather in ${followup.city}"
                else "What's the weather?", vm.localOnly, vm.state.provider, nativeSearch = vm.nativeSearchReady)
        } else previewPath(visibleDraft, vm.localOnly, vm.state.provider, nativeSearch = vm.nativeSearchReady)
    } else null
    val onlineTool = when (route?.path) {
        null, TurnPath.MODEL, TurnPath.CLOCK, TurnPath.PHONE, TurnPath.REMINDER, TurnPath.MEMORY -> false
        else -> true
    }
    val onlineDestination = onlineTool || (!vm.localOnly && (route == null || route.path == TurnPath.MODEL))
    val reviewFirst = onlineDestination || route?.path in setOf(TurnPath.PHONE, TurnPath.REMINDER, TurnPath.MEMORY)
    val radius = 30.dp
    Surface(Modifier.fillMaxWidth(),
        color = colors.surfaceContainer,
        shape = if (dock.fieldRadius < 0) RoundedCornerShape(radius) else fieldShape(),
        border = BorderStroke(if (typing) 2.dp else 1.dp, when {
            typing -> colors.primary
            LocalStyle.current.highContrast -> colors.outline
            else -> colors.outlineVariant
        })) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 5.dp, vertical = 6.dp)) {
            ComposerLayout(progressAtMeasure) {
                Box(Modifier.size(48.dp).softTap(enabled = canEdit, role = Role.Button) { focus.clearFocus(); menu = true },
                    contentAlignment = Alignment.Center) {
                    Box(Modifier.size(40.dp).background(colors.onSurface.copy(alpha = .075f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        val rotation = androidx.compose.animation.core.animateFloatAsState(
                            if (menu) 45f else 0f, tween(ms, easing = motionImmediate), label = "Add menu")
                        Icon(Icons.Rounded.Add, "Add or use a tool",
                            Modifier.graphicsLayer { rotationZ = rotation.value },
                            tint = colors.onSurface.copy(alpha = if (canEdit) .9f else .4f))
                    }
                }
                Box(propagateMinConstraints = true) {
                    BasicTextField(value = visibleDraft, onValueChange = { if (it.length <= 12000) vm.draft = it },
                        modifier = Modifier.padding(horizontal = 6.dp).heightIn(min = 48.dp)
                            .onFocusChanged { typing = it.isFocused }.semantics { contentDescription = "Message Auvia" },
                        readOnly = !canEdit, minLines = if (expanded) 4 else 1,
                        maxLines = if (expanded) 12 else if (expandedLayout) 4 else 1,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary), decorationBox = { inner ->
                            Box(Modifier.padding(vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
                                if (visibleDraft.isEmpty()) Text("Ask Auvia", color = colors.onSurface.copy(alpha = .66f),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                inner()
                            }
                        })
                }
                BoxWithConstraints {
                    // Reserve three touch targets before offering space to the model name.
                    val actions = if (vm.busy || vm.draft.isNotBlank()) 3 else 2
                    val minimum = (48 * actions + 2 * (actions - 1)).dp
                    val scroll = if (maxWidth < minimum)
                        Modifier.horizontalScroll(rememberScrollState(), reverseScrolling = true) else Modifier
                    val labelFits = showModelLabel && maxWidth >= minimum + 104.dp
                    Row(scroll, verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        ChatModelMenu(vm, { focus.clearFocus(); go(Place.MODELS) }, Modifier, showLabel = labelFits)
                        TalkButton(vm, sent) { focus.clearFocus(); go(Place.MODELS) }
                        if (vm.busy) IconButton(onClick = vm::stop) {
                            Icon(Icons.Rounded.Stop, "Stop generating")
                        } else if (vm.draft.isNotBlank()) {
                            FilledIconButton(onClick = { focus.clearFocus(); sent(); vm.prepare() },
                                enabled = canEdit && !vm.listing) {
                                Icon(Icons.Rounded.ArrowUpward,
                                    if (reviewFirst) "Review request" else "Send on device")
                            }
                        }
                    }
                }
            }
            // Keep approval/disclosure and attachment actions reachable even
            // when the input itself folds back into its compact row.
            if (expandedLayout || visibleDraft.isNotBlank() || vm.attachment != null)
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                vm.attachment?.let { file ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(file.label, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = { vm.dismiss(); vm.attachment = null; vm.notice = "" }) { Text("Detach") }
                    }
                }
                if (expanded) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { go(Place.MODELS) }, enabled = canEdit) {
                            Text(if (vm.localOnly) "On device" else "Review first", style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { expanded = !expanded }) {
                            Icon(if (expanded) Icons.Rounded.UnfoldLess else Icons.Rounded.UnfoldMore,
                                if (expanded) "Collapse composer" else "Expand composer")
                        }
                    }
                }
                if (visibleDraft.isNotBlank()) {
                    val title = if (route == null || route.path == TurnPath.MODEL) {
                        if (vm.localOnly) vm.localName else vm.state.provider.label
                    } else route.title
                    Row(Modifier.fillMaxWidth().testTag("composer-request-details")
                        .semantics { stateDescription = if (details) "Expanded" else "Collapsed" }
                        .softTap { details = !details }.heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(if (onlineDestination) Icons.Rounded.CloudQueue else Icons.Rounded.Lock,
                            null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                        Text(title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        Text(if (details) "Hide details" else "Request details",
                            style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                        Icon(if (details) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                    }
                    if (window != null && (route == null || route.path == TurnPath.MODEL)) {
                        val limit = vm.currentBudget().characters
                        val used = window.prompt.length
                        val fraction = (used.toFloat() / limit).coerceIn(0f, 1f)
                        val warning = window.omitted > 0 || fraction >= .9f
                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth(),
                            color = if (warning) colors.error else colors.primary)
                        Text("Prompt budget · " + (limit - used) + " characters left" +
                            if (window.omitted > 0) " · " + window.omitted + " earlier exchanges excluded" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (warning) colors.error else colors.onSurfaceVariant)
                    }
                    if (details) {
                        HorizontalDivider(color = colors.outlineVariant.copy(alpha = .4f))
                        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (route != null) {
                                val hint = if (route.path == TurnPath.MODEL && vm.localOnly && vm.state.autoLocalModel)
                                    vm.autoLocalChoice(vm.draft)?.let { it.name + " · " + it.reason + " · on device" }
                                        ?: "Auto · no ready local model. Check Models."
                                else if (route.path == TurnPath.MODEL)
                                    routeAdvice(vm.localOnly, vm.state.freeOnly, looksPrivate(vm.draft), vm.localStatus == "Ready")
                                else route.detail
                                Text(hint, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            } else Text(routeAdvice(vm.localOnly, vm.state.freeOnly, looksPrivate(vm.draft), vm.localStatus == "Ready"),
                                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            if (window != null && (route == null || route.path == TurnPath.MODEL)) {
                                Text("${window.prompt.length} of ${vm.currentBudget().characters} prompt characters · up to ${vm.currentBudget().exchanges} prior exchanges",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            // Memory and history are relevant to model inference, not one-off tools.
                            if (route == null || route.path == TurnPath.MODEL) {
                                if (vm.localOnly && !vm.temporary && vm.state.useSummary) {
                                    Row(Modifier.fillMaxWidth().softTap { go(Place.MEMORY) }.heightIn(min = 48.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Text("Personal memory on", Modifier.weight(1f),
                                            style = MaterialTheme.typography.labelMedium)
                                        Icon(Icons.Rounded.ChevronRight, null, Modifier.size(18.dp).mirrorInRtl())
                                    }
                                }
                            }
                            if (vm.chat.turns.isNotEmpty() && (route == null || route.path == TurnPath.MODEL || followup != null)) {
                                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .toggleable(vm.useHistory, enabled = canEdit, role = Role.Checkbox,
                                        onValueChange = { vm.useHistory = it }),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                                        Checkbox(vm.useHistory, onCheckedChange = null, enabled = canEdit)
                                    }
                                    Text(if (followup != null) "Use previous weather context" else
                                        "Include recent context" + if (window == null) "" else
                                            " · " + window.count + " included, " + window.omitted + " omitted",
                                        style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                if (vm.draft.isNotBlank() && window == null && (route == null || route.path == TurnPath.MODEL))
                    Text("Shorten your draft or assistant style to fit.",
                        Modifier.padding(4.dp), style = MaterialTheme.typography.bodySmall,
                        color = colors.error)
            }
            if (vm.importing) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    if (menu) AuviaSheet({ menu = false }) {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        SheetHeader({ menu = false }, "Close attachments") { Text("Add to chat") }
        SectionTabs(listOf("Files", "Tools"), tab) { tab = it }
        key(tab) {
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())
                .testTag("attachment-actions").enterPage(tab)) {
                if (tab == 0) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Photos" to Icons.Rounded.PhotoLibrary, "Camera" to Icons.Rounded.PhotoCamera,
                            "Text file" to Icons.Rounded.Description).forEachIndexed { i, (title, icon) ->
                            Column(Modifier.weight(1f).heightIn(min = 64.dp).softTap {
                                    menu = false
                                    when (i) {
                                        0 -> scans.photos()
                                        1 -> scans.camera()
                                        else -> runCatching { picker.launch(arrayOf("text/plain","text/markdown","text/csv")) }
                                            .onFailure { vm.notice = "No document picker available." }
                                    }
                                }.padding(horizontal = 4.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)) {
                                Icon(icon, null, tint = colors.primary)
                                Text(title, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = colors.outlineVariant.copy(alpha = .4f))
                    if (android.os.Build.VERSION.SDK_INT >= 34 && !vm.temporary && vm.attachment == null &&
                        !vm.voice.sessionVisible && !vm.voice.running) {
                        SheetAction("Auvia Live", Icons.Rounded.PlayArrow, canEdit) {
                            menu = false
                            vm.livePanel = true
                        }
                    }
                    SheetAction("Screenshot", Icons.Rounded.PhotoLibrary) { menu = false; scans.screenshots() }
                    SheetAction("Any file", Icons.Rounded.AttachFile) { menu = false; anyFile() }
                    SheetAction("Audio or video", Icons.Rounded.PlayArrow) { menu = false; mediaFile() }
                    SheetAction("Scan PDF page", Icons.Rounded.PictureAsPdf) { menu = false; choosePdf() }
                    if (vm.canAttach) SheetAction("Upload whole file", Icons.Rounded.CloudUpload) { menu = false; upload() }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.outlineVariant.copy(alpha = .4f))
                    Text("Review locally. Uploads need approval. ML Kit may send OCR diagnostics to Google.",
                        Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant)
                } else {
                    if (!vm.temporary && vm.attachment == null && (vm.chat.turns.isNotEmpty() || vm.draft.isNotBlank())) {
                        SheetAction("Save chat snapshot", Icons.Rounded.Bookmark, canEdit && !vm.voice.running) {
                            menu = false
                            vm.open(vm.chat.snapshotCopy())
                        }
                    }
                    SheetAction("Skills", Icons.Rounded.AutoAwesome) { menu = false; go(Place.LABS) }
                    SheetAction("Connectors", Icons.Rounded.Extension) { menu = false; go(Place.CONNECTORS) }
                    SheetAction("Insert a note", Icons.Rounded.Description) { menu = false; go(Place.NOTES) }
                    SheetAction("Create an image", Icons.Rounded.Palette) { menu = false; showPicture = true }
                    SheetAction("Phone actions", Icons.Rounded.OpenInNew, !vm.voice.running) {
                        menu = false
                        phoneActions = true
                    }
                    SheetAction(if (expanded) "Collapse composer" else "Expand composer", Icons.Rounded.UnfoldMore) {
                        menu = false
                        expanded = !expanded
                    }
                    if (!vm.temporary && vm.draft.isNotBlank()) {
                        SheetAction("Find key sentences offline", Icons.Rounded.Search) { menu = false; showHighlights = true }
                    }
                    listOf(Place.TOOLS, Place.MODELS, Place.AGENTS, Place.WORKFLOWS, Place.ACTIVITY).forEach { place ->
                        ToolLine(place) { menu = false; go(place) }
                    }
                }
            }
        }
    }
    val commanded = vm.pendingPhone
    if (phoneActions || commanded != null) PhoneActions(vm, commanded) {
        phoneActions = false
        vm.clearPhone()
    }
    if (showPicture || vm.requestPicture) PictureSheet(vm) { showPicture = false; vm.requestPicture = false; vm.pictureSeed = "" }
    if (showHighlights && vm.draft.isNotBlank() && !vm.temporary) AuviaSheet({ showHighlights = false }) {
        SheetHeader({ showHighlights = false }) { Text("Key sentences") }
        Column(Modifier.verticalScroll(rememberScrollState())) {
            var filter by remember { mutableStateOf("") }
            Text("Ranked by word frequency on this device.")
            OutlinedTextField(filter, { filter = it.take(100) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Focus on a topic") })
            val passages = remember(vm.draft, filter) { highlights(vm.draft, filter) }
            if (passages.isEmpty()) Text("No matching sentences.")
            passages.forEach { item ->
                androidx.compose.foundation.text.selection.SelectionContainer { Text("[" + item.position + "]  " + item.text) }
            }
            val summary = passages.joinToString("\n") { it.text }
            Button(enabled = summary.length in 1..4000 && vm.state.notes.size < 50, onClick = {
                vm.update(vm.state.addNote(summary))
                vm.notice = "Saved highlights to Notes."
                showHighlights = false
            }) { Text("Save highlights") }
        }
    }
}

@Composable
internal fun SheetAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector,
                         enabled: Boolean = true, action: () -> Unit) {
    Row(Modifier.fillMaxWidth().softTap(enabled = enabled, role = Role.Button, onClick = action)
        .heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        val color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .38f)
        Icon(icon, null, tint = color)
        Text(label, color = color, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun ConversationLibrary(vm: AuviaModel, close: () -> Unit, go: (Place) -> Unit,
                                 searchOnOpen: Boolean = false, selected: () -> Unit) {
    var deleting by remember { mutableStateOf<Conversation?>(null) }
    var editing by remember { mutableStateOf<Conversation?>(null) }
    val chats = vm.state.chats.filter { it.matches(vm.searchChats.trim()) }.sortedByDescending { it.pinned }
    val ms = LocalStyle.current.transitionMs
    val colors = MaterialTheme.colorScheme
    var slide by remember { mutableFloatStateOf(if (ms == 0) 1f else 0f) }
    var motion by remember { mutableStateOf<Job?>(null) }
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun settle(end: Float, finished: () -> Unit = {}) {
        motion?.cancel()
        if (ms == 0 || slide == end) {
            slide = end
            finished()
        } else motion = scope.launch {
            animate(slide, end, animationSpec = tween(if (end == 0f) ms else ms * 3 / 2, easing = motionSettle)) { value, _ ->
                slide = value
            }
            finished()
        }
    }
    fun dismiss(action: () -> Unit = close) {
        if (closing) return
        closing = true
        settle(0f, action)
    }
    LaunchedEffect(Unit) { settle(1f) }
    Dialog(onDismissRequest = { dismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false,
        decorFitsSystemWindows = false)) {
        val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else -1f
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null, onClickLabel = "Dismiss drawer") { dismiss() })
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 10.dp)) {
            val width = (maxWidth * .94f).coerceAtMost(420.dp).coerceAtMost(maxWidth)
            val widthPx = with(androidx.compose.ui.platform.LocalDensity.current) { width.toPx().coerceAtLeast(1f) }
            Surface(Modifier.fillMaxHeight().width(width)
                .graphicsLayer { translationX = (slide - 1f) * size.width * direction }
                .draggable(orientation = Orientation.Horizontal, enabled = !closing,
                    state = rememberDraggableState { dx -> slide = (slide + direction * dx / widthPx).coerceIn(0f, 1f) },
                    onDragStarted = { motion?.cancel() },
                    onDragStopped = { speed ->
                        if (!closing) {
                            val velocity = speed * direction / widthPx
                            if (velocity < -1.5f || (velocity < 1.5f && slide < .68f)) dismiss() else settle(1f)
                        }
                    }),
                color = colors.surfaceContainer,
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = .72f)),
                shape = RoundedCornerShape(28.dp)) {
                Column(Modifier.imePadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    var search by rememberSaveable { mutableStateOf(searchOnOpen || vm.searchChats.isNotEmpty()) }
                    var pinnedOnly by rememberSaveable { mutableStateOf(false) }
                    var showAll by rememberSaveable { mutableStateOf(false) }
                    val muted = colors.onSurface.copy(alpha = if (LocalStyle.current.highContrast) 1f else .68f)
                    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Auvia", Modifier.weight(1f).padding(start = 8.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium,
                            fontFamily = FontFamily.Serif, fontWeight = FontWeight.Medium)
                        IconButton(onClick = { search = !search; if (!search) vm.searchChats = "" }) {
                            Icon(Icons.Rounded.Search, "Search conversations", tint = muted)
                        }
                        IconButton(onClick = { dismiss() }) { Icon(Icons.Rounded.Close, "Close library", tint = muted) }
                    }
                    if (search) {
                        SearchPill(vm.searchChats, { vm.searchChats = it.take(160) },
                            "Search chats and folders", autoFocus = true)
                    }
                    LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                        item {
                            Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(when {
                                    pinnedOnly -> "Pinned chats"
                                    search -> "Results"
                                    showAll -> "All chats"
                                    else -> "Recents"
                                }, Modifier.weight(1f).semantics { heading() }, color = muted, style = MaterialTheme.typography.bodyMedium)
                                IconButton(onClick = { pinnedOnly = !pinnedOnly }) {
                                    Icon(if (pinnedOnly) Icons.Rounded.PushPin else Icons.Rounded.FilterList,
                                        if (pinnedOnly) "Show all chats" else "Show pinned only", tint = muted)
                                }
                            }
                        }
                        val matches = chats.filter { !pinnedOnly || it.pinned }
                        val detailed = showAll || pinnedOnly || search
                        val shown = if (detailed) matches else matches.take(8)
                        if (shown.isEmpty()) item { Text(if (search) "No matching chats." else "No conversations here yet.",
                            Modifier.padding(8.dp), color = muted) }
                        items(shown, key = { it.id }) { c ->
                            var more by remember { mutableStateOf(false) }
                            Row(Modifier.fillMaxWidth().semantics { this.selected = c.id == vm.chat.id }
                                .softTap { dismiss { vm.open(c); selected() } }
                                .heightIn(min = 48.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(c.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (detailed) {
                                        val details = listOfNotNull(if (c.pinned) "Pinned" else null, c.folder.ifBlank { null },
                                            if (c.draft.isNotBlank()) "Draft" else null).joinToString(" · ")
                                        if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodySmall, color = muted)
                                    }
                                }
                                if (detailed) Box {
                                    IconButton(onClick = { more = true }) { Icon(Icons.Rounded.MoreHoriz, "Manage " + c.label) }
                                    DropdownMenu(more, { more = false }) {
                                        DropdownMenuItem(text = { Text(if (c.pinned) "Unpin" else "Pin") }, onClick = {
                                            more = false
                                            vm.update(vm.state.copy(chats = vm.state.chats.map { if (it.id == c.id) it.copy(pinned = !it.pinned) else it }))
                                        })
                                        DropdownMenuItem(text = { Text("Organize") }, onClick = { more = false; editing = c })
                                        DropdownMenuItem(text = { Text("Delete") }, onClick = { more = false; deleting = c })
                                    }
                                }
                            }
                        }
                        if (!search && !pinnedOnly && matches.isNotEmpty()) item {
                            Row(Modifier.fillMaxWidth().softTap { showAll = !showAll }.heightIn(min = 48.dp)
                                .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(if (showAll) "Show less" else "View all", Modifier.weight(1f),
                                    color = muted, style = MaterialTheme.typography.bodyMedium)
                                Icon(if (showAll) Icons.Rounded.ExpandLess else Icons.Rounded.ChevronRight, null, Modifier.mirrorInRtl(), tint = muted)
                            }
                        }
                        if (!search) item {
                            Text("More", Modifier.padding(start = 8.dp, top = 28.dp, bottom = 10.dp).semantics { heading() },
                                color = muted, style = MaterialTheme.typography.bodyMedium)
                            listOf(Place.GITHUB, Place.PROJECTS, Place.TOOLS, Place.AGENTS, Place.MODELS, Place.NOTES).forEach { place ->
                                Row(Modifier.fillMaxWidth().softTap { dismiss { go(place) } }.heightIn(min = 50.dp).padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                    Icon(place.mark.vector, null)
                                    Text(if (place == Place.GITHUB) "GitHub connection" else place.title)
                                }
                            }
                            Row(Modifier.fillMaxWidth().softTap { dismiss { vm.open(privateChat = true); selected() } }
                                .heightIn(min = 50.dp).padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                Icon(Icons.Rounded.Timer, null)
                                Text("Temporary chat")
                            }
                        }
                    }
                    if (vm.temporary) Text("Opening a different chat discards temporary messages.", style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(48.dp).softTap { dismiss { go(Place.STUDIO) } }
                            .background(colors.onSurface.copy(alpha = .14f), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Settings, "Settings")
                        }
                        Box(Modifier.size(48.dp).softTap { dismiss { vm.open(); selected() } }
                            .background(colors.onSurface, CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Edit, "New chat", tint = colors.surface)
                        }
                    }
                }
            }
        }
        }
    }
    deleting?.let { c ->
        ActionSheet(scrollBody = true, onDismissRequest = { deleting = null }, title = { Text("Delete this chat?") },
            text = { Text("Removes this conversation and draft from this device. Other branches, exported copies and remote data are unaffected.") },
            confirmButton = { TextButton(onClick = { vm.remove(c); deleting = null }) { Text("Delete chat") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Keep") } })
    }
    editing?.let { c ->
        ActionSheet(onDismissRequest = { editing = null }, title = { Text("Organize conversation") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(c.title, { editing = c.copy(title = it.take(90)) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Title") })
                    OutlinedTextField(c.folder, { editing = c.copy(folder = it.take(50)) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Folder") })
                }
            }, confirmButton = {
                TextButton(onClick = {
                    vm.update(vm.state.copy(chats = vm.state.chats.map { if (it.id == c.id) c else it }))
                    editing = null
                }) { Text("Save") }
            })
    }
}

@Composable
internal fun IdentityControls(vm: AuviaModel) {
    var name by vm.profileName
    var greeting by vm.profileGreeting
    var style by vm.profileStyle
    Text("Assistant identity", style = MaterialTheme.typography.titleLarge)
    Text("Active · " + (vm.state.persona?.name ?: "Auvia"))
    Text("Only the response style joins your prompt. A profile grants no access.")
    TextButton(enabled = !vm.busy, onClick = { vm.update(vm.state.copy(chosen = "")) }) { Text("Use Auvia") }
    vm.state.personas.forEach { person ->
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(enabled = !vm.busy, onClick = { vm.update(vm.state.copy(chosen = person.name)) }) { Text(person.name) }
            TextButton(onClick = { name = person.name; greeting = person.greeting; style = person.style }) { Text("Edit") }
            TextButton(enabled = !vm.busy, onClick = {
                vm.update(vm.state.copy(personas = vm.state.personas - person,
                    chosen = if (vm.state.chosen == person.name) "" else vm.state.chosen))
            }) { Text("Remove") }
        }
    }
    OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Assistant name") })
    OutlinedTextField(greeting, { greeting = it.take(110) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Greeting") })
    OutlinedTextField(style, { style = it.take(700) }, Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Response style") }, maxLines = 5)
    val exists = vm.state.personas.any { it.name == name.trim() }
    Button(enabled = name.isNotBlank() && !vm.busy && (exists || vm.state.personas.size < 12),
        onClick = {
            vm.savePersona(Persona(name.trim(), greeting.trim(), style.trim()))
            name = ""; greeting = ""; style = ""
        }) { Text(if (exists) "Update and select" else "Save and select") }
}

@Composable
internal fun ShareResponse(text: String) {
    val context = LocalContext.current
    SheetAction("Share", Icons.Rounded.Share) {
        val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(intent, "Share response"))
    }
}

@Composable
internal fun ExportChat(vm: AuviaModel) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val writer = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri: Uri? ->
        val text = vm.exportBuffer
        vm.exportBuffer = null
        if (uri != null && text != null) vm.viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    require(uri.scheme == "content")
                    requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(text.toByteArray()) }
                }.isSuccess
            }
            vm.notice = if (saved) "Exported chat as plain Markdown." else "Export failed. Your original chat is intact."
        }
    }
    SheetAction("Export chat", Icons.Rounded.Download) { vm.exportBuffer = vm.chat.transcript(); writer.launch("Auvia-chat.md") }
}
