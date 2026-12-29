package dev.auvia

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.text.Normalizer
import java.util.Random

internal class VoiceTensor(val shape: LongArray, val data: FloatArray)

internal fun voiceTensor(json: JSONObject): VoiceTensor {
    val dimensions = json.getJSONArray("dims")
    require(dimensions.length() == 3)
    val shape = LongArray(3) { dimensions.getLong(it) }
    require(shape.first() == 1L && shape.all { it in 1L..2048L })
    val count = (shape[1] * shape[2]).toInt()
    require(count in 1..32768)
    val values = FloatArray(count)
    var index = 0
    fun collect(array: JSONArray, depth: Int) {
        require(depth <= 3)
        for (i in 0 until array.length()) {
            val nested = array.optJSONArray(i)
            if (nested != null) collect(nested, depth + 1)
            else {
                require(index < count)
                val sample = array.getDouble(i).toFloat()
                require(sample.isFinite())
                values[index++] = sample
            }
        }
    }
    collect(json.getJSONArray("data"), 1)
    require(index == count)
    return VoiceTensor(shape, values)
}

// Keep sentence prosody and bound peak activation memory. Strip Markdown decoration, never
// pass a model-generated language token through as a control sequence.
internal fun voiceSegments(text: String, language: String = "en"): List<String> {
    val clean = Normalizer.normalize(text, Normalizer.Form.NFKD)
        .replace(Regex("""\[([^\]]+)]\(https?://[^)]*\)"""), "$1")
        .replace(Regex("""[*#`_<>]|[\p{Cs}\p{So}]"""), "")
        .replace('“', '"').replace('”', '"').replace('’', '\'').replace('‘', '\'')
        .replace("—", ", ").replace("–", "-").replace("&", if (language == "en") " and " else " ")
        .replace(Regex("""\s+"""), " ").trim()
    val maxSize = voicePhraseLimit(language)
    return clean.split(Regex("""(?<=[.?!]) +|(?<=[。！？؟।])\s*"""))
        .flatMap { if (language == "en") speechParts(it, maxSize) else neuralLanguageParts(it, maxSize) }
        .map { it.trim() }.filter { word -> word.any { it.isLetterOrDigit() } }
        .map { if (it.last() in ".!?,:;\"。！？؟।") it else "$it." }
}

private fun neuralLanguageParts(text: String, limit: Int): List<String> {
    if (text.length <= limit) return listOf(text)
    val boundaries = java.text.BreakIterator.getCharacterInstance(java.util.Locale.ROOT).apply { setText(text) }
    return buildList {
        var start = 0
        while (start < text.length) {
            val target = minOf(start + limit, text.length)
            var end = if (target == text.length || boundaries.isBoundary(target)) target else boundaries.preceding(target)
            if (end <= start) {
                // Pathological unbounded combining sequences must still be bounded.
                end = target
                if (text[end - 1].isHighSurrogate()) end--
            }
            if (end < text.length) {
                val space = text.lastIndexOf(' ', end - 1)
                if (space >= start + limit / 2) end = space + 1
            }
            add(text.substring(start, end))
            start = end
        }
    }
}

// Very short sentences lose context when synthesized independently. Keep the same
// bounded input size, combining adjacent short sentences into one natural utterance.
internal fun voicePhraseLimit(language: String) = if (language in setOf("ja", "ko")) 65 else 125

internal fun voiceUtterances(text: String, language: String = "en"): List<String> = buildList {
    val limit = voicePhraseLimit(language)
    for (part in voiceSegments(text, language)) {
        val previous = lastOrNull()
        if (previous != null && previous.length + part.length + 1 <= limit) {
            this[lastIndex] = "$previous $part"
        } else add(part)
    }
}

