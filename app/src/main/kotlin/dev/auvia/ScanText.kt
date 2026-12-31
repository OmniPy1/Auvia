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
    fun matches(current: Conversation) = current.id == chat && current.draft == draft
    fun combine(current: Conversation, text: String): String? {
        if (!matches(current) || text.isBlank() || '\u0000' in text) return null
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
    var originalPhoto by mutableStateOf<ByteArray?>(null)
    var kind by mutableStateOf("photo")
    fun discard() {
        target = null
        review = null
        photo = null
        originalPhoto = null
        kind = "photo"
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
    opts.inSampleSize = (profileSample(opts.outWidth, opts.outHeight) / 2).coerceAtLeast(1)
    opts.inJustDecodeBounds = false
    val decoded = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts))
    val image = orientedImage(bytes, decoded, square = false)
    try {
        val output = ByteArrayOutputStream()
        for (quality in listOf(88, 75, 60, 45, 30)) {
            output.reset()
            check(image.compress(Bitmap.CompressFormat.JPEG, quality, output))
            if (output.size() in 32..(900 * 1024)) return output.toByteArray()
        }
        error("Image exceeds the JPEG limit")
    } finally {
        if (image !== decoded) image.recycle()
        decoded.recycle()
    }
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
        if (bitmap !== decoded) bitmap.recycle()
        decoded.recycle()
    }
}

internal class ScanActions(val photos: () -> Unit, val camera: () -> Unit, val screenshots: () -> Unit, val sharedImage: (Uri) -> Unit)

private data class ScanApproval(val photo: ByteArray, val route: Route, val host: String, val model: String, val target: ScanTarget)

