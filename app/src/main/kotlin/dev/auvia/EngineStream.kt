package dev.auvia

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okio.BufferedSource
import org.json.JSONObject

private const val MAX_TEXT = 64000
private const val MAX_LINE = 512L * 1024
private const val MAX_STREAM = 4L * 1024 * 1024

/** Only copy a cumulative snapshot when a UI update is due. */
internal class EngineOutput(private val clock: () -> Long = { System.nanoTime() / 1_000_000 }) {
    private val started = clock()
    private var first: Long? = null
    private var publishedAt = started
    private var publishedLength = 0
    private val text = StringBuilder()
    val hasUnpublishedText: Boolean get() = text.length != publishedLength

    fun append(delta: String): String? {
        if (delta.isEmpty()) return null
        require(delta.length <= MAX_TEXT - text.length) { "Response too long" }
        text.append(delta)
        val now = clock()
        if (first != null && now - publishedAt < 50) return null
        if (first == null) first = now
        publishedAt = now
        publishedLength = text.length
        return text.toString()
    }

    fun finish(): String = text.toString().also { check(it.isNotBlank()) { "Empty response" } }
    fun timing() = EngineTiming(checkNotNull(first) - started, clock() - started)
}

private data class Piece(val text: String, val done: Boolean)

private fun readPiece(raw: String): Piece {
    val frame = JSONObject(raw)
    require(!frame.has("error")) { "Server reported an error" }
    val done = frame.get("done")
    require(done is Boolean)
    if (done && !frame.isNull("done_reason")) {
        require(frame.get("done_reason") == "stop") { "Generation did not finish normally" }
    }
    val message = frame.getJSONObject("message")
    require(message.get("role") == "assistant")
    require(message.isNull("tool_calls") || message.getJSONArray("tool_calls").length() == 0)
    val content = message.get("content")
    require(content is String && content.length <= MAX_TEXT)
    return Piece(content, done)
}

fun parseReply(raw: String): String {
    val piece = readPiece(raw)
    require(piece.done && piece.text.isNotBlank())
    return piece.text
}

/** Ollama sends NDJSON. HTTP 200 alone does not establish that generation finished. */
internal suspend fun readOllama(source: BufferedSource, append: suspend (String) -> Unit) {
    var remaining = MAX_STREAM
    var done = false
    while (!source.exhausted()) {
        currentCoroutineContext().ensureActive()
        // Bound the search before decoding even when a peer never sends a line break.
        val limit = minOf(MAX_LINE, remaining)
        val offset = source.indexOf(10.toByte(), 0L, limit + 1)
        val line = if (offset >= 0) {
            require(offset + 1 <= remaining)
            remaining -= offset + 1
            source.readUtf8(offset).also { source.skip(1) }
        } else {
            require(!source.request(limit + 1)) { "Stream exceeds limit" }
            source.readUtf8()
        }
        if (line.isBlank()) continue
        require(!done) { "Extra data after completion" }
        val piece = readPiece(line)
        append(piece.text)
        done = piece.done
    }
    check(done) { "Incomplete server response" }
}

internal fun modelNames(raw: String): List<String> {
    val result = JSONObject(raw)
    require(!result.has("error"))
    val models = result.getJSONArray("models")
    require(models.length() <= 1024)
    val allowed = Regex("[a-zA-Z0-9._:/-]{1,128}")
    return (0 until models.length()).mapNotNull { i ->
        val item = models.optJSONObject(i) ?: return@mapNotNull null
        val name = item.opt("name") as? String ?: item.opt("model") as? String
        name?.takeIf { allowed.matches(it) }
    }.distinct().sorted()
}
