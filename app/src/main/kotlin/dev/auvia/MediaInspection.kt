package dev.auvia

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.InterruptedIOException
import java.util.Locale

private const val MEDIA_BYTE_LIMIT = 256L * 1024 * 1024
private const val FRAME_EDGE = 960
private const val MAX_FRAME_JPEG = 900 * 1024
private const val MAX_DURATION_MS = 24L * 60 * 60 * 1000

internal fun likelyMedia(mime: String?, name: String): Boolean =
    mime?.substringBefore('/')?.lowercase(Locale.ROOT) in setOf("audio", "video") ||
        name.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf(
            "mp4", "m4v", "mkv", "webm", "mov", "3gp", "avi", "mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "amr"
        )

internal fun framePositions(durationMs: Long?): List<Long> {
    if (durationMs == null || durationMs !in 1..MAX_DURATION_MS) return emptyList()
    val last = durationMs - 1
    return (0..5).map { last * it / 5 }.distinct()
}

internal fun mediaPositionSeconds(raw: String, durationMs: Long?): Long? {
    if (durationMs == null || durationMs !in 1..MAX_DURATION_MS || !raw.matches(Regex("[0-9]{1,5}(\\.[0-9]{1,3})?"))) return null
    val whole = raw.substringBefore('.').toLongOrNull() ?: return null
    val fraction = raw.substringAfter('.', "").padEnd(3, '0').toLongOrNull() ?: return null
    return (whole * 1000 + fraction).takeIf { it in 0 until durationMs }
}

internal fun mediaTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    val fraction = ms.coerceAtLeast(0) % 1000
    return if (seconds >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d.%03d", seconds / 3600, seconds / 60 % 60, seconds % 60, fraction)
    else String.format(Locale.ROOT, "%d:%02d.%03d", seconds / 60, seconds % 60, fraction)
}

internal data class MediaInspection(
    val durationMs: Long?, val video: Boolean, val audio: Boolean,
    val width: Int?, val height: Int?, val rotation: Int?, val bitrate: Long?, val mime: String?
) {
    val positions: List<Long> get() = if (video) framePositions(durationMs) else emptyList()
    fun summary(): String = buildString {
        append(when { video && audio -> "Video with an audio track"; video -> "Video"; else -> "Audio" })
        durationMs?.let { append("\nDuration: ${mediaTime(it)}") }
        if (video && width != null && height != null) append("\nEncoded resolution: ${width} × $height")
        if (video && rotation != null && rotation != 0) append("\nRotation: $rotation°")
        bitrate?.let { append("\nReported bitrate: $it bits/s") }
        mime?.let { append("\nFormat: $it") }
        append("\nMetadata only; speech and visual content have not been transcribed or interpreted.")
    }
}

internal fun MediaInspection.initialPreviewMs(): Long? = positions.let { it.getOrNull(it.size / 2) }

private fun mediaCancellation() {
    if (Thread.currentThread().isInterrupted) throw InterruptedIOException()
}

// Never pass a URL or arbitrary path to Android's media service. Open only a
// user-selected, bounded seekable descriptor and do not create a file copy.
private inline fun <T> withLocalMedia(context: Context, uri: Uri, block: (MediaMetadataRetriever) -> T): T {
    require(uri.scheme == "content")
    mediaCancellation()
    val retriever = MediaMetadataRetriever()
    try {
        requireNotNull(context.contentResolver.openAssetFileDescriptor(uri, "r")).use { descriptor ->
            val length = descriptor.length
            require(length in 1..MEDIA_BYTE_LIMIT)
            val offset = descriptor.startOffset
            require(offset >= 0 && offset <= Long.MAX_VALUE - length)
            retriever.setDataSource(descriptor.fileDescriptor, offset, length)
            mediaCancellation()
            return block(retriever)
        }
    } finally {
        retriever.release()
    }
}

internal fun inspectMedia(context: Context, uri: Uri): MediaInspection = withLocalMedia(context, uri) { retriever ->
    fun value(key: Int) = retriever.extractMetadata(key)
    val video = value(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO).equals("yes", ignoreCase = true)
    val audio = value(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO).equals("yes", ignoreCase = true)
    require(video || audio)
    val duration = value(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it in 1..MAX_DURATION_MS }
    val width = value(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull()?.takeIf { it in 1..16384 }
    val height = value(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull()?.takeIf { it in 1..16384 }
    val rotation = value(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()?.takeIf { it in setOf(0, 90, 180, 270) }
    val bitrate = value(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull()?.takeIf { it in 1..1_000_000_000 }
    val mime = value(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)?.takeIf { it.matches(Regex("[a-zA-Z0-9.+_-]{1,64}/[a-zA-Z0-9.+_-]{1,128}")) }
    MediaInspection(duration, video, audio, width, height, rotation, bitrate, mime)
}

internal fun mediaFrame(context: Context, uri: Uri, position: Long): ByteArray = withLocalMedia(context, uri) { retriever ->
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) error("Scaled frame extraction requires Android 8.1")
    require(position in 0 until MAX_DURATION_MS)
    val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
    val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
    // Decoder may allocate at the encoded dimensions even for a scaled output.
    require(width in 1..8192 && height in 1..8192 && width.toLong() * height <= 16_777_216)
    val frame = requireNotNull(retriever.getScaledFrameAtTime(position * 1000,
        MediaMetadataRetriever.OPTION_CLOSEST_SYNC, FRAME_EDGE, FRAME_EDGE))
    try {
        mediaCancellation()
        val output = ByteArrayOutputStream()
        require(frame.compress(Bitmap.CompressFormat.JPEG, 85, output))
        output.toByteArray().also { require(it.size in 1..MAX_FRAME_JPEG) }
    } finally {
        frame.recycle()
    }
}

internal fun sampledFrameText(readings: List<Pair<Long, String>>): String = buildString {
    var previous = ""
    for ((at, raw) in readings) {
        val words = raw.trim()
        if (words.isEmpty() || words == previous) continue
        append("\n\n[Frame near ").append(mediaTime(at)).append(" · recognized text]\n").append(words)
        previous = words
    }
}
