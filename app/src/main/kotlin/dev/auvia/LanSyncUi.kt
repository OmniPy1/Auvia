package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable
internal fun LanSyncControls(vm: AuviaModel) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var active by remember { mutableStateOf<LanSyncSession?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var status by remember { mutableStateOf("") }
    var incoming by remember { mutableStateOf<Transfer?>(null) }
    var hostCode by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var hostAddress by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var sendChats by remember { mutableStateOf(false) }
    var sendNotes by remember { mutableStateOf(false) }
    var reviewStart by remember { mutableStateOf<Boolean?>(null) }
    var applying by remember { mutableStateOf(false) }
    val store = remember(context) { LanSyncDevices(context) }
    var devices by remember { mutableStateOf<List<SyncDevice>?>(null) }
    var selected by remember { mutableStateOf<SyncDevice?>(null) }
    var revoke by remember { mutableStateOf<SyncDevice?>(null) }
    var pairing by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var sendHistory by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf(false) }
    LaunchedEffect(store) {
        try { devices = store.list() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { status = "Saved devices unavailable. One-time sync is still available." }
    }
    fun resetScope() {
        sendChats = false
        sendNotes = false
        sendHistory = false
        code = ""
        address = ""
        reviewStart = null
    }
    val scopeReady = vm.loaded && vm.foreground && !vm.busy && !vm.importing && !vm.temporary && !networkPolicy.offline
    val idle = active == null && incoming == null && !applying && !managing
    val ready = scopeReady && vm.attachment == null && idle
    val label = name.trim()
    val validName = validSyncName(label) && devices?.none { it.name.equals(label, ignoreCase = true) } == true
    fun cancel() {
        active?.close()
        job?.cancel()
        active = null
        job = null
        hostCode = ""
        hostAddress = ""
        code = ""
        incoming = null
        resetScope()
        revoke = null
    }
    DisposableEffect(Unit) { onDispose { active?.close(); job?.cancel() } }
    LaunchedEffect(vm.foreground, networkPolicy.offline) {
        if (!vm.foreground || networkPolicy.offline) {
            cancel()
            status = "Sync stopped; no received content was saved."
        }
    }
    fun start(host: Boolean) {
        if (!ready || (pairing && !validName)) return
        val device = selected
        val adding = pairing
        val deviceName = label
        val link = runCatching { wifiSyncLink(context) }.getOrNull()
        if (link == null) { status = "Connect both devices to an IPv4 Wi-Fi network."; return }
        val peer = if (host) null else privateLanAddress(address.trim())
        if (!host && (peer == null || !sameLanSubnet(link.address, peer, link.prefix) || (device == null && !validPairingCode(code)))) {
            status = "Check the one-time pairing code and the other device’s private Wi-Fi address."
            return
        }
        val secret = if (device != null) "" else if (host) newPairingCode() else code
        val outgoing = vm.state.syncOffer(sendChats && !adding, sendNotes && !adding,
            sendHistory && device != null)
        resetScope()
        val session = LanSyncSession()
        active = session
        hostCode = if (host) secret else ""
        hostAddress = if (host) link.address.hostAddress.orEmpty() else ""
        code = ""
        status = if (host) "Waiting for the other device (90 seconds)." else "Connecting to the other device…"
        job = scope.launch {
            val timer = launch { delay(120_000L); session.close() }
            try {
                val key = if (device == null) secret else store.acquire(device, session)
                ensureActive()
                if (active !== session || !vm.foreground || networkPolicy.offline) return@launch
                var newKey: String? = null
                val enroll: ((String) -> Unit)? = if (adding) ({ value: String -> newKey = value }) else null
                val result = session.exchange(link, peer, key, outgoing, paired = device != null, enrolled = enroll)
                if (active === session && vm.foreground && !networkPolicy.offline) {
                    if (adding) {
                        managing = true
                        hostCode = ""
                        devices = store.add(deviceName, requireNotNull(newKey))
                        pairing = false
                        name = ""
                        status = "Saved $deviceName locally. Check both device lists before syncing."
                    } else if (result.size == 0) {
                        status = "Authenticated exchange complete. No incoming items."
                    } else {
                        incoming = result
                        status = "Encrypted exchange authenticated. Review received copies before saving."
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (active === session) status = if (adding)
                    "Pairing failed. Check storage, code and Wi-Fi. If only one device saved the pairing, revoke it and retry."
                else "Exchange failed. Check device selection, code, Wi-Fi and size limits. No incoming items saved."
            } finally {
                timer.cancel()
                session.close()
                managing = false
                if (device != null) withContext(NonCancellable) { store.release(device, session) }
                if (active === session) {
                    active = null
                    job = null
                    hostCode = ""
                    hostAddress = ""
                }
            }
        }
    }

    HorizontalDivider()
    Text("Sync with another device", style = MaterialTheme.typography.titleMedium)
    Text("Both devices must approve each encrypted Wi-Fi exchange. No cloud, discovery or automatic connections.")
    if (networkPolicy.offline) Text("Strict offline mode blocks sync.")
    if (vm.temporary) Text("Return to a regular conversation before syncing.")
    if (idle && vm.loaded && vm.foreground) {
        devices?.let { saved ->
            Text("Saved devices", style = MaterialTheme.typography.labelLarge)
            saved.forEach { device ->
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    TextButton(modifier = Modifier.weight(1f), enabled = ready, onClick = {
                        resetScope()
                        pairing = false
                        selected = device
                    }) { Text(if (device == selected) "Selected · ${device.name}" else device.name) }
                    TextButton(onClick = { revoke = device }) { Text("Revoke") }
                }
            }
            if (ready && !pairing && saved.size < MAX_SYNC_DEVICES) {
                OutlinedButton(onClick = { resetScope(); selected = null; pairing = true }) { Text("Pair a new device") }
            }
        }
    }
    revoke?.let { device ->
        ActionSheet(onDismissRequest = { revoke = null }, title = { Text("Revoke ${device.name}?") },
            text = { Text("Remove this device’s local pairing key and stop any active session with it. Copies already saved on either device remain. Revoke the entry on the other device separately.") },
            confirmButton = { Button(onClick = {
                revoke = null
                managing = true
                selected = null
                pairing = false
                resetScope()
                scope.launch {
                    try {
                        devices = store.revoke(device)
                        status = "Revoked ${device.name} on this device."
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { status = "Could not verify revocation. Retry before syncing." }
                    finally { managing = false }
                }
            }) { Text("Revoke locally") } },
            dismissButton = { TextButton(onClick = { revoke = null }) { Text("Cancel") } })
    }
    val mode = when {
        pairing -> "pairing"
        selected != null -> "sync with ${selected?.name}"
        else -> "one-time sync"
    }
    if (ready) {
        if (pairing || selected != null) {
            TextButton(onClick = { resetScope(); selected = null; pairing = false }) { Text("Use one-time sync") }
        }
        if (pairing) {
            Text("Choose Pair a new device on both screens. Only a local name and encrypted pairing key are saved.")
            OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(),
                label = { Text("Unique local name for other device") }, singleLine = true,
                isError = name.isNotEmpty() && !validName)
        } else {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(sendChats, { sendChats = it })
                Text("Share my chats (${vm.state.chats.size})")
            }
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(sendNotes, { sendNotes = it; sendHistory = false })
                Text("Share my notes (${vm.state.notes.size})")
            }
            if (selected != null && sendNotes && vm.state.noteRevisions.any { it != NoteRevisions() }) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(sendHistory, { sendHistory = it })
                    Text("Include undo and redo history, including removed text")
                }
            }
            Text("Leave both unchecked to receive only. Keys, settings, memory and project files stay local. History requires a saved device.", style = MaterialTheme.typography.bodySmall)
        }
        Button(enabled = !pairing || validName, onClick = { reviewStart = true }) { Text("Host $mode") }
        OutlinedTextField(address, { address = it.take(15) }, Modifier.fillMaxWidth(),
            label = { Text("Other device’s Wi-Fi IPv4 address") }, singleLine = true)
        if (selected == null) {
            OutlinedTextField(code, { code = it.trim().lowercase(java.util.Locale.ROOT).take(32) }, Modifier.fillMaxWidth(),
                label = { Text("One-time pairing code") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        }
        OutlinedButton(enabled = privateLanAddress(address.trim()) != null && (selected != null || validPairingCode(code)) && (!pairing || validName),
            onClick = { reviewStart = false }) { Text("Join $mode") }
    }
    reviewStart?.let { host ->
        val endpoint = if (host) "Listen for up to 90 seconds" else "Connect to ${address.trim()}"
        ActionSheet(onDismissRequest = { reviewStart = null }, title = { Text("Approve $mode") },
            text = { Text(if (pairing) "$endpoint and save a pairing key for $label on this device. No chats or notes will be exchanged."
                else "$endpoint. Send ${if (sendChats) vm.state.chats.size else 0} chats and ${if (sendNotes) vm.state.notes.size else 0} notes " +
                    (if (sendHistory) "with undo and redo versions, including removed text." else "without history.") +
                    " The other device may retain its copies.") },
            confirmButton = { Button(enabled = ready, onClick = { reviewStart = null; start(host) }) { Text(if (pairing) "Pair and save" else "Exchange once") } },
            dismissButton = { TextButton(onClick = { reviewStart = null }) { Text("Cancel") } })
    }
    if (active != null) {
        if (hostAddress.isNotEmpty() && hostCode.isEmpty()) Text("Host address · $hostAddress")
        if (hostCode.isNotEmpty()) {
            Text("Enter on the other device:", style = MaterialTheme.typography.labelMedium)
            SelectionContainer { Text(hostAddress + "\n" + hostCode) }
            Text("Treat this one-time code as a secret. It expires when the session ends.", style = MaterialTheme.typography.bodySmall)
        }
        LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedButton(enabled = !managing, onClick = { cancel(); status = "Sync cancelled. No received content was saved." }) { Text("Cancel sync") }
    }
    incoming?.let { transfer ->
        val duplicate = transfer.existingItems(vm.state)
        Text("Received ${transfer.chats.size} chats and ${transfer.notes.size} notes · ${duplicate.size} already present")
        Text("Review all received items. Changed or older versions are offered as separate copies; no local items are overwritten or deleted. Previously deleted content may be present in the other device’s copies.", style = MaterialTheme.typography.bodySmall)
        var preview by remember(transfer) { mutableStateOf(false) }
        var keepHistory by remember(transfer) { mutableStateOf(false) }
        var chosen by remember(transfer) { mutableStateOf(emptySet<Int>()) }
        Button(onClick = { preview = true }, enabled = scopeReady && !applying) { Text("Review received items") }
        TextButton(enabled = !applying, onClick = { incoming = null; status = "Received items discarded." }) { Text("Discard received items") }
        if (preview) {
            ActionSheet(scrollBody = true, onDismissRequest = { if (!applying) preview = false },
                title = { Text("Choose copies to keep") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (transfer.includesHistory) {
                            Row {
                                Checkbox(keepHistory, { keepHistory = it }, enabled = !applying)
                                Text("Keep undo and redo history for selected notes, including removed text")
                            }
                        }
                        transfer.chats.forEachIndexed { i, chat ->
                            Row {
                                Checkbox(i in chosen, onCheckedChange = { if (it) chosen += i else chosen -= i }, enabled = i !in duplicate && !applying)
                                Column(Modifier.weight(1f)) {
                                    Text(chat.title.ifBlank { "Untitled chat" } + if (i in duplicate) " · Already present" else "")
                                    SelectionContainer { Text((chat.draft + "\n" + chat.turns.joinToString("\n\n") { it.question + "\n" + it.answer }).take(1200)) }
                                }
                            }
                        }
                        transfer.notes.forEachIndexed { i, note ->
                            val index = transfer.chats.size + i
                            Row {
                                Checkbox(index in chosen, onCheckedChange = { if (it) chosen += index else chosen -= index }, enabled = index !in duplicate && !applying)
                                Column(Modifier.weight(1f)) {
                                    SelectionContainer { Text(note.take(1200)) }
                                    transfer.noteHistories.getOrNull(i)?.let { row ->
                                        Text("${row.past.size} undo · ${row.future.size} redo versions")
                                    }
                                }
                            }
                        }
                        Text("Previews show up to 1,200 characters per item. Selected full text is saved on this device only.")
                    }
                }, confirmButton = {
                    Button(enabled = chosen.isNotEmpty() && scopeReady && !applying, onClick = {
                        val next = runCatching { mergeSyncTransfer(transfer.syncSelection(chosen, keepHistory), vm.state) }.getOrNull()
                        if (next == null) { status = "These items exceed workspace limits. Choose fewer."; return@Button }
                        applying = true
                        vm.importing = true
                        scope.launch {
                            try {
                                vm.update(next)
                                val expected = vm.state
                                val saved = vm.awaitWorkspaceSaved(expected)
                                if (saved) { incoming = null; preview = false; status = "Selected copies saved on this device." }
                                else status = "Could not verify the encrypted save. Keep both devices and retry recovery."
                            } finally { applying = false; vm.importing = false }
                        }
                    }) { Text("Keep selected copies") }
                }, dismissButton = { TextButton(enabled = !applying, onClick = { preview = false }) { Text("Back") } })
        }
    }
    if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
}
