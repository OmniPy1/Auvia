package dev.auvia

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.*
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.WindowManager
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

// A source change must not create a burst of images on the same Live socket.
internal class VideoClock {
    private var last: Long? = null
    @Synchronized fun accept(now: Long): Boolean {
        val previous = last
        if (previous != null && now - previous < 1000L) return false
        last = now
        return true
    }
}

internal enum class LiveSource { VOICE, CAMERA, SCREEN }

internal object LiveCall {
    var nativeTarget by mutableStateOf<LiveTarget?>(null)
    @Volatile var bridge: SelectedLive? = null
    var requestedRegion = PhotoRegion()
    var minimized by mutableStateOf(false)
    val expanded get() = ticket != null && !minimized
    var updateColors by mutableStateOf<((Int, Int, Boolean) -> Unit)?>(null)
    var source by mutableStateOf(LiveSource.VOICE)
    var switchSource by mutableStateOf<((LiveSource, Intent?, Boolean) -> Unit)?>(null)
    var photo: ((ByteArray) -> Boolean)? = null
    var ticket by mutableStateOf<String?>(null)
    var status by mutableStateOf("")
    var caption by mutableStateOf("")
    var spoken by mutableStateOf("")
    var muted by mutableStateOf(false)
    var paused by mutableStateOf(false)
    @Volatile var cameraSink: ((ByteArray) -> Unit)? = null
    val cameraMode get() = source == LiveSource.CAMERA
    var control: ((String) -> Unit)? = null
    fun end() {
        cameraSink = null
        control?.invoke("end")
        bridge?.close()
        bridge = null
        nativeTarget = null
        ticket = null
        caption = ""
        spoken = ""
    }
}

