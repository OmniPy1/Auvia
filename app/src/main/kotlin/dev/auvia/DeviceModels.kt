package dev.auvia

import android.app.ActivityManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.*
import java.io.*
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*

internal data class DownloadModel(val name: String, val about: String, val mb: Int, val repo: String,
    val filename: String, val digest: String, val dolphin: Boolean = false,
    val revision: String = "main", val publishedLicense: String? = null,
    val exactBytes: Long? = null, val quantization: String = "Q4_K_M", val fromHub: Boolean = false) {
    val url get() = if (fromHub) hubWeightUrl(repo, revision, filename).toString()
        else "https://huggingface.co/$repo/resolve/main/$filename"
    val terms get() = publishedLicense ?: if (dolphin) "Llama 3.2" else "Apache 2.0"
    val requiredBytes get() = exactBytes ?: mb * 1_000_000L
    fun provenance() = ModelProvenance(repo, revision, terms, quantization)
}

internal val localCatalog = listOf(
    DownloadModel("SmolLM2 360M", "Smallest · short English drafts", 271,
        "bartowski/SmolLM2-360M-Instruct-GGUF", "SmolLM2-360M-Instruct-Q4_K_M.gguf",
        "2fa3f013dcdd7b99f9b237717fa0b12d75bbb89984cc1274be1471a465bac9c2"),
    DownloadModel("Qwen2.5 0.5B", "Quick multilingual chat", 491,
        "Qwen/Qwen2.5-0.5B-Instruct-GGUF", "qwen2.5-0.5b-instruct-q4_k_m.gguf",
        "74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db"),
    DownloadModel("Qwen2.5 1.5B", "Everyday writing and summaries", 1120,
        "Qwen/Qwen2.5-1.5B-Instruct-GGUF", "qwen2.5-1.5b-instruct-q4_k_m.gguf",
        "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e"),
    DownloadModel("Qwen2.5 Coder 1.5B", "Code completion and explanations", 1120,
        "Qwen/Qwen2.5-Coder-1.5B-Instruct-GGUF", "qwen2.5-coder-1.5b-instruct-q4_k_m.gguf",
        "cc324af070c2ecbfd324a30884d2f951a7ff756aba85cb811a6ec436933bb046"),
    DownloadModel("Dolphin 3.0 1B", "Steerable chat · smaller download", 808,
        "bartowski/Dolphin3.0-Llama3.2-1B-GGUF", "Dolphin3.0-Llama3.2-1B-Q4_K_M.gguf",
        "7ed39ee0638e18d3e47bf12e60e917c792ca5332606a72bd1882ab1f62a13a7a", true),
    DownloadModel("Dolphin 3.0 3B", "Steerable chat · more RAM needed", 2020,
        "bartowski/Dolphin3.0-Llama3.2-3B-GGUF", "Dolphin3.0-Llama3.2-3B-Q4_K_M.gguf",
        "5d6d02eeefa1ab5dbf23f97afdf5c2c95ad3d946dc3b6e9ab72e6c1637d54177", true)
)
internal val modelId = Regex("[a-f0-9]{64}")
internal fun modelFile(context: Context, id: String): File {
    require(id.matches(modelId))
    return File(context.noBackupFilesDir, "weights/$id.gguf")
}

internal suspend fun copyWeights(input: InputStream, output: OutputStream, maxBytes: Long,
                                 expected: String?, report: (Long) -> Unit): String {
    val hash = MessageDigest.getInstance("SHA-256")
    val block = ByteArray(128 * 1024)
    var size = 0L
    var next = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val n = input.read(block)
        if (n < 0) break
        if (n == 0 || n > maxBytes - size) throw LocalFailure("File too large for current storage or memory.")
        for (i in 0 until minOf(n, (4 - size).coerceAtLeast(0).toInt())) {
            if (block[i].toInt() != "GGUF"[size.toInt() + i].code) throw LocalFailure("Choose a single GGUF text model.")
        }
        output.write(block, 0, n)
        hash.update(block, 0, n)
        size += n
        if (size >= next) { report(size); next = size + 4_000_000 }
    }
    if (size < 24) throw LocalFailure("Incomplete GGUF file.")
    val digest = hash.digest().joinToString("") { "%02x".format(it) }
    if (expected != null && digest != expected) throw LocalFailure("File checksum changed. Installation stopped.")
    return digest
}

internal data class ModelProvenance(val repo: String, val revision: String, val license: String, val quant: String) {
    init {
        require(validHubRepo(repo) && (revision == "main" || revision.matches(Regex("[a-f0-9]{40}"))))
        require(license.length in 1..80 && quant.length in 1..80 &&
            (license + quant).none(Char::isISOControl))
    }
    fun encode() = org.json.JSONObject().put("repo", repo).put("revision", revision).put("license", license).put("quant", quant)
    companion object {
        fun decode(raw: String): ModelProvenance {
            require(raw.length <= 2048)
            val row = org.json.JSONObject(raw)
            return ModelProvenance(row.getString("repo"), row.getString("revision"), row.getString("license"), row.getString("quant"))
        }
    }
}

internal data class Installed(val id: String, val name: String, val mb: Long, val source: ModelProvenance? = null)

