package dev.auvia

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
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
    val title = LocalDockTitles.current[page] ?: page.title
    val canGoBack = page == Place.CHAT || index > 0
    val canGoForward = index >= 0 && index < dock.tabs.lastIndex
    val move by rememberUpdatedState(open)
    val reveal by rememberUpdatedState(drawer)
    val scope = rememberCoroutineScope()
    var drag by remember(page) { mutableFloatStateOf(0f) }
    var returnJob by remember(page) { mutableStateOf<Job?>(null) }
    // Only the drawing layer observes drag each frame. Do not create a new
    // composition animation target on every pointer event.
    val shade = animateFloatAsState(if (hover == null) 0f else 1f, if (ms == 0) snap() else tween((ms / 2).coerceAtLeast(1), easing = motionSubtle), label = "Tab preview")
    var last by remember { mutableStateOf<Shortcut?>(null) }
    if (hover != null) SideEffect { last = hover }
    val face = if (page == Place.CHAT) Modifier.clip(RoundedCornerShape(
        topStart = (LocalStyle.current.corner * 1.55f).dp, topEnd = (LocalStyle.current.corner * 1.55f).dp
    )).background(colors.surfaceContainerLow) else Modifier
    Box(Modifier.fillMaxSize().testTag("page-" + page.name).semantics { paneTitle = title }
        .pointerInput(page, dock, enabled, rtl, ms) {
            if (!enabled || (index == -1 && page != Place.CHAT)) return@pointerInput
            awaitEachGesture {
                val first = awaitFirstDown(requireUnconsumed = false)
                val tracker = VelocityTracker()
                tracker.addPosition(first.uptimeMillis, first.position)
                var active = false
                var committed = false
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
                                else if (step != 0 && index >= 0) dock.tabs.getOrNull(index + step)?.let {
                                    committed = true
                                    move(it.place)
                                }
                            }
                            break
                        }
                        if (!active) {
                            if (change.uptimeMillis - first.uptimeMillis >= viewConfiguration.longPressTimeoutMillis) break
                            if (delta.getDistance() < viewConfiguration.touchSlop) continue
                            if (abs(delta.x) < abs(delta.y) * 1.65f) break
                            // Leave outward drags at a boundary to the parent.
                            val backwards = if (rtl) delta.x < 0 else delta.x > 0
                            if (if (backwards) !canGoBack else !canGoForward) break
                            returnJob?.cancel()
                            returnJob = null
                            active = true
                        }
                        change.consume()
                        val logical = if (rtl) -delta.x else delta.x
                        val offset = logical.coerceIn(if (canGoForward) -width else 0f, if (canGoBack) width else 0f)
                        drag = if (ms == 0) 0f else offset * (if (rtl) -.62f else .62f)
                    }
                } finally {
                    if (active) {
                        if (committed || ms == 0) drag = 0f
                        else {
                            val start = drag
                            if (start != 0f) returnJob = scope.launch {
                                animate(start, 0f, animationSpec = tween(motionDuration(ms, MotionKind.TAB),
                                    easing = motionSettle)) { value, _ -> drag = value }
                                drag = 0f
                            }
                        }
                    }
                }
            }
        }.clip(androidx.compose.ui.graphics.RectangleShape)) {
        // Fixed hit-test coordinates: moving the visible layer must not also
        // move the pointer recognizer's origin underneath the user's finger.
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = if (ms == 0) 0f else drag }.then(face)) {
            val background = if (page == Place.CHAT) colors.surfaceContainerLow else colors.surface
            Box(Modifier.fillMaxSize().padding(horizontal = dock.margin.dp).drawWithContent {
                drawContent()
                if (shade.value > 0f) drawRect(background, alpha = shade.value)
            }) { body() }
            (hover ?: last)?.let { tab ->
                Icon(tab.mark.vector, null, Modifier.align(Alignment.Center)
                    .size(56.dp).graphicsLayer { alpha = shade.value * .58f }, tint = colors.onSurface)
            }
        }
    }
}
