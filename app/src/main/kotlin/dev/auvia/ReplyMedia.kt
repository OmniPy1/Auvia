package dev.auvia

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import okhttp3.OkHttpClient

private val mediaPattern = Regex("""^(!?)\[([^\]\n]{0,120})]\((https://[^()\s]{1,1500})\)$""")
internal fun mediaBlock(line: String): ReplyBlock.Media? {
    if (line.length !in 10..1640) return null
    val match = mediaPattern.matchEntire(line)
    val url = match?.groupValues?.get(3) ?: line
    if (!safeWebLink(url)) return null
    val uri = URI(url)
    val host = uri.host ?: return null
    if (!Route.CUSTOM.accepts("https://" + host)) return null
    val ext = uri.path.orEmpty().substringAfterLast('.', "").lowercase()
    val video = ext == "mp4" || ext == "webm"
    if (!video && ext !in setOf("jpg","jpeg","png","webp") && match?.groupValues?.get(1) != "!") return null
    return ReplyBlock.Media(url, match?.groupValues?.get(2).orEmpty().ifBlank { if (video) "Video" else "Image" }, video)
}

private val mediaClient by lazy {
    OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(65,TimeUnit.SECONDS)
        .addNetworkInterceptor { chain ->
            require(requireNotNull(chain.request().tag(AtomicBoolean::class.java)).compareAndSet(false,true))
            chain.proceed(chain.request())
        }.build()
}

private suspend fun fetchMedia(item: ReplyBlock.Media, dest: File) = coroutineScope {
    require(mediaBlock("![](" + item.link + ")")?.video == item.video)
    val max = if (item.video) 40L * 1024 * 1024 else 8L * 1024 * 1024
    val request = okhttp3.Request.Builder().url(item.link).tag(AtomicBoolean::class.java,AtomicBoolean()).build()
    val call = mediaClient.newCall(request)
    val task = async(Dispatchers.IO) {
        call.execute().use { response ->
            require(response.isSuccessful)
            val body = requireNotNull(response.body)
            val type = body.contentType()?.let { it.type + "/" + it.subtype }
            require(if (item.video) type in listOf("video/mp4","video/webm")
                else type in listOf("image/jpeg","image/png","image/webp"))
            require(body.contentLength() <= max)
            body.byteStream().use { input ->
                dest.outputStream().use { output ->
                    val buffer = ByteArray(32768)
                    var count = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        count += n
                        require(count <= max)
                        output.write(buffer,0,n)
                    }
                }
            }
        }
    }
    try {
        task.await()
    } finally {
        if (!task.isCompleted) call.cancel()
    }
}

private fun decodePreview(file: File): Bitmap {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, options)
    require(options.outWidth in 1..16384 && options.outHeight in 1..16384)
    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1440) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    options.inJustDecodeBounds = false
    return requireNotNull(BitmapFactory.decodeFile(file.absolutePath, options))
}

@Composable
internal fun LocalPicture(file: File) {
    val bitmap by produceState<Bitmap?>(null, file.path) {
        value = withContext(Dispatchers.IO) { runCatching { decodePreview(file) }.getOrNull() }
    }
    val ms = LocalStyle.current.transitionMs
    Box(Modifier.fillMaxWidth().heightIn(max = 320.dp).aspectRatio(1f), contentAlignment = Alignment.Center) {
        Crossfade(bitmap, animationSpec = tween(ms), label = "Saved image") { current ->
            if (current == null) Text("Image preview")
            else Image(current.asImageBitmap(), "Saved image", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
    }
}

@Composable
internal fun ReplyMedia(item: ReplyBlock.Media, settled: Boolean): Unit = key(item.link) {
    val dir = LocalContext.current.cacheDir
    val ms = LocalStyle.current.transitionMs
    var review by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var video by remember { mutableStateOf<File?>(null) }
    var failed by remember { mutableStateOf(false) }
    var prepared by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<VideoView?>(null) }
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(life) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) player?.pause()
        }
        life.addObserver(observer)
        onDispose { life.removeObserver(observer); player?.stopPlayback() }
    }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        val file = File(dir, "reply-" + java.util.UUID.randomUUID() + if (item.video) ".video" else ".img")
        try {
            fetchMedia(item, file)
            if (item.video) {
                video = file
                awaitCancellation()
            } else bitmap = withContext(Dispatchers.IO) { decodePreview(file) }
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { failed = true }
        finally { withContext(NonCancellable + Dispatchers.IO) { file.delete() } }
    }
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentAlignment = Alignment.Center) {
            val state = when {
                failed -> "error"
                bitmap != null -> "image"
                video != null -> "video"
                active -> "loading"
                else -> "idle"
            }
            Crossfade(state, Modifier.fillMaxSize(), animationSpec = tween(ms), label = "Media reveal") { phase ->
                Box(Modifier.fillMaxSize(),contentAlignment = Alignment.Center) {
                    when (phase) {
                        "image" -> bitmap?.let { Image(it.asImageBitmap(), item.caption, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                        "video" -> {
                            AndroidView(factory = { context ->
                                VideoView(context).apply {
                                    player = this
                                    setMediaController(MediaController(context).also { it.setAnchorView(this) })
                                    setOnPreparedListener { it.seekTo(1); prepared = true }
                                    setOnCompletionListener { prepared = true }
                                    setOnErrorListener { _,_,_ -> failed = true; true }
                                    setVideoPath(requireNotNull(video).absolutePath)
                                }
                            }, modifier = Modifier.fillMaxSize())
                            if (prepared) Button(onClick = { player?.start(); prepared = false }) { Text("Play video") }
                        }
                        "loading" -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            TextButton(onClick = { active = false }) { Text("Cancel") }
                        }
                        "error" -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Preview unavailable", Modifier.padding(8.dp))
                            TextButton(onClick = {
                                player?.stopPlayback()
                                player = null
                                video = null
                                prepared = false
                                active = false
                                failed = false
                                review = true
                            }) { Text("Review again") }
                        }
                        else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(item.caption, maxLines = 2, modifier = Modifier.padding(horizontal = 12.dp))
                            Text(URI(item.link).host, style = MaterialTheme.typography.labelMedium)
                            TextButton(enabled = settled, onClick = { review = true }) { Text(if (item.video) "Review video" else "Review image") }
                        }
                    }
                }
            }
        }
    }
    if (review) ActionSheet(onDismissRequest = { review = false }, scrollBody = true,
        title = { Text("Load media once?") },
        text = { Column {
            Text(item.link)
            Text("This site will see the request. No chat or provider key is attached.")
            Text(if (item.video) "Video limit 40 MB. Playback starts when you tap Play." else "Image limit 8 MB.")
        } },
        confirmButton = { Button(onClick = { review = false; active = true }) { Text("Load once") } },
        dismissButton = { TextButton(onClick = { review = false }) { Text("Cancel") } })
}