internal class DeviceModels(private val app: Context, private val scope: CoroutineScope) {
    var installed by mutableStateOf(emptyList<Installed>())
        private set
    var status by mutableStateOf("")
    var installing by mutableStateOf(false)
        private set
    private var work: Job? = null
    private val folder = File(app.noBackupFilesDir, "weights")
    private val client by lazy { networkPolicy.builder().followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val url = chain.request().url
            require(url.isHttps && validHubDownloadHost(url.host))
            chain.proceed(chain.request())
        }
        .readTimeout(45, TimeUnit.SECONDS).retryOnConnectionFailure(false).build() }
    @Volatile private var transfer: okhttp3.Call? = null

    internal fun fileBudget(): ModelFileBudget {
        folder.mkdirs()
        val memory = ActivityManager.MemoryInfo()
        app.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
        return modelFileBudget(folder.usableSpace, memory.totalMem)
    }

    internal fun budgetBytes(): Long = fileBudget().bytes

    suspend fun scan() {
        installed = withContext(Dispatchers.IO) {
            folder.mkdirs()
            folder.listFiles().orEmpty().filter { it.extension == "gguf" && it.nameWithoutExtension.matches(modelId) }
                .map { f ->
                    val id = f.nameWithoutExtension
                    val known = localCatalog.find { it.digest == id }
                    val label = known?.name
                        ?: runCatching { File(folder,"$id.name").takeIf { it.length() in 1..1024 }?.readText()?.take(100) }.getOrNull()?.takeIf { it.isNotBlank() }
                        ?: "Imported " + id.take(8)
                    val source = known?.provenance() ?: runCatching {
                        File(folder,"$id.market").takeIf { it.length() in 1..4096 }?.readText()?.let { ModelProvenance.decode(it) }
                    }.getOrNull()
                    Installed(id, label, f.length() / 1000000, source)
                }.sortedBy { it.name }
        }
    }

    fun remove(id: String) {
        if (installing) return
        if (modelFile(app, id).delete()) {
            File(folder,"$id.name").delete()
            File(folder,"$id.market").delete()
            installed = installed.filterNot { it.id == id }
            status = "Removed from Auvia."
        } else status = "Could not remove model."
    }
    fun cancel() { work?.cancel(); transfer?.cancel() }

    fun install(item: DownloadModel?, uri: Uri?, use: (String) -> Unit) {
        if (installing) return
        require((item == null) != (uri == null))
        installing = true
        status = "Preparing…"
        work = scope.launch {
            val part = File(folder, "pending.part")
            try {
                val id = withContext(Dispatchers.IO) {
                    folder.mkdirs()
                    part.delete()
                    val budget = budgetBytes()
                    if (item != null && item.requiredBytes > budget) throw LocalFailure("Try a smaller model or free up storage.")
                    suspend fun copy(source: InputStream) = part.outputStream().use { out ->
                        copyWeights(source, out, minOf(budget, item?.exactBytes ?: budget), item?.digest) { bytes ->
                            status = (item?.name ?: "Import") + " · " + bytes/1000000 + " MB" +
                                (item?.let { " of about " + it.mb + " MB" } ?: "")
                        }
                    }
                    val digest = if (item != null) {
                        val request = okhttp3.Request.Builder().url(item.url).build()
                        val call = client.newCall(request)
                        transfer = call
                        ensureActive()
                        call.execute().use { response ->
                            if (!response.isSuccessful) throw LocalFailure("Download unavailable (HTTP " + response.code + "). Try another model or import a file.")
                            copy(checkNotNull(response.body).byteStream())
                        }
                    } else {
                        val ref = checkNotNull(uri)
                        require(ref.scheme == "content")
                        checkNotNull(app.contentResolver.openInputStream(ref)).use { copy(it) }
                    }
                    ensureActive()
                    if (item?.exactBytes != null && part.length() != item.exactBytes) throw LocalFailure("File size differs from the reviewed catalog. Installation stopped.")
                    val dest = modelFile(app, digest)
                    status = "Testing model on this phone…"
                    runGguf(app, part, "Hello", 0)
                    ensureActive()
                    if (uri != null) {
                        val name = runCatching {
                            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null,null,null)?.use {
                                if (it.moveToFirst()) it.getString(0) else null
                            }
                        }.getOrNull().orEmpty().take(100).substringBeforeLast('.')
                            .filter { it.isLetterOrDigit() || it in "-_ .()" }.take(60)
                        File(folder, "$digest.name").writeText(name)
                    }
                    check(part.renameTo(dest))
                    if (item?.fromHub == true) runCatching {
                        File(folder,"$digest.name").writeText(item.name.take(100))
                        File(folder,"$digest.market").writeText(item.provenance().encode().toString())
                    }
                    digest
                }
                scan()
                use(id)
            } catch (e: CancellationException) {
                status = "Installation cancelled."
                throw e
            } catch (e: LocalFailure) { status = e.reason }
            catch (_: Exception) {
                status = if (!isActive) "Installation cancelled." else "Could not install. Check connection, storage or file access."
            } finally {
                transfer = null
                withContext(NonCancellable + Dispatchers.IO) { part.delete() }
                installing = false
            }
        }
    }
}
