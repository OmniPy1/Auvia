package dev.auvia

import kotlinx.coroutines.*
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.TimeUnit

internal const val HUB_RESULTS = 96
internal const val HUB_VISIBLE_PAGE = 24
internal const val HUB_MAX_BYTES = 8_000_000_000L
private val hubRepoPattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,95}/[A-Za-z0-9][A-Za-z0-9._-]{0,95}")
private val hubFilePattern = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,159}\\.gguf", RegexOption.IGNORE_CASE)
private val hubRevision = Regex("[a-f0-9]{40}")
private val splitFile = Regex("(?i)-\\d{5}-of-\\d{5}\\.gguf$")
private val quantPattern = Regex("(?i)(?:^|[-_.])(IQ[1-6]_[A-Z0-9_]+|Q[2-8](?:_[A-Z0-9_]+)?|BF16|F16|F32)(?=\\.gguf$)")
private val hubOrigin = "https://huggingface.co".toHttpUrl()

internal fun validHubRepo(repo: String) = repo.matches(hubRepoPattern) && ".." !in repo
internal fun validHubFile(filename: String): Boolean = filename.matches(hubFilePattern) &&
    ".." !in filename && !splitFile.containsMatchIn(filename) &&
    listOf("mmproj", "projector", "vision-tower", "imatrix", "tokenizer").none { filename.contains(it, true) }

internal fun validHubDownloadHost(host: String) = host == "huggingface.co" ||
    host.endsWith(".huggingface.co") || host.endsWith(".hf.co")

internal fun hubQueryValid(query: String) = query.isNotBlank() && query.length <= 120 && query.none(Char::isISOControl)

internal fun hubSearchUrl(query: String): HttpUrl {
    require(hubQueryValid(query))
    return hubOrigin.newBuilder().addPathSegments("api/models")
        .addQueryParameter("search", query.trim()).addQueryParameter("filter", "gguf")
        .addQueryParameter("sort", "downloads").addQueryParameter("direction", "-1")
        .addQueryParameter("limit", HUB_RESULTS.toString()).build()
}

internal fun hubInfoUrl(repo: String): HttpUrl {
    require(validHubRepo(repo))
    return hubOrigin.newBuilder().addPathSegments("api/models").addPathSegments(repo)
        .addQueryParameter("blobs", "true").build()
}

internal fun hubWeightUrl(repo: String, revision: String, file: String): HttpUrl {
    require(validHubRepo(repo) && revision.matches(hubRevision) && validHubFile(file))
    return hubOrigin.newBuilder().addPathSegments(repo).addPathSegment("resolve")
        .addPathSegment(revision).addPathSegment(file).build()
}

internal data class HubListing(val repo: String, val license: String?, val task: String?, val downloads: Long?)

internal enum class HubTaskFilter(val label: String) {
    ALL("All tasks"), TEXT("Text chat"), OTHER("Other or unknown");
    fun includes(task: String?): Boolean {
        val text = task in setOf("text-generation", "text2text-generation", "conversational")
        return this == ALL || (this == TEXT && text) || (this == OTHER && !text)
    }
}

internal fun filterHubListings(rows: List<HubListing>, task: HubTaskFilter, knownLicense: Boolean): List<HubListing> =
    rows.filter { task.includes(it.task) && (!knownLicense || it.license?.lowercase(Locale.ROOT)?.let { license ->
        license.isNotBlank() && license !in setOf("unknown", "other")
    } == true) }

internal fun visibleHubListings(rows: List<HubListing>, pages: Int): List<HubListing> =
    rows.take(pages.coerceIn(1, HUB_RESULTS / HUB_VISIBLE_PAGE) * HUB_VISIBLE_PAGE)

internal data class ModelFileBudget(val storage: Long, val memory: Long) {
    val bytes: Long get() = minOf(storage, memory, HUB_MAX_BYTES).coerceAtLeast(0L)
    fun explanation(): String {
        val reason = when {
            storage <= memory && storage <= HUB_MAX_BYTES -> "Free storage after reserve"
            memory <= HUB_MAX_BYTES -> "Half of reported total RAM"
            else -> "Auvia file-size safety cap"
        }
        return "$reason limits the current file budget to ${bytes / 1_000_000} MB. Runtime memory, speed and successful loading are not guaranteed."
    }
}
internal fun modelFileBudget(usableStorage: Long, totalMemory: Long) =
    ModelFileBudget((usableStorage.coerceAtLeast(0L) - 300_000_000L).coerceAtLeast(0L), totalMemory.coerceAtLeast(0L) / 2)

