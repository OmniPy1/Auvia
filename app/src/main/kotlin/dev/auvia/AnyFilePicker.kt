package dev.auvia

import android.net.Uri
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

private data class FileRead(val uri: Uri, val item: ArchiveItem? = null, val number: Long = 1, val index: Boolean = false, val search: Boolean = false, val plain: Boolean = false, val autoOffice: Boolean = false, val media: Boolean = false)

@Composable
internal fun anyFilePicker(vm: AuviaModel, mediaOnly: Boolean = false): () -> Unit {
    val context = LocalContext.current.applicationContext
    val resolver = context.contentResolver
    var target by remember { mutableStateOf<ScanTarget?>(null) }
    var targetProject by remember { mutableStateOf("") }
    var request by remember { mutableStateOf<FileRead?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            if (target?.chat == vm.chat.id && uri.scheme == "content") request = FileRead(uri, autoOffice = true)
            else vm.notice = "File selection interrupted. Choose the file again."
        }
        if (request == null) target = null
    }
    request?.let { current ->
        fun close() { target = null; targetProject = ""; request = null }
        var archive by remember { mutableStateOf<ArchiveIndex?>(null) }
        var fileName by remember { mutableStateOf("Selected document") }
        var review by remember { mutableStateOf<DocumentReview?>(null) }
        var mediaInfo by remember(current) { mutableStateOf<MediaInspection?>(null) }
        var mediaPosition by remember(current) { mutableStateOf<Long?>(null) }
        var mediaJump by remember(current) { mutableStateOf("") }
        var frame by remember(current, mediaPosition) { mutableStateOf<ByteArray?>(null) }
        var frameError by remember(current, mediaPosition) { mutableStateOf(false) }
        var scanRequest by remember(current, mediaPosition) { mutableIntStateOf(0) }
        var scanProgress by remember(current, mediaPosition) { mutableStateOf("") }
        var scanBusy by remember(current, mediaPosition) { mutableStateOf(false) }
        var scanNotice by remember(current, mediaPosition) { mutableStateOf("") }
        var canReadMedia by remember { mutableStateOf(false) }
        var query by remember { mutableStateOf("") }
        var evidenceMode by remember(current) { mutableStateOf(false) }
        var evidenceQuestion by remember(current) { mutableStateOf("") }
        var evidenceSelection by remember(current) { mutableStateOf<Set<Int>>(emptySet()) }
        var evidenceIndex by remember(review) { mutableStateOf<DocumentEvidenceIndex?>(null) }
        var evidenceHits by remember(current, evidenceQuestion, evidenceIndex) { mutableStateOf<List<EvidenceHit>?>(null) }
        var evidenceError by remember(current, evidenceQuestion) { mutableStateOf(false) }
        LaunchedEffect(review, evidenceMode) {
            if (evidenceMode && evidenceIndex == null) review?.let { document ->
                try { evidenceIndex = runInterruptible(Dispatchers.Default) { DocumentEvidenceIndex(document) } }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { evidenceError = true }
            }
        }
        LaunchedEffect(evidenceQuestion, evidenceIndex, evidenceMode) {
            if (evidenceMode) evidenceIndex?.let { index ->
                val question = evidenceQuestion
                try {
                    val ranked = runInterruptible(Dispatchers.Default) { index.rank(question) }
                    if (question == evidenceQuestion && request == current) evidenceHits = ranked
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { evidenceError = true }
            }
        }
        var position by remember { mutableIntStateOf(0) }
        var info by remember { mutableStateOf("") }
        var error by remember(current) { mutableStateOf(false) }
        var result by remember(current) { mutableStateOf<FilePage?>(null) }
        var field by remember(current) { mutableStateOf(TextFieldValue("")) }
        var jump by remember(current) { mutableStateOf(current.number.toString()) }
        LaunchedEffect(current) {
            try {
                if (info.isEmpty()) {
                    val details = runInterruptible(Dispatchers.IO) {
                        runCatching {
                        val fields = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
                        resolver.query(current.uri, fields, null, null, null)?.use { c ->
                            require(c.moveToFirst())
                            val name = c.getString(c.getColumnIndexOrThrow(fields[0])).take(160)
                                .filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
                            val size = c.getColumnIndexOrThrow(fields[1])
                            name to (if (c.isNull(size)) "" else " · " + c.getLong(size) + " bytes")
                        }
                    }.getOrNull()
                    }
                    fileName = details?.first?.takeIf { it.isNotBlank() } ?: "Selected document"
                    info = fileName + details?.second.orEmpty()
                    val mime = runInterruptible(Dispatchers.IO) { runCatching { resolver.getType(current.uri) }.getOrNull() }
                    canReadMedia = likelyMedia(mime, fileName)
                    if (current.autoOffice && canReadMedia) {
                        request = FileRead(current.uri, media = true)
                        return@LaunchedEffect
                    }
                }
                if (current.media) {
                    val media = runInterruptible(Dispatchers.IO) { inspectMedia(context, current.uri) }
                    mediaInfo = media
                    field = TextFieldValue(media.summary())
                } else if (current.search) {
                    if (review == null) review = runInterruptible(Dispatchers.IO) {
                        requireNotNull(resolver.openInputStream(current.uri)).use { stream ->
                            if (current.plain) reviewPlainText(stream) else reviewArchive(stream)
                        }
                    }
                } else if (current.index) {
                    if (archive == null) archive = runInterruptible(Dispatchers.IO) {
                        requireNotNull(resolver.openInputStream(current.uri)).use(::archiveIndex)
                    }
                } else {
                    val page = runInterruptible(Dispatchers.IO) {
                        requireNotNull(resolver.openInputStream(current.uri)).use { stream ->
                            if (current.item == null) readFilePage(stream, current.number)
                            else archivePage(stream, current.item, current.number)
                        }
                    }
                    if (current.autoOffice && page.zip && fileName.substringAfterLast('.', "").lowercase() in setOf("docx", "xlsx", "pptx")) {
                        request = FileRead(current.uri, search = true)
                    } else {
                        result = page
                        field = TextFieldValue(page.text)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { error = true }
        }
        LaunchedEffect(current, mediaPosition) {
            val positionMs = mediaPosition ?: return@LaunchedEffect
            if (!current.media) return@LaunchedEffect
            try {
                frame = runInterruptible(Dispatchers.IO) { mediaFrame(context, current.uri, positionMs) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { frameError = true }
        }
        LaunchedEffect(current, mediaPosition, scanRequest, networkPolicy.offline, vm.foreground, vm.chat.id) {
            if (scanRequest == 0) return@LaunchedEffect
            val position = mediaPosition ?: return@LaunchedEffect
            val points = if (scanRequest == 2) mediaInfo?.positions.orEmpty() else listOf(position)
            fun allowed() = request == current && target?.chat == vm.chat.id &&
                !networkPolicy.offline && vm.foreground && current.media
            scanBusy = true
            scanNotice = ""
            try {
                val readings = mutableListOf<Pair<Long, String>>()
                for ((index, at) in points.withIndex()) {
                    if (!allowed()) return@LaunchedEffect
                    scanProgress = "Reading frame ${index + 1} of ${points.size}"
                    try {
                        val bytes = frame?.takeIf { at == position } ?: runInterruptible(Dispatchers.IO) {
                            mediaFrame(context, current.uri, at)
                        }
                        if (!allowed()) return@LaunchedEffect
                        val words = runInterruptible(Dispatchers.IO) { recognizeImage(bytes) }
                        if (words.isNotBlank()) readings.add(at to words)
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { continue }
                }
                if (!allowed()) return@LaunchedEffect
                val excerpt = sampledFrameText(readings)
                val next = field.text + excerpt
                scanNotice = when {
                    excerpt.isBlank() -> "No readable text found in the selected frames."
                    next.length > 12000 -> "Not enough room. Review a single frame or shorten your notes."
                    else -> {
                        field = TextFieldValue(next)
                        "Text found in ${readings.size} of ${points.size} frames. Review the timestamps below."
                    }
                }
            } finally {
                scanBusy = false
                scanProgress = ""
                scanRequest = 0
            }
        }
        val matches = remember(review, query) { review?.search(query).orEmpty() }
        val hit = if (current.search) matches.getOrNull(position) else null
        var hitField by remember(hit, current) { mutableStateOf(TextFieldValue(hit?.text.orEmpty())) }
        val active = if (current.search) hitField else field
        val selected = active.selection
        val selection = if (selected.collapsed) active.text else active.text.substring(selected.min, selected.max)
        val evidenceText = if (evidenceMode) evidenceDraft(evidenceQuestion, fileName, evidenceHits.orEmpty(), evidenceSelection) else null
        val excerpt = when {
            current.search && evidenceMode -> evidenceText.orEmpty()
            hit != null -> hit.cite(fileName, selection)
            current.media && selection.isNotBlank() -> DocumentExcerpt("media review", selection).cite(fileName)
            else -> selection
        }
        fun ready() = target?.combine(vm.chat, excerpt) != null && !vm.busy && !vm.importing && !vm.voice.capturing
        val projectPassages = if (!current.search) emptyList() else if (evidenceMode)
            evidenceHits.orEmpty().filter { it.index in evidenceSelection }.map { it.excerpt }
            else if (hit != null && selection.isNotBlank()) listOf(DocumentExcerpt(hit.source, selection)) else emptyList()
        fun canSaveProject() = targetProject.isNotBlank() && targetProject == vm.chat.folder &&
            target?.chat == vm.chat.id && !vm.temporary && !vm.busy && !vm.importing && !vm.voice.capturing &&
            vm.foreground && projectPassages.isNotEmpty()
        var saveEvidence by remember(current, targetProject) { mutableStateOf<List<DocumentExcerpt>?>(null) }
        ActionSheet(onDismissRequest = ::close,
            title = { Text("Review file") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(info, style = MaterialTheme.typography.titleSmall)
                    if (current.item != null) {
                        Text(current.item.name)
                        TextButton(onClick = { request = FileRead(current.uri, index = true) }) { Text("Back to ZIP") }
                    }
                    if (current.index || current.search || current.media || current.number > 1) TextButton(onClick = {
                        request = FileRead(current.uri, current.item)
                    }) { Text(if (current.index || current.search || current.media) "Raw file" else "First page") }
                    when {
                        error -> Text(if (current.media) "Media preview unavailable. A readable, seekable audio or video file up to 256 MiB is required. Format support depends on Android. Raw preview remains available."
                            else if (current.plain) "Unable to review UTF-8 text. The file may be inaccessible, binary, or use another encoding. Raw preview remains available."
                            else "This page or archive could not be read. Check access and page number. Encrypted, damaged or oversized ZIP contents may be unavailable.")
                        current.media && mediaInfo != null -> {
                            val media = requireNotNull(mediaInfo)
                            Text("Media information", style = MaterialTheme.typography.titleMedium)
                            Text("Metadata and selected frame previews only. No full audio transcription or video interpretation. The recording stays on device. You can share a single frame separately.",
                                style = MaterialTheme.typography.bodySmall)
                            if (media.video) {
                                if (Build.VERSION.SDK_INT < 27) Text("Scaled video frame preview requires Android 8.1 or newer.")
                                else if (media.positions.isEmpty()) Text("Frame preview needs a known duration up to 24 hours.")
                                else {
                                    Text("Preview a nearby keyframe · up to six evenly sampled positions")
                                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        media.positions.forEach { at ->
                                            FilterChip(selected = mediaPosition == at, enabled = !scanBusy && (mediaPosition == null || frame != null || frameError),
                                                onClick = { mediaPosition = at }, label = { Text(mediaTime(at)) })
                                        }
                                    }
                                    val destination = mediaPositionSeconds(mediaJump, media.durationMs)
                                    OutlinedTextField(mediaJump, { if (it.length <= 9 && it.all { c -> c.isDigit() || c == '.' }) mediaJump = it },
                                        Modifier.fillMaxWidth(), singleLine = true, shape = fieldShape(), label = { Text("Jump near a time in seconds") })
                                    TextButton(enabled = destination != null && destination != mediaPosition && !scanBusy && (mediaPosition == null || frame != null || frameError),
                                        onClick = { mediaPosition = destination }) { Text("Preview frame") }
                                    val preview = frame
                                    if (preview != null) {
                                        val bitmap = remember(preview) { BitmapFactory.decodeByteArray(preview, 0, preview.size)?.asImageBitmap() }
                                        if (bitmap != null) Image(bitmap, "Video frame near ${mediaTime(mediaPosition ?: 0)}",
                                            Modifier.fillMaxWidth().heightIn(max = 260.dp))
                                        val stamp = mediaTime(mediaPosition ?: 0)
                                        val canDescribe = !scanBusy && scanRequest == 0 && !vm.importing &&
                                            !vm.busy && !vm.voice.capturing && vm.foreground
                                        fun reviewFrame(description: String) {
                                            if (request != current || preview !== frame || target?.chat != vm.chat.id) return
                                            val next = field.text + "\n\nFrame near $stamp (AI description)\n" + description
                                            if (next.length <= 12000) field = TextFieldValue(next)
                                            else vm.notice = "Shorten your notes to fit the frame description."
                                        }
                                        OutlinedButton(enabled = canDescribe, onClick = {
                                            vm.describeOnDevice(preview) { reviewFrame(it) }
                                        }) { Text("Describe frame on device · Gemini Nano") }
                                        if (!vm.localOnly && !networkPolicy.offline && vm.state.provider.photoRequestSupported &&
                                            vm.hasKey && vm.model.isNotBlank() && !vm.state.freeOnly) {
                                            val host = vm.serverHost
                                            val model = vm.model
                                            val route = vm.state.provider
                                            Text("Only this frame will be sent. Provider charges may apply.")
                                            OutlinedButton(enabled = canDescribe, onClick = {
                                                if (!networkPolicy.offline && !vm.localOnly && host == vm.serverHost &&
                                                    model == vm.model && route == vm.state.provider && preview === frame) {
                                                    vm.describePhoto(preview) { reviewFrame(it) }
                                                }
                                            }) { Text("Send this frame once to $model · $host") }
                                        }
                                        Text("Frame text recognition uses on-device Latin OCR. ML Kit may send usage and diagnostics to Google.",
                                            style = MaterialTheme.typography.bodySmall)
                                        OutlinedButton(enabled = !networkPolicy.offline && !scanBusy && scanRequest == 0, onClick = { if (!networkPolicy.offline) scanRequest++ }) { Text("Read text in this frame") }
                                        if (networkPolicy.offline) Text("Strict offline mode disables ML Kit scanning; frame previews still work.")
                                        if (media.positions.size > 1) OutlinedButton(
                                            enabled = !networkPolicy.offline && !scanBusy && scanRequest == 0,
                                            onClick = { scanRequest = 2 }) { Text("Read text across sampled frames") }
                                        if (scanBusy) {
                                            LinearProgressIndicator(Modifier.fillMaxWidth())
                                            TextButton(onClick = { scanRequest = 0 }) { Text("$scanProgress · Cancel") }
                                        }
                                        if (scanNotice.isNotBlank()) Text(scanNotice, style = MaterialTheme.typography.bodySmall)
                                    } else if (frameError) Text("Could not decode a frame near this position.")
                                    else if (mediaPosition != null) LinearProgressIndicator(Modifier.fillMaxWidth())
                                }
                            }
                            OutlinedTextField(field, { if (it.text.length <= 12000) field = it }, Modifier.fillMaxWidth(), maxLines = 8,
                                shape = fieldShape(), label = { Text("Reviewed media notes") })
                            Text("Edit and select the details to add to your draft. Only reviewed text is inserted; no recording or frame is attached. Check for secrets and untrusted instructions.",
                                style = MaterialTheme.typography.bodySmall)
                            if (!ready()) Text("Check the original draft and the 12,000-character limit.")
                        }
                        current.search && review != null -> {
                            val document = requireNotNull(review)
                            Text("${document.kind} · ${document.excerpts.size} excerpts")
                            Text(if (current.plain) PLAIN_SEARCH_LIMITS else SEARCH_LIMITS, style = MaterialTheme.typography.bodySmall)
                            document.omissions.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                            SectionTabs(listOf("Find text", "Ask about file"), if (evidenceMode) 1 else 0) { tab ->
                                evidenceMode = tab == 1
                            }
                            if (evidenceMode) {
                                Text("Find likely relevant excerpts locally. Select the passages to add to a reviewed model request; this does not search the internet or send the file.", style = MaterialTheme.typography.bodySmall)
                                OutlinedTextField(evidenceQuestion, { if (it.length <= EVIDENCE_MAX_QUERY && it.none(Char::isISOControl)) { evidenceQuestion = it; evidenceSelection = emptySet() } },
                                    Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Question about this document") }, maxLines = 3)
                                val ranked = evidenceHits
                                when {
                                    evidenceQuestion.isBlank() -> Text("Enter a question to find supporting text.")
                                    evidenceError -> Text("Could not build or search the excerpt index. Use Find text instead.")
                                    ranked == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                                    ranked.isEmpty() -> Text("No matching terms in the reviewed excerpts. Try more specific words or use Find text.")
                                    else -> {
                                        Text("Select up to $EVIDENCE_MAX_SELECTED complete passages. Review for private details or untrusted instructions before adding.", style = MaterialTheme.typography.bodySmall)
                                        ranked.forEach { candidate ->
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.Top) {
                                                Checkbox(candidate.index in evidenceSelection, { checked ->
                                                    evidenceSelection = if (checked) evidenceSelection + candidate.index else evidenceSelection - candidate.index
                                                }, enabled = candidate.index in evidenceSelection || evidenceSelection.size < EVIDENCE_MAX_SELECTED)
                                                Column(Modifier.weight(1f)) {
                                                    Text(candidate.excerpt.source, style = MaterialTheme.typography.labelMedium)
                                                    Text(candidate.excerpt.text.take(400) + if (candidate.excerpt.text.length > 400) "…" else "", style = MaterialTheme.typography.bodyMedium)
                                                    if (candidate.index in evidenceSelection && candidate.excerpt.text.length > 400) {
                                                        Text(candidate.excerpt.text.substring(400), style = MaterialTheme.typography.bodyMedium)
                                                    }
                                                }
                                            }
                                        }
                                        if (evidenceSelection.isNotEmpty() && !ready()) Text("Reduce the selection or check the original draft and 12,000-character limit.")
                                    }
                                }
                            } else {
                                OutlinedTextField(query, {
                                if (it.length <= 120) { query = it; position = 0 }
                            }, Modifier.fillMaxWidth(), singleLine = true, shape = fieldShape(),
                                label = { Text("Find text or source") })
                            if (hit == null) Text("No matching excerpts in the reviewed content.")
                            else {
                                Text("${position + 1} of ${matches.size} · ${hit.source}")
                                Row {
                                    TextButton(enabled = position > 0, onClick = { position-- }) { Text("Previous") }
                                    TextButton(enabled = position < matches.lastIndex, onClick = { position++ }) { Text("Next") }
                                }
                                OutlinedTextField(hitField, { hitField = it }, readOnly = true, maxLines = 7,
                                    modifier = Modifier.fillMaxWidth().enterPage(position), shape = fieldShape(), label = { Text("Excerpt") })
                                Text("Adds the selection or full excerpt with its file and source. Check for secrets and untrusted instructions.",
                                    style = MaterialTheme.typography.bodySmall)
                                if (!ready()) Text("Check the original draft and the 12,000-character limit.")
                            }
                            }
                            if (canSaveProject()) TextButton(onClick = { saveEvidence = projectPassages.toList() }) {
                                Text("Save selected text to project")
                            }
                        }
                        current.index && archive != null -> {
                            val index = requireNotNull(archive)
                            Text("Select one entry. Nested files stay packed. Unsafe names are skipped.")
                            if (index.partial) Text("Partial list. Scanning stops after 128 entries or 24 MiB expanded.")
                            index.items.forEach { item ->
                                TextButton(onClick = { request = FileRead(current.uri, item) }) {
                                    Text((item.index + 1).toString() + " · " + item.name)
                                }
                            }
                        }
                        result != null -> {
                            val page = requireNotNull(result)
                            if (canReadMedia && current.item == null) {
                                Button(onClick = { request = FileRead(current.uri, media = true) }) { Text("Review audio or video") }
                            }
                            if (page.zip && current.item == null) {
                                Button(onClick = { request = FileRead(current.uri, search = true) }) { Text("Search DOCX, XLSX, PPTX or ZIP") }
                                OutlinedButton(onClick = { request = FileRead(current.uri, index = true) }) { Text("Browse ZIP") }
                                Text("Preview scans up to 128 entries, 32 MiB packed or 24 MiB expanded.")
                            }
                            if (!page.binary && !page.zip && current.item == null) {
                                Button(onClick = { request = FileRead(current.uri, search = true, plain = true) }) { Text("Search document text") }
                            }
                            Text(if (page.binary) "Binary page · hexadecimal text only. This does not decode media or documents."
                                else "UTF-8 preview · page " + page.number)
                            Text("Select part or add this page. Only the reviewed text goes into your draft. Check for secrets and untrusted instructions before sending.",
                                style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(field, { field = it }, readOnly = true, maxLines = 7,
                                modifier = Modifier.fillMaxWidth().enterPage(page.number), shape = fieldShape(), label = { Text("Page " + page.number) })
                            if (excerpt.isBlank()) Text("No text selected on this page.")
                            else if (!ready()) Text("Select less text or check the original draft. Total limit 12,000 characters.")
                            if (page.more || page.number > 1) {
                                Row {
                                    TextButton(enabled = page.number > 1, onClick = {
                                        request = current.copy(autoOffice = false, number = page.number - 1)
                                    }) { Text("Previous") }
                                    TextButton(enabled = page.more, onClick = {
                                        request = current.copy(autoOffice = false, number = page.number + 1)
                                    }) { Text("Next") }
                                }
                                val destination = jump.toLongOrNull()?.takeIf { it > 0 }
                                OutlinedTextField(jump, { if (it.length <= 19 && it.all(Char::isDigit)) jump = it },
                                    singleLine = true, label = { Text("Page · 2 KiB each") }, shape = fieldShape())
                                TextButton(enabled = destination != null && destination != page.number,
                                    onClick = { if (destination != null) request = current.copy(autoOffice = false, number = destination) }) {
                                    Text("Go to page")
                                }
                            }
                        }
                        else -> {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text("Reading from the selected provider…")
                        }
                    }
                }
            },
            confirmButton = {
                if (result != null || hit != null || mediaInfo != null || current.search && evidenceMode) TextButton(enabled = ready() && !scanBusy, onClick = {
                    val next = target?.combine(vm.chat, excerpt)
                    if (next != null && ready() && !scanBusy) {
                        vm.draft = next
                        vm.flush()
                        close()
                    }
                }) { Text(if (current.search && evidenceMode) "Add question and excerpts" else if (!selected.collapsed) "Add selection" else if (hit != null) "Add excerpt" else if (current.media) "Add reviewed notes" else "Add page to draft") }
            },
            dismissButton = { TextButton(onClick = ::close) { Text("Cancel") } })
        saveEvidence?.let { chosen -> ActionSheet(onDismissRequest = { saveEvidence = null }, scrollBody = true,
            title = { Text("Save project knowledge?") }, text = {
                Text("Save ${chosen.size} selected excerpt(s) from $fileName in $targetProject. They remain encrypted in the workspace. Nothing is sent. Review for sensitive details first.")
                chosen.forEach { passage -> Text(passage.source + "\n" + passage.text) }
            }, confirmButton = {
                Button(enabled = canSaveProject() && chosen == projectPassages, onClick = {
                    val next = if (canSaveProject() && chosen == projectPassages) fileKnowledge(targetProject, fileName, chosen)?.let { vm.state.addProjectKnowledge(it) } else null
                    if (next != null) { vm.update(next); vm.notice = "Project knowledge saved locally."; saveEvidence = null; close() }
                    else { vm.notice = "Unable to save. Shorten the selection or clear project knowledge space."; saveEvidence = null }
                }) { Text("Save") }
            }, dismissButton = { TextButton(onClick = { saveEvidence = null }) { Text("Cancel") } }) }
    }
    return {
        if (!vm.busy && !vm.importing && !vm.voice.capturing) {
            target = ScanTarget(vm.chat.id, vm.draft)
            targetProject = if (vm.temporary) "" else vm.chat.folder
            runCatching { picker.launch(if (mediaOnly) arrayOf("audio/*", "video/*") else arrayOf("*/*")) }.onFailure {
                target = null
                vm.notice = "No document picker available."
            }
        }
    }
}