@android.annotation.TargetApi(34)
class ScreenReviewService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val frames = HandlerThread("Auvia screen frames")
    private val pointer by lazy { LivePointer(this) }
    private var region = PhotoRegion()
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    @Volatile private var reader: ImageReader? = null
    @Volatile private var audio: LiveDuplex? = null
    private var ticket: String? = null
    @Volatile private var socket: WebSocket? = null
    @Volatile private var ended = false
    @Volatile private var ready = false
    @Volatile private var pause = false
    @Volatile private var generation = 0
    private val offlineStop = java.io.Closeable { main.post { finish("Offline mode enabled.") } }
    private var started = false
    private var bridge: SelectedLive? = null
    private val videoClock = VideoClock()
    private var voiceOnly = false
    private var cameraMode = false
    private var receiverAdded = false
    private val lock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish("Screen locked. Session ended.")
    }
    private var primary = Color.WHITE
    @Volatile private var accent = Color.WHITE
    private var still = false
    private var callback: MediaProjection.Callback? = null
    private fun observer(owner: MediaProjection) = object : MediaProjection.Callback() {
        override fun onStop() { if (projection === owner) finish("Sharing stopped.") }
        override fun onCapturedContentResize(width: Int, height: Int) {
            if (projection === owner && !ended && display != null && width > 0 && height > 0)
                runCatching { attach(width, height) }.onFailure { finish("Screen size changed. Start a new session.") }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null || ended) { stopSelf(); return START_NOT_STICKY }
        if (started) {
            if (intent.getStringExtra("ticket") == ticket && intent.action != "start") action(intent.action.orEmpty())
            return START_NOT_STICKY
        }
        ticket = intent.getStringExtra("ticket")
        if (intent.action != "start" || ticket == null || ticket != LiveCall.ticket) {
            stopSelf()
            return START_NOT_STICKY
        }
        started = true
        try {
            val notifications = requireNotNull(getSystemService(NotificationManager::class.java))
            notifications.createNotificationChannel(NotificationChannel("auvia_live", "Auvia Live", NotificationManager.IMPORTANCE_LOW))
            check(notifications.areNotificationsEnabled() && requireNotNull(notifications.getNotificationChannel("auvia_live")).importance > 0)
            LiveCall.muted = false
            LiveCall.paused = false
            cameraMode = intent.getBooleanExtra("camera", false)
            voiceOnly = intent.getBooleanExtra("voiceOnly", false)
            bridge = LiveCall.bridge
            check((bridge != null) == intent.getBooleanExtra("selectedModel", false))
            LiveCall.control = ::action
            notifyCall()
            check(allowed())
            if (bridge?.target?.local != true) networkPolicy.registerSession(offlineStop)
            registerReceiver(lock, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
            receiverAdded = true
            primary = intent.getIntExtra("primary", Color.WHITE)
            accent = intent.getIntExtra("accent", Color.WHITE)
            still = intent.getBooleanExtra("still", false)
            LiveCall.updateColors = { color, tint, reduced ->
                primary = color
                accent = tint
                still = reduced
                pointer.recolor(color, tint, reduced)
            }
            if (!voiceOnly) openSource(intent.getParcelableExtra("grant", Intent::class.java), intent.getBooleanExtra("pointer", false))
            val selected = bridge
            if (selected != null) {
                ready = true
                if (!cameraMode && !voiceOnly) startFrames()
                LiveCall.switchSource = ::changeSource
                LiveCall.photo = { bytes -> ready && voiceOnly && selected.accept(bytes, true) }
                val limit = liveSessionMinutes(intent.getIntExtra("durationMinutes", 3))
                main.postDelayed({ finish("$limit-minute session limit reached.") }, limit * 60_000L)
                selected.start()
                return START_NOT_STICKY
            }
            check(intent.getBooleanExtra("explicitNativeLive", false))
            val destination = requireNotNull(LiveCall.nativeTarget)
            check(destination.native)
            openAi = destination.openAiLive
            LiveCall.status = "Connecting to ${destination.route.label}…"
            main.postDelayed({ if (!ready) finish("Live did not connect.") }, 20000)
            val minutes = liveSessionMinutes(intent.getIntExtra("durationMinutes", liveSessionOptions.first()))
            main.postDelayed({ finish("$minutes-minute session limit reached.") }, minutes * 60_000L)
            scope.launch {
                try {
                    val key = requireNotNull(ProviderKeys(applicationContext).read(destination.route, destination.host))
                    if (!ended && allowed() && LiveCall.ticket == ticket) connect(key, destination) else finish("Connection unavailable.")
                } catch (_: Exception) { finish("Check your selected key and connection.") }
            }
        } catch (_: Exception) { finish("Unable to share. Check microphone, notification and screen access.") }
        return START_NOT_STICKY
    }

    private fun releaseSource() {
        pause = true
        generation++
        LiveCall.cameraSink = null
        pointer.remove()
        val previous = projection
        projection = null
        callback?.let { runCatching { previous?.unregisterCallback(it) } }
        callback = null
        runCatching { display?.release() }
        display = null
        val previousReader = reader
        reader = null
        runCatching { previousReader?.close() }
        runCatching { previous?.stop() }
    }

    private fun openSource(grant: Intent?, bubble: Boolean) {
        if (cameraMode) {
            bindCamera()
        } else if (!voiceOnly) {
            region = LiveCall.requestedRegion
            val manager = requireNotNull(getSystemService(MediaProjectionManager::class.java))
            val owner = requireNotNull(manager.getMediaProjection(Activity.RESULT_OK, requireNotNull(grant)))
            projection = owner
            val listener = observer(owner)
            callback = listener
            owner.registerCallback(listener, main)
            if (!frames.isAlive) frames.start()
            if (bubble) pointer.show(primary, accent, still)
            if (ready) startFrames()
        }
    }

    private fun bindCamera() {
        val token = generation
        LiveCall.cameraSink = { jpeg -> if (ready && !pause) send(true, jpeg, token) }
    }

    private fun startFrames() {
        val bounds = requireNotNull(getSystemService(WindowManager::class.java)).maximumWindowMetrics.bounds
        attach(bounds.width(), bounds.height())
    }

    private fun changeSource(next: LiveSource, grant: Intent?, bubble: Boolean) {
        if (!ready || ended || ticket != LiveCall.ticket || next == LiveCall.source) return
        runCatching {
            check(allowed())
            releaseSource()
            cameraMode = next == LiveSource.CAMERA
            voiceOnly = next == LiveSource.VOICE
            LiveCall.source = next
            pause = false
            LiveCall.paused = false
            notifyCall()
            openSource(grant, bubble)
            bridge?.reset()
        }.onFailure { finish("Could not switch sharing. Call ended.") }
    }

    private fun allowed() = !ended && (bridge?.target?.local == true || !networkPolicy.offline) &&
        getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false &&
        getSystemService(PowerManager::class.java)?.isInteractive == true

    private fun notifyCall() {
        fun command(name: String) = PendingIntent.getService(this, name.hashCode(),
            Intent(this, ScreenReviewService::class.java).setAction(name).putExtra("ticket", ticket),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val source = if (cameraMode) "Camera" else "Screen"
        val notification = Notification.Builder(this, "auvia_live")
            .setSmallIcon(android.R.drawable.ic_menu_view).setOngoing(true).setOnlyAlertOnce(true)
            .setContentTitle("Auvia Live · " + (bridge?.name ?: "Google Gemini"))
            .setContentText((if (voiceOnly) "Voice only" else if (pause) "$source paused" else "$source shared") +
                (if (LiveCall.muted) " · Mic muted" else " · Mic on"))
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE))
            .addAction(android.R.drawable.ic_btn_speak_now, if (LiveCall.muted) "Unmute" else "Mute", command("mute"))
            .apply { if (!voiceOnly) this.addAction(android.R.drawable.ic_media_pause, if (pause) "Resume" else "Pause", command("pause")) }
            .addAction(android.R.drawable.ic_delete, "End", command("end"))
            .setDeleteIntent(command("end")).build()
        startForeground(8042, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
            (if (cameraMode || voiceOnly) 0 else ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION))
    }

    private fun action(name: String) {
        when (name) {
            "mute" -> {
                val muted = !LiveCall.muted
                audio?.setMuted(muted, ::flushMicrophone)
                LiveCall.muted = muted
                bridge?.reset()
            }
            "pause" -> {
                pause = !pause
                generation++
                if (cameraMode) {
                    if (pause) LiveCall.cameraSink = null else bindCamera()
                }
                LiveCall.paused = pause
                bridge?.reset()
            }
            else -> { finish("Session ended."); return }
        }
        runCatching { notifyCall() }.onFailure { finish("Sharing controls unavailable.") }
    }

    private fun attach(width: Int, height: Int) {
        val (w,h) = projectionSize(width,height)
        if (reader?.width == w && reader?.height == h) return
        generation++
        val crop = region
        val bounds = crop.bounds(w, h)
        val frameWidth = bounds.right - bounds.left
        val frameHeight = bounds.bottom - bounds.top
        val next = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
        val old = reader
        reader = next
        var after = 0L
        next.setOnImageAvailableListener({ source ->
            try {
                source.acquireLatestImage()?.use { image ->
                    val now = SystemClock.elapsedRealtime()
                    if (reader !== source || now < after || !ready || pause || !allowed()) return@use
                    val token = generation
                    after = now + 1050
                    val plane = image.planes.first()
                    check(plane.pixelStride == 4)
                    val pixels = packedRgba(plane.buffer, w, h, plane.rowStride, crop)
                    val frame = Bitmap.createBitmap(frameWidth, frameHeight, Bitmap.Config.ARGB_8888)
                    try {
                        frame.copyPixelsFromBuffer(pixels)
                        val canvas = Canvas(frame)
                        canvas.translate(-bounds.left.toFloat(), -bounds.top.toFloat())
                        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
                        pointer.point?.let { (x,y) ->
                            ink.color = accent
                            ink.strokeWidth = 5f
                            ink.style = Paint.Style.STROKE
                            canvas.drawCircle(x*w, y*h, minOf(w,h)*.04f, ink)
                        }
                        ink.style = Paint.Style.FILL
                        ink.color = Color.BLACK
                        canvas.drawRect(0f, 0f, w.toFloat(), h*.12f, ink)
                        canvas.drawRect(0f, h*.94f, w.toFloat(), h.toFloat(), ink)
                        val bytes = ByteArrayOutputStream()
                        check(frame.compress(Bitmap.CompressFormat.JPEG, 70, bytes))
                        if (reader === source && token == generation && !pause && currentFrame(SystemClock.elapsedRealtime(), now))
                            send(true, bytes.toByteArray(), token)
                    } finally { frame.recycle() }
                }
            } catch (_: Exception) { main.post { if (reader === source) finish("Screen capture stopped.") } }
        }, Handler(frames.looper))
        val dpi = resources.displayMetrics.densityDpi
        val existing = display
        if (existing == null) display = requireNotNull(projection?.createVirtualDisplay("Auvia Live", w, h, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, next.surface, null, main))
        else { existing.resize(w,h,dpi); existing.surface = next.surface }
        old?.close()
    }

    private fun send(video: Boolean, bytes: ByteArray, token: Int = generation): Boolean {
        if (!allowed()) { main.post { finish("Screen locked or offline.") }; return false }
        bridge?.let { selected ->
            return video && ready && !pause && token == generation &&
                videoClock.accept(SystemClock.elapsedRealtime()) && synchronized(selected) {
                    !ended && !pause && generation == token && selected.accept(bytes, false)
                }
        }
        val ws = socket ?: return false
        if (!ready || (video && (pause || token != generation)) || (!video && audio?.muted != false)) return false
        if (video && !videoClock.accept(SystemClock.elapsedRealtime())) return false
        val packet = if (openAi) RealtimeWire.packet(video, bytes) else LiveWire.packet(video, bytes)
        if (ended || (video && (pause || token != generation)) || (!video && audio?.muted != false)) return false
        if (ws.queueSize() > 512000 || !ws.send(packet)) {
            main.post { finish("Connection too slow. Session stopped.") }
            return false
        }
        return true
    }

    private fun flushMicrophone() {
        val ws = socket ?: return
        if (!ready || !allowed()) return
        if (ws.queueSize() > 512000 || !ws.send(if (openAi) RealtimeWire.clear() else LiveWire.audioStreamEnd()))
            main.post { finish("Connection too slow. Session stopped.") }
    }

    private fun beginAudio() {
        if (ended || ready) return
        try {
            val duplex = LiveDuplex(applicationContext) { main.post { finish("Audio stopped.") } }
            audio = duplex
            duplex.setMuted(LiveCall.muted, ::flushMicrophone)
            duplex.start(if (openAi) 24000 else 16000) { send(false, it) }
            ready = true
            if (!cameraMode && !voiceOnly) startFrames()
            LiveCall.switchSource = ::changeSource
            LiveCall.photo = { bytes -> ready && voiceOnly && send(true, bytes) }
            LiveCall.status = if (openAi) "Live with OpenAI" else "Live with Gemini"
        } catch (_: Exception) { finish("Microphone or playback unavailable.") }
    }

    private fun connect(key: String, destination: LiveTarget) {
        val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).pingInterval(15, TimeUnit.SECONDS).build()
        val request = if (openAi) okhttp3.Request.Builder()
            .url(RealtimeWire.endpoint(destination)).header("Authorization", "Bearer $key").build()
        else okhttp3.Request.Builder()
            .url("wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent")
            .header("x-goog-api-key", key).build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (allowed()) webSocket.send(if (openAi) RealtimeWire.setup() else LiveWire.setup()) else webSocket.cancel()
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) = onMessage(webSocket, bytes.utf8())
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (ended) return
                try {
                    val data = JSONObject(text)
                    if (openAi) {
                        main.post { realtimeEvent(webSocket, data) }
                        return
                    }
                    if (data.has("error")) {
                        val error = data.optJSONObject("error")
                        val code = error?.optInt("code", 0)?.takeIf { it in 100..599 }
                        val status = error?.optString("status").orEmpty()
                        main.post { finish(liveFailureMessage(code, status)) }
                        return
                    }
                    if (data.has("goAway")) {
                        main.post { finish("Gemini is ending this connection. Start a new call.") }
                        return
                    }
                    if (data.has("setupComplete")) main.post { beginAudio() }
                    val content = data.optJSONObject("serverContent") ?: return
                    val interrupted = content.optBoolean("interrupted")
                    val chunks = if (interrupted) emptyList() else LiveWire.audio(content)
                    val said = content.optJSONObject("inputTranscription")?.optString("text").orEmpty()
                    val heard = content.optJSONObject("outputTranscription")?.optString("text").orEmpty()
                    main.post {
                        if (ended) return@post
                        if (interrupted) runCatching { audio?.interrupt() }
                        for (chunk in chunks) audio?.enqueue(chunk)
                        if (said.isNotEmpty()) {
                            if (newTurn) { LiveCall.spoken = ""; LiveCall.caption = ""; newTurn = false }
                            LiveCall.spoken = (LiveCall.spoken + said).takeLast(1500)
                        }
                        if (heard.isNotEmpty()) LiveCall.caption = (LiveCall.caption + heard).takeLast(1500)
                        if (content.optBoolean("turnComplete") || interrupted) newTurn = true
                    }
                } catch (_: Exception) { main.post { finish("Unexpected Live response.") } }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                main.post { finish(if (openAi) "OpenAI connection failed. Check key, access and connection." else liveFailureMessage(response?.code)) }
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                main.post { finish(if (code == 1000) "${destination.route.label} disconnected." else
                    "${destination.route.label} disconnected (code $code). Start a new call.") }
            }
        })
    }

    private var newTurn = true
    private val playback = RealtimePlayback()
    @Volatile private var openAi = false
    private var speechItem = ""
    private fun realtimeEvent(ws: WebSocket, data: JSONObject) {
        if (ended || ws !== socket) return
        try {
            when (data.optString("type")) {
                "error" -> finish("OpenAI rejected the session. Check model access, transcription and quota.")
                "session.updated" -> beginAudio()
                "input_audio_buffer.speech_started" -> {
                    speechItem = data.getString("item_id")
                    val trim = playback.interrupt(audio?.playedFrames() ?: 0L)
                    audio?.interrupt()
                    if (trim != null) check(ws.send(trim))
                    LiveCall.spoken = ""
                    LiveCall.caption = ""
                }
                "conversation.item.input_audio_transcription.completed" ->
                    if (speechItem.isNotBlank() && data.optString("item_id") == speechItem)
                        LiveCall.spoken = data.getString("transcript").takeLast(1500)
                "response.created" -> {
                    playback.begin(data.getJSONObject("response").getString("id"))
                    LiveCall.caption = ""
                }
                "response.output_audio.delta" ->
                    playback.chunk(data, audio?.playedFrames() ?: 0L)?.let { audio?.enqueue(it) }
                "response.output_audio_transcript.delta" -> if (playback.accepts(data))
                    LiveCall.caption = (LiveCall.caption + data.getString("delta")).takeLast(1500)
                "response.done" -> if (data.getJSONObject("response").optString("status") == "failed")
                    finish("OpenAI could not complete the response.")
            }
        } catch (_: Exception) { finish("Realtime playback or connection failed.") }
    }
    private fun finish(message: String) {
        if (ended) return
        ended = true
        networkPolicy.unregisterSession(offlineStop)
        ready = false
        generation++
        main.removeCallbacksAndMessages(null)
        scope.cancel()
        socket?.cancel()
        socket = null
        bridge?.close()
        if (LiveCall.bridge === bridge) LiveCall.bridge = null
        bridge = null
        runCatching { audio?.close() }
        if (started) releaseSource()
        if (receiverAdded) runCatching { unregisterReceiver(lock) }
        if (frames.isAlive) frames.quitSafely()
        if (started && LiveCall.ticket == ticket) {
            LiveCall.cameraSink = null
            LiveCall.requestedRegion = PhotoRegion()
            LiveCall.updateColors = null
            LiveCall.switchSource = null
            LiveCall.photo = null
            LiveCall.control = null
            LiveCall.nativeTarget = null
            LiveCall.ticket = null
            LiveCall.status = message
            LiveCall.spoken = ""
            LiveCall.caption = ""
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    override fun onTaskRemoved(rootIntent: Intent?) { finish("Session closed.") }
    override fun onDestroy() { finish("Session ended."); super.onDestroy() }
}
