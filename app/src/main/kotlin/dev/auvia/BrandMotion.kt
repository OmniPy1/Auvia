package dev.auvia

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import kotlin.math.PI
import kotlin.math.sin

/** Read one root-owned animation clock in draw, not composition. */
internal val LocalBackdropTurn = compositionLocalOf<State<Float>?> { null }
internal data class BackdropAnchor(val center: Offset, val radius: Float, val width: Float)
internal data class BrandArtwork(val mark: Painter, val arc: Color, val wave: Color)

/** The launcher, splash and all in-app logo placements use the exact same vector. */
@Composable
internal fun brandArtwork(): BrandArtwork = BrandArtwork(
    painterResource(R.drawable.brand_foreground),
    colorResource(R.color.brand_arc),
    colorResource(R.color.brand_wave)
)

internal fun backdropWaveY(fraction: Float, turn: Float, lane: Int): Float {
    val tau = (2.0 * PI).toFloat()
    val phase = turn * tau
    val x = fraction * tau
    return .66f * sin(x + phase + lane * .24f) +
        .22f * sin(x * 2f - phase + lane * .16f)
}

/** Flowing translucent wave behind the brand; only its phase changes with time. */
internal fun DrawScope.drawBrandArtwork(art: BrandArtwork, origin: Offset, radius: Float,
                                         width: Float, turn: Float, highContrast: Boolean) {
    if (radius <= 0f || width <= 0f) return
    val left = origin.x - width / 2f
    val right = origin.x + width / 2f
    val breathe = .5f + .5f * sin(turn * (2.0 * PI).toFloat())
    val opacity = if (highContrast) .42f else 1f
    val halo = radius * (2.75f + .26f * breathe)
    val warm = origin - Offset(radius * .52f, 0f)
    val cool = origin + Offset(radius * .55f, radius * .18f)
    drawCircle(Brush.radialGradient(listOf(art.arc.copy(alpha = .16f * opacity), Color.Transparent),
        warm, halo), halo, warm)
    drawCircle(Brush.radialGradient(listOf(art.wave.copy(alpha = .11f * opacity), Color.Transparent),
        cool, halo), halo, cool)
    for (lane in 0..2) {
        val path = Path()
        for (i in 0..64) {
            val f = i / 64f
            val x = left + f * width
            val y = origin.y + radius * (.36f + lane * .12f) +
                radius * .72f * backdropWaveY(f, turn, lane)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        // Wide, faint strokes create a soft ribbon without blur shaders or noisy particles.
        for ((stroke, alpha) in listOf(.72f to .022f, .36f to .045f, .13f to .08f, .027f to .16f)) {
            val a = alpha * opacity * (1f - lane * .20f)
            val blend = Brush.horizontalGradient(
                0f to Color.Transparent, .22f to art.arc.copy(alpha = a),
                .54f to art.arc.copy(alpha = a * .72f), .78f to art.wave.copy(alpha = a),
                1f to Color.Transparent, startX = left, endX = right
            )
            drawPath(path, blend, style = Stroke(width = radius * stroke))
        }
    }
    // Actual logo spans roughly 56 of its 108 vector units. Match the visible
    // footprint to twice the radius; transparent vector padding is intentional.
    val side = radius * 3.86f
    translate(origin.x - side / 2f, origin.y - side / 2f) {
        with(art.mark) { draw(Size(side, side)) }
    }
}
