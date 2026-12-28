package dev.auvia

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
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
    it.copy(fontFamily = FontFamily.Serif, fontSize = (it.fontSize.value * 1.08f).sp,
        lineHeight = (it.lineHeight.value * 1.13f).sp)
}

// Animate the incoming layer only. A second composition would own duplicate effects and launchers.
@Composable
internal fun Modifier.enterPage(destination: Any, drawer: Boolean = false, travel: Int = 0): Modifier {
    val ms = LocalStyle.current.transitionMs
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val progress = remember(destination) { Animatable(if (ms == 0) 1f else 0f) }
    LaunchedEffect(destination, ms) {
        if (ms == 0) progress.snapTo(1f)
        else progress.animateTo(1f, tween(if (drawer) ms * 3 / 2 else ms, easing = LinearOutSlowInEasing))
    }
    return graphicsLayer {
        val remaining = 1f - progress.value
        alpha = 1f - remaining * .42f
        if (drawer) translationX = -direction * size.width * remaining
        else {
            if (travel == 0) translationY = 9.dp.toPx() * remaining
            else translationX = direction * travel * minOf(56.dp.toPx(), size.width * .14f) * remaining
            scaleX = 1f - .012f * remaining
            scaleY = scaleX
        }
    }
}