internal fun filterHubFiles(files: List<HubFile>, budget: Long, fitOnly: Boolean, quant: String?): List<HubFile> =
    files.filter { (!fitOnly || (budget >= 0 && it.bytes <= budget && it.bytes <= HUB_MAX_BYTES)) && (quant == null || it.quant == quant) }

internal data class HubFile(val name: String, val bytes: Long, val sha256: String, val quant: String)
internal data class HubDetails(val listing: HubListing, val revision: String, val files: List<HubFile>, val eligible: Boolean,
    val reason: String, val context: Long?, val parameters: Long?) {
    fun download(file: HubFile): DownloadModel? {
        if (!eligible || file !in files || listing.license == null || file.bytes !in 24..HUB_MAX_BYTES) return null
        return DownloadModel(file.name.substringBeforeLast('.').take(100),
            listing.repo + (listing.task?.let { " · " + it } ?: ""),
            ((file.bytes + 999_999L) / 1_000_000L).toInt(), listing.repo, file.name, file.sha256,
            revision = revision, publishedLicense = listing.license, exactBytes = file.bytes,
            quantization = file.quant, fromHub = true)
    }
}

private fun safeHubText(value: Any?, cap: Int): String? = (value as? String)
    ?.takeIf { it.length in 1..cap && it.none { char -> char.isISOControl() || char.category == CharCategory.FORMAT } }

private fun publicHub(row: JSONObject): Boolean =
    (!row.has("private") || row.opt("private") == false) &&
        (!row.has("disabled") || row.opt("disabled") == false) &&
        (!row.has("gated") || row.opt("gated") == false || row.isNull("gated"))

private fun hubTags(row: JSONObject): List<String> = row.optJSONArray("tags")?.let { tags ->
    (0 until minOf(tags.length(), 128)).mapNotNull { safeHubText(tags.opt(it), 100) }
}.orEmpty()

private fun hubListing(row: JSONObject): HubListing? {
    val repo = (row.opt("id") as? String ?: row.opt("modelId") as? String)?.takeIf(::validHubRepo) ?: return null
    val license = safeHubText(row.optJSONObject("cardData")?.opt("license"), 80)
        ?: hubTags(row).firstOrNull { it.startsWith("license:") }?.substringAfter("license:")?.takeIf(String::isNotBlank)
    return HubListing(repo, license, safeHubText(row.opt("pipeline_tag"), 80),
        (row.opt("downloads") as? Number)?.toLong()?.takeIf { it >= 0 })
}

internal fun parseHubListings(raw: String): List<HubListing> {
    require(raw.length <= 1_048_576)
    val rows = JSONArray(raw)
    return (0 until minOf(rows.length(), HUB_RESULTS)).mapNotNull { index ->
        rows.optJSONObject(index)?.takeIf(::publicHub)?.let(::hubListing)
    }.distinctBy { it.repo }
}

/** Require exact repository and commit, advertised license and a single GGUF with a real SHA-256 and size.
 * Catalog metadata is publisher-provided; model loading is the actual compatibility check. */
