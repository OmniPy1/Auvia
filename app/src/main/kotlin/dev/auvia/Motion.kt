package dev.auvia

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun readingStyle() = MaterialTheme.typography.bodyLarge.let {
    it.copy(fontSize = (it.fontSize.value * 1.02f).sp, lineHeight = (it.fontSize.value * 1.48f).sp)
}

/** Motion vocabulary: distinct by interaction, not a universal spring or scaling effect. */
internal enum class MotionKind(val label: String, val timingPercent: Int, val startAlpha: Float) {
    TAB("Tab navigation", 115, .88f),
    DRAWER("Drawer", 140, .92f),
    SETTINGS("Settings", 110, .80f),
    LIBRARY("Library and notes", 108, .76f),
    STUDIO("Creative studios", 120, .82f),
    VOICE("Voice", 128, .70f),
    CHAT("Conversation", 90, .86f),
    DATA("Activity and status", 94, .80f),
    TOOL("Tools and connectors", 105, .82f),
    SECTION("Section change", 76, .74f)
}
internal data class MotionFrame(val xDp: Float, val yDp: Float, val alpha: Float)

internal fun motionKind(destination: Any, drawer: Boolean, travel: Int): MotionKind = when {
    drawer -> MotionKind.DRAWER
    travel != 0 -> MotionKind.TAB
    destination == Place.CHAT -> MotionKind.CHAT
    destination is Place && destination in setOf(Place.PROJECTS, Place.NOTES, Place.MEMORY) -> MotionKind.LIBRARY
    destination is Place && destination in setOf(Place.STUDIO, Place.TOOLS, Place.LABS) -> MotionKind.STUDIO
    destination == Place.VOICE || destination == "voice" -> MotionKind.VOICE
    destination is Place && destination in setOf(Place.ACTIVITY, Place.BENCHMARK, Place.CENTER, Place.DEVICE) -> MotionKind.DATA
    destination == "appearance" || (destination is Place && destination in setOf(Place.LAYOUT, Place.PRIVACY, Place.IDENTITY, Place.BACKUPS)) -> MotionKind.SETTINGS
    destination is Place -> MotionKind.TOOL
    else -> MotionKind.SECTION
}

internal fun motionDuration(baseMs: Int, kind: MotionKind): Int =
    if (baseMs <= 0) 0 else (baseMs.coerceIn(1, 450) * kind.timingPercent / 100).coerceIn(1, 630)

internal fun motionFrame(kind: MotionKind, progress: Float, widthDp: Float, travel: Int = 0, rtl: Boolean = false): MotionFrame {
    val remaining = 1f - (if (progress.isFinite()) progress.coerceIn(0f, 1f) else 1f)
    val width = if (widthDp.isFinite()) widthDp.coerceAtLeast(0f) else 0f
    val direction = if (rtl) -1f else 1f
    val x = when (kind) {
        MotionKind.TAB -> direction * travel.coerceIn(-1, 1) * minOf(56f, width * .18f)
        MotionKind.DRAWER -> -direction * width
        MotionKind.SETTINGS -> direction * minOf(22f, width * .1f)
        MotionKind.TOOL -> direction * minOf(10f, width * .08f)
        else -> 0f
    }
    val y = when (kind) {
        MotionKind.LIBRARY -> 9f
        MotionKind.STUDIO -> 14f
        MotionKind.VOICE -> 5f
        MotionKind.DATA -> 4f
        MotionKind.TOOL -> 4f
        else -> 0f
    }
    return MotionFrame(x * remaining, y * remaining, 1f - (1f - kind.startAlpha) * remaining)
}

// All curves stay inside [0,1]. Gesture travel remains directional, never springs past its resting position.
internal val motionSettle: Easing = CubicBezierEasing(.18f, 0f, .20f, 1f)
internal val motionSubtle: Easing = CubicBezierEasing(.25f, 0f, .50f, 1f)
internal val motionImmediate: Easing = CubicBezierEasing(.10f, 0f, .32f, 1f)
internal fun motionEasing(kind: MotionKind): Easing = when (kind) {
    MotionKind.DRAWER, MotionKind.TAB, MotionKind.SETTINGS -> motionSettle
    MotionKind.VOICE, MotionKind.STUDIO, MotionKind.LIBRARY -> motionSubtle
    else -> motionImmediate
}

// Incoming layer only: preserve one composition owner, navigation state and launchers.
@Composable
internal fun Modifier.enterPage(destination: Any, drawer: Boolean = false, travel: Int = 0): Modifier {
    val ms = LocalStyle.current.transitionMs
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val kind = motionKind(destination, drawer, travel)
    val progress = remember(destination) { Animatable(if (ms == 0) 1f else 0f) }
    LaunchedEffect(destination, ms, kind) {
        if (ms == 0) progress.snapTo(1f)
        else progress.animateTo(1f, tween(motionDuration(ms, kind), easing = motionEasing(kind)))
    }
    return graphicsLayer {
        val frame = motionFrame(kind, if (ms == 0) 1f else progress.value, size.width / 1.dp.toPx(), travel, rtl)
        alpha = frame.alpha
        translationX = frame.xDp.dp.toPx()
        translationY = frame.yDp.dp.toPx()
    }
}
