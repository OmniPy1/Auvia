package dev.auvia

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

internal fun pageStep(distance: Float, velocity: Float, width: Float): Int {
    if (width <= 0 || distance * velocity < -width * 25f) return 0
    val crosses = abs(distance) >= width * .22f ||
        (abs(distance) > width * .055f && abs(velocity) > width * 1.15f)
    return if (!crosses) 0 else if (distance < 0) 1 else -1
}

@Composable
internal fun PageSurface(page: Place, dock: DockPrefs, hover: Shortcut?, enabled: Boolean,
                         open: (Place) -> Unit, drawer: () -> Unit, body: @Composable () -> Unit) {
    val ms = LocalStyle.current.transitionMs
    val colors = MaterialTheme.colorScheme
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val index = dock.tabs.indexOfFirst { it.place == page }
    val move by rememberUpdatedState(open)
    val reveal by rememberUpdatedState(drawer)
    var drag by remember(page) { mutableFloatStateOf(0f) }
    val settle by animateFloatAsState(drag, if (ms == 0 || drag != 0f) snap() else spring(
        dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow), label = "Page return")
    val shade by animateFloatAsState(if (hover == null) 0f else 1f, tween(ms / 2), label = "Tab preview")
    var last by remember { mutableStateOf<Shortcut?>(null) }
    if (hover != null) SideEffect { last = hover }
    val face = if (page == Place.CHAT) Modifier.clip(RoundedCornerShape(
        topStart = (LocalStyle.current.corner * 1.55f).dp, topEnd = (LocalStyle.current.corner * 1.55f).dp
    )).background(colors.surfaceContainerLow) else Modifier
    Box(Modifier.fillMaxSize().testTag("page-" + page.name)
        .pointerInput(page, dock, enabled, rtl) {
            if (!enabled || (index == -1 && page != Place.CHAT)) return@pointerInput
            awaitEachGesture {
                val first = awaitFirstDown(requireUnconsumed = false)
                val tracker = VelocityTracker()
                tracker.addPosition(first.uptimeMillis, first.position)
                var active = false
                val width = size.width.toFloat()
                // Observe after children. A text selection, slider, carousel or list owns its drag.
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.singleOrNull() ?: break
                        if (change.id != first.id || change.isConsumed) break
                        val delta = change.position - first.position
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!change.pressed) {
                            if (active) {
                                change.consume()
                                val step = pageStep(delta.x, tracker.calculateVelocity().x, width) * if (rtl) -1 else 1
                                if (step < 0 && page == Place.CHAT) reveal()
                                else if (step != 0 && index >= 0) dock.tabs.getOrNull(index + step)?.let { move(it.place) }
                            }
                            break
                        }
                        if (!active) {
                            if (change.uptimeMillis - first.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
                            if (delta.getDistance() < viewConfiguration.touchSlop) continue
                            if (abs(delta.x) < abs(delta.y) * 1.65f) break
                            active = true
                        }
                        change.consume()
                        drag = delta.x.coerceIn(-width, width) * .62f
                    }
                } finally { drag = 0f }
            }
        }.offset {
            val offset = if (ms == 0) 0f else if (drag == 0f) settle else drag
            IntOffset((if (rtl) -offset else offset).roundToInt(), 0)
        }.then(face)) {
        val background = if (page == Place.CHAT) colors.surfaceContainerLow else colors.surface
        Box(Modifier.fillMaxSize().padding(horizontal = dock.margin.dp).drawWithContent {
            drawContent()
            if (shade > 0f) drawRect(background, alpha = .91f * shade)
        }) { body() }
        (hover ?: last)?.let { tab ->
            if (shade > 0f) Icon(tab.mark.vector, null, Modifier.align(Alignment.Center)
                .size(56.dp).graphicsLayer { alpha = shade * .16f }, tint = colors.onSurface)
        }
    }
}
