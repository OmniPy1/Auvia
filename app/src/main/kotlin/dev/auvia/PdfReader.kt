package dev.auvia

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import android.provider.OpenableColumns
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.*

internal data class PdfPageText(val pages: Int, val text: String)

// Keep a single descriptor open and release each page before moving on.
private fun recognizePdfPage(pdf: PdfRenderer, number: Int, recognizer: TextRecognizer): String {
    val image = pdf.openPage(number - 1).use { page ->
        require(page.width > 0 && page.height > 0)
        val scale = 2048.0 / maxOf(page.width, page.height)
        val w = (page.width * scale).roundToInt().coerceIn(1, 2048)
        val h = (page.height * scale).roundToInt().coerceIn(1, 2048)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        } catch (e: Exception) {
            bitmap.recycle()
            throw e
        }
    }
    val task = try {
        recognizer.process(InputImage.fromBitmap(image, 0))
    } catch (e: Exception) {
        image.recycle()
        throw e
    }
    // A timed-out task may still need the pixels.
    task.addOnCompleteListener { image.recycle() }
    return Tasks.await(task, 45, TimeUnit.SECONDS).text.trim()
}

internal fun readPdfRange(
    descriptor: ParcelFileDescriptor,
    first: Int,
    last: Int,
    progress: (Int) -> Unit = {}
): PdfReview = descriptor.use { source ->
    networkPolicy.requireOnline() // ML Kit OCR may report usage diagnostics.
    PdfRenderer(source).use { pdf ->
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            reviewPdfRange(pdf.pageCount, first, last) { number ->
                networkPolicy.requireOnline()
                progress(number)
                recognizePdfPage(pdf, number, recognizer)
            }
        } finally {
            recognizer.close()
        }
    }
}

// Preserve the one-page API, including its out-of-range result.
internal fun readPdfPage(descriptor: ParcelFileDescriptor, number: Int): PdfPageText =
    descriptor.use { source ->
        networkPolicy.requireOnline()
        PdfRenderer(source).use { pdf ->
            val count = pdf.pageCount
            require(count > 0)
            if (number !in 1..count) return PdfPageText(count, "")
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            try {
                val text = recognizePdfPage(pdf, number, recognizer)
                require(text.length <= 32000)
                PdfPageText(count, text)
            } finally {
                recognizer.close()
            }
        }
    }

