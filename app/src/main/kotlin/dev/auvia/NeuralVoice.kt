package dev.auvia

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Independent, revision-pinned packs. Keep the original ID and directory for existing installs. */
internal enum class SpeechPack(
    val version: Int, val prefix: String, val revision: String, val megabytes: Int,
    val graphs: Map<String, String>
) {
    CLASSIC(2, "supertonic:", "75e6727618a02f323c720cba9478152d4bc16ca4", 267, mapOf(
        "duration_predictor" to "6d556b3691165c364be91dc0bd894656b5949f5acd2750d8ec2f954010845011",
        "text_encoder" to "dd5f535ed629f7df86071043e15f541ce1b2ab7f1bdbce4c7892b307bca79fa3",
        "vector_estimator" to "105e9d66fd8756876b210a6b4aa03fc393b1eaca3a8dadcc8d9a3bc785c86a35",
        "vocoder" to "19bd51f47a186069c752403518a40f7ea4c647455056d2511f7249691ecddf7c"
    )),
    STUDIO(3, "supertonic3:", "3cadd1ee6394adea1bd021217a0e650ede09a323", 401, mapOf(
        "duration_predictor" to "c3eb91414d5ff8a7a239b7fe9e34e7e2bf8a8140d8375ffb14718b1c639325db",
        "text_encoder" to "c7befd5ea8c3119769e8a6c1486c4edc6a3bc8365c67621c881bbb774b9902ff",
        "vector_estimator" to "883ac868ea0275ef0e991524dc64f16b3c0376efd7c320af6b53f5b780d7c61c",
        "vocoder" to "085de76dd8e8d5836d6ca66826601f615939218f90e519f70ee8a36ed2a4c4ba"
    ));

    val title get() = "Supertonic $version"
    val repo get() = "https://huggingface.co/Supertone/supertonic-$version"
    val licenseUrl get() = "$repo/blob/$revision/LICENSE"
    fun home(context: Context) = File(context.noBackupFilesDir, "supertonic$version-$revision")
    fun staging(context: Context) = File(context.noBackupFilesDir, prefix.dropLast(1) + ".part")
    companion object {
        fun fromId(id: String) = entries.firstOrNull { id.startsWith(it.prefix) }
    }
}

internal const val UNMETERED_VOICE_NOTICE = "Voice downloads require an unmetered connection. Connect to unmetered Wi-Fi or change the download setting."
internal class MeteredVoiceDownload : IOException(UNMETERED_VOICE_NOTICE)