@Composable
internal fun scanActions(vm: AuviaModel): ScanActions {
    val session = vm.scans
    val context = LocalContext.current.applicationContext
    fun read(uri: Uri?) {
        if (uri == null) { session.discard(); return }
        val target = session.target
        if (target == null || vm.busy || vm.importing || !target.matches(vm.chat)) {
            session.discard()
            vm.notice = "Scan interrupted. Choose the image again."
            return
        }
        vm.importing = true
        vm.viewModelScope.launch {
            try {
                val file = session.capture
                val photo = withContext(Dispatchers.IO) {
                    require(uri.scheme == "content")
                    val bytes = if (file != null) file.inputStream().use { profileBytes(it, 16 * 1024 * 1024) }
                        else requireNotNull(context.contentResolver.openInputStream(uri)).use { profileBytes(it, 16 * 1024 * 1024) }
                    shrinkJpeg(bytes)
                }
                if (target === session.target && target.matches(vm.chat)) {
                    session.originalPhoto = photo
                    session.photo = photo
                    session.review = ""
                } else session.discard()
            } catch (e: CancellationException) {
                session.discard()
                throw e
            } catch (_: Exception) {
                session.discard()
                vm.notice = "Couldn’t read this photo. Try a smaller JPEG, PNG or WebP."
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
    fun start(kind: String, launch: () -> Unit) {
        if (vm.importing || vm.busy || !vm.loaded) return
        session.discard()
        session.target = ScanTarget(vm.chat.id, vm.draft)
        session.kind = kind
        runCatching { launch() }.onFailure {
            session.discard()
            vm.notice = "No compatible camera or photo picker was available."
        }
    }
    session.review?.let { text ->
        val target = session.target
        val photo = session.photo
        if (target != null && photo != null) key(target, photo) {
            // Cancels a stale review rather than displaying a previous chat's photo.
            LaunchedEffect(vm.chat.id, vm.draft) {
                if (!target.matches(vm.chat) && target === session.target) session.discard()
            }
            val combined = target.combine(vm.chat, text)
            var crop by remember { mutableStateOf(false) }
            var region by remember { mutableStateOf(PhotoRegion()) }
            var approval by remember { mutableStateOf<ScanApproval?>(null) }
            var info by remember { mutableStateOf("") }
            fun usable() = target === session.target && photo === session.photo &&
                target.matches(vm.chat) && vm.foreground && !vm.busy && !vm.importing
            val available = usable()
            val ready = available && !networkPolicy.offline && !vm.localOnly &&
                vm.state.provider.photoRequestSupported && vm.hasKey && !vm.keyBusy &&
                vm.model.isNotBlank() && !vm.state.freeOnly
            val pending = approval
            if (pending != null) {
                ActionSheet(onDismissRequest = { approval = null },
                    title = { Text("Send selected image once?") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PhotoPreview(pending.photo)
                            Text(pending.model + " · " + pending.host + pending.route.chatPath)
                            Text("Only the previewed image and a description instruction are sent. No chat history is included. The provider may retain the image; charges may apply.")
                        }
                    },
                    confirmButton = { Button(enabled = ready && pending.photo === session.photo &&
                        pending.target === session.target && pending.route == vm.state.provider &&
                        pending.host == vm.serverHost && pending.model == vm.model, onClick = {
                        if (!ready || !usable() || pending.target !== session.target ||
                            pending.photo !== session.photo || pending.route != vm.state.provider ||
                            pending.host != vm.serverHost || pending.model != vm.model) return@Button
                        approval = null
                        vm.describePhoto(pending.photo) { described ->
                            if (target === session.target && pending.photo === session.photo &&
                                target.matches(vm.chat) && vm.foreground && session.review != null) {
                                session.review = listOf(session.review.orEmpty(), described)
                                    .filter(String::isNotBlank).joinToString("\n\n").take(32000)
                            }
                        }
                    }) { Text("Describe once") } },
                    dismissButton = { TextButton(onClick = { approval = null }) { Text("Back") } })
            } else {
                ActionSheet(onDismissRequest = session::discard,
                    title = { Text(if (session.kind == "screenshot") "Review screenshot" else "Review photo") },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PhotoPreview(photo, if (crop) region else PhotoRegion())
                            if (crop) {
                                PhotoRegionControls(region) { region = it }
                                Text("Shaded margins will be removed. Changing the region clears previously extracted text.",
                                    style = MaterialTheme.typography.bodySmall)
                                Row {
                                    TextButton(enabled = available, onClick = { crop = false }) { Text("Cancel crop") }
                                    Button(enabled = available, onClick = {
                                        if (!usable()) return@Button
                                        val selected = region
                                        vm.importing = true
                                        vm.viewModelScope.launch {
                                            try {
                                                val result = withContext(Dispatchers.IO) { croppedPhoto(photo, selected) }
                                                if (target === session.target && photo === session.photo && target.matches(vm.chat)) {
                                                    session.review = ""
                                                    crop = false
                                                    region = PhotoRegion()
                                                    session.photo = result
                                                }
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (_: Exception) { info = "Could not crop this image." }
                                            finally { vm.importing = false }
                                        }
                                    }) { Text("Use selection") }
                                }
                            } else {
                                Row {
                                    TextButton(enabled = available, onClick = { crop = true }) { Text("Select region") }
                                    if (session.originalPhoto !== photo) TextButton(enabled = available, onClick = {
                                        session.review = ""
                                        session.photo = session.originalPhoto
                                    }) { Text("Reset image") }
                                }
                                Text("Check extracted text and remove sensitive details before adding it to the draft.",
                                    style = MaterialTheme.typography.bodySmall)
                                OutlinedTextField(text, { if (it.length <= 32000) session.review = it },
                                    Modifier.fillMaxWidth(), shape = fieldShape(), label = { Text("Recognized text") },
                                    maxLines = 7, enabled = available)
                                if (combined == null && text.isNotBlank()) Text("Use the original draft and fit within 12,000 characters total.")
                                Text("Latin OCR runs locally; ML Kit may send usage diagnostics to Google.",
                                    style = MaterialTheme.typography.bodySmall)
                                OutlinedButton(enabled = available && !networkPolicy.offline, onClick = {
                                    if (!usable() || networkPolicy.offline) return@OutlinedButton
                                    vm.importing = true
                                    info = ""
                                    vm.viewModelScope.launch {
                                        try {
                                            val words = withContext(Dispatchers.IO) { recognizeImage(photo) }
                                            if (target === session.target && photo === session.photo &&
                                                target.matches(vm.chat) && vm.foreground && !networkPolicy.offline) {
                                                session.review = listOf(session.review.orEmpty(), words)
                                                    .distinct().filter(String::isNotBlank).joinToString("\n\n").take(32000)
                                            }
                                        } catch (e: CancellationException) {
                                            throw e
                                        } catch (_: Exception) { info = "No readable text, or this image could not be scanned." }
                                        finally { vm.importing = false }
                                    }
                                }) { Text("Extract text") }
                                OutlinedButton(enabled = available && !vm.voice.capturing, onClick = {
                                    if (!usable()) return@OutlinedButton
                                    vm.describeOnDevice(photo) { description ->
                                        if (target === session.target && photo === session.photo &&
                                            target.matches(vm.chat) && session.review != null) {
                                            session.review = listOf(session.review.orEmpty(), description)
                                                .filter(String::isNotBlank).joinToString("\n\n").take(32000)
                                        }
                                    }
                                }) { Text("Describe on device · Gemini Nano") }
                                Text("Review the description before adding it to any model’s draft.")
                                Button(enabled = ready, onClick = {
                                    approval = ScanApproval(photo, vm.state.provider, vm.serverHost, vm.model, target)
                                }) { Text("Describe with selected AI") }
                                if (!ready && !vm.importing) Text(
                                    if (networkPolicy.offline) "Strict offline mode blocks OCR and external vision requests."
                                    else "For cloud descriptions, choose a configured online vision model and allow charges.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            if (vm.importing) LinearProgressIndicator(Modifier.fillMaxWidth())
                            if (info.isNotBlank()) Text(info, color = MaterialTheme.colorScheme.error)
                            if (!target.matches(vm.chat)) Text("The draft changed. Discard and select the image again.")
                        }
                    },
                    confirmButton = { TextButton(enabled = combined != null && available && !crop, onClick = {
                        val next = target.combine(vm.chat, text)
                        if (next != null && usable()) {
                            vm.draft = next
                            vm.flush()
                            session.discard()
                        }
                    }) { Text("Add to draft") } },
                    dismissButton = { TextButton(onClick = session::discard) { Text("Discard") } })
            }
        }
    }
    var cameraTarget by remember { mutableStateOf<ScanTarget?>(null) }
    cameraTarget?.let { target ->
        if (target.matches(vm.chat) && !vm.busy && !vm.importing && !vm.voice.running) {
            CameraReview(vm, target, { cameraTarget = null }) {
                cameraTarget = null
                if (target.matches(vm.chat)) start("photo") { camera.launch(session.createCapture()) }
            }
        } else LaunchedEffect(target) { cameraTarget = null }
    }
    return ScanActions(
        { start("photo") { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } },
        { cameraTarget = ScanTarget(vm.chat.id, vm.draft) },
        { start("screenshot") { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } },
        { uri -> start("screenshot") { read(uri) } }
    )
}
