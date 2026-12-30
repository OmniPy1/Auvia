package dev.auvia

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import java.io.*
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.*

/** v1 contains only explicit text fields. No workspace decoder, executable settings or grants. */
internal data class Transfer(val chats: List<Conversation>, val notes: List<String>,
    val noteHistories: List<NoteRevisions> = emptyList()) {
    init {
        require(noteHistories.isEmpty() || noteHistories.size == notes.size)
        require(noteHistories.sumOf { row -> (row.past + row.future).sumOf { it.length.toLong() } } <= NOTE_REVISION_CHARS)
    }
    val includesHistory get() = noteHistories.any { it.past.isNotEmpty() || it.future.isNotEmpty() }
    val size get() = chats.size + notes.size
    fun selected(indices: Set<Int>): Transfer {
        require(indices.isNotEmpty() && indices.all { it in 0 until size })
        return Transfer(chats.filterIndexed { i, _ -> i in indices },
            notes.filterIndexed { i, _ -> i + chats.size in indices },
            noteHistories.filterIndexed { i, _ -> i + chats.size in indices })
    }
    fun addTo(current: Workspace): Workspace {
        require(size > 0 && current.notes.size + notes.size <= 50)
        val copies = chats.map { chat ->
            Conversation(title = chat.title, folder = chat.folder, draft = chat.draft,
                turns = chat.turns.map { Turn(it.question, it.answer, importedTurnLabel(it.answer)) })
        }
        val all = current.chats + copies
        require(all.sumOf { it.draft.length.toLong() + it.turns.sumOf { t ->
            t.question.length.toLong() + t.answer.length
        } } <= 2_000_000L)
        return current.copy(chats = all).appendImportedNotes(notes, noteHistories)
    }
}

/** Imported research retains only validated evidence metadata, never a live provider route. */
internal fun importedTurnLabel(answer: String): String =
    if (Turn("", answer, WEB_LABEL + RESEARCH_LABEL).researchEvidence().isNotEmpty())
        WEB_LABEL + RESEARCH_LABEL + "Imported copy" else "Imported copy"

internal fun boundedBackupBytes(input: InputStream): ByteArray {
    val limit = 4 * 1024 * 1024
    val bytes = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        require(count > 0 && count <= limit - bytes.size())
        bytes.write(buffer, 0, count)
    }
    return bytes.toByteArray().also { require(it.size >= 40) }
}

/** Compare user-visible content only. Imported IDs, routing labels and timings change. */
internal fun Transfer.existingItems(current: Workspace): Set<Int> {
    fun key(c: Conversation) = listOf(c.title, c.folder, c.draft, c.turns.map { it.question to it.answer })
    val existing = current.chats.mapTo(hashSetOf()) { key(it) }
    val knownNotes = current.notes.toHashSet()
    return buildSet {
        chats.forEachIndexed { i, chat -> if (key(chat) in existing) add(i) }
        notes.forEachIndexed { i, note -> if (note in knownNotes) add(chats.size + i) }
    }
}

internal fun verifiedBackupSummary(pack: WorkspacePack): String =
    "Encrypted backup verified · ${pack.transfer.chats.size} chats · ${pack.transfer.notes.size} notes · ${pack.projectKnowledge.size} project items. Nothing was imported."

internal fun verifyWrittenCopy(expected: ByteArray, input: InputStream): Boolean =
    expected.contentEquals(boundedBackupBytes(input))

