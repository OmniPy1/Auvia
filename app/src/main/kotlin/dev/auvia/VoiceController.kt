package dev.auvia

import android.Manifest
import android.app.Application
import android.content.*
import android.content.pm.PackageManager
import android.media.*
import android.media.audiofx.AcousticEchoCanceler
import android.os.*
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.*
import java.util.Locale
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

/** Main-thread session owner. Every callback is fenced by the session that created it. */
class VoiceController(private val app: Application) {
    private val main = Handler(Looper.getMainLooper())
    private val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private var focus: AudioFocusRequest? = null
    private var receiver: BroadcastReceiver? = null
    private var generation = 0L
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var pauseTimer: Runnable? = null
    private var deadline: Runnable? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var neuralJob: Job? = null
    private var player: AudioTrack? = null
    internal var paused by mutableStateOf(false)
        private set
    internal val canPause get() = player != null && (speaking || paused)
    internal val packReady get() = SpeechPack.CLASSIC in installedPacks
    internal var installedPacks by mutableStateOf<Set<SpeechPack>>(emptySet())
        private set
    internal var damagedPacks by mutableStateOf<Set<SpeechPack>>(emptySet())
        private set
    internal var packChecking by mutableStateOf(false)
        private set
    internal var packRemoving by mutableStateOf(false)
        private set
    internal var activePack by mutableStateOf<SpeechPack?>(null)
        private set
    internal var packProgress by mutableIntStateOf(-1)
        private set
    internal var packMessage by mutableStateOf("")
        private set
    private var installJob: Job? = null

    private suspend fun refreshPacks() {
        val (complete, present) = withContext(Dispatchers.IO) {
            SpeechPack.entries.filter { NeuralVoice.installed(app, it) }.toSet() to
                SpeechPack.entries.filter { NeuralVoice.hasFiles(app, it) }.toSet()
        }
        damagedPacks = (damagedPacks intersect present) + (present - complete)
        installedPacks = complete - damagedPacks
    }

    init { scope.launch { refreshPacks() } }

    internal fun verifyPack(pack: SpeechPack) {
        if (installJob?.isActive == true) return
        stop()
        activePack = pack
        packProgress = 0
        packChecking = true
        packMessage = ""
        installJob = scope.launch {
            try {
                NeuralVoice.verify(app, pack)
                damagedPacks -= pack
                refreshPacks()
                packMessage = "Model checksums verified. Voice settings are valid."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                damagedPacks += pack
                installedPacks -= pack
                packMessage = "Files failed verification. Download this pack again or remove it."
            } finally {
                packProgress = -1
                packChecking = false
            }
        }
    }

