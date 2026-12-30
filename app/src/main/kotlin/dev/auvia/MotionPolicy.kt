package dev.auvia

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

/** Android's remove-animations signal supplements, never overwrites, the saved Auvia choice. */
internal val LocalSystemReducedMotion = compositionLocalOf { false }

internal fun effectiveAppearance(saved: Appearance, systemReduced: Boolean): Appearance =
    if (systemReduced && !saved.reduceMotion) saved.copy(reduceMotion = true) else saved

@Composable
internal fun rememberSystemReducedMotion(): Boolean {
    val resolver = LocalContext.current.applicationContext.contentResolver
    fun disabled() = runCatching {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)
    var reduced by remember(resolver) { mutableStateOf(disabled()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { reduced = disabled() }
        }
        val registered = runCatching {
            resolver.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        }.isSuccess
        reduced = disabled()
        onDispose { if (registered) runCatching { resolver.unregisterContentObserver(observer) } }
    }
    return reduced
}

internal data class AdaptiveLayout(val rail: Boolean, val compact: Boolean, val contentWidth: Int)

/** Based on the actual available app window, including split-screen and rotation. */
internal fun adaptiveLayout(width: Float, height: Float, fontScale: Float, chat: Boolean): AdaptiveLayout {
    val rail = width >= 680f || (width >= 600f && height < 440f)
    val compact = height < 410f || width < 360f || fontScale > 1.25f
    return AdaptiveLayout(rail, compact, if (chat || width < 1000f) 760 else 880)
}

internal fun dockPreviewOffset(position: Float, count: Int, width: Int, rtl: Boolean): Float {
    if (count <= 0 || width <= 0 || !position.isFinite()) return 0f
    val offset = ((position.coerceIn(0f, count - 1f) + .5f) / count - .5f) * width
    return if (rtl) -offset else offset
}
