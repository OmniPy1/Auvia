package dev.auvia

import android.Manifest
import android.app.Application
import android.content.*
import android.content.pm.PackageManager
import android.media.*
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
    internal val canPause get() = neuralJob != null && (speaking || paused)
    internal var packReady by mutableStateOf(false)
        private set
    internal var packProgress by mutableIntStateOf(-1)
        private set
    internal var packMessage by mutableStateOf("")
        private set
    private var installJob: Job? = null

    init {
        scope.launch {
            packReady = withContext(Dispatchers.IO) { NeuralVoice.installed(app) }
        }
    }

    internal fun installPack(remove: Boolean = false, ready: () -> Unit = {}) {
        if (installJob?.isActive == true) return
        stop()
        packProgress = 0
        packMessage = ""
        installJob = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (remove) NeuralVoice.remove(app)
                    else NeuralVoice.install(app) { value -> packProgress = value }
                }
                packReady = withContext(Dispatchers.IO) { NeuralVoice.installed(app) }
                check(packReady != remove)
                ready()
            } catch (cancelled: CancellationException) {
                packMessage = "Download canceled."
                throw cancelled
            } catch (_: Exception) {
                packMessage = if (remove) "Could not remove the pack. Stop audio and retry."
                    else "Could not install voices. Check storage and connection, then retry."
            } finally {
                packProgress = -1
            }
        }
    }

    internal fun cancelPack() { installJob?.cancel() }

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
    internal var level by mutableFloatStateOf(0f)
        private set
    internal var speechBeat by mutableIntStateOf(0)
        private set
    internal var speakers by mutableStateOf<List<Speaker>>(emptyList())
        private set
    internal var installPackage by mutableStateOf<String?>(null)
        private set
    internal var capturing by mutableStateOf(false)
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

    fun stop() {
        generation++
        playbackCompleted = false
        caption = ""
        unfinished = ""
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
        receiver?.let { runCatching { app.unregisterReceiver(it) } }
        receiver = null
        focus?.let { runCatching { audio.abandonAudioFocusRequest(it) } }
        focus = null
        running = false
        listening = false
        speaking = false
        level = 0f
        speechBeat = 0
        capturing = false
        ending = false
        partial = ""
        status = ""
    }

    fun close() {
        stop()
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
                if (capturing) finishRecognition(null)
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
                if (change < 0 && session == generation) fail("Stopped when another app took audio focus.")
            }, main).build()
        check(audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        focus = request
        val route = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (session == generation) fail("Audio stopped after a route change.")
            }
        }
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(route, filter, Context.RECEIVER_NOT_EXPORTED)
        else app.registerReceiver(route, filter)
        receiver = route
    }

    internal fun refresh() = prepare(null, VoicePrefs())

    fun read(text: String, prefs: VoicePrefs) {
        if (prefs.voiceName.startsWith("supertonic:")) {
            readNeural(text, prefs)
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
            timeout(if (paused) 300000 else 120000)
        } catch (_: Exception) {
            fail("Playback interrupted.")
        }
    }

    private fun readNeural(text: String, prefs: VoicePrefs) {
        stop()
        val id = prefs.voiceName.substringAfter(':')
        if (id !in NeuralVoice.ids || !packReady) {
            fail("Install Supertonic 2 in Voice › Voices or choose an Android voice.")
            return
        }
        val session = generation
        running = true
        status = "Preparing voice…"
        timeout(120000)
        neuralJob = scope.launch {
            try {
                val track = AudioTrack.Builder().setAudioAttributes(attributes)
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(44100)
                        .setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setBufferSizeInBytes(maxOf(22052, AudioTrack.getMinBufferSize(44100,
                        AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)))
                    .setTransferMode(AudioTrack.MODE_STREAM).build()
                try {
                    player = track
                    // Bound lookahead so long responses never fill RAM with decoded audio.
                    coroutineScope {
                        val chunks = Channel<Pair<String, FloatArray>>(1)
                        launch(Dispatchers.Default) {
                            try {
                                // The decoder emits one buffer per normalized phrase.
                                val phrases = voiceSegments(text).iterator()
                                NeuralVoice.speak(app, text, id, prefs.speed) { samples ->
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
                                status = "Speaking"
                                speaking = true
                            }
                            var start = 0
                            while (start < samples.size) {
                                ensureActive()
                                if (paused) { delay(40); continue }
                                val count = minOf(2205, samples.size - start)
                                val size = track.write(samples, start, count, AudioTrack.WRITE_NON_BLOCKING)
                                check(size >= 0)
                                if (size == 0) { delay(16); continue }
                                if (start == 0) caption = phrase
                                var peak = 0f
                                for (i in start until start + size step 4) peak = maxOf(peak, kotlin.math.abs(samples[i]))
                                level = (peak * 3f).coerceIn(0f, 1f)
                                written += size
                                start += size
                                timeout(120000)
                            }
                        }
                        check(written > 0)
                        while ((track.playbackHeadPosition.toLong() and 0xffffffffL) < written) delay(25)
                    }
                } finally {
                    if (session == generation) player = null
                    track.release()
                }
                if (session == generation) {
                    stop()
                    playbackCompleted = true
                    completedPlaybacks++
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (session == generation) fail("Couldn’t play this neural voice. Check audio and try a shorter English passage.")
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
        var index = 0
        var lines = emptyList<String>()
        var line = 0
        var lineEnd = 0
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
            lines = speechParts(parts[index], 150)
            line = 0
            lineEnd = lines.first().length
            caption = lines.first()
            timeout(240000)
            val result = runCatching {
                engine.speak(parts[index], TextToSpeech.QUEUE_FLUSH, null, index.toString())
            }.getOrNull()
            if (result != TextToSpeech.SUCCESS) fail("Playback failed. Check the selected voice.")
        }
        val listener = object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                main.post {
                    if (session == generation && utteranceId == index.toString()) {
                        speaking = true
                        status = "Speaking"
                    }
                }
            }
            // Some engines only expose start and end. Range callbacks mark word boundaries,
            // not an audio amplitude measurement.
            override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                main.post {
                    if (session == generation && utteranceId == index.toString() && speaking) {
                        speechBeat++
                        while (start >= lineEnd && line < lines.lastIndex) {
                            caption = lines[++line]
                            lineEnd += caption.length
                        }
                    }
                }
            }
            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                main.post {
                    if (session == generation && utteranceId == index.toString()) stop()
                }
            }
            override fun onDone(utteranceId: String?) {
                main.post {
                    if (session == generation && utteranceId == index.toString()) {
                        index++
                        next()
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

    private fun finishRecognition(final: String?, result: ((String) -> Unit)? = null) {
        val transcript = VoiceTranscript.resolve(final, partial)
        stop()
        if (transcript.finalText != null) {
            result?.invoke(transcript.finalText)
        } else {
            unfinished = transcript.unfinished
            status = if (unfinished.isEmpty()) "No speech recognized. Your draft is unchanged."
                else "No final transcript"
        }
    }

    internal fun finishCapture() {
        if (!capturing || ending) return
        ending = true
        status = "Finishing dictation…"
        timeout(10000)
        try {
            recognizer?.stopListening()
        } catch (_: Exception) {
            finishRecognition(null)
        }
    }

    internal fun dictate(prefs: VoicePrefs, result: (String) -> Unit) {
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
        capturing = true
        running = true
        status = "Opening microphone…"
        timeout(45000)
        try {
            requestFocus(session)
            val recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
            this.recognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (session == generation && !ending) {
                        listening = true
                        status = "Listening on device…"
                    }
                }
                override fun onBeginningOfSpeech() {
                    if (session == generation && !ending) {
                        listening = true
                        status = "Listening on device…"
                    }
                }
                override fun onRmsChanged(rmsdB: Float) {
                    if (session == generation && !ending) level = visualLevel(rmsdB)
                }
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit
                override fun onEndOfSpeech() {
                    if (session != generation) return
                    ending = true
                    status = "Transcribing on device…"
                    timeout(10000)
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    if (session != generation) return
                    val words = firstResult(partialResults)
                    if (words.isBlank() || words == partial) return
                    partial = words
                    // Only a final result may be submitted. Ask for one on a stalled transcript,
                    // including on recognizers that disregard Android's silence hints.
                    if (!ending && prefs.autoStop) {
                        pauseTimer?.let { main.removeCallbacks(it) }
                        val task = Runnable {
                            if (session == generation && capturing && !ending) finishCapture()
                        }
                        pauseTimer = task
                        main.postDelayed(task, if (prefs.longPauses) 5000L else 3000L)
                    }
                }
                override fun onResults(results: Bundle?) {
                    if (session != generation) return
                    finishRecognition(firstResult(results)) { words ->
                        if (prefs.soundEffects) runCatching { audio.playSoundEffect(AudioManager.FX_KEY_CLICK) }
                        result(words)
                    }
                }
                override fun onError(error: Int) {
                    if (session != generation) return
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        finishRecognition(null)
                        return
                    }
                    fail(when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone access was denied."
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
                            "This language is unavailable offline. Select another in Studio."
                        else -> "On-device dictation failed. Use the keyboard or check installed language packs."
                    })
                }
            })
            recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.inputTag.ifBlank { Locale.getDefault().toLanguageTag() })
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                // Recognizers can ignore these hints. Keep the system default unless explicitly requested.
                if (prefs.longPauses) {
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
