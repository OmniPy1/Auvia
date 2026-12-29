package dev.auvia

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.security.MessageDigest

// Keep the downloaded model data bounded before JSON parsing or opening ONNX sessions.
internal const val VOICE_CONFIG_MAX = 600_000L
internal const val VOICE_GRAPH_MAX = 280_000_000L

internal fun completeVoiceFiles(directory: File, configs: List<String>, graphs: Set<String>): Boolean {
    if (!directory.isDirectory) return false
    fun present(name: String, max: Long): Boolean {
        val file = File(directory, name)
        return file.isFile && file.length() in 1..max
    }
    return configs.all { present(it, VOICE_CONFIG_MAX) } &&
        graphs.all { present("$it.onnx", VOICE_GRAPH_MAX) }
}

/** Cancellable, bounded checksum calculation. Never load an entire graph into RAM. */
internal suspend fun voiceFileMatches(file: File, expected: String): Boolean {
    if (!file.isFile || file.length() !in 1..VOICE_GRAPH_MAX) return false
    val sha = MessageDigest.getInstance("SHA-256")
    file.inputStream().buffered().use { input ->
        val buffer = ByteArray(65536)
        var length = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            length += count
            if (length > VOICE_GRAPH_MAX) return false
            sha.update(buffer, 0, count)
        }
        if (length == 0L) return false
    }
    return sha.digest().voiceHex() == expected
}

internal fun ByteArray.voiceHex(): String = joinToString("") {
    (it.toInt() and 255).toString(16).padStart(2, '0')
}