private class Graphs(private val env: OrtEnvironment, private val directory: File,
                     private val config: OrtSession.SessionOptions) : AutoCloseable {
    private val open = mutableMapOf<String, OrtSession>()

    fun run(graph: String, vararg inputs: Pair<String, Any>): VoiceTensor {
        val session = open.getOrPut(graph) {
            env.createSession(File(directory, "$graph.onnx").absolutePath, config)
        }
        val tensors = mutableMapOf<String, OnnxTensor>()
        try {
            for ((key, value) in inputs) {
                tensors[key] = when (value) {
                    is LongArray -> OnnxTensor.createTensor(env, LongBuffer.wrap(value), longArrayOf(1, value.size.toLong()))
                    is VoiceTensor -> OnnxTensor.createTensor(env, FloatBuffer.wrap(value.data), value.shape)
                    else -> error("Unsupported voice input")
                }
            }
            return session.run(tensors).use { result ->
                val output = result[0] as OnnxTensor
                val buffer = output.floatBuffer
                val copy = FloatArray(buffer.remaining())
                buffer.get(copy)
                VoiceTensor(output.info.shape, copy)
            }
        } finally {
            tensors.values.forEach { it.close() }
        }
    }

    override fun close() = open.values.forEach { it.close() }
}

private fun mask(size: Int) = VoiceTensor(longArrayOf(1, 1, size.toLong()), FloatArray(size) { 1f })
private fun scalar(value: Int) = VoiceTensor(longArrayOf(1), floatArrayOf(value.toFloat()))

// Supertonic 2 and 3 onnx/tts.json. The vocoder decodes 6 compressed 512-sample frames
// per latent step. No model supplied code, execution providers or external data.
internal suspend fun runSpeech(dir: File, segments: List<String>, index: IntArray,
                               dp: VoiceTensor, ttl: VoiceTensor, speed: Int, language: String,
                               emit: suspend (FloatArray) -> Unit) {
    val environment = OrtEnvironment.getEnvironment()
    val random = Random()
    val steps = 8
    OrtSession.SessionOptions().use { config ->
        config.setIntraOpNumThreads(3)
        config.setInterOpNumThreads(1)
        config.setCPUArenaAllocator(false)
        config.setMemoryPatternOptimization(false)
        Graphs(environment, dir, config).use { graphs ->
            for ((position, phrase) in segments.withIndex()) {
                currentCoroutineContext().ensureActive()
                val tagged = neuralTaggedText(phrase, language)
                val tokens = LongArray(tagged.length) { i ->
                    (index.getOrNull(tagged[i].code)?.takeIf { it >= 0 } ?: index[32]).toLong()
                }
                val textMask = mask(tokens.size)
                val seconds = graphs.run("duration_predictor", "text_ids" to tokens,
                    "style_dp" to dp, "text_mask" to textMask).data.single() * 100f / speed
                require(seconds.isFinite() && seconds > 0f && seconds < 45f)
                val samples = (seconds * 44100).toInt()
                val length = (samples + 3071) / 3072
                val latentMask = mask(length)
                currentCoroutineContext().ensureActive()
                val embedding = graphs.run("text_encoder", "text_ids" to tokens,
                    "style_ttl" to ttl, "text_mask" to textMask)
                var latent = VoiceTensor(longArrayOf(1, 144, length.toLong()),
                    FloatArray(144 * length) { random.nextGaussian().toFloat() })
                repeat(steps) { step ->
                    currentCoroutineContext().ensureActive()
                    latent = graphs.run("vector_estimator", "noisy_latent" to latent,
                        "text_emb" to embedding, "style_ttl" to ttl, "text_mask" to textMask,
                        "latent_mask" to latentMask, "total_step" to scalar(steps), "current_step" to scalar(step))
                }
                currentCoroutineContext().ensureActive()
                val pcm = graphs.run("vocoder", "latent" to latent).data
                currentCoroutineContext().ensureActive()
                require(pcm.isNotEmpty() && pcm.all { it.isFinite() })
                val pause = when {
                    position == segments.lastIndex -> 0
                    phrase.last() in "?!.。！？؟।" -> 8820
                    else -> 2646
                }
                // The duration prediction is rounded before inference. Preserve the final
                // vocoder frame (up to 69.7 ms) so trailing consonants are not cut off.
                val count = pcm.size
                emit(FloatArray(count + pause) { if (it < count) pcm[it].coerceIn(-1f, 1f) else 0f })
            }
        }
    }
}
