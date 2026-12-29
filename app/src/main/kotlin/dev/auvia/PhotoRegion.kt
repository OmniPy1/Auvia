package dev.auvia

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import kotlin.math.ceil
import kotlin.math.floor

/** Normalized user-selected edges, with at least five percent of each dimension retained. */
internal data class PhotoRegion(
    val left: Float = 0f, val top: Float = 0f,
    val right: Float = 1f, val bottom: Float = 1f
) {
    init {
        require(listOf(left, top, right, bottom).all { it.isFinite() && it in 0f..1f })
        require(right - left >= .049f && bottom - top >= .049f)
    }
    fun horizontal(start: Float, end: Float): PhotoRegion =
        copy(left = start.coerceIn(0f, end.coerceIn(.05f, 1f) - .05f),
            right = end.coerceIn(.05f, 1f))
    fun vertical(start: Float, end: Float): PhotoRegion =
        copy(top = start.coerceIn(0f, end.coerceIn(.05f, 1f) - .05f),
            bottom = end.coerceIn(.05f, 1f))
    fun bounds(width: Int, height: Int): PhotoBounds {
        require(width in 1..2048 && height in 1..2048)
        val x = ceil(left * width).toInt().coerceIn(0, width - 1)
        val y = ceil(top * height).toInt().coerceIn(0, height - 1)
        return PhotoBounds(x, y, floor(right * width).toInt().coerceIn(x + 1, width),
            floor(bottom * height).toInt().coerceIn(y + 1, height))
    }
}
internal data class PhotoBounds(val left: Int, val top: Int, val right: Int, val bottom: Int)

internal fun croppedPhoto(jpeg: ByteArray, region: PhotoRegion): ByteArray {
    require(jpeg.size in 32..(900 * 1024))
    if (region == PhotoRegion()) return jpeg
    val bitmap = requireNotNull(BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size))
    try {
        val b = region.bounds(bitmap.width, bitmap.height)
        val crop = Bitmap.createBitmap(bitmap, b.left, b.top, b.right - b.left, b.bottom - b.top)
        try {
            val out = ByteArrayOutputStream()
            for (quality in listOf(88, 75, 60, 45, 30)) {
                out.reset()
                check(crop.compress(Bitmap.CompressFormat.JPEG, quality, out))
                if (out.size() in 32..(900 * 1024)) return out.toByteArray()
            }
            error("Selected image exceeds the JPEG limit")
        } finally {
            if (crop !== bitmap) crop.recycle()
        }
    } finally { bitmap.recycle() }
}