    internal fun installPack(remove: Boolean = false, pack: SpeechPack = SpeechPack.CLASSIC, unmeteredOnly: Boolean = false, ready: () -> Unit = {}) {
        if (installJob?.isActive == true) return
        activePack = pack
        if (!remove && networkPolicy.offline) { packMessage = OFFLINE_NOTICE; return }
        if (!remove && !voiceDownloadAllowed(app, unmeteredOnly)) { packMessage = UNMETERED_VOICE_NOTICE; return }
        stop()
        packProgress = 0
        packRemoving = remove
        packMessage = ""
        installJob = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (remove) NeuralVoice.remove(app, pack)
                    else NeuralVoice.install(app, pack, unmeteredOnly) { value ->
                        withContext(Dispatchers.Main.immediate) { packProgress = value }
                    }
                }
                damagedPacks -= pack
                refreshPacks()
                check((pack in installedPacks) != remove)
                ready()
            } catch (cancelled: CancellationException) {
                packMessage = "Download canceled."
                throw cancelled
            } catch (_: MeteredVoiceDownload) {
                packMessage = UNMETERED_VOICE_NOTICE
            } catch (_: Exception) {
                packMessage = if (remove) "Could not remove the pack. Stop audio and retry."
                    else "Could not install voices. Check storage and connection, then retry."
            } finally {
                packProgress = -1
                packRemoving = false
                // Cancellation can arrive just after the final rename. Reconcile the
                // library with disk rather than leaving a successful install hidden.
                withContext(NonCancellable) { refreshPacks() }
            }
        }
    }

    internal fun cancelPack() { installJob?.cancel() }

    internal var previewing by mutableStateOf(false)
        private set

    internal fun preview(text: String, prefs: VoicePrefs) {
        read(text, prefs)
        previewing = running
    }

    internal var sessionVisible by mutableStateOf(false)
    internal var caption by mutableStateOf("")
        private set
    internal var unfinished by mutableStateOf("")
        private set
    internal var playbackCompleted by mutableStateOf(false)
        private set
    internal var completedPlaybacks by mutableIntStateOf(0)
        private set
    internal var listening by mutableStateOf(false)
        private set
    internal var speaking by mutableStateOf(false)
        private set
    internal var cutIn by mutableStateOf(false)
        private set
    private var barge: Job? = null
    private var bargeToken = 0L
    private val retiringBarge = mutableSetOf<Job>()
    private var allowBarge = false
    internal var monitoringInterrupt by mutableStateOf(false)
        private set

    /** Only an explicitly selected foreground hands-free session may monitor playback. */
    internal fun setHandsFreeInterrupt(enabled: Boolean) {
        if (enabled == allowBarge) return
        allowBarge = enabled
        if (!enabled) stopBarge()
        else if (sessionVisible && speaking && !paused) player?.let { armBarge(generation, it) }
    }
    private val privateRoute = PrivatePlaybackRoute()
    private var routeListener: AudioRouting.OnRoutingChangedListener? = null
    internal var headsetPlayback by mutableStateOf(false)
        private set
    internal var level by mutableFloatStateOf(0f)
        private set
    internal var trace by mutableStateOf(FloatArray(32))
        private set
    internal var speechBeat by mutableIntStateOf(0)
        private set
    internal var speakers by mutableStateOf<List<Speaker>>(emptyList())
        private set
    internal var installPackage by mutableStateOf<String?>(null)
        private set
    internal var capturing by mutableStateOf(false)
        private set
    internal var awaitingWake by mutableStateOf(false)
        private set
    internal var ending by mutableStateOf(false)
        private set
    internal var partial by mutableStateOf("")
        private set
    internal var status by mutableStateOf("")
        private set
    internal var running by mutableStateOf(false)
        private set

    internal fun supportsDictation(): Boolean = Build.VERSION.SDK_INT >= 31 &&
        runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(app) }.getOrDefault(false)

    internal fun consumeCut() { cutIn = false }

    fun stop() {
        generation++
        cutIn = false
        allowBarge = false
        previewing = false
        playbackCompleted = false
        caption = ""
        unfinished = ""
        clearRoute()
        privateRoute.reset()
        neuralJob?.cancel()
        neuralJob = null
        player?.let { track -> runCatching { track.pause(); track.flush() } }
        player = null
        paused = false
        pauseTimer?.let { main.removeCallbacks(it) }
        pauseTimer = null
        deadline?.let { main.removeCallbacks(it) }
        deadline = null
        recognizer?.let {
            runCatching { it.cancel() }
            runCatching { it.destroy() }
        }
        recognizer = null
        tts?.let {
            runCatching { it.stop() }
            runCatching { it.shutdown() }
        }
        tts = null
        runCatching { java.io.File(app.cacheDir, "speech").listFiles()?.forEach { it.delete() } }
        receiver?.let { runCatching { app.unregisterReceiver(it) } }
        receiver = null
        focus?.let { runCatching { audio.abandonAudioFocusRequest(it) } }
        focus = null
        running = false
        listening = false
        speaking = false
        level = 0f
        trace = FloatArray(32)
        speechBeat = 0
        capturing = false
        awaitingWake = false
        ending = false
        partial = ""
        status = ""
    }

    fun close() {
        stop()
        clearPersonalCache()
        scope.cancel()
    }

    private fun fail(reason: String) {
        stop()
        status = reason
    }

    private fun timeout(ms: Long) {
        deadline?.let { main.removeCallbacks(it) }
        val session = generation
        val task = Runnable {
            if (session == generation) {
                if (awaitingWake) stop()
                else if (capturing) {
                    // Ask Android for its final result at the session limit instead of
                    // discarding a phrase that may be complete but not yet finalized.
                    if (!ending && recognizer != null) finishCapture() else finishRecognition(null)
                }
                else fail("Audio timed out. Try again or use text.")
            }
        }
        deadline = task
        main.postDelayed(task, ms)
    }

    private fun requestFocus(session: Long) {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener({ change ->
                if (change < 0 && session == generation) interruptAudio("Stopped when another app took audio focus.")
            }, main).build()
        check(audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        focus = request
        val route = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (session == generation) interruptAudio("Audio stopped after a route change.")
            }
        }
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(route, filter, Context.RECEIVER_NOT_EXPORTED)
        else app.registerReceiver(route, filter)
        receiver = route
    }

    internal fun refresh() = prepare(null, VoicePrefs())

    fun read(text: String, prefs: VoicePrefs) {
        val pack = SpeechPack.fromId(prefs.voiceName)
        if (pack != null || prefs.voiceName == PERSONAL_VOICE) {
            readNeural(text, prefs, pack)
        } else prepare(text, prefs)
    }

    internal fun togglePause() {
        val track = player ?: return
        if (!canPause) return
        try {
            if (paused) track.play() else track.pause()
            paused = !paused
            speaking = !paused
            status = if (paused) "Paused" else "Speaking"
            if (paused) stopBarge() else updateRoute(track, generation)
            timeout(if (paused) 300000 else 120000)
        } catch (_: Exception) {
            fail("Playback interrupted.")
        }
    }

    // Meter PCM at the playback head. Writes lead the speaker by up to a full
    // hardware buffer and arrive in bursts, which made the preview jump ahead.
    private class MeterClip(val start: Long, val samples: FloatArray, val phrase: String?)
    private fun meter(track: AudioTrack, session: Long, queue: ArrayDeque<MeterClip>) = scope.launch {
        val window = maxOf(1, track.sampleRate / 30)
        while (isActive && session == generation && player === track) {
            if (speaking && !paused) {
                val head = track.playbackHeadPosition.toLong() and 0xffffffffL
                while (queue.size > 1 && head >= queue[1].start) queue.removeFirst()
                queue.firstOrNull()?.let { clip ->
                    val pos = (head - clip.start).coerceIn(0L, clip.samples.size.toLong()).toInt()
                    val begin = (pos - window).coerceAtLeast(0)
                    level = speechLevel(clip.samples, begin, pos - begin)
                    trace = rollWave(trace, level)
                    clip.phrase?.let { caption = it }
                }
            }
            delay(33)
        }
    }

    internal fun previewPersonal(text: String, prefs: VoicePrefs, draft: ByteArray?, original: Boolean, onHeard: () -> Unit) {
        readNeural(text, prefs, null, draft, original, onHeard)
        previewing = running
    }

    private fun readNeural(text: String, prefs: VoicePrefs, pack: SpeechPack?,
                           draft: ByteArray? = null, original: Boolean = false, onHeard: (() -> Unit)? = null) {
        stop()
        val id = prefs.voiceName.substringAfter(':')
        if (pack != null && (id !in NeuralVoice.ids || pack !in installedPacks)) {
            fail("Install ${pack.title} in Voice › Voices or choose an Android voice.")
            return
        }
        val session = generation
        running = true
        status = "Preparing voice…"
        timeout(120000)
        neuralJob = scope.launch {
            try {
                val rate = if (original) 16000 else if (pack == null) 24000 else 44100
                val tone = PersonalTone(if (pack == null && !original) prefs.personalTone else 0)
                val track = AudioTrack.Builder().setAudioAttributes(attributes)
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(rate)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(maxOf(rate, AudioTrack.getMinBufferSize(rate,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)))
                    .setTransferMode(AudioTrack.MODE_STREAM).build()
                try {
                    player = track
                    if (pack == null && !original && (prefs.pitch != 100 || prefs.speed != 100)) {
                        track.playbackParams = PlaybackParams().allowDefaults()
                            .setPitch(prefs.pitch.coerceIn(80, 120) / 100f)
                            .setSpeed(prefs.speed.coerceIn(75, 130) / 100f)
                            .setAudioFallbackMode(PlaybackParams.AUDIO_FALLBACK_MODE_FAIL)
                    }
                    val queue = ArrayDeque<MeterClip>()
                    meter(track, session, queue)
                    // Bound lookahead so long responses never fill RAM with decoded audio.
                    coroutineScope {
                        val chunks = Channel<Pair<String, FloatArray>>(1)
                        launch(Dispatchers.Default) producer@{
                            try {
                                if (pack == null) {
                                    if (original) {
                                        val bytes = draft?.copyOf() ?: java.util.Base64.getDecoder()
                                            .decode(requireNotNull(personalRecord(app).read()))
                                        try { chunks.send("" to voiceReference(bytes)) }
                                        finally { bytes.fill(0) }
                                    } else speakPersonal(app, text, chunks, draft)
                                    return@producer
                                }
                                val language = pack.outputLanguage(prefs.neuralLanguage)
                                val phrases = voiceUtterances(text, language).iterator()
                                NeuralVoice.speak(app, text, id, prefs.speed, pack, language) { samples ->
                                    chunks.send(phrases.next() to samples)
                                }
                            } finally { chunks.close() }
                        }
                        var written = 0L
                        for ((phrase, samples) in chunks) {
                            ensureActive()
                            if (written == 0L) {
                                requestFocus(session)
                                track.play()
                                speaking = true
                                armPlayback(track, session)
                            }
                            tone.apply(samples)
                            queue.addLast(MeterClip(written, samples, phrase))
                            var start = 0
                            while (start < samples.size) {
                                ensureActive()
                                if (paused) { delay(40); continue }
                                val count = minOf(2205, samples.size - start)
                                val size = track.write(samples, start, count, AudioTrack.WRITE_NON_BLOCKING)
                                check(size >= 0)
                                if (size == 0) { delay(16); continue }
                                written += size
                                start += size
                                timeout(120000)
                            }
                        }
                        check(written > 0)
                        // Time stretching buffers a short tail. Feed silence to drain the last word.
                        if (pack == null && !original && (prefs.pitch != 100 || prefs.speed != 100)) {
                            val tail = FloatArray(rate / 5)
                            var offset = 0
                            while (offset < tail.size) {
                                ensureActive()
                                val n = track.write(tail, offset, tail.size - offset, AudioTrack.WRITE_NON_BLOCKING)
                                check(n >= 0)
                                if (n == 0) delay(15) else offset += n
                            }
                        }
                        while ((track.playbackHeadPosition.toLong() and 0xffffffffL) < written) delay(25)
                    }
                } finally {
                    if (session == generation) {
                        clearRoute()
                        player = null
                    }
                    track.release()
                }
                if (session == generation) {
                    stop()
                    playbackCompleted = true
                    completedPlaybacks++
                    onHeard?.invoke()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (session == generation) fail(if (pack == null) "My Voice unavailable. Check your recording under Voices." else "Couldn’t play this neural voice. Verify its pack in Voice › Voices, check audio, or try a shorter passage in the selected language.")
            } catch (_: LinkageError) {
                if (session == generation) fail("Neural speech is unavailable on this device. Choose an Android voice.")
            }
        }
    }

    private fun prepare(text: String?, prefs: VoicePrefs) {
        stop()
        val session = generation
        running = true
        status = "Checking installed voices…"
        timeout(15000)
        try {
            tts = TextToSpeech(app) { code ->
                // Android may call the listener synchronously before construction returns.
                main.post {
                    if (session != generation) return@post
                    try {
                        check(code == TextToSpeech.SUCCESS)
                        val engine = checkNotNull(tts)
                        installPackage = runCatching {
                            engine.defaultEngine?.takeIf { name ->
                                name.isNotBlank() && Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)
                                    .setPackage(name).resolveActivity(app.packageManager) != null
                            }
                        }.getOrNull()
                        val installed = engine.voices.orEmpty().filter { voice ->
                            !voice.isNetworkConnectionRequired &&
                                TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in voice.features.orEmpty()
                        }
                        speakers = installed.map { Speaker(it.name, it.locale, it.quality, it.latency) }
                            .distinctBy { it.id }
                            .sortedWith(compareBy<Speaker> { it.locale.displayName }.then(speakerOrder))
                        if (text == null) {
                            stop()
                            if (speakers.isEmpty()) status = "No installed offline speech voice was found."
                            return@post
                        }
                        val chosen = pickSpeaker(speakers, prefs.voiceName, Locale.getDefault())
                        if (chosen == null) {
                            fail("No matching offline voice. Choose another installed voice in Studio.")
                            return@post
                        }
                        val voice = installed.first { it.name == chosen.id }
                        check(engine.setVoice(voice) == TextToSpeech.SUCCESS)
                        check(engine.setPitch(prefs.pitch / 100f) == TextToSpeech.SUCCESS)
                        check(engine.setSpeechRate(prefs.speed / 100f) == TextToSpeech.SUCCESS)
                        check(engine.setAudioAttributes(attributes) == TextToSpeech.SUCCESS)
                        requestFocus(session)
                        speak(engine, text, session)
                    } catch (_: Exception) {
                        fail("The selected speech engine could not start. Check offline voices and audio focus.")
                    }
                }
            }
        } catch (_: Exception) {
            fail("Speech output is unavailable. Use text or install an offline speech engine.")
        }
    }

    private fun speak(engine: TextToSpeech, text: String, session: Long) {
        val parts = speechParts(text, minOf(800, TextToSpeech.getMaxSpeechInputLength()))
            .filter { it.isNotBlank() }
        val dir = java.io.File(app.cacheDir, "speech").apply { mkdirs() }
        var index = 0
        fun file() = java.io.File(dir, "part-$session-$index.wav")
        fun next() {
            if (session != generation) return
            if (index == parts.size) {
                stop()
                if (index > 0) {
                    playbackCompleted = true
                    completedPlaybacks++
                }
                return
            }
            speaking = false
            status = "Preparing voice…"
            caption = parts[index].take(150)
            file().delete()
            timeout(240000)
            val result = runCatching {
                engine.synthesizeToFile(parts[index], null, file(), index.toString())
            }.getOrNull()
            if (result != TextToSpeech.SUCCESS) fail("Playback failed. Check the selected voice.")
        }
        val listener = object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onAudioAvailable(utteranceId: String?, audio: ByteArray?) = Unit
            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                main.post {
                    if (session == generation && utteranceId == index.toString() && start in parts[index].indices && end > start) {
                        caption = parts[index].substring(start, minOf(end, parts[index].length)).ifBlank { caption }
                    }
                }
            }
            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                main.post { if (session == generation && utteranceId == index.toString()) stop() }
            }
            override fun onDone(utteranceId: String?) {
                main.post {
                    if (session != generation || utteranceId != index.toString()) return@post
                    val audioFile = file()
                    scope.launch {
                        val clip = withContext(Dispatchers.IO) {
                            try {
                                runCatching {
                                    require(audioFile.length() in 45L..MAX_SPEECH_WAV.toLong())
                                    decodeSpeechWav(audioFile.readBytes())
                                }.getOrNull()
                            } finally {
                                audioFile.delete()
                            }
                        }
                        if (session != generation || utteranceId != index.toString()) return@launch
                        if (clip == null || clip.samples.isEmpty()) {
                            fail("This voice did not produce playable audio.")
                            return@launch
                        }
                        playClip(session, clip) {
                            index++
                            next()
                        }
                    }
                }
            }
            @Deprecated("Fallback for older speech engines")
            override fun onError(utteranceId: String?) = reportError()
            override fun onError(utteranceId: String?, errorCode: Int) = reportError()
            private fun reportError() {
                main.post { if (session == generation) fail("Speech interrupted. Choose another voice.") }
            }
        }
        check(engine.setOnUtteranceProgressListener(listener) == TextToSpeech.SUCCESS)
        next()
    }

    // Let Android choose its current media output. Connected devices alone do not
    // prove that playback is routed to a headset.
    private fun armPlayback(track: AudioTrack, session: Long) {
        status = "Speaking"
        val listener = AudioRouting.OnRoutingChangedListener {
            if (session == generation && player === track && !paused) updateRoute(track, session)
        }
        routeListener = listener
        track.addOnRoutingChangedListener(listener, main)
        // A newly started track may not yet report a device. A route callback will follow.
        if (runCatching { track.routedDevice }.getOrNull() != null) updateRoute(track, session)
    }

    private fun updateRoute(track: AudioTrack, session: Long) {
        if (session != generation || player !== track) return
        val device = runCatching { track.routedDevice }.getOrNull()
        val headset = device?.let { isHeadsetType(it.type) } == true
        if (!privateRoute.observe(device?.id, headset)) {
            fail("Audio output changed. Playback stopped; choose your output and try again.")
            return
        }
        headsetPlayback = headset
        status = if (headset) "Speaking on headset" else "Speaking"
        if (!headset) stopBarge()
        else if (sessionVisible && allowBarge && !paused) armBarge(session, track)
    }

    private fun stopBarge() {
        bargeToken++
        barge?.let {
            it.cancel()
            retiringBarge.add(it)
        }
        barge = null
        retiringBarge.removeAll { it.isCompleted }
        monitoringInterrupt = false
    }

    private fun clearRoute() {
        stopBarge()
        routeListener?.let { listener ->
            player?.let { track -> runCatching { track.removeOnRoutingChangedListener(listener) } }
        }
        routeListener = null
        headsetPlayback = false
    }

    private fun isHeadsetType(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_WIRED_HEADSET || type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET || (Build.VERSION.SDK_INT >= 31 && type == AudioDeviceInfo.TYPE_BLE_HEADSET)

    private fun headsetRoute(track: AudioTrack): Boolean = runCatching {
        track.routedDevice?.let { isHeadsetType(it.type) } == true
    }.getOrDefault(false)

    // Avoid speaker echo causing an unintended question. Only monitor when output is
    // actually routed to a headset, never merely because one is connected.
    private fun armBarge(session: Long, track: AudioTrack) {
        stopBarge()
        if (!allowBarge || !sessionVisible || app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        val token = bargeToken
        fun active() = token == bargeToken && session == generation && sessionVisible &&
            allowBarge && speaking && !paused && player === track
        val prior = retiringBarge.toList()
        barge = scope.launch {
            prior.joinAll()
            delay(650)
            if (!active() || !headsetRoute(track)) return@launch
            monitoringInterrupt = true
            val triggered = try {
                withContext(Dispatchers.IO) {
                    withTimeoutOrNull(120_000L) {
                        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return@withTimeoutOrNull false
                        val rate = 16000
                        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                        if (min <= 0) return@withTimeoutOrNull false
                        val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate, AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT, maxOf(min * 2, 3200))
                        var echo: AcousticEchoCanceler? = null
                        try {
                            if (recorder.state != AudioRecord.STATE_INITIALIZED) return@withTimeoutOrNull false
                            echo = runCatching {
                                if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(recorder.audioSessionId)
                                else null
                            }.getOrNull()
                            runCatching { echo?.setEnabled(true) }
                            recorder.startRecording()
                            val buffer = ShortArray(1600)
                            val detector = BargeDetector()
                            var count = 0
                            while (isActive && headsetRoute(track)) {
                                val read = recorder.read(buffer, count, buffer.size - count, AudioRecord.READ_NON_BLOCKING)
                                if (read < 0) break
                                count += read
                                if (count == buffer.size) {
                                    var sum = 0.0
                                    for (sample in buffer) {
                                        val fraction = sample / 32768.0
                                        sum += fraction * fraction
                                    }
                                    if (detector.accept(kotlin.math.sqrt(sum / count))) return@withTimeoutOrNull true
                                    count = 0
                                }
                                delay(20)
                            }
                            false
                        } finally {
                            runCatching { recorder.stop() }
                            runCatching { echo?.release() }
                            recorder.release()
                        }
                    } == true
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false // Manual interruption remains available.
            } finally {
                if (token == bargeToken) monitoringInterrupt = false
            }
            // Release the recorder before starting SpeechRecognizer to avoid a mic race.
            if (triggered && active() && headsetRoute(track)) {
                barge = null
                stop()
                cutIn = true
            }
        }
    }

    private fun playClip(session: Long, clip: SpeechClip, done: () -> Unit) {
        neuralJob?.cancel()
        neuralJob = scope.launch {
            try {
            val track = AudioTrack.Builder().setAudioAttributes(attributes)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(clip.rate)
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(clip.rate, AudioTrack.getMinBufferSize(clip.rate,
                    AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)))
                .setTransferMode(AudioTrack.MODE_STREAM).build()
            try {
                player = track
                track.play()
                speaking = true
                armPlayback(track, session)
                var start = 0
                val samples = clip.samples
                meter(track, session, ArrayDeque<MeterClip>().apply { addLast(MeterClip(0L, samples, null)) })
                while (start < samples.size) {
                    ensureActive()
                    if (session != generation) return@launch
                    if (paused) { delay(40); continue }
                    val count = minOf(maxOf(1, clip.rate / 20), samples.size - start)
                    val size = track.write(samples, start, count, AudioTrack.WRITE_NON_BLOCKING)
                    check(size >= 0)
                    if (size == 0) { delay(16); continue }
                    start += size
                    timeout(120000)
                }
                while ((track.playbackHeadPosition.toLong() and 0xffffffffL) < start) {
                    if (session != generation) return@launch
                    delay(25)
                }
            } finally {
                if (player === track) {
                    clearRoute()
                    player = null
                }
                runCatching { track.release() }
            }
            if (session == generation) done()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (session == generation) fail("Playback failed. Check the selected voice.")
            }
        }
    }

    private fun interruptAudio(reason: String) {
        if (capturing && !awaitingWake) finishRecognition(null, reason = reason)
        else fail(reason)
    }

    private fun finishRecognition(final: String?, reason: String? = null, result: ((String) -> Unit)? = null) {
        val transcript = VoiceTranscript.resolve(final, partial)
        stop()
        if (transcript.finalText != null) {
            result?.invoke(transcript.finalText)
        } else {
            unfinished = transcript.unfinished
            status = reason ?: if (unfinished.isEmpty()) "No speech recognized. Your draft is unchanged."
                else "No final transcript"
        }
    }

    internal fun finishCapture() {
        if (!capturing || ending) return
        if (recognizer == null) { finishRecognition(null); return }
        ending = true
        pauseTimer?.let { main.removeCallbacks(it) }
        pauseTimer = null
        level = 0f
        listening = false
        status = "Finishing dictation…"
        timeout(10000)
        try {
            recognizer?.stopListening()
        } catch (_: Exception) {
            finishRecognition(null)
        }
    }

    internal fun dictate(prefs: VoicePrefs, wakeOnly: Boolean = false, result: (String) -> Unit) {
        stop()
        if (Build.VERSION.SDK_INT < 31 || !supportsDictation()) {
            fail("On-device speech recognition is unavailable. Use the keyboard.")
            return
        }
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            fail("Microphone access is off. Your draft is unchanged.")
            return
        }
        val session = generation
        awaitingWake = wakeOnly
        capturing = true
        running = true
        status = "Opening microphone…"
        timeout(if (wakeOnly) 12000L else 45000L)
        val prior = retiringBarge.toList()
        if (prior.isNotEmpty()) {
            // Manual interruption may cancel the monitor while it is still releasing AudioRecord.
            // Wait for its finally block before giving Android's recognizer the microphone.
            scope.launch {
                prior.joinAll()
                if (session == generation) startRecognition(session, prefs, wakeOnly, result)
            }
        } else startRecognition(session, prefs, wakeOnly, result)
    }

    private fun startRecognition(session: Long, prefs: VoicePrefs, wakeOnly: Boolean, result: (String) -> Unit) {
        if (session != generation || !capturing || ending) return
        if (Build.VERSION.SDK_INT < 31) {
            fail("On-device speech recognition is unavailable. Use the keyboard.")
            return
        }
        try {
            // A brief wake check must not interrupt media as soon as chat opens.
            if (!wakeOnly) requestFocus(session)
            val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
            this.recognizer = recognizer
            val endpoint = SpeechEndpoint(if (prefs.longPauses) 5000L else 3000L)
            fun scheduleEndpoint() {
                if (!prefs.autoStop || wakeOnly || ending || session != generation) return
                val remaining = endpoint.remaining(SystemClock.elapsedRealtime()) ?: return
                if (remaining == 0L) {
                    finishCapture()
                    return
                }
                // Only one callback is queued even on a fast RMS stream. Recheck
                // recently heard audio at that deadline before stopping.
                if (pauseTimer != null) return
                val task = Runnable {
                    if (session == generation && capturing && !ending) {
                        pauseTimer = null
                        scheduleEndpoint()
                    }
                }
                pauseTimer = task
                main.postDelayed(task, remaining)
            }
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (session == generation && !ending) {
                        listening = true
                        status = "Listening on device…"
                    }
                }
                override fun onBeginningOfSpeech() {
                    if (session == generation && !ending) {
                        endpoint.activity(SystemClock.elapsedRealtime())
                        listening = true
                        status = "Listening on device…"
                    }
                }
                override fun onRmsChanged(rmsdB: Float) {
                    if (session == generation && capturing && !ending) {
                        if (!wakeOnly && prefs.autoStop) endpoint.audio(rmsdB, SystemClock.elapsedRealtime())
                        level = visualLevel(rmsdB)
                        trace = rollWave(trace, level)
                    }
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
                override fun onEndOfSpeech() {
                    if (session != generation) return
                    ending = true
                    pauseTimer?.let { main.removeCallbacks(it) }
                    pauseTimer = null
                    level = 0f
                    listening = false
                    status = "Transcribing on device…"
                    if (!wakeOnly) timeout(10000)
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    if (session != generation || wakeOnly) return
                    val words = firstResult(partialResults)
                    if (!endpoint.partial(words, SystemClock.elapsedRealtime())) return
                    partial = words
                    scheduleEndpoint()
                }
                override fun onResults(results: Bundle?) {
                    if (session != generation) return
                    if (wakeOnly) {
                        // Never pass ambient speech to the chat, even if the phrase was embedded.
                        val matched = isChatWakePhrase(firstResult(results))
                        stop()
                        if (matched) result("Hey Auvia")
                        return
                    }
                    finishRecognition(firstResult(results)) { words ->
                        if (prefs.soundEffects) runCatching { audio.playSoundEffect(AudioManager.FX_KEY_CLICK) }
                        result(words)
                    }
                }
                override fun onError(error: Int) {
                    if (session != generation) return
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        if (wakeOnly) stop() else finishRecognition(null)
                        return
                    }
                    val reason = when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone access was denied."
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
                            "This language is unavailable offline. Select another in Studio."
                        else -> "On-device dictation failed. Use the keyboard or check installed language packs."
                    }
                    if (wakeOnly) fail(reason) else finishRecognition(null, reason = reason)
                }
            })
            recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.inputTag.ifBlank { Locale.getDefault().toLanguageTag() })
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, !wakeOnly)
                if (wakeOnly && Build.VERSION.SDK_INT >= 33) {
                    putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, arrayListOf("Hey Auvia"))
                }
                // Recognizers can ignore these hints. Keep the system default unless explicitly requested.
                if (!wakeOnly && prefs.longPauses) {
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1300L)
                }
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            })
        } catch (_: Exception) {
            fail("Cannot open the on-device microphone service. Check permissions or use the keyboard.")
        }
    }

    private fun firstResult(bundle: Bundle?): String =
        bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
}