internal fun parseHubDetails(expected: String, raw: String): HubDetails {
    require(validHubRepo(expected) && raw.length <= 1_048_576)
    val row = JSONObject(raw)
    val listing = requireNotNull(hubListing(row))
    require(listing.repo == expected)
    val revision = row.optString("sha")
    require(revision.matches(hubRevision))
    val textTask = listing.task == null || listing.task in setOf("text-generation", "text2text-generation", "conversational")
    val licenseKnown = listing.license?.lowercase(Locale.ROOT)?.let { it.isNotBlank() && it !in setOf("unknown", "other") } == true
    val eligible = publicHub(row) && textTask && licenseKnown
    val reason = when {
        !publicHub(row) -> "Private, gated or disabled repository. Direct anonymous installation is unavailable."
        !textTask -> "This is not listed as a text-chat model."
        !licenseKnown -> "No specific license is listed. Review the original model before importing manually."
        else -> "Public text weights · compatibility must be tested on this phone."
    }
    val siblings = row.optJSONArray("siblings") ?: JSONArray()
    val files = (0 until minOf(siblings.length(), 512)).mapNotNull { i ->
        val file = siblings.optJSONObject(i) ?: return@mapNotNull null
        val name = file.optString("rfilename")
        if (!validHubFile(name)) return@mapNotNull null
        val lfs = file.optJSONObject("lfs") ?: return@mapNotNull null
        val sha = lfs.optString("sha256")
        val declared = (file.opt("size") as? Number)?.toLong()
        val lfsSize = (lfs.opt("size") as? Number)?.toLong()
        val size = declared ?: lfsSize ?: return@mapNotNull null
        if (!sha.matches(modelId) || size < 24 || (lfsSize != null && lfsSize != size)) return@mapNotNull null
        val quant = quantPattern.find(name)?.groupValues?.get(1)?.uppercase(Locale.ROOT) ?: "Quantization not listed"
        HubFile(name, size, sha, quant)
    }.distinctBy { it.sha256 }.sortedWith(compareBy<HubFile> { it.quant != "Q4_K_M" }.thenBy { it.bytes }).take(32)
    val gguf = row.optJSONObject("gguf")
    val context = (gguf?.opt("context_length") as? Number)?.toLong()?.takeIf { it > 0 }
    val parameters = (gguf?.opt("total") as? Number)?.toLong()?.takeIf { it > 0 }
    return HubDetails(listing, revision, files, eligible, reason, context, parameters)
}

internal class HubMarketplaceClient {
    private val http = networkPolicy.builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(25, TimeUnit.SECONDS).build()

    private suspend fun read(url: HttpUrl): String = coroutineScope {
        require(url.isHttps && url.host == "huggingface.co")
        networkPolicy.requireOnline()
        val call = http.newCall(Request.Builder().url(url).header("Accept", "application/json").build())
        val task = async(Dispatchers.IO) {
            call.execute().use { response ->
                check(response.isSuccessful)
                val input = requireNotNull(response.body).source()
                require(!input.request(1_048_577L))
                input.readUtf8()
            }
        }
        try { task.await() } finally { call.cancel() }
    }

    suspend fun search(query: String) = parseHubListings(read(hubSearchUrl(query)))
    suspend fun details(repo: String) = parseHubDetails(repo, read(hubInfoUrl(repo)))
}

/** Discovery shortcuts, not assertions of current availability or Auvia compatibility. */
internal val featuredHubSearches = listOf("Qwen3", "SmolLM3", "Gemma-3-1B", "Phi-4-mini-instruct",
    "Ministral-3-3B", "DeepSeek-R1-Distill-Qwen-1.5B", "Granite", "Llama-3.2")

/** Reviewed public catalog links; metadata and runtime compatibility are checked on selection. */
internal data class FeaturedHub(val name: String, val repo: String, val description: String)
internal val featuredHubModels = listOf(
    FeaturedHub("Qwen3 0.6B", "Qwen/Qwen3-0.6B-GGUF", "Compact multilingual chat and reasoning · publisher weights"),
    FeaturedHub("Gemma 3 1B", "bartowski/google_gemma-3-1b-it-GGUF", "Compact instruction model · community quantization"),
    FeaturedHub("Llama 3.2 1B", "bartowski/Llama-3.2-1B-Instruct-GGUF", "Compact everyday instruction model · community quantization"),
    FeaturedHub("DeepSeek R1 Distill 1.5B", "bartowski/DeepSeek-R1-Distill-Qwen-1.5B-GGUF", "Reasoning-oriented model · community quantization"),
    FeaturedHub("SmolLM3 3B", "ggml-org/SmolLM3-3B-GGUF", "Multilingual instruction and reasoning model · GGUF conversion"),
    FeaturedHub("Phi-4 mini", "bartowski/microsoft_Phi-4-mini-instruct-GGUF", "Instruction and reasoning model · community quantization"),
    FeaturedHub("Qwen3 4B", "Qwen/Qwen3-4B-GGUF", "Larger multilingual reasoning and chat · publisher weights"),
    FeaturedHub("Ministral 3 3B", "mistralai/Ministral-3-3B-Instruct-2512-GGUF", "Multilingual model · text weights only if compatible")
)
