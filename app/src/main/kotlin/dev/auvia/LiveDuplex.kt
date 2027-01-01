package dev.auvia

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.*
import android.media.audiofx.AcousticEchoCanceler
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

// Serializes microphone delivery and mute boundaries; a read begun before a
// mute/unmute cycle must never become a packet in the newly resumed stream.
internal class LiveMicGate {
    @Volatile var muted = false
        private set
    private var revision = 0L
    private var sent = false
    @Synchronized fun beginRead(): Long? = if (muted) null else revision
    @Synchronized fun deliver(token: Long, send: () -> Boolean): Boolean {
        if (muted || token != revision) return false
        val accepted = send()
        if (accepted) sent = true
        return accepted
    }
    @Synchronized fun setMuted(value: Boolean, flush: () -> Unit) {
        if (muted == value) return
        muted = value
        revision++
        if (value && sent) {
            sent = false
            flush()
        }
    }
}

internal class LiveDuplex(private val context: Context, private val failed: () -> Unit) {
    private val manager = requireNotNull(context.getSystemService(AudioManager::class.java))
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(attributes).setOnAudioFocusChangeListener { if (it < 0) failed() }.build()
    private val generation = AtomicInteger()
    private val queue = ArrayBlockingQueue<Pair<Int, ByteArray>>(64)
    private var microphone: AudioRecord? = null
    private var speaker: AudioTrack? = null
    private var echo: AcousticEchoCanceler? = null
    private var output: Thread? = null
    private var previousMode: Int? = null
    @Volatile private var closed = false
    private val micGate = LiveMicGate()
    val muted get() = micGate.muted

    fun setMuted(value: Boolean, flush: () -> Unit) {
        micGate.setMuted(value, flush)
        if (value) LiveMeter.clearMic()
    }

    fun start(rate: Int = 16000, send: (ByteArray) -> Boolean) {
        check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        check(manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        previousMode = manager.mode
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, rate,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            maxOf(rate * 2 / 5, AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)))
        microphone = mic
        check(mic.state == AudioRecord.STATE_INITIALIZED)
        if (AcousticEchoCanceler.isAvailable()) echo = AcousticEchoCanceler.create(mic.audioSessionId)?.apply { setEnabled(true) }
        val track = AudioTrack.Builder().setAudioAttributes(attributes)
            .setAudioFormat(AudioFormat.Builder().setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
            .setBufferSizeInBytes(maxOf(9600, AudioTrack.getMinBufferSize(24000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)))
            .build()
        speaker = track
        track.play()
        output = thread(name = "Auvia live playback") {
            try {
                while (!closed) {
                    val (id, data) = queue.take()
                    var offset = 0
                    while (!closed && generation.get() == id && offset < data.size) {
                        val n = track.write(data, offset, minOf(1920, data.size - offset))
                        check(n > 0)
                        if (!closed && generation.get() == id) {
                            LiveMeter.sample(data, offset, n)
                        }
                        offset += n
                    }
                }
            } catch (_: Exception) { if (!closed) failed() }
        }
        thread(name = "Auvia live speech") {
            val data = ByteArray(rate * 2 / 25)
            try {
                while (!closed) {
                    val readToken = micGate.beginRead()
                    if (readToken == null) {
                        if (mic.recordingState == AudioRecord.RECORDSTATE_RECORDING) mic.stop()
                        Thread.sleep(40)
                        continue
                    }
                    if (mic.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                        mic.startRecording()
                        check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING)
                    }
                    val n = mic.read(data, 0, data.size)
                    check(n > 0)
                    if (!closed) micGate.deliver(readToken) {
                        if (closed) false else send(data.copyOf(n)).also { accepted ->
                            if (accepted) LiveMeter.listen(data, n)
                        }
                    }
                }
            } catch (_: Exception) { if (!closed) failed() }
        }
    }

    fun playedFrames() = speaker?.playbackHeadPosition?.toLong() ?: 0L
    fun enqueue(data: ByteArray) {
        if (!closed && !queue.offer(generation.get() to data)) failed()
    }
    fun interrupt() {
        generation.incrementAndGet()
        LiveMeter.clear()
        queue.clear()
        if (!closed) speaker?.run { pause(); flush(); play() }
    }
    fun close() {
        closed = true
        LiveMeter.clear()
        output?.interrupt()
        queue.clear()
        runCatching { microphone?.stop() }
        runCatching { echo?.release() }
        runCatching { microphone?.release() }
        runCatching { speaker?.pause(); speaker?.flush(); speaker?.release() }
        if (android.os.Build.VERSION.SDK_INT >= 31) runCatching { manager.clearCommunicationDevice() }
        previousMode?.let { mode -> runCatching { manager.mode = mode } }
        manager.abandonAudioFocusRequest(focus)
    }
}


internal object LiveMeter {
    @Volatile private var speaker = 0f
    @Volatile private var mic = 0f
    @Volatile private var spokenAt = 0L
    @Volatile private var heardAt = 0L
    fun clear() { speaker = 0f; mic = 0f }
    fun clearMic() { mic = 0f }
    fun listen(bytes: ByteArray, count: Int) {
        mic = pcmStrength(bytes, 0, count)
        heardAt = android.os.SystemClock.uptimeMillis()
    }
    fun sample(bytes: ByteArray, start: Int, count: Int) {
        speaker = pcmStrength(bytes, start, count)
        spokenAt = android.os.SystemClock.uptimeMillis()
    }
    fun read(now: Long) = maxOf(if (now - spokenAt < 150) speaker else 0f,
        if (now - heardAt < 130) mic * .72f else 0f)
}

internal fun pcmStrength(bytes: ByteArray, start: Int, count: Int): Float {
    var energy = 0.0
    for (i in start until (start + count - 1) step 2) {
        val v = (bytes[i].toInt() and 255) or (bytes[i + 1].toInt() shl 8)
        energy += v.toDouble() * v
    }
    return (kotlin.math.sqrt(energy / maxOf(1, count / 2)) / 5500).toFloat().coerceAtMost(1f)
}
