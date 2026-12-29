package dev.auvia

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Color
import kotlin.math.cos
import kotlin.math.sin

internal enum class VoicePhase { LISTEN, THINK, SPEAK, PREVIEW }

/** Continuous energy for a voice visual. Speaking and previews keep moving without a microphone sample. */
internal fun voiceEnergy(phase: VoicePhase, turn: Float, level: Float, pulse: Float): Float {
    val wave = sin(turn)
    return when (phase) {
        VoicePhase.LISTEN -> .24f + .70f * level + .06f * wave
        VoicePhase.SPEAK -> .38f + .20f * wave + .26f * pulse + .22f * level
        VoicePhase.THINK -> .30f + .14f * wave
        VoicePhase.PREVIEW -> .48f + .24f * sin(turn * 2f)
    }.coerceIn(0f, 1f)
}

@Composable
internal fun ThinkingWave(prefs: VoicePrefs = VoicePrefs()) {
    VoiceGraphic(prefs, VoicePhase.THINK, height = 38.dp)
}

/** Scalar, session-local inputs only. This canvas never opens the microphone or retains PCM data. */
@Composable
internal fun VoiceGraphic(
    prefs: VoicePrefs,
    phase: VoicePhase,
    level: Float = 0f,
    beat: Int = 0,
    trace: FloatArray = FloatArray(0),
    height: Dp = 86.dp,
    expanded: Boolean = false
) {
    if (!prefs.showVisual) return
    val still = LocalStyle.current.reduceMotion
    val cycle = 3000
    val pulse = remember { Animatable(0f) }
    val strength = animateFloatAsState(if (still) 0f else level,
        animationSpec = if (still) snap() else tween(100), label = "Voice intensity")
    LaunchedEffect(beat, still) {
        if (phase == VoicePhase.SPEAK && beat > 0 && !still) {
            pulse.snapTo(1f)
            pulse.animateTo(0f, tween(280))
        }
    }
    val spin = if (still) null else rememberInfiniteTransition(label = "Voice motion")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(cycle, easing = LinearEasing)), label = "Phase")
    val colors = MaterialTheme.colorScheme
    val ink = remember(colors.primary, colors.secondary) {
        Brush.horizontalGradient(listOf(colors.secondary, colors.primary, colors.secondary))
    }
    val line = remember { Path() }
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val turn = 6.2831855f
        val t = if (spin == null) 1.2f else turn * spin.value
        val power = if (still) .62f else voiceEnergy(phase, t, strength.value,
            if (phase == VoicePhase.SPEAK) pulse.value else 0f)
        val width = if (expanded) size.width else minOf(size.width * .96f, 310.dp.toPx())
        if (width <= 0f || size.height <= 0f) return@Canvas
        val left = center.x - width / 2f
        val live = phase == VoicePhase.SPEAK && trace.isNotEmpty()
        // Speaking without a waveform is one orb. Never stack that orb on the ribbon.
        if (!expanded && phase == VoicePhase.SPEAK && !live && size.height >= 48.dp.toPx()) {
            voiceOrb(t, power, colors.primary, colors.secondary)
            return@Canvas
        }
        val frequency = if (phase == VoicePhase.SPEAK || phase == VoicePhase.PREVIEW) prefs.pitch / 100f else 1f
        if (live && !still && !expanded) {
            val slot = width / trace.size
            trace.forEachIndexed { i, amp ->
                val px = left + slot * (i + .5f)
                val half = size.height * (.035f + .46f * amp.coerceIn(0f, 1f))
                drawLine(ink, Offset(px, center.y - half), Offset(px, center.y + half),
                    strokeWidth = minOf(4.dp.toPx(), slot * .55f), cap = StrokeCap.Round)
            }
            return@Canvas
        }
        when (prefs.look) {
            VoiceLook.AURORA, VoiceLook.LIQUID, VoiceLook.MINIMAL -> {
                val layers = when (prefs.look) {
                    VoiceLook.AURORA -> 5
                    VoiceLook.LIQUID -> 3
                    else -> 1
                }
                repeat(layers) { layer ->
                    line.reset()
                    val count = if (expanded) 120 else 64
                    for (i in 0..count) {
                        val x = i.toFloat() / count
                        val envelope = .08f + .92f * sin(x * turn / 2f)
                        val wave = when (prefs.look) {
                            VoiceLook.AURORA -> sin(x * turn * 1.4f - t + layer * .5f) * .64f +
                                cos(x * turn * 2.6f + t * .5f) * .36f
                            VoiceLook.LIQUID -> sin(x * turn * 1.1f + t + layer * .55f) * .8f +
                                sin(x * turn * 3f - t) * .2f
                            else -> sin(x * turn * 3f - t)
                        }
                        val amplitude = if (prefs.look == VoiceLook.MINIMAL) .18f else .32f
                        val px = left + width * x
                        val py = center.y + size.height * power * amplitude * envelope * wave
                        if (i == 0) line.moveTo(px, py) else line.lineTo(px, py)
                    }
                    if (prefs.look == VoiceLook.AURORA) drawPath(line, ink, alpha = .10f,
                        style = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round))
                    drawPath(line, ink, alpha = if (layers == 1) 1f else .3f + .15f * layer,
                        style = Stroke(width = (if (prefs.look == VoiceLook.LIQUID) 4f else 1.8f).dp.toPx(),
                            cap = StrokeCap.Round))
                }
            }
            VoiceLook.GLOW -> voiceOrb(t, power, colors.primary, colors.secondary)
            VoiceLook.PULSE -> {
                val unit = minOf(width / 8f, size.height / 6f)
                repeat(5) { i ->
                    val x = center.x + (i - 2) * unit
                    val energy = .65f + .35f * sin(t * 3f + i * 1.5f)
                    val extent = (3 - kotlin.math.abs(i - 2)) * .80f
                    val half = unit * (.025f + extent * energy * power)
                    drawLine(colors.primary, Offset(x, center.y - half), Offset(x, center.y + half),
                        strokeWidth = unit * .52f, cap = StrokeCap.Round)
                }
            }
            VoiceLook.RIBBON -> {
                val samples = if (expanded) 144 else 80
                repeat(6) { layer ->
                    line.reset()
                    val lag = (layer - 2.5f) * .23f
                    for (i in 0..samples) {
                        val x = i.toFloat() / samples
                        val u = x * turn
                        val envelope = .18f + .82f * sin(u * .5f)
                        val shape = .65f * sin(1.55f * frequency * u - t + lag) +
                            .24f * cos(2.75f * u + t - lag) +
                            .11f * sin(4.6f * u - t * 2f + lag * 2f)
                        val px = left + width * x
                        val py = center.y + envelope * size.height * (shape * power * .445f + lag * .07f)
                        if (i == 0) line.moveTo(px, py) else line.lineTo(px, py)
                    }
                    if (expanded && layer == 3) {
                        drawPath(line, ink, alpha = .065f, style = Stroke(width = 12.dp.toPx()))
                        drawPath(line, ink, alpha = .14f, style = Stroke(width = 5.dp.toPx()))
                    }
                    drawPath(line, ink, alpha = if (layer == 3) 1f else .18f + layer * .074f,
                        style = Stroke(width = (if (layer == 3) 2.2f else 1.2f).dp.toPx(), cap = StrokeCap.Round))
                }
            }
            VoiceLook.HALO -> {
                val radius = minOf(size.height, width) * .43f
                repeat(5) { layer ->
                    line.reset()
                    for (i in 0..72) {
                        val angle = i / 72f * turn
                        val r = radius * (.48f + .071f * layer + power * .17f * sin(angle * 3f - t + layer * .89f))
                        val x = center.x + cos(angle) * r
                        val y = center.y + sin(angle) * r
                        if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
                    }
                    line.close()
                    drawPath(line, if (layer % 2 == 0) colors.primary else colors.secondary,
                        alpha = .9f - .14f * layer, style = Stroke(width = 1.6.dp.toPx()))
                }
            }
            VoiceLook.BARS -> repeat(29) { i ->
                val x = (i + .5f) / 29f
                val px = left + width * x
                val ripple = .62f + .38f * cos(x * turn * 3f * frequency - t * 2f)
                val half = size.height * (.04f + .36f * power * ripple * sin(turn * x / 2f))
                drawLine(ink, Offset(px, center.y - half), Offset(px, center.y + half),
                    strokeWidth = minOf(5.dp.toPx(), width / 48f), cap = StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.voiceOrb(turn: Float, power: Float, primary: Color, secondary: Color) {
    val base = minOf(size.minDimension, size.width * .72f) * (.20f + .18f * power)
    if (base <= 0f) return
    repeat(3) { layer ->
        val angle = turn * .65f + layer * 2.0943952f
        val spot = Offset(center.x + cos(angle) * base * .30f, center.y + sin(angle * 1.15f) * base * .18f)
        val radius = base * (.82f + .18f * sin(turn * 2f + layer))
        val ink = if (layer == 1) secondary else primary
        drawCircle(Brush.radialGradient(
            listOf(ink.copy(alpha = .70f), ink.copy(alpha = .10f), Color.Transparent), spot, radius), radius, spot)
    }
}

/** Soft, feathered light shared by Studio and voice. Frame updates only invalidate drawing. */
@Composable
internal fun AmbientLight(modifier: Modifier, level: Float = 0f, phase: VoicePhase? = null) {
    val style = LocalStyle.current
    if (style.highContrast) return
    val colors = MaterialTheme.colorScheme
    val clock = if (style.reduceMotion) null else rememberInfiniteTransition(label = "Ambient light")
        .animateFloat(0f, 6.2831855f, infiniteRepeatable(tween(12500, easing = LinearEasing)), label = "Drift")
    val power = animateFloatAsState(if (style.reduceMotion) 0f else level.coerceIn(0f, 1f),
        if (style.reduceMotion) snap() else tween(150), label = "Acoustic light")
    Canvas(modifier) {
        if (size.minDimension <= 0f) return@Canvas
        val t = clock?.value ?: 0f
        val y = if (phase == null) .44f else .275f
        val energy = if (phase == null) .14f else .18f + power.value * .14f
        repeat(3) { i ->
            val ink = when (i) { 0 -> colors.primary; 1 -> colors.secondary; else -> colors.tertiary }
            val angle = t + i * 2.094395f
            val at = Offset(size.width * (.5f + .35f * cos(angle)), size.height * (y + .125f * sin(angle)))
            val radius = size.minDimension * (.73f + .12f * sin(angle) + energy * .4f)
            drawCircle(Brush.radialGradient(listOf(ink.copy(alpha = energy), ink.copy(alpha = energy * .42f),
                ink.copy(alpha = 0f)), at, radius), radius, at)
        }
    }
}