internal fun voiceDownloadAllowed(context: Context, unmeteredOnly: Boolean): Boolean {
    if (!unmeteredOnly) return true
    return runCatching {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
        val active = manager.activeNetwork ?: return@runCatching false
        val caps = manager.getNetworkCapabilities(active) ?: return@runCatching false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(false)
}

/** Only an explicit install contacts Hugging Face. Neither the text nor voice selection enters a URL. */
internal object NeuralVoice {
    val ids = (1..5).map { "F$it" } + (1..5).map { "M$it" }
    private val mutex = Mutex()
    private val config = listOf("LICENSE", "onnx/unicode_indexer.json") + ids.map { "voice_styles/$it.json" }
    private val configNames = config.map { it.substringAfterLast('/') }
    private data class Stamp(val file: String, val length: Long, val modified: Long)
    // In-process only: existing packs and changes since the last check get hashed
    // again before inference. Explicit verification always rehashes from disk.
    private val verified = mutableMapOf<SpeechPack, List<Stamp>>()
    private fun stamps(dir: File, pack: SpeechPack) =
        (configNames + pack.graphs.keys.map { "$it.onnx" }).map { name ->
            File(dir, name).let { Stamp(it.absolutePath, it.length(), it.lastModified()) }
        }
    private fun complete(dir: File, pack: SpeechPack) = completeVoiceFiles(dir, configNames, pack.graphs.keys)
    fun installed(context: Context, pack: SpeechPack = SpeechPack.CLASSIC): Boolean = complete(pack.home(context), pack)
    fun hasFiles(context: Context, pack: SpeechPack): Boolean = pack.home(context).exists()

    private suspend fun checkFiles(dir: File, pack: SpeechPack) {
        check(complete(dir, pack)) { "Voice pack files are incomplete" }
        readIndex(dir)
        ids.forEach { readStyle(dir, it) }
        pack.graphs.forEach { (name, hash) ->
            check(voiceFileMatches(File(dir, "$name.onnx"), hash)) { "Voice model failed integrity check" }
        }
        verified[pack] = stamps(dir, pack)
    }

    suspend fun verify(context: Context, pack: SpeechPack) = withContext(Dispatchers.IO) {
        mutex.withLock {
            verified.remove(pack)
            checkFiles(pack.home(context), pack)
        }
    }

    suspend fun remove(context: Context, pack: SpeechPack = SpeechPack.CLASSIC) = withContext(Dispatchers.IO) {
        mutex.withLock {
            verified.remove(pack)
            check(pack.home(context).deleteRecursively())
            check(pack.staging(context).deleteRecursively())
        }
    }

    suspend fun install(context: Context, pack: SpeechPack = SpeechPack.CLASSIC, unmeteredOnly: Boolean = false, progress: suspend (Int) -> Unit) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val home = pack.home(context)
            if (complete(home, pack)) {
                // Do not mistake a corrupted but present directory for a successful install.
                try {
                    checkFiles(home, pack)
                    progress(100)
                    return@withLock
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    verified.remove(pack)
                }
            }
            fun requireConnection() {
                if (!voiceDownloadAllowed(context, unmeteredOnly)) throw MeteredVoiceDownload()
            }
            requireConnection()
            val staging = pack.staging(context)
            check(staging.deleteRecursively() && staging.mkdir())
            try {
                if (staging.usableSpace < (pack.megabytes + 60) * 1_000_000L) throw IOException("Storage low")
                val client = networkPolicy.builder()
                    .followSslRedirects(false)
                    .readTimeout(45, TimeUnit.SECONDS)
                    .callTimeout(15, TimeUnit.MINUTES)
                    .addNetworkInterceptor { chain ->
                        requireConnection()
                        val url = chain.request().url
                        check(url.isHttps && (url.host == "huggingface.co" ||
                            url.host.endsWith(".huggingface.co") || url.host.endsWith(".hf.co")))
                        chain.proceed(chain.request())
                    }.build()
                var total = 0L
                var last = -1
                suspend fun fetch(path: String, digest: String? = null) {
                    currentCoroutineContext().ensureActive()
                    requireConnection()
                    val sha = MessageDigest.getInstance("SHA-256")
                    val request = Request.Builder().url("${pack.repo}/resolve/${pack.revision}/$path").build()
                    val target = File(staging, path.substringAfterLast('/'))
                    val call = client.newCall(request)
                    coroutineScope {
                        // If the user cancels during a blocked socket read, cancel OkHttp
                        // immediately rather than waiting up to readTimeout.
                        val task = async(Dispatchers.IO) {
                            call.execute().use { response ->
                                check(response.isSuccessful) { "HTTP ${response.code} for $path" }
                                val stream = checkNotNull(response.body).byteStream()
                                target.outputStream().buffered().use { output ->
                                    val buffer = ByteArray(65536)
                                    var length = 0L
                                    while (true) {
                                        currentCoroutineContext().ensureActive()
                                        requireConnection()
                                        val count = stream.read(buffer)
                                        if (count < 0) break
                                        length += count
                                        total += count
                                        check(total <= (pack.megabytes + 30) * 1_000_000L &&
                                            length <= (if (digest == null) VOICE_CONFIG_MAX else VOICE_GRAPH_MAX))
                                        sha.update(buffer, 0, count)
                                        output.write(buffer, 0, count)
                                        val percent = (total / (pack.megabytes * 10_000L)).toInt().coerceAtMost(99)
                                        if (percent != last) {
                                            last = percent
                                            progress(percent)
                                        }
                                    }
                                    check(length > 0)
                                }
                            }
                        }
                        try {
                            task.await()
                        } finally {
                            if (!task.isCompleted) call.cancel()
                        }
                    }
                    if (digest != null) check(sha.digest().voiceHex() == digest) {
                        "Voice model failed integrity check"
                    }
                }
                config.forEach { fetch(it) }
                readIndex(staging)
                ids.forEach { readStyle(staging, it) }
                pack.graphs.forEach { (name, hash) -> fetch("onnx/$name.onnx", hash) }
                currentCoroutineContext().ensureActive()
                // Keep the old pack until the replacement is fully validated.
                check(complete(staging, pack))
                check(home.deleteRecursively() && staging.renameTo(home))
                verified[pack] = stamps(home, pack)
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

    suspend fun speak(context: Context, text: String, id: String, speed: Int, pack: SpeechPack = SpeechPack.CLASSIC, language: String = "en", emit: suspend (FloatArray) -> Unit) =
        withContext(Dispatchers.Default) {
            mutex.withLock {
                val dir = pack.home(context)
                check(complete(dir, pack))
                if (verified[pack] != stamps(dir, pack)) {
                    verified.remove(pack)
                    checkFiles(dir, pack)
                }
                val index = readIndex(dir)
                val (dp, ttl) = readStyle(dir, id)
                require(language in pack.languages)
                val segments = voiceUtterances(text, language)
                require(segments.isNotEmpty())
                runSpeech(dir, segments, index, dp, ttl, speed.coerceIn(70, 160), language, emit)
            }
        }
}
