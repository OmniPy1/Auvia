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
    height: Dp = 86.dp
) {
    if (!prefs.showVisual) return
    val still = LocalStyle.current.reduceMotion
    val cycle = when (phase) {
        VoicePhase.LISTEN -> 2700
        VoicePhase.THINK -> 3900
        VoicePhase.SPEAK, VoicePhase.PREVIEW -> 195000 / prefs.speed
    }.coerceAtLeast(900)
    val pulse = remember { Animatable(0f) }
    val strength = animateFloatAsState(if (still) 0f else level,
        animationSpec = if (still) snap() else tween(100), label = "Voice intensity")
    LaunchedEffect(beat, still) {
        if (phase == VoicePhase.SPEAK && beat > 0 && !still) {
            pulse.snapTo(1f)
            pulse.animateTo(0f, tween(280))
        }
    }
    val loop = rememberInfiniteTransition(label = "Voice motion")
    val spin = loop.animateFloat(0f, 1f, infiniteRepeatable(tween(cycle, easing = LinearEasing)), label = "Phase")
    val colors = MaterialTheme.colorScheme
    val ink = remember(colors.primary, colors.secondary) {
        Brush.horizontalGradient(listOf(colors.secondary, colors.primary, colors.secondary))
    }
    val line = remember { Path() }
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val turn = 6.2831855f
        val t = if (still) 1.2f else turn * spin.value
        val power = if (still) .62f else voiceEnergy(phase, t, strength.value,
            if (phase == VoicePhase.SPEAK) pulse.value else 0f)
        val width = minOf(size.width * .96f, 310.dp.toPx())
        if (width <= 0f || size.height <= 0f) return@Canvas
        val left = center.x - width / 2f
        val live = phase == VoicePhase.SPEAK && trace.isNotEmpty()
        // Speaking without a waveform is one orb. Never stack that orb on the ribbon.
        if (phase == VoicePhase.SPEAK && !live && size.height >= 48.dp.toPx()) {
            voiceOrb(t, power, colors.primary, colors.secondary)
            return@Canvas
        }
        val frequency = if (phase == VoicePhase.SPEAK || phase == VoicePhase.PREVIEW) prefs.pitch / 100f else 1f
        if (live) {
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
            VoiceLook.PULSE -> {
                val unit = minOf(width / 8f, size.height / 6f)
                repeat(5) { i ->
                    val x = center.x + (i - 2) * unit
                    val energy = .65f + .35f * sin(t * 3f + i * 1.5f)
                    val extent = (3 - kotlin.math.abs(i - 2)) * .80f
                    val half = unit * (.025f + extent * energy * power)
                    drawLine(colors.onSurface, Offset(x, center.y - half), Offset(x, center.y + half),
                        strokeWidth = unit * .52f, cap = StrokeCap.Round)
                }
            }
            VoiceLook.RIBBON -> {
                val strands = 4
                repeat(strands) { layer ->
                    line.reset()
                    val lift = (layer - 1.5f) * size.height * .04f
                    for (i in 0..88) {
                        val x = i / 88f
                        val envelope = sin(x * turn / 2f)
                        val shape = sin(1.55f * frequency * turn * x - t)
                        val px = left + width * x
                        val py = center.y + envelope * shape * power * size.height * .40f + lift
                        if (i == 0) line.moveTo(px, py) else line.lineTo(px, py)
                    }
                    drawPath(line, ink, alpha = .28f + layer * .14f,
                        style = Stroke(width = (if (layer == 1 || layer == 2) 2.1f else 1.35f).dp.toPx(),
                            cap = StrokeCap.Round))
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
