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
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.*

internal data class PdfPageText(val pages: Int, val text: String)

// Takes ownership of the descriptor. Read one page on a worker thread without copying the document.
internal fun readPdfPage(descriptor: ParcelFileDescriptor, number: Int): PdfPageText {
    val (count, image) = descriptor.use { source ->
        PdfRenderer(source).use { pdf ->
            val count = pdf.pageCount
            require(count > 0)
            if (number !in 1..count) return PdfPageText(count, "")
            pdf.openPage(number - 1).use { page ->
                require(page.width > 0 && page.height > 0)
                val scale = 2048.0 / maxOf(page.width, page.height)
                val w = (page.width * scale).roundToInt().coerceIn(1, 2048)
                val h = (page.height * scale).roundToInt().coerceIn(1, 2048)
                val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    count to bitmap
                } catch (e: Exception) {
                    bitmap.recycle()
                    throw e
                }
            }
        }
    }
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        val task = recognizer.process(InputImage.fromBitmap(image, 0))
        // A timed-out task may still need the pixels.
        task.addOnCompleteListener { image.recycle() }
        val result = Tasks.await(task, 45, TimeUnit.SECONDS).text.trim()
        require(result.length <= 32000)
        return PdfPageText(count, result)
    } finally {
        recognizer.close()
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
        var page by remember { mutableStateOf("1") }
        var pages by remember { mutableStateOf<Int?>(null) }
        var result by remember { mutableStateOf("") }
        var message by remember { mutableStateOf("") }
        val selected = page.toIntOrNull() ?: 0
        val valid = selected in 1..(pages ?: Int.MAX_VALUE)
        val canInsert = !vm.importing && unchanged() && original?.combine(vm.chat, result) != null
        fun read() {
            if (!valid || !unchanged() || vm.importing) return
            scope.launch {
                vm.importing = true
                message = ""
                try {
                    val content = withContext(Dispatchers.IO) {
                        readPdfPage(requireNotNull(resolver.openFileDescriptor(uri, "r")), selected)
                    }
                    pages = content.pages
                    result = content.text
                    if (content.text.isBlank() && selected <= content.pages)
                        message = "No Latin text recognized. Try another page."
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    message = "Couldn’t read this page. Try a local, unlocked PDF with clear Latin text."
                } finally {
                    vm.importing = false
                }
            }
        }
        AlertDialog(onDismissRequest = ::close,
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            title = { Text("Scan PDF page") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Use trusted PDFs only. Each scan reads one page on this device. ML Kit sends usage and diagnostic metrics. Cloud storage may download your file.")
                    if (!unchanged()) Text("The conversation changed. Close this window and choose the PDF again.")
                    if (result.isEmpty()) {
                        OutlinedTextField(page, {
                            if (it.length <= 10 && it.all { c -> c in '0'..'9' }) {
                                page = it
                                message = ""
                            }
                        }, Modifier.fillMaxWidth(), singleLine = true, enabled = !vm.importing,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = fieldShape(), label = { Text(pages?.let { "Page of $it" } ?: "Page number") })
                        if (!valid) Text("Choose a valid page number.")
                        if (vm.importing) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else OutlinedButton(enabled = valid && unchanged(), onClick = ::read) { Text("Scan page") }
                    } else {
                        Text("Page $selected of $pages · Check for mistakes and unwanted instructions. Only the text below goes into the draft.")
                        OutlinedTextField(result, { if (it.length <= 32000) result = it },
                            Modifier.fillMaxWidth(), label = { Text("Recognized text") }, shape = fieldShape(), maxLines = 8)
                        if (!canInsert) Text("Fit the text and existing draft within 12,000 characters.")
                        TextButton(onClick = { result = "" }) { Text("Discard and choose another page") }
                    }
                    if (message.isNotEmpty()) Text(message)
                }
            },
            confirmButton = {
                TextButton(enabled = canInsert, onClick = {
                    if (unchanged() && !vm.importing) original?.combine(vm.chat, result)?.let {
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
