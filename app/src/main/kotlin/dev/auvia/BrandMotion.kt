package dev.auvia

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** Read one root-owned animation clock in draw, not composition. */
internal val LocalBackdropTurn = compositionLocalOf<State<Float>?> { null }
internal data class BackdropAnchor(val center: Offset, val radius: Float, val width: Float)

private const val WAVE_WIDTH = 360f
private const val WAVE_RADIUS = 24f
private val TAU = (2.0 * PI).toFloat()

/** Keep the native paths, shaders and raster size stable during motion. */
internal class BrandArtwork(val mark: Painter, arc: Color, wave: Color, markSide: Float) {
    val markSize = Size(markSide, markSide)
    val warmHalo = Brush.radialGradient(listOf(arc.copy(alpha = .16f), Color.Transparent),
        center = Offset.Zero, radius = 1f)
    val coolHalo = Brush.radialGradient(listOf(wave.copy(alpha = .11f), Color.Transparent),
        center = Offset.Zero, radius = 1f)
    val ribbon = Brush.horizontalGradient(
        0f to Color.Transparent, .22f to arc, .54f to arc.copy(alpha = .72f),
        .78f to wave, 1f to Color.Transparent, startX = -WAVE_WIDTH / 2f, endX = WAVE_WIDTH / 2f
    )
    val paths = Array(3) { Path() }
    val strokes = arrayOf(.72f, .36f, .13f, .027f).map { Stroke(width = WAVE_RADIUS * it) }
    val strokeAlphas = floatArrayOf(.022f, .045f, .08f, .16f)
}

/** The launcher, splash and all in-app logo placements use the exact same vector. */
@Composable
internal fun brandArtwork(): BrandArtwork {
    val mark = painterResource(R.drawable.brand_foreground)
    val arc = colorResource(R.color.brand_arc)
    val wave = colorResource(R.color.brand_wave)
    // Reuse one density-appropriate raster even while the mark moves or changes size.
    val markSide = with(LocalDensity.current) { 192.dp.toPx() }
    return remember(mark, arc, wave, markSide) { BrandArtwork(mark, arc, wave, markSide) }
}

internal fun backdropWaveY(fraction: Float, turn: Float, lane: Int): Float {
    val phase = turn * TAU
    val x = fraction * TAU
    return .66f * sin(x + phase + lane * .24f) +
        .22f * sin(x * 2f - phase + lane * .16f)
}

/** Flowing translucent wave behind the brand; only its phase changes with time. */
internal fun DrawScope.drawBrandArtwork(art: BrandArtwork, origin: Offset, radius: Float,
                                         width: Float, turn: Float, highContrast: Boolean, alpha: Float = 1f) {
    if (!radius.isFinite() || radius <= 0f || !width.isFinite() || width <= 0f ||
        !origin.x.isFinite() || !origin.y.isFinite() || !alpha.isFinite() || alpha <= 0f) return
    val phase = if (turn.isFinite()) turn else 0f
    val markAlpha = alpha.coerceIn(0f, 1f)
    val opacity = (if (highContrast) .42f else 1f) * markAlpha
    val breathe = .5f + .5f * sin(phase * TAU)
    val halo = radius * (2.75f + .26f * breathe)
    translate(origin.x, origin.y) {
        // Scale a unit halo instead of generating different radial shaders on every frame.
        translate(-radius * .52f, 0f) {
            scale(halo, halo, pivot = Offset.Zero) {
                drawCircle(art.warmHalo, radius = 1f, center = Offset.Zero, alpha = opacity)
            }
        }
        translate(radius * .55f, radius * .18f) {
            scale(halo, halo, pivot = Offset.Zero) {
                drawCircle(art.coolHalo, radius = 1f, center = Offset.Zero, alpha = opacity)
            }
        }
        scale(width / WAVE_WIDTH, radius / WAVE_RADIUS, pivot = Offset.Zero) {
            for (lane in art.paths.indices) {
                val path = art.paths[lane]
                path.reset()
                for (i in 0..64) {
                    val f = i / 64f
                    val x = -WAVE_WIDTH / 2f + f * WAVE_WIDTH
                    val y = WAVE_RADIUS * (.36f + lane * .12f) +
                        WAVE_RADIUS * .72f * backdropWaveY(f, phase, lane)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                for (i in art.strokes.indices) {
                    val a = art.strokeAlphas[i] * opacity * (1f - lane * .20f)
                    drawPath(path, art.ribbon, alpha = a, style = art.strokes[i])
                }
            }
        }
        // Logo footprint matches the old 108-unit vector without resizing its raster.
        val side = radius * 3.86f
        translate(-side / 2f, -side / 2f) {
            val rasterScale = side / art.markSize.width
            scale(rasterScale, rasterScale, pivot = Offset.Zero) {
                with(art.mark) { draw(art.markSize, alpha = markAlpha) }
            }
        }
    }
}