internal class SpeechClip(val rate: Int, val samples: FloatArray)

internal fun speechLevel(samples: FloatArray, start: Int, count: Int): Float {
    if (count <= 0) return 0f
    var peak = 0f
    var index = start
    val end = minOf(samples.size, start + count)
    while (index < end) {
        peak = maxOf(peak, kotlin.math.abs(samples[index]))
        index += 8
    }
    return (peak * 3f).coerceIn(0f, 1f)
}

internal fun rollWave(previous: FloatArray, next: Float): FloatArray {
    val out = FloatArray(32)
    if (previous.size == 32) previous.copyInto(out, 0, 1, 32)
    out[31] = next.coerceIn(0f, 1f)
    return out
}

private const val MAX_SPEECH_WAV = 32 * 1024 * 1024

/** Decode bounded Android TTS WAV output, including stereo and float PCM. */
internal fun decodeSpeechWav(bytes: ByteArray): SpeechClip {
    require(bytes.size in 45..MAX_SPEECH_WAV)
    fun text(at: Int) = String(bytes, at, 4, Charsets.US_ASCII)
    require(text(0) == "RIFF" && text(8) == "WAVE")
    fun u32(at: Int) = (bytes[at].toInt() and 255) or ((bytes[at + 1].toInt() and 255) shl 8) or
        ((bytes[at + 2].toInt() and 255) shl 16) or ((bytes[at + 3].toInt() and 255) shl 24)
    fun u16(at: Int) = (bytes[at].toInt() and 255) or ((bytes[at + 1].toInt() and 255) shl 8)
    var pos = 12
    var rate = 0
    var channels = 0
    var bits = 0
    var format = 0
    var alignment = 0
    var dataStart = 0
    var dataSize = 0
    while (pos + 8 <= bytes.size) {
        val id = text(pos)
        val size = u32(pos + 4)
        val start = pos + 8
        require(size >= 0 && size <= bytes.size - start)
        if (id == "fmt " && size >= 16) {
            format = u16(start)
            channels = u16(start + 2)
            rate = u32(start + 4)
            alignment = u16(start + 12)
            bits = u16(start + 14)
        } else if (id == "data") {
            dataStart = start
            dataSize = size
        }
        pos = start + size + (size and 1)
    }
    require(rate in 8000..48000 && channels in 1..2)
    require((format == 1 && bits in listOf(8, 16, 24, 32)) || (format == 3 && bits == 32))
    val width = bits / 8
    require(alignment == width * channels && dataSize >= alignment && dataSize % alignment == 0)
    val frames = dataSize / alignment
    require(frames in 1..rate * 300)
    fun sample(at: Int): Float = when {
        format == 3 -> Float.fromBits(u32(at)).let { require(it.isFinite()); it.coerceIn(-1f, 1f) }
        bits == 8 -> ((bytes[at].toInt() and 255) - 128) / 128f
        bits == 16 -> u16(at).toShort() / 32768f
        bits == 24 -> ((u16(at) or (bytes[at + 2].toInt() shl 16))) / 8388608f
        else -> (u32(at) / 2147483648.0).toFloat()
    }
    return SpeechClip(rate, FloatArray(frames) { frame ->
        val at = dataStart + frame * alignment
        if (channels == 1) sample(at) else (sample(at) + sample(at + width)) * .5f
    })
}
