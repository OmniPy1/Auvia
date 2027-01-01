package dev.auvia

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.*
import android.os.SystemClock
import com.k2fsa.sherpa.onnx.*
import java.util.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs

internal const val PERSONAL_VOICE = "auvia:personal-en"
private const val SAMPLE_RATE = 16000
internal fun voiceReference(bytes: ByteArray): FloatArray {
    require(bytes.size in (SAMPLE_RATE * 10)..(SAMPLE_RATE * 24) && bytes.size % 2 == 0)
    val audio = FloatArray(bytes.size / 2) { i ->
        ((bytes[i*2].toInt() and 255) or (bytes[i*2+1].toInt() shl 8)) / 32768f
    }
    require(audio.count { abs(it) >= .995f } < audio.size / 100) { "Audio clipped" }
    require(audio.count { abs(it) > .012f } >= audio.size / 25) { "Too quiet" }
    return audio
}

internal fun personalRecord(context: Context) =
    SealedRecord(context.applicationContext, "my_voice_en_v1", "auvia.my.voice.en.v1")

internal suspend fun recordReference(context: Context, progress: (Int) -> Unit): ByteArray = withContext(Dispatchers.IO) {
    check(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
    val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
    check(min > 0)
    val recorder = AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT, maxOf(min, SAMPLE_RATE))
    val samples = ByteArray(20 * SAMPLE_RATE)
    try {
        recorder.startRecording()
        check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        val started = SystemClock.elapsedRealtime()
        var count = 0
        var last = -1
        while (count < samples.size) {
            ensureActive()
            check(SystemClock.elapsedRealtime() - started < 15000)
            val n = recorder.read(samples, count, minOf(3200, samples.size - count), AudioRecord.READ_NON_BLOCKING)
            check(n >= 0)
            count += n
            val seconds = count / (2 * SAMPLE_RATE)
            if (seconds != last) {
                last = seconds
                withContext(Dispatchers.Main.immediate) { progress(seconds) }
            }
            if (n == 0) delay(20)
        }
        voiceReference(samples).fill(0f)
        samples
    } catch (e: Exception) {
        samples.fill(0)
        throw e
    } finally {
        runCatching { recorder.stop() }
        recorder.release()
    }
}

internal fun VoicePrefs.withoutPersonalVoice() = copy(
    voiceName = if (voiceName == PERSONAL_VOICE) "" else voiceName,
    modelVoices = modelVoices.filterValues { it.id != PERSONAL_VOICE },
    favoriteSpeakers = favoriteSpeakers - PERSONAL_VOICE, recentSpeakers = recentSpeakers - PERSONAL_VOICE
)

private val synthesisLock = Mutex()
private var warmEngine: OfflineTts? = null
private val cleanup = CoroutineScope(SupervisorJob() + Dispatchers.Default)
private var expiry: Job? = null

private fun releaseEngine() {
    warmEngine?.release()
    warmEngine = null
}
internal suspend fun replaceReference(context: Context, value: String) = synthesisLock.withLock {
    expiry?.cancel()
    releaseEngine()
    personalRecord(context).write(value)
}
internal fun clearPersonalCache() {
    cleanup.launch { synthesisLock.withLock { expiry?.cancel(); releaseEngine() } }
}
internal suspend fun speakPersonal(context: Context, text: String, chunks: SendChannel<Pair<String, FloatArray>>) {
    synthesisLock.withLock {
        val bytes = Base64.getDecoder().decode(requireNotNull(personalRecord(context).read()))
        val sample = try { voiceReference(bytes) } finally { bytes.fill(0) }
        try {
            expiry?.cancel()
            val engine = warmEngine ?: personalEngine(context).also { warmEngine = it }
            try {
                check(engine.sampleRate() == 24000)
                val config = GenerationConfig(referenceAudio = sample, referenceSampleRate = SAMPLE_RATE)
                val job = currentCoroutineContext().job
                for (part in voiceUtterances(text, "en")) {
                    job.ensureActive()
                    var sent = false
                    val result = engine.generateWithConfigAndCallback(part, config) { pcm ->
                        if (!job.isActive) 0 else if (pcm.isEmpty()) 1 else {
                            try {
                                runBlocking(job) { chunks.send(part to pcm.copyOf()) }
                                sent = true
                                1
                            } catch (_: Exception) { 0 }
                        }
                    }
                    job.ensureActive()
                    if (!sent) {
                        check(result.samples.isNotEmpty())
                        chunks.send(part to result.samples)
                    }
                }
            } catch (failure: Throwable) {
                releaseEngine()
                throw failure
            } finally {
                if (warmEngine != null) expiry = cleanup.launch {
                    delay(30000)
                    synthesisLock.withLock { ensureActive(); releaseEngine() }
                }
            }
        } finally { sample.fill(0f) }
    }
}

internal fun personalEngine(context: Context): OfflineTts {
    val pocket = OfflineTtsPocketModelConfig(
        lmFlow = "pocket/lm_flow.int8.onnx", lmMain = "pocket/lm_main.int8.onnx",
        encoder = "pocket/encoder.onnx", decoder = "pocket/decoder.int8.onnx",
        textConditioner = "pocket/text_conditioner.onnx", vocabJson = "pocket/vocab.json",
        tokenScoresJson = "pocket/token_scores.json", voiceEmbeddingCacheCapacity = 1)
    return OfflineTts(context.assets, OfflineTtsConfig(model = OfflineTtsModelConfig(pocket = pocket, numThreads = 2)))
}
