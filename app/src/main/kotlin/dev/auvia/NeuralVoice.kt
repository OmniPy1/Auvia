package dev.auvia

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Only an explicit install contacts Hugging Face. Neither the text nor voice selection enters a URL. */
internal object NeuralVoice {
    private const val revision = "75e6727618a02f323c720cba9478152d4bc16ca4"
    private const val repo = "https://huggingface.co/Supertone/supertonic-2"
    const val licenseUrl = "$repo/blob/$revision/LICENSE"
    val ids = (1..5).map { "F$it" } + (1..5).map { "M$it" }
    private val mutex = Mutex()
    private fun home(context: Context) = File(context.noBackupFilesDir, "supertonic2-$revision")
    private val graphs = mapOf(
        "duration_predictor" to "6d556b3691165c364be91dc0bd894656b5949f5acd2750d8ec2f954010845011",
        "text_encoder" to "dd5f535ed629f7df86071043e15f541ce1b2ab7f1bdbce4c7892b307bca79fa3",
        "vector_estimator" to "105e9d66fd8756876b210a6b4aa03fc393b1eaca3a8dadcc8d9a3bc785c86a35",
        "vocoder" to "19bd51f47a186069c752403518a40f7ea4c647455056d2511f7249691ecddf7c"
    )
    private val config = listOf("LICENSE", "onnx/unicode_indexer.json") + ids.map { "voice_styles/$it.json" }
    fun installed(context: Context): Boolean = home(context).isDirectory

    suspend fun remove(context: Context) = withContext(Dispatchers.IO) {
        mutex.withLock {
            check(home(context).deleteRecursively())
            check(File(context.noBackupFilesDir, "supertonic.part").deleteRecursively())
        }
    }

    suspend fun install(context: Context, progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (installed(context)) {
                progress(100)
                return@withLock
            }
            val staging = File(context.noBackupFilesDir, "supertonic.part")
            check(staging.deleteRecursively() && staging.mkdir())
            try {
                if (staging.usableSpace < 325_000_000L) throw IOException("Storage low")
                val client = OkHttpClient.Builder()
                    .followSslRedirects(false)
                    .readTimeout(45, TimeUnit.SECONDS)
                    .callTimeout(15, TimeUnit.MINUTES)
                    .addNetworkInterceptor { chain ->
                        val url = chain.request().url
                        check(url.isHttps && (url.host == "huggingface.co" ||
                            url.host.endsWith(".huggingface.co") || url.host.endsWith(".hf.co")))
                        chain.proceed(chain.request())
                    }.build()
                var total = 0L
                var last = -1
                suspend fun fetch(path: String, digest: String? = null) {
                    currentCoroutineContext().ensureActive()
                    val sha = MessageDigest.getInstance("SHA-256")
                    val request = Request.Builder().url("$repo/resolve/$revision/$path").build()
                    val target = File(staging, path.substringAfterLast('/'))
                    client.newCall(request).execute().use { response ->
                        check(response.isSuccessful) { "HTTP ${response.code} for $path" }
                        val stream = checkNotNull(response.body).byteStream()
                        target.outputStream().buffered().use { output ->
                            val buffer = ByteArray(65536)
                            var length = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val count = stream.read(buffer)
                                if (count < 0) break
                                length += count
                                total += count
                                check(total <= 300_000_000L && length <= (if (digest == null) 600_000L else 280_000_000L))
                                sha.update(buffer, 0, count)
                                output.write(buffer, 0, count)
                                val percent = (total / 2_670_000L).toInt().coerceAtMost(99)
                                if (percent != last) {
                                    last = percent
                                    progress(percent)
                                }
                            }
                            check(length > 0)
                        }
                    }
                    if (digest != null) check(sha.digest().joinToString("") {
                        (it.toInt() and 255).toString(16).padStart(2, '0')
                    } == digest) { "Voice model failed integrity check" }
                }
                config.forEach { fetch(it) }
                readIndex(staging)
                ids.forEach { readStyle(staging, it) }
                graphs.forEach { (name, hash) -> fetch("onnx/$name.onnx", hash) }
                currentCoroutineContext().ensureActive()
                check(staging.renameTo(home(context)))
                progress(100)
            } finally {
                staging.deleteRecursively()
            }
        }
    }

    private fun readIndex(dir: File): IntArray {
        val json = JSONArray(File(dir, "unicode_indexer.json").readText())
        require(json.length() in 128..65536)
        return IntArray(json.length()) { json.getInt(it) }
    }

    private fun readStyle(dir: File, id: String): Pair<VoiceTensor, VoiceTensor> {
        require(id in ids)
        val style = JSONObject(File(dir, "$id.json").readText())
        return voiceTensor(style.getJSONObject("style_dp")) to voiceTensor(style.getJSONObject("style_ttl"))
    }

    suspend fun speak(context: Context, text: String, id: String, speed: Int, emit: suspend (FloatArray) -> Unit) =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                val dir = home(context)
                check(dir.isDirectory)
                val index = readIndex(dir)
                val (dp, ttl) = readStyle(dir, id)
                val segments = voiceSegments(text)
                require(segments.isNotEmpty())
                runSpeech(dir, segments, index, dp, ttl, speed.coerceIn(70, 160), emit)
            }
        }
}