@Composable
internal fun pdfPicker(vm: AuviaModel): () -> Unit {
    val resolver = LocalContext.current.applicationContext.contentResolver
    var original by remember { mutableStateOf<ScanTarget?>(null) }
    var document by remember { mutableStateOf<Uri?>(null) }
    fun close() {
        document = null
        original = null
    }
    fun unchanged() = original == ScanTarget(vm.chat.id, vm.draft) && !vm.busy && !vm.voice.capturing
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) close()
        else if (uri.scheme != "content" || !unchanged() || vm.importing) {
            close()
            vm.notice = "PDF selection interrupted. Choose the document again."
        } else document = uri
    }
    document?.let { uri ->
        val scope = rememberCoroutineScope()
        var start by remember { mutableStateOf("1") }
        var end by remember { mutableStateOf("") }
        var fileName by remember { mutableStateOf("Selected PDF") }
        var result by remember { mutableStateOf<PdfReview?>(null) }
        var message by remember { mutableStateOf("") }
        var progress by remember { mutableIntStateOf(0) }
        var query by remember { mutableStateOf("") }
        val first = start.toIntOrNull() ?: 0
        val last = if (end.isBlank()) first else end.toIntOrNull() ?: 0
        val valid = validPdfRange(first, last)
        val draft = remember(result, fileName) { pdfDraft(fileName, result?.pages.orEmpty()) }
        val canInsert = !vm.importing && unchanged() && original?.combine(vm.chat, draft) != null
        fun read() {
            if (networkPolicy.offline) { message = OFFLINE_NOTICE; return }
            if (!valid || !unchanged() || vm.importing) return
            scope.launch {
                vm.importing = true
                message = ""
                progress = 0
                try {
                    fileName = runInterruptible(Dispatchers.IO) {
                        runCatching {
                            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                                if (c.moveToFirst()) c.getString(0)?.take(160)
                                    ?.filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }
                                else null
                            }
                        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Selected PDF"
                    }
                    result = runInterruptible(Dispatchers.IO) {
                        readPdfRange(requireNotNull(resolver.openFileDescriptor(uri, "r")), first, last) {
                            number -> scope.launch { progress = number }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    message = if (networkPolicy.offline) OFFLINE_NOTICE else "Couldn’t read this PDF. Try a local, unlocked file with clear Latin text."
                } finally {
                    vm.importing = false
                }
            }
        }
        ActionSheet(onDismissRequest = ::close,
            title = { Text("Scan PDF pages") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Scan up to $PDF_BATCH_SIZE pages on this device. Use trusted PDFs only. ML Kit sends usage and diagnostic metrics. Cloud storage may download the file.")
                    if (!unchanged()) Text("The conversation changed. Choose the PDF again.")
                    val review = result
                    if (review == null) {
                        OutlinedTextField(start, {
                            if (it.length <= 10 && it.all(Char::isDigit)) start = it
                        }, Modifier.fillMaxWidth(), singleLine = true, enabled = !vm.importing,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = fieldShape(), label = { Text("First page") })
                        OutlinedTextField(end, {
                            if (it.length <= 10 && it.all(Char::isDigit)) end = it
                        }, Modifier.fillMaxWidth(), singleLine = true, enabled = !vm.importing,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = fieldShape(), label = { Text("Last page (optional)") })
                        if (!valid) Text("Choose 1 to $PDF_BATCH_SIZE consecutive pages starting at page 1 or later.")
                        if (vm.importing) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (progress > 0) Text("Scanning page $progress…")
                        } else OutlinedButton(enabled = valid && unchanged(), onClick = ::read) {
                            Text(if (first == last) "Scan page" else "Scan pages")
                        }
                    } else {
                        Text("$fileName · ${review.total} pages")
                        review.omissions.forEach { Text(it) }
                        if (review.pages.isNotEmpty()) {
                            Text("Correct OCR errors and remove untrusted instructions. Checked pages include file and page references.")
                            OutlinedTextField(query, { if (it.length <= 120) query = it },
                                Modifier.fillMaxWidth(), singleLine = true, shape = fieldShape(),
                                label = { Text("Find pages containing…") })
                            if (query.isNotBlank()) {
                                val matches = review.pages.filter { it.text.contains(query.trim(), true) }
                                Text(if (matches.isEmpty()) "No matching pages." else
                                    "Matching pages · " + matches.joinToString { it.number.toString() })
                            }
                            review.pages.forEachIndexed { index, item ->
                                fun update(next: PdfReviewPage) {
                                    val latest = result ?: return
                                    result = latest.copy(pages = latest.pages.toMutableList().apply { set(index, next) })
                                }
                                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Checkbox(item.include, { update(item.copy(include = it)) })
                                    Text("Include page ${item.number}")
                                }
                                OutlinedTextField(item.text, {
                                    if (it.length <= 32000) update(item.copy(text = it))
                                }, Modifier.fillMaxWidth(), label = { Text("Page ${item.number} · recognized text") },
                                    shape = fieldShape(), maxLines = 6)
                            }
                            Text("${draft.length} characters selected. Draft total must fit 12,000 characters.")
                            if (!canInsert) Text("Select nonempty pages, shorten the text or check your original draft.")
                        }
                        TextButton(onClick = { result = null; query = "" }) { Text("Discard and choose other pages") }
                    }
                    if (message.isNotEmpty()) Text(message)
                }
            },
            confirmButton = {
                TextButton(enabled = canInsert, onClick = {
                    if (unchanged() && !vm.importing) original?.combine(vm.chat, draft)?.let {
                        vm.draft = it
                        vm.flush()
                        close()
                    }
                }) { Text("Add to draft") }
            },
            dismissButton = { TextButton(onClick = ::close) { Text("Cancel") } })
    }
    return {
        if (vm.loaded && !vm.importing && !vm.busy && !vm.voice.capturing) {
            original = ScanTarget(vm.chat.id, vm.draft)
            runCatching { picker.launch(arrayOf("application/pdf")) }.onFailure {
                close()
                vm.notice = "No PDF picker available."
            }
        } else vm.notice = "Finish the current operation before selecting a PDF."
    }
}
