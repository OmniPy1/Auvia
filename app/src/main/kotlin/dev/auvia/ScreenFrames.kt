package dev.auvia

import java.nio.ByteBuffer

// ImageReader rows can include padding, including an incomplete final padding row.
internal fun packedRgba(source: ByteBuffer, width: Int, height: Int, stride: Int): ByteBuffer {
    require(width in 1..1440 && height in 1..1440)
    val bytes = width * 4
    require(stride >= bytes && (height - 1L) * stride + bytes <= source.remaining())
    val rows = source.slice()
    val result = ByteBuffer.allocate(bytes * height)
    repeat(height) { row ->
        rows.limit(row * stride + bytes)
        rows.position(row * stride)
        result.put(rows)
    }
    result.flip()
    return result
}

internal fun projectionSize(width: Int, height: Int): Pair<Int, Int> {
    require(width > 0 && height > 0)
    val scale = minOf(1.0, 1440.0 / maxOf(width, height))
    return maxOf(1, (scale * width).toInt()) to maxOf(1, (scale * height).toInt())
}

internal fun currentFrame(now: Long, captured: Long) = captured >= 0 && now - captured in 0L..2500L
