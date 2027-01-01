package dev.auvia

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.camera.core.CameraSelector
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
internal fun LiveLens(front: Boolean, compact: Boolean = false, failure: () -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val preview = remember(context) { PreviewView(context).apply {
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        scaleType = PreviewView.ScaleType.FIT_CENTER
    } }
    val backdrop = MaterialTheme.colorScheme.background.toArgb()
    AndroidView(factory = { preview }, update = { it.setBackgroundColor(backdrop) },
        modifier = Modifier.fillMaxWidth().height(if (compact) 104.dp else 166.dp).clip(MaterialTheme.shapes.large))
    DisposableEffect(owner, preview, front) {
        val stopped = AtomicBoolean(false)
        val executor = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val camera = LifecycleCameraController(context)
        var after = 0L
        fun fail() = main.execute { if (!stopped.get()) failure() }
        try {
            camera.setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            camera.cameraSelector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
            camera.setImageAnalysisAnalyzer(executor) { frame ->
                try {
                    val now = SystemClock.elapsedRealtime()
                    val sink = LiveCall.cameraSink
                    if (now >= after && sink != null && !stopped.get()) {
                        after = now + 1050
                        val raw = frame.toBitmap()
                        val transform = Matrix().apply {
                            val scale = minOf(1f, 1024f / maxOf(raw.width, raw.height))
                            postScale(scale, scale)
                            postRotate(frame.imageInfo.rotationDegrees.toFloat())
                        }
                        val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, transform, true)
                        try {
                            val output = ByteArrayOutputStream()
                            check(upright.compress(Bitmap.CompressFormat.JPEG, 70, output))
                            if (!stopped.get() && sink === LiveCall.cameraSink && currentFrame(SystemClock.elapsedRealtime(), now))
                                sink(output.toByteArray())
                        } finally {
                            if (upright !== raw) upright.recycle()
                            raw.recycle()
                        }
                    }
                } catch (_: Exception) { fail() }
                finally { frame.close() }
            }
            preview.controller = camera
            camera.bindToLifecycle(owner)
            val init = camera.initializationFuture
            init.addListener({
                if (!stopped.get()) runCatching {
                    init.get()
                    check(camera.hasCamera(camera.cameraSelector))
                }.onFailure { fail() }
            }, main)
        } catch (_: Exception) { fail() }
        onDispose {
            stopped.set(true)
            camera.clearImageAnalysisAnalyzer()
            preview.controller = null
            camera.unbind()
            executor.shutdown()
        }
    }
}
