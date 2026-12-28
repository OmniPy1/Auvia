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
import kotlin.math.cos
import kotlin.math.sin

internal enum class VoicePhase { LISTEN, THINK, SPEAK, PREVIEW }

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
    height: Dp = 86.dp
) {
    if (!prefs.showVisual) return
    val still = LocalStyle.current.reduceMotion
    val cycle = when (phase) {
        VoicePhase.LISTEN -> 2700
        VoicePhase.THINK -> 3900
        VoicePhase.SPEAK, VoicePhase.PREVIEW -> 195000 / prefs.speed
    }
    val preview = remember { Animatable(0f) }
    val pulse = remember { Animatable(0f) }
    val strength = animateFloatAsState(if (still) 0f else level,
        animationSpec = if (still) snap() else tween(100), label = "Voice intensity")
    LaunchedEffect(prefs.look, prefs.pitch, prefs.speed, phase, still) {
        if (phase == VoicePhase.PREVIEW && !still) {
            preview.snapTo(0f)
            preview.animateTo(1f, tween(cycle, easing = LinearEasing))
        }
    }
    LaunchedEffect(beat, still) {
        if (phase == VoicePhase.SPEAK && beat > 0 && !still) {
            pulse.snapTo(1f)
            pulse.animateTo(0f, tween(190))
        }
    }
    val motion = if (still || phase == VoicePhase.PREVIEW) null else {
        val loop = rememberInfiniteTransition(label = "Live voice")
        loop.animateFloat(0f, 1f, infiniteRepeatable(tween(cycle, easing = LinearEasing)),
            label = "Phase")
    }
    val colors = MaterialTheme.colorScheme
    val ink = remember(colors.primary, colors.secondary) {
        Brush.horizontalGradient(listOf(colors.secondary, colors.primary, colors.secondary))
    }
    val line = remember { Path() }
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val turn = 6.2831855f
        val t = if (still) .7f else turn * (motion?.value ?: preview.value)
        val power = if (still) .62f else when (phase) {
            VoicePhase.LISTEN -> .26f + .74f * strength.value
            VoicePhase.SPEAK -> .30f + .58f * maxOf(strength.value, pulse.value) + .10f * sin(3f * t)
            VoicePhase.THINK -> .31f + .12f * sin(t)
            VoicePhase.PREVIEW -> .65f + .21f * sin(2f * t)
        }
        val width = minOf(size.width * .96f, 310.dp.toPx())
        if (width <= 0f || size.height <= 0f) return@Canvas
        val left = center.x - width / 2f
        val frequency = if (phase == VoicePhase.SPEAK || phase == VoicePhase.PREVIEW) prefs.pitch / 100f else 1f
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
            VoiceLook.RIBBON -> repeat(6) { layer ->
                line.reset()
                for (i in 0..88) {
                    val x = i / 88f
                    val envelope = sin(x * turn / 2f)
                    val shape = .70f * sin(1.6f * frequency * turn * x - t + layer * .38f) +
                        .30f * sin(turn * x * 3f + t + layer * .3f)
                    val px = left + width * x
                    val py = center.y + envelope * shape * power * size.height * .48f
                    if (i == 0) line.moveTo(px, py) else line.lineTo(px, py)
                }
                drawPath(line, ink, alpha = .24f + layer * .13f,
                    style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round))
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
