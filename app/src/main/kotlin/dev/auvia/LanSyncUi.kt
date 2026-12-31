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
    val scopeReady = vm.loaded && vm.foreground && !vm.busy && !vm.importing && !vm.temporary && !networkPolicy.offline
    val ready = scopeReady && vm.attachment == null && active == null && incoming == null && !applying
    fun cancel() {
        active?.close()
        job?.cancel()
        active = null
        job = null
        hostCode = ""
        hostAddress = ""
        code = ""
        incoming = null
        reviewStart = null
    }
    DisposableEffect(Unit) { onDispose { active?.close(); job?.cancel() } }
    LaunchedEffect(vm.foreground, networkPolicy.offline) {
        if (!vm.foreground || networkPolicy.offline) {
            cancel()
            status = "Sync stopped; no received content was saved."
        }
    }
    fun start(host: Boolean) {
        if (!ready) return
        val link = runCatching { wifiSyncLink(context) }.getOrNull()
        if (link == null) { status = "Connect both devices to an IPv4 Wi-Fi network."; return }
        val peer = if (host) null else privateLanAddress(address.trim())
        if (!host && (peer == null || !sameLanSubnet(link.address, peer, link.prefix) || !validPairingCode(code))) {
            status = "Check the one-time pairing code and the other device’s private Wi-Fi address."
            return
        }
        val secret = if (host) newPairingCode() else code
        val outgoing = Transfer(if (sendChats) vm.state.chats else emptyList(), if (sendNotes) vm.state.notes else emptyList())
        val session = LanSyncSession()
        active = session
        hostCode = if (host) secret else ""
        hostAddress = if (host) link.address.hostAddress.orEmpty() else ""
        code = ""
        status = if (host) "Waiting for the other device (90 seconds)." else "Connecting to the other device…"
        job = scope.launch {
            val timer = launch { delay(120_000L); session.close() }
            try {
                val result = session.exchange(link, peer, secret, outgoing)
                if (active === session && vm.foreground && !networkPolicy.offline) {
                    incoming = result
                    status = "Encrypted exchange authenticated. Review received copies before saving."
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (active === session) status = "Could not complete the exchange. Verify the code, Wi-Fi and data size; no received content was saved."
            } finally {
                timer.cancel()
                session.close()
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
    Text("Direct encrypted Wi-Fi exchange of selected text scope. No cloud server or stored pairing code. Both devices must open Auvia and approve the exchange.")
    if (networkPolicy.offline) Text("Strict offline mode blocks sync.")
    if (vm.temporary) Text("Return to a regular conversation before syncing.")
    if (ready) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Checkbox(sendChats, { sendChats = it })
            Text("Share my chats (${vm.state.chats.size})")
        }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Checkbox(sendNotes, { sendNotes = it })
            Text("Share my notes (${vm.state.notes.size})")
        }
        Text("Unchecked categories stay on this device. Keys, settings, memory, note history and project files are excluded.", style = MaterialTheme.typography.bodySmall)
        Button(onClick = { reviewStart = true }) { Text("Host one-time sync") }
        OutlinedTextField(address, { address = it.take(15) }, Modifier.fillMaxWidth(),
            label = { Text("Other device’s Wi-Fi IPv4 address") }, singleLine = true)
        OutlinedTextField(code, { code = it.trim().lowercase(java.util.Locale.ROOT).take(32) }, Modifier.fillMaxWidth(),
            label = { Text("One-time pairing code") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        OutlinedButton(enabled = privateLanAddress(address.trim()) != null && validPairingCode(code),
            onClick = { reviewStart = false }) { Text("Join one-time sync") }
    }
    reviewStart?.let { host ->
        ActionSheet(onDismissRequest = { reviewStart = null }, title = { Text("Approve encrypted exchange") },
            text = { Text("Send ${if (sendChats) vm.state.chats.size else 0} chats and ${if (sendNotes) vm.state.notes.size else 0} notes to the paired Wi-Fi device. The other device may retain its copies. Nothing is uploaded to an AI or cloud provider.") },
            confirmButton = { Button(enabled = ready, onClick = { reviewStart = null; start(host) }) { Text("Exchange once") } },
            dismissButton = { TextButton(onClick = { reviewStart = null }) { Text("Cancel") } })
    }
    if (active != null) {
        if (hostCode.isNotEmpty()) {
            Text("Enter on the other device:", style = MaterialTheme.typography.labelMedium)
            SelectionContainer { Text(hostAddress + "\n" + hostCode) }
            Text("Treat this one-time code as a secret. It expires when the session ends.", style = MaterialTheme.typography.bodySmall)
        }
        LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedButton(onClick = { cancel(); status = "Sync cancelled. No received content was saved." }) { Text("Cancel sync") }
    }
    incoming?.let { transfer ->
        val duplicate = transfer.existingItems(vm.state)
        Text("Received ${transfer.chats.size} chats and ${transfer.notes.size} notes · ${duplicate.size} already present")
        Text("Review all received items. Changed or older versions are offered as separate copies; no local items are overwritten or deleted. Previously deleted content may be present in the other device’s copies.", style = MaterialTheme.typography.bodySmall)
        var preview by remember(transfer) { mutableStateOf(false) }
        var chosen by remember(transfer) { mutableStateOf(emptySet<Int>()) }
        Button(onClick = { preview = true }, enabled = scopeReady && !applying) { Text("Review received items") }
        TextButton(enabled = !applying, onClick = { incoming = null; status = "Received items discarded." }) { Text("Discard received items") }
        if (preview) {
            ActionSheet(scrollBody = true, onDismissRequest = { if (!applying) preview = false },
                title = { Text("Choose copies to keep") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                SelectionContainer { Text(note.take(1200)) }
                            }
                        }
                        Text("Previews show up to 1,200 characters per item. Selected full text is saved on this device only.")
                    }
                }, confirmButton = {
                    Button(enabled = chosen.isNotEmpty() && scopeReady && !applying, onClick = {
                        val next = runCatching { mergeSyncTransfer(transfer.selected(chosen), vm.state) }.getOrNull()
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
