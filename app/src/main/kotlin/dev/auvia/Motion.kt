package dev.auvia

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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

// Animate the incoming layer only. A second composition would own duplicate effects and launchers.
@Composable
internal fun Modifier.enterPage(destination: Any, drawer: Boolean = false, travel: Int = 0): Modifier {
    val ms = LocalStyle.current.transitionMs
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val progress = remember(destination) { Animatable(if (ms == 0) 1f else 0f) }
    LaunchedEffect(destination, ms) {
        if (ms == 0) progress.snapTo(1f)
        else progress.animateTo(1f, spring(
            dampingRatio = if (drawer) 0.78f else 0.75f,
            stiffness = if (drawer) Spring.StiffnessMediumLow else Spring.StiffnessMedium))
    }
    return graphicsLayer {
        val remaining = 1f - progress.value
        alpha = 1f - remaining * .42f
        if (drawer) translationX = -direction * size.width * remaining
        else {
            if (travel == 0) translationY = 16.dp.toPx() * remaining
            else translationX = direction * travel * minOf(72.dp.toPx(), size.width * .2f) * remaining
            scaleX = 1f - .02f * remaining
            scaleY = scaleX
        }
    }
}
