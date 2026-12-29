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

internal fun catalogRows(raw: String, route: Route): List<Pair<String, JSONObject>> {
    val result = JSONObject(raw)
    require(!result.has("error"))
    val named = route in setOf(Route.OLLAMA, Route.COHERE, Route.FIREWORKS)
    val models = result.getJSONArray(if (named) "models" else "data")
    require(models.length() <= 1024)
    val allowed = Regex("[a-zA-Z0-9._:/~-]{1,128}")
    return (0 until models.length()).mapNotNull { i ->
        val item = models.optJSONObject(i) ?: return@mapNotNull null
        val name = if (named) item.opt("name") as? String ?: (if (route == Route.OLLAMA) item.opt("model") as? String else null)
            else item.opt("id") as? String
        if (name == null || !allowed.matches(name)) return@mapNotNull null
        // Auvia's Perplexity connection is for its own hosted models, without an
        // accidental switch to a different vendor through its orchestration API.
        if (route == Route.PERPLEXITY && !name.startsWith("perplexity/")) return@mapNotNull null
        if (route == Route.COHERE) {
            val endpoints = item.optJSONArray("endpoints")
            if (item.optBoolean("is_deprecated") || endpoints == null ||
                (0 until endpoints.length()).none { endpoints.optString(it) == "chat" }) return@mapNotNull null
        }
        name to item
    }
}

internal fun modelNames(raw: String, route: Route = Route.OLLAMA): List<String> =
    catalogRows(raw, route).map { it.first }.distinct().sorted()

// The supported llama.cpp subset is single-choice text SSE. Ignore keepalives and
// usage-only chunks, never interpret tools, partial completions or reasoning as answers.
internal suspend fun readCompletions(source: BufferedSource, append: suspend (String) -> Unit) {
    var budget = MAX_STREAM
    var stop = false
    var done = false
    while (!source.exhausted()) {
        currentCoroutineContext().ensureActive()
        val line = source.readUtf8LineStrict(minOf(MAX_LINE, budget))
        budget -= line.toByteArray().size + 1L
        require(budget >= 0)
        if (line.isBlank() || line.startsWith(':')) continue
        require(!done && line.startsWith("data:"))
        val data = line.substring(5).trim()
        if (data == "[DONE]") {
            require(stop)
            done = true
            continue
        }
        val frame = JSONObject(data)
        require(!frame.has("error"))
        val choices = frame.getJSONArray("choices")
        if (choices.length() == 0 && frame.has("usage")) continue
        require(!stop && choices.length() == 1)
        val choice = choices.getJSONObject(0)
        require(choice.getInt("index") == 0)
        val delta = choice.getJSONObject("delta")
        require(delta.isNull("role") || delta.get("role") == "assistant")
        require(delta.isNull("tool_calls") && delta.isNull("function_call") && delta.isNull("refusal"))
        if (!choice.isNull("finish_reason")) {
            require(choice.get("finish_reason") == "stop")
            stop = true
        }
        if (!delta.isNull("content")) append(delta.get("content") as String)
    }
    require(stop && done)
}

/** Anthropic Messages. Never expose thinking, tool payloads or truncated output as an answer. */
internal suspend fun readMessages(source: BufferedSource, append: suspend (String) -> Unit) {
    var budget = MAX_STREAM
    var started = false
    var complete = false
    var stopped = false
    while (!source.exhausted()) {
        currentCoroutineContext().ensureActive()
        val line = source.readUtf8LineStrict(minOf(MAX_LINE, budget))
        budget -= line.toByteArray().size + 2L
        require(budget >= 0)
        if (line.isBlank() || line.startsWith(':') || line.startsWith("event:")) continue
        require(!stopped && line.startsWith("data:"))
        val frame = JSONObject(line.substring(5).trim())
        when (frame.getString("type")) {
            "ping" -> Unit
            "message_start" -> {
                require(!started && frame.getJSONObject("message").getString("role") == "assistant")
                started = true
            }
            "content_block_start", "content_block_stop" -> require(started && !complete)
            "content_block_delta" -> {
                require(started && !complete)
                val delta = frame.getJSONObject("delta")
                if (delta.getString("type") == "text_delta") append(delta.getString("text"))
            }
            "message_delta" -> {
                require(started && !complete && frame.getJSONObject("delta").getString("stop_reason") == "end_turn")
                complete = true
            }
            "message_stop" -> { require(complete); stopped = true }
            else -> error("Unexpected message event")
        }
    }
    require(stopped)
}


