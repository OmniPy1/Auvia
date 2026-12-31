package dev.auvia

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
internal fun CameraReview(vm: AuviaModel, target: ScanTarget, close: () -> Unit, photo: () -> Unit) {
    val context = LocalContext.current
    fun permitted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(permitted()) }
    var live by remember { mutableStateOf(false) }
    var front by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        allowed = it
        error = if (it) "" else "Camera access was declined. You can still choose a saved photo."
    }
    val active = vm.foreground && !networkPolicy.offline && allowed
    LaunchedEffect(active) {
        if (!active && live) {
            live = false
            result = ""
            error = "Camera stopped. Start again to resume."
        }
    }
    AuviaSheet(close) {
        SheetHeader(close) { Text(if (live) "Camera on · Live text" else "Camera") }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!allowed) {
                Text("Allow camera access to take a photo or read printed text. You choose when to start.")
                Button(onClick = { permission.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
            } else if (live && active) {
                key(front) {
                    LiveTextPreview(front, { result = it }, {
                        error = "Camera or text recognition unavailable. Try the other lens or a photo."
                        live = false
                        result = ""
                    })
                }
                Row {
                    Button(onClick = { live = false }) { Text("Freeze text") }
                    TextButton(onClick = { result = ""; front = !front }) { Text("Switch lens") }
                    TextButton(onClick = close) { Text("End") }
                }
                Text(result.ifBlank { "Aim at printed text" }, maxLines = 5)
            } else if (result.isNotBlank()) {
                Text("Camera off. Review the recognized text before inserting it. No image will be attached.")
                OutlinedTextField(value = result, onValueChange = { if (it.length <= 32000) result = it },
                    label = { Text("Recognized text") }, maxLines = 8, modifier = Modifier.fillMaxWidth())
                val next = target.combine(vm.chat, result)
                if (next == null) Text("Shorten the text to fit the draft.")
                Button(enabled = next != null && vm.foreground, onClick = {
                    val reviewed = target.combine(vm.chat, result)
                    if (reviewed != null && vm.foreground && !vm.busy && !vm.importing && !vm.voice.running) {
                        vm.draft = reviewed
                        vm.flush()
                        close()
                    }
                }) { Text("Add to draft") }
                TextButton(onClick = { result = "" }) { Text("Discard and start over") }
            } else {
                Button(enabled = vm.foreground, onClick = { if (permitted()) photo() else allowed = false }) {
                    Text("Take photo")
                }
                Text("Live text reads camera frames on this device. ML Kit may report usage diagnostics. Only reviewed text goes into your draft.")
                if (networkPolicy.offline) Text("Live recognition is disabled in strict offline mode.")
                Row {
                    Button(enabled = active, onClick = {
                        if (permitted()) { error = ""; live = true } else allowed = false
                    }) { Text("Start live text") }
                    TextButton(onClick = { front = !front }) { Text(if (front) "Use rear lens" else "Use front lens") }
                }
            }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun LiveTextPreview(front: Boolean, recognized: (String) -> Unit, failed: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val preview = remember(context) { PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FIT_CENTER
    } }
    AndroidView(factory = { preview }, modifier = Modifier.fillMaxWidth().height(240.dp))
    DisposableEffect(owner, preview, front) {
        val stopped = AtomicBoolean(false)
        val processing = AtomicBoolean(false)
        val executor = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val camera = LifecycleCameraController(context)
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        var after = 0L
        fun failure() = main.execute { if (!stopped.get()) failed() }
        try {
            camera.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            camera.cameraSelector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            camera.setImageAnalysisAnalyzer(executor) { frame ->
                try {
                    val now = SystemClock.elapsedRealtime()
                    if (!stopped.get() && now >= after && processing.compareAndSet(false, true)) {
                        networkPolicy.requireOnline()
                        after = now + 500
                        val bitmap = frame.toBitmap()
                        val input = InputImage.fromBitmap(bitmap, frame.imageInfo.rotationDegrees)
                        recognizer.process(input).addOnCompleteListener(main) { task ->
                            bitmap.recycle()
                            processing.set(false)
                            if (!stopped.get()) {
                                if (task.isSuccessful) recognized(task.result.text.trim().take(32000))
                                else failed()
                            }
                        }
                    }
                } catch (_: Exception) { failure() }
                finally { frame.close() }
            }
            preview.controller = camera
            camera.bindToLifecycle(owner)
            val init = camera.initializationFuture
            init.addListener({
                if (!stopped.get()) runCatching {
                    init.get()
                    check(camera.hasCamera(camera.cameraSelector))
                }.onFailure { failed() }
            }, main)
        } catch (_: Exception) { failure() }
        onDispose {
            stopped.set(true)
            camera.clearImageAnalysisAnalyzer()
            preview.controller = null
            camera.unbind()
            executor.shutdown()
            recognizer.close()
        }
    }
}
