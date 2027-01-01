package dev.auvia

import java.nio.ByteBuffer

// ImageReader rows can include padding, including an incomplete final padding row.
internal fun packedRgba(source: ByteBuffer, width: Int, height: Int, stride: Int, region: PhotoRegion = PhotoRegion()): ByteBuffer {
    require(width in 1..1440 && height in 1..1440)
    require(stride >= width * 4 && (height - 1L) * stride + width * 4 <= source.remaining())
    val bounds = region.bounds(width, height)
    val bytes = (bounds.right - bounds.left) * 4
    val rows = source.slice()
    val result = ByteBuffer.allocate(bytes * (bounds.bottom - bounds.top))
    for (row in bounds.top until bounds.bottom) {
        val start = row * stride + bounds.left * 4
        rows.limit(start + bytes)
        rows.position(start)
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