/** Cohere v2 text-only chat SSE. Reasoning and unexpected tool content are never rendered as answers. */
internal suspend fun readCohere(source: BufferedSource, append: suspend (String) -> Unit) {
    var budget = MAX_STREAM
    var started = false
    var completed = false
    val textBlocks = mutableSetOf<Int>()
    val ignoredBlocks = mutableSetOf<Int>()
    while (!source.exhausted()) {
        currentCoroutineContext().ensureActive()
        val line = source.readUtf8LineStrict(minOf(MAX_LINE, budget))
        budget -= line.toByteArray().size + 1L
        require(budget >= 0)
        if (line.isBlank() || line.startsWith(':') || line.startsWith("event:")) continue
        require(!completed && line.startsWith("data:"))
        val event = JSONObject(line.substring(5).trim())
        require(!event.has("error"))
        val delta = event.optJSONObject("delta")
        when(event.getString("type")) {
            "message-start" -> {
                require(!started && delta?.getJSONObject("message")?.getString("role") == "assistant")
                started = true
            }
            "content-start" -> {
                require(started)
                val index = event.getInt("index")
                val content = checkNotNull(delta).getJSONObject("message").getJSONObject("content")
                require(index in 0..127 && index !in textBlocks && index !in ignoredBlocks)
                when (content.getString("type")) {
                    "text" -> { textBlocks.add(index); append(content.optString("text")) }
                    "thinking" -> ignoredBlocks.add(index)
                    else -> error("Unexpected content")
                }
            }
            "content-delta" -> {
                require(started)
                val index = event.getInt("index")
                require(index in textBlocks || index in ignoredBlocks)
                if (index in textBlocks) append(checkNotNull(delta).getJSONObject("message").getJSONObject("content").getString("text"))
            }
            "content-end" -> {
                require(started)
                val index = event.getInt("index")
                require(textBlocks.remove(index) || ignoredBlocks.remove(index))
            }
            "message-end" -> {
                require(started && textBlocks.isEmpty() && ignoredBlocks.isEmpty())
                require(delta?.getString("finish_reason") == "COMPLETE")
                completed = true
            }
            else -> error("Unexpected Cohere stream event")
        }
    }
    require(completed) { "Incomplete Cohere response" }
}

/** Perplexity Responses API text SSE. Verify terminal status and never display reasoning. */
internal suspend fun readPerplexity(source: BufferedSource, append: suspend (String) -> Unit) {
    var budget = MAX_STREAM
    var completed = false
    while (!source.exhausted()) {
        currentCoroutineContext().ensureActive()
        val line = source.readUtf8LineStrict(minOf(MAX_LINE, budget))
        budget -= line.toByteArray().size + 1L
        require(budget >= 0)
        if (line.isBlank() || line.startsWith(':') || line.startsWith("event:")) continue
        require(line.startsWith("data:"))
        val data = line.substring(5).trim()
        if (data == "[DONE]") { require(completed); continue }
        require(!completed)
        val event = JSONObject(data)
        require(!event.has("error"))
        when (event.getString("type")) {
            "response.output_text.delta" -> append(event.getString("delta"))
            "response.completed" -> {
                require(event.getJSONObject("response").getString("status") == "completed")
                completed = true
            }
            "response.failed", "response.incomplete", "error" -> error("Incomplete provider response")
            else -> Unit // metadata, reasoning and other non-text events remain hidden
        }
    }
    require(completed) { "Missing provider completion" }
}
