package dev.auvia

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.viewModelScope
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*

class CaptureProvider : FileProvider()

internal data class ScanTarget(val chat: String, val draft: String) {
    fun combine(current: Conversation, text: String): String? {
        if (current.id != chat || current.draft != draft || text.isBlank() || '\u0000' in text) return null
        return listOf(draft, text.trim()).filter(String::isNotBlank).joinToString("\n\n").takeIf { it.length <= 12000 }
    }
}

// Never persist the selected photo, recognition result or draft binding in an Android state bundle.
internal class ScanSession(val app: Application) {
    val dir = File(app.cacheDir, "scans")
    var target: ScanTarget? = null
    var capture: File? = null
    var review by mutableStateOf<String?>(null)
    var photo by mutableStateOf<ByteArray?>(null)
    fun discard() {
        target = null
        review = null
        photo = null
        capture?.delete()
        capture = null
    }

    fun createCapture(): Uri {
        dir.mkdirs()
        val file = File.createTempFile("scan-", ".jpg", dir)
        capture = file
        return FileProvider.getUriForFile(app, app.packageName + ".capture", file)
    }

    fun removeAbandoned() {
        val oldest = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1)
        dir.listFiles()?.filter { it.name.startsWith("scan-") && it.lastModified() < oldest }?.forEach { it.delete() }
    }
}

internal fun shrinkJpeg(bytes: ByteArray): ByteArray {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    require(opts.outMimeType in listOf("image/jpeg", "image/png", "image/webp"))
    opts.inSampleSize = profileSample(opts.outWidth, opts.outHeight)
    opts.inJustDecodeBounds = false
    val decoded = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts))
    val image = orientedImage(bytes, decoded, square = false)
    val output = ByteArrayOutputStream()
    check(image.compress(Bitmap.CompressFormat.JPEG, 80, output))
    val jpeg = output.toByteArray()
    require(jpeg.size in 32..(900 * 1024))
    return jpeg
}

internal fun recognizeImage(bytes: ByteArray): String {
    networkPolicy.requireOnline() // ML Kit OCR may report usage diagnostics. Not a promise of device-wide isolation.
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
    require(opts.outMimeType in listOf("image/jpeg", "image/png", "image/webp"))
    opts.inSampleSize = (profileSample(opts.outWidth, opts.outHeight) / 2).coerceAtLeast(1)
    opts.inJustDecodeBounds = false
    val decoded = requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts))
    val bitmap = orientedImage(bytes, decoded, square = false)
    val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        val result = Tasks.await(client.process(InputImage.fromBitmap(bitmap,0)),45,TimeUnit.SECONDS)
        return result.text.trim().also { require(it.isNotEmpty() && it.length <= 32000) }
    } finally {
        client.close()
    }
}

internal class ScanActions(val photos: () -> Unit, val camera: () -> Unit)

@Composable
internal fun scanActions(vm: AuviaModel): ScanActions {
    val session = vm.scans
    val context = LocalContext.current.applicationContext
    fun read(uri: Uri?) {
        if (uri == null) { session.discard(); return }
        val target = session.target
        if (target == null || vm.busy || vm.importing || target.chat != vm.chat.id) {
            session.discard()
            vm.notice = "Scan interrupted. Choose the image again."
            return
        }
        vm.importing = true
        vm.viewModelScope.launch {
            try {
                val file = session.capture
                val pair = withContext(Dispatchers.IO) {
                    require(uri.scheme == "content")
                    val bytes = if (file != null) file.inputStream().use { profileBytes(it, 16 * 1024 * 1024) }
                        else requireNotNull(context.contentResolver.openInputStream(uri)).use { profileBytes(it, 16 * 1024 * 1024) }
                    shrinkJpeg(bytes) to if (networkPolicy.offline) "" else runCatching { recognizeImage(bytes) }.getOrDefault("")
                }
                if (networkPolicy.offline) vm.notice = "Image retained. OCR is disabled in strict offline mode."
                if (target == session.target && target.chat == vm.chat.id) {
                    session.photo = pair.first
                    session.review = pair.second
                } else session.discard()
            } catch (e: CancellationException) {
                session.discard()
                throw e
            } catch (_: Exception) {
                session.discard()
                vm.notice = "Couldn’t read this photo. Try a clear, smaller JPEG, PNG or WebP with Latin text."
            } finally {
                session.capture?.delete()
                session.capture = null
                vm.importing = false
            }
        }
    }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { read(it) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = session.capture?.let { FileProvider.getUriForFile(context, context.packageName + ".capture", it) }
        if (uri != null) context.revokeUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        if (ok && uri == null) vm.notice = "Scan interrupted. Take a new photo."
        read(uri.takeIf { ok })
    }
    fun start(launch: () -> Unit) {
        if (vm.importing || vm.busy || !vm.loaded) return
        session.discard()
        session.target = ScanTarget(vm.chat.id, vm.draft)
        runCatching { launch() }.onFailure {
            session.discard()
            vm.notice = "No compatible camera or photo picker was available."
        }
    }
    session.review?.let { text ->
        val combined = session.target?.combine(vm.chat, text)
        ActionSheet(onDismissRequest = session::discard,

            title = { Text("Review scanned text") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Check the words and remove unwanted instructions or sensitive details. Only this text will be added. Nothing is sent until you ask a model about the photo.")
                    OutlinedTextField(text, { if (it.length <= 32000) session.review = it },
                        Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Recognized text") }, maxLines = 9)
                    if (combined == null && text.isNotBlank()) Text("Use the original draft and fit within 12,000 characters total.")
                    val photo = session.photo
                    if (photo != null) {
                        Text("Describe sends a reduced JPEG and one instruction to the selected model. No chat is included. Charges may apply.")
                        val ready = !vm.localOnly && vm.state.provider.photoRequestSupported &&
                            vm.hasKey && vm.model.isNotBlank() && !vm.state.freeOnly
                        Text(if (ready) vm.model + " · " + vm.serverHost + vm.state.provider.chatPath
                            else "Choose a compatible vision model and allow charges in Online models.")
                        Button(enabled = ready && !vm.busy && !vm.importing, onClick = {
                            vm.describePhoto(photo) { described ->
                                val current = session.review.orEmpty()
                                if (session.review != null) {
                                    val combined = if (current.isBlank()) described else current + "\n\n" + described
                                    session.review = combined.take(32000)
                                }
                            }
                        }) { Text("Describe this photo") }
                    }
                }
            },
            confirmButton = { TextButton(enabled = combined != null && !vm.busy && !vm.importing, onClick = {
                val next = session.target?.combine(vm.chat, text)
                if (next != null && !vm.busy && !vm.importing) {
                    vm.draft = next
                    vm.flush()
                    session.discard()
                }
            }) { Text("Add to draft") } },
            dismissButton = { TextButton(onClick = session::discard) { Text("Discard") } })
    }
    return ScanActions(
        { start { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } },
        { start { camera.launch(session.createCapture()) } }
    )
}
