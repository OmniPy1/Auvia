package dev.auvia

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** Preview stays in memory; the shaded margins are excluded from the selected region. */
@Composable
internal fun PhotoPreview(jpeg: ByteArray, region: PhotoRegion = PhotoRegion()) {
    val bitmap = remember(jpeg) { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) } ?: return
    // Bitmap references are scoped to this composition; don't persist in the workspace.
    val preview = remember(bitmap) { bitmap.asImageBitmap() }
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val ratio = bitmap.width.toFloat() / bitmap.height
        val w = minOf(maxWidth, 220.dp * ratio)
        Image(preview, "Selected image preview",
            modifier = Modifier.width(w).height(w / ratio).drawWithContent {
                drawContent()
                val l = size.width * region.left
                val r = size.width * region.right
                val t = size.height * region.top
                val b = size.height * region.bottom
                val shade = Color.Black.copy(alpha = .64f)
                drawRect(shade, Offset.Zero, Size(size.width, t))
                drawRect(shade, Offset(0f, b), Size(size.width, size.height - b))
                drawRect(shade, Offset(0f, t), Size(l, b - t))
                drawRect(shade, Offset(r, t), Size(size.width - r, b - t))
            }, contentScale = ContentScale.FillBounds)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PhotoRegionControls(region: PhotoRegion, change: (PhotoRegion) -> Unit) {
    Text("Horizontal selection", style = MaterialTheme.typography.labelMedium)
    RangeSlider(value = region.left..region.right,
        onValueChange = { change(region.horizontal(it.start, it.endInclusive)) },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Horizontal image selection" })
    Text("Vertical selection", style = MaterialTheme.typography.labelMedium)
    RangeSlider(value = region.top..region.bottom,
        onValueChange = { change(region.vertical(it.start, it.endInclusive)) },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Vertical image selection" })
}