internal object TextBackup {
    private val magic = "AUVIA-TEXT-1".toByteArray()
    private const val MAX = 4 * 1024 * 1024
    private val random = SecureRandom()

    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, nonce: ByteArray): Cipher {
        require(password.size in 12..256 && password.any { !it.isWhitespace() })
        val spec = PBEKeySpec(password, salt, 600000, 256)
        val key = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally { spec.clearPassword() }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
                updateAAD(magic)
            }
        } finally { key.fill(0) }
    }

    fun seal(data: Transfer, password: CharArray): ByteArray {
        require(data.size > 0 && data.chats.size <= 200 && data.notes.size <= 50 && !data.includesHistory)
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        fun field(value: String, cap: Int) {
            require(value.length <= cap)
            val raw = value.toByteArray()
            require(raw.toString(Charsets.UTF_8) == value && bytes.size() + raw.size + 4 <= MAX - 128)
            out.writeInt(raw.size)
            out.write(raw)
        }
        out.writeInt(data.chats.size)
        data.chats.forEach { chat ->
            field(chat.title, 90)
            field(chat.folder, 50)
            field(chat.draft, 12000)
            require(chat.turns.size <= 1000)
            out.writeInt(chat.turns.size)
            chat.turns.forEach { field(it.question, 12000); field(it.answer, 64000) }
        }
        out.writeInt(data.notes.size)
        data.notes.forEach { field(it, 4000) }
        val salt = ByteArray(16).also(random::nextBytes)
        val nonce = ByteArray(12).also(random::nextBytes)
        val plain = bytes.toByteArray()
        return try {
            magic + salt + nonce + cipher(Cipher.ENCRYPT_MODE, password, salt, nonce).doFinal(plain)
        } finally { plain.fill(0) }
    }

    fun open(input: InputStream, password: CharArray): Transfer {
        val stream = DataInputStream(input)
        fun read(count: Int) = ByteArray(count).also { stream.readFully(it) }
        require(read(magic.size).contentEquals(magic))
        val salt = read(16)
        val nonce = read(12)
        val buffer = ByteArray(8192)
        val payload = ByteArrayOutputStream()
        while (true) {
            val n = stream.read(buffer)
            if (n < 0) break
            require(n > 0 && magic.size + 28 + payload.size() + n <= MAX)
            payload.write(buffer, 0, n)
        }
        require(payload.size() > 16)
        val plain = cipher(Cipher.DECRYPT_MODE, password, salt, nonce).doFinal(payload.toByteArray())
        try {
            val data = DataInputStream(ByteArrayInputStream(plain))
            fun number(cap: Int) = data.readInt().also { require(it in 0..cap) }
            fun field(cap: Int): String {
                val raw = ByteArray(number(cap * 4))
                data.readFully(raw)
                return raw.decodeToString(throwOnInvalidSequence = true).also { require(it.length <= cap) }
            }
            val chats = List(number(200)) {
                val title = field(90)
                val folder = field(50)
                val draft = field(12000)
                val turns = List(number(1000)) {
                    Turn(field(12000), field(64000), "Imported copy")
                }
                Conversation(title = title, folder = folder, draft = draft, turns = turns)
            }
            val notes = List(number(50)) { field(4000) }
            require(data.read() == -1 && (notes.isNotEmpty() || chats.isNotEmpty()))
            return Transfer(chats, notes)
        } finally { plain.fill(0) }
    }
}

@Composable
fun BackupControls(vm: AuviaModel) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf<Transfer?>(null) }
    var location by remember { mutableStateOf<Uri?>(null) }
    var encrypted by remember { mutableStateOf<ByteArray?>(null) }
    var password by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptySet<Int>()) }
    var expanded by remember { mutableIntStateOf(-1) }
    var reviewing by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var verifyOnly by remember { mutableStateOf(false) }
    var warning by remember { mutableStateOf("") }
    var carried by remember { mutableStateOf<WorkspacePack?>(null) }
    var includeHistory by remember { mutableStateOf(false) }
    var includeProjectHistory by remember { mutableStateOf(false) }
    var includeWorkspaceExtras by remember { mutableStateOf(false) }
    var exportWorkspace by remember { mutableStateOf<Workspace?>(null) }
    fun reset() {
        source = null
        location = null
        password = ""
        repeat = ""
        selected = emptySet()
        reviewing = false
        expanded = -1
        warning = ""
        carried = null
        includeHistory = false
        includeProjectHistory = false
        includeWorkspaceExtras = false
        exportWorkspace = null
        verifyOnly = false
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val bytes = encrypted
        encrypted = null
        if (uri != null && bytes != null) scope.launch {
            running = true
            try {
                withContext(Dispatchers.IO) {
                    require(uri.scheme == "content")
                    requireNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                }
                val verified = withContext(Dispatchers.IO) {
                    try {
                        resolver.openInputStream(uri)?.use { verifyWrittenCopy(bytes, it) } == true
                    } catch (_: IOException) { false }
                    catch (_: SecurityException) { false }
                    catch (_: IllegalArgumentException) { false }
                }
                vm.notice = if (verified) "Encrypted file matches the export. Use Verify encrypted backup before removing the old app."
                    else "Could not verify the saved file. Keep this installation and retry with a different destination."
            } catch (_: Exception) {
                vm.notice = "Could not finish writing. Discard any incomplete file."
            } finally { running = false }
        } else if (uri != null) vm.notice = "Export interrupted. Select your items again."
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && uri.scheme == "content") {
            reset()
            location = uri
        }
    }
    val verifyPick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && uri.scheme == "content") {
            reset()
            verifyOnly = true
            location = uri
        }
    }
    val available = !running && !vm.busy && !vm.importing && !vm.temporary && encrypted == null
    val extras = vm.state.hasBackupWorkspaceExtras()
    Text("Encrypted copies", style = MaterialTheme.typography.titleLarge)
    Text("Keep selected chats and notes, with optional note history. Choose whether to include saved memory, project knowledge, project instructions, appearance and local skills. Older text copies still import. Keys, tokens and server addresses are not written. No automatic backup or password reset.")
    if (vm.temporary) Text("Return to a regular chat to transfer data.")
    OutlinedButton(enabled = available && (vm.state.chats.isNotEmpty() || vm.state.notes.isNotEmpty() || extras),
        onClick = {
            reset()
            val snapshot = vm.state
            exportWorkspace = snapshot
            source = Transfer(snapshot.chats, snapshot.notes, snapshot.noteHistoryRows())
        }) { Text("Choose items to export") }
    OutlinedButton(enabled = available, onClick = { pick.launch(arrayOf("*/*")) }) { Text("Import copies") }
    OutlinedButton(enabled = available, onClick = { verifyPick.launch(arrayOf("*/*")) }) { Text("Verify encrypted backup") }
    if (source == null && location == null) return
    val importing = location != null
    val preview = source
    val extrasAvailable = if (importing) carried?.hasWorkspaceExtras() == true
        else exportWorkspace?.hasBackupWorkspaceExtras() == true
    val projectHistoryAvailable = (if (importing) carried?.projectKnowledge else exportWorkspace?.projectKnowledge)
        .orEmpty().any { it.history != NoteRevisions() }
    val selectedChats = if (preview != null) selected.count { it < preview.chats.size } else 0
    val selectedNotes = selected.size - selectedChats
    val existing = remember(preview, importing, vm.state) {
        if (importing && preview != null) preview.existingItems(vm.state) else emptySet<Int>()
    }
    val needsPassword = !importing || preview == null
    val ready = (!needsPassword || (password.length in 12..256 && password.isNotBlank() &&
        (importing || password == repeat))) && (preview == null || selected.isNotEmpty() || (extrasAvailable && includeWorkspaceExtras))
    ActionSheet(allowClose = !running, onDismissRequest = { if (!running) reset() },

        title = { Text(if (verifyOnly) "Verify encrypted backup" else if (importing) "Import as new copies" else "Export encrypted text") },
        text = {
            LazyColumn(Modifier.heightIn(max = 440.dp).enterPage(preview?.size ?: 0), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(if (verifyOnly) "Enter the passphrase to check file integrity and readable contents. Nothing will be imported." else if (importing) "Choose only trusted text. Old copies may include items you deleted. Nothing will be sent or run."
                    else "Select up to 200 chats and 50 notes. The file limit is 4 MiB. Text can include sensitive information.")
                }
                if (extrasAvailable) item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = includeWorkspaceExtras, onCheckedChange = if (running || reviewing) null else { checked: Boolean -> includeWorkspaceExtras = checked })
                        Text("Include workspace settings, memory, project knowledge and local skills")
                    }
                    Text(if (importing) "Optional: import settings, personal memory, project knowledge, project instructions and local text skills from this file."
                        else "Optional: include settings, personal memory, project knowledge, project instructions and local text skills from this workspace. This can include material outside the selected chats.")
                }
                if (includeWorkspaceExtras && projectHistoryAvailable) item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(includeProjectHistory, onCheckedChange = if (running || reviewing) null else { value -> includeProjectHistory = value })
                        Text("Include project work version history")
                    }
                    Text("Previous work versions can include removed sensitive text. Keep this off unless you want those versions.")
                }
                val notes = if (includeWorkspaceExtras) carried?.let {
                    it.selectedCopy(
                        if (includeHistory) it.transfer else it.transfer.copy(noteHistories = emptyList()),
                        includeWorkspaceExtras = true, includeProjectHistory = includeProjectHistory
                    ).notices()
                }.orEmpty() else emptyList()
                items(notes.size) { index -> Text(notes[index]) }
                if (preview?.includesHistory == true) item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = includeHistory, onCheckedChange = if (running || reviewing) null else { checked: Boolean -> includeHistory = checked })
                        Text("Include selected notes' undo and redo history")
                    }
                    Text("Older revisions can contain text you removed. Include them only if you want to recover them.")
                }
                if (preview != null) {
                    if (preview.size > 0) item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("$selectedChats chats · $selectedNotes notes selected", Modifier.weight(1f))
                            TextButton(enabled = !running && !reviewing &&
                                preview.chats.size <= 200 && preview.notes.size <= 50,
                                onClick = { selected = (0 until preview.size).toSet() }) { Text("Select all") }
                            TextButton(enabled = !running && !reviewing && selected.isNotEmpty(),
                                onClick = { selected = emptySet() }) { Text("Clear") }
                        }
                    }
                    if (existing.isNotEmpty()) item {
                        Text("${existing.size} items match text already here. Matching notes may have different revision histories. Selecting them creates additional copies.")
                        TextButton(enabled = !running && !reviewing, onClick = {
                            selected = (0 until preview.size).toSet() - existing
                        }) { Text("Select only new text") }
                    }
                    items(preview.size) { i ->
                        val chat = preview.chats.getOrNull(i)
                        val note = if (chat == null) preview.notes[i - preview.chats.size] else ""
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val withinLimit = importing || i in selected ||
                                (if (chat != null) selectedChats < 200 else selectedNotes < 50)
                            Checkbox(i in selected, if (running || reviewing || !withinLimit) null else { checked ->
                                selected = if (checked) selected + i else selected - i
                            })
                            TextButton(onClick = { expanded = if (expanded == i) -1 else i }) {
                                Text((if (i in existing) "Match · " else "") + if (chat == null) "Note · " + note.take(70)
                                    else "Chat · " + chat.label + " (" + chat.turns.size + ")")
                            }
                        }
                        if (expanded == i) {
                            if (chat == null) {
                                Text(note)
                                val history = preview.noteHistories.getOrNull(i - preview.chats.size)
                                if (history != null && includeHistory) {
                                    Text("${history.past.size} undo versions · ${history.future.size} redo versions")
                                }
                            } else {
                                Text("Folder · " + chat.folder)
                                Text("Draft · " + chat.draft)
                                chat.turns.take(2).forEach { t ->
                                    Text(t.question.take(240))
                                    Text(t.answer.take(480))
                                }
                                if (chat.turns.isNotEmpty()) Text("Preview shows excerpts. Selection includes the full chat.")
                            }
                        }
                    }
                }
                if (needsPassword) item {
                    OutlinedTextField(password, { if (it.length <= 256) password = it }, Modifier.fillMaxWidth(), shape = fieldShape(), enabled = !running,
                        label = { Text("Passphrase · 12–256 characters") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation())
                    if (!importing) OutlinedTextField(repeat, { if (it.length <= 256) repeat = it }, Modifier.fillMaxWidth(), shape = fieldShape(), enabled = !running,
                        label = { Text("Repeat passphrase") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation())
                }
                if (running) item { LinearProgressIndicator() }
                if (warning.isNotEmpty()) item { Text(warning, color = MaterialTheme.colorScheme.error) }
                if (reviewing) item {
                    val matches = selected.count { it in existing }
                    if (matches > 0) Text("$matches selected items already exist. Importing will keep both copies.")
                    Text(if (selected.isEmpty()) "Import selected workspace settings, memory, project knowledge and skills? Existing customized settings and items stay unchanged."
                    else "Add " + selected.size + " independent copies" +
                        (if (includeWorkspaceExtras) " and workspace settings, memory, project knowledge and skills" else "") +
                        (if (includeHistory) ", including available note history" else "") +
                        "? Existing items stay unchanged.")
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !running, onClick = {
                if (reviewing) reviewing = false else reset()
            }) { Text(if (reviewing) "Back" else "Cancel") }
        },
        confirmButton = {
            TextButton(enabled = available && ready, onClick = {
                if (preview != null && importing) {
                    if (!reviewing) reviewing = true
                    else {
                        val subset = if (selected.isEmpty()) Transfer(emptyList(), emptyList()) else preview.selected(selected)
                        val chosen = if (includeHistory) subset else subset.copy(noteHistories = emptyList())
                        val incoming = (carried ?: WorkspacePack(chosen)).selectedCopy(chosen, includeWorkspaceExtras, includeProjectHistory)
                        val merged = runCatching { incoming.addTo(vm.state) }.getOrNull()
                        if (merged == null) {
                            warning = "Nothing was imported. The selected chats, notes, histories, memory, project knowledge or skills would exceed workspace limits."
                            reviewing = false
                        } else {
                            vm.update(merged)
                            val expected = vm.state
                            reset()
                            running = true
                            vm.notice = "Saving imported copies locally…"
                            scope.launch {
                                try {
                                    vm.notice = if (vm.awaitWorkspaceSaved(expected)) "Imported copies saved to this encrypted workspace."
                                        else "Copies were added, but the exact save is not confirmed. Check local save status before removing the old app."
                                } finally { running = false }
                            }
                        }
                    }
                } else {
                    val key = password.toCharArray()
                    password = ""
                    repeat = ""
                    warning = ""
                    running = true
                    val uri = location
                    val checking = verifyOnly
                    scope.launch {
                        try {
                            if (uri != null) {
                                val opened = withContext(Dispatchers.IO) {
                                    requireNotNull(resolver.openInputStream(uri)).use { input ->
                                        val bytes = boundedBackupBytes(input)
                                        openCopy(bytes, key)
                                    }
                                }
                                if (checking) {
                                    reset()
                                    vm.notice = verifiedBackupSummary(opened)
                                } else {
                                    carried = opened
                                    source = opened.transfer
                                }
                            } else {
                                val current = requireNotNull(preview)
                                val subset = if (selected.isEmpty()) Transfer(emptyList(), emptyList()) else current.selected(selected)
                                val pack = requireNotNull(exportWorkspace).toPack(
                                    if (includeHistory) subset else subset.copy(noteHistories = emptyList()),
                                    includeWorkspaceExtras = includeWorkspaceExtras,
                                    includeProjectHistory = includeProjectHistory
                                )
                                encrypted = withContext(Dispatchers.Default) {
                                    if (pack.hasExtras()) PackBackup.seal(pack, key) else TextBackup.seal(pack.transfer, key)
                                }
                                save.launch(if (pack.hasExtras()) "Auvia-pack.auvia" else "Auvia-text.auvia")
                                reset()
                            }
                        } catch (_: Exception) {
                            encrypted = null
                            warning = if (importing) "Cannot open this file. Check the passphrase, size and file integrity."
                                else "Could not create this copy. Try a smaller selection."
                        } finally {
                            key.fill(' ')
                            running = false
                        }
                    }
                }
            }) {
                Text(when {
                    !importing -> "Choose destination"
                    preview == null -> if (verifyOnly) "Verify file" else "Unlock"
                    reviewing -> "Add copies"
                    else -> "Review selection"
                })
            }
        })
}

