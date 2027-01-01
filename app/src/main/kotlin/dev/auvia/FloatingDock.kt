package dev.auvia

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import kotlin.math.abs
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.material.icons.outlined.*
import kotlin.math.roundToInt

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

internal val LocalDockTitles = staticCompositionLocalOf<Map<Place, String>> { emptyMap() }
internal val LocalDock = compositionLocalOf { DockPrefs() }

internal val Mark.vector: ImageVector get() = when (this) {
    Mark.CHAT -> conversationSolid
    Mark.BOOKMARK -> Icons.Rounded.Bookmarks
    Mark.PULSE -> Icons.Rounded.Timeline
    Mark.TUNE -> Icons.Rounded.Tune
    Mark.MODEL -> Icons.Rounded.Psychology
    Mark.PERSON -> Icons.Rounded.Person
    Mark.MIC -> Icons.Rounded.Mic
    Mark.TEAM -> Icons.Rounded.Groups
    Mark.LAB -> Icons.Rounded.Science
    Mark.GAUGE -> Icons.Rounded.Speed
    Mark.CODE -> Icons.Rounded.Code
    Mark.LOCK -> Icons.Rounded.Lock
    Mark.PHONE -> Icons.Rounded.Smartphone
    Mark.GRID -> Icons.Rounded.GridView
    Mark.HEART -> Icons.Rounded.Favorite
    Mark.STAR -> Icons.Rounded.Star
    Mark.HOME -> Icons.Rounded.Home
    Mark.SPARK -> Icons.Rounded.AutoAwesome
    Mark.PEN -> Icons.Rounded.Edit
    Mark.GEAR -> Icons.Rounded.Settings
    Mark.MOON -> Icons.Rounded.DarkMode
    Mark.BOLT -> Icons.Rounded.Bolt
}

internal val Mark.outline: ImageVector get() = when (this) {
    Mark.CHAT -> conversationStroke
    Mark.BOOKMARK -> Icons.Outlined.Bookmarks
    Mark.PULSE -> Icons.Outlined.Timeline
    Mark.TUNE -> Icons.Outlined.Tune
    Mark.MODEL -> Icons.Outlined.Psychology
    Mark.PERSON -> Icons.Outlined.Person
    Mark.MIC -> Icons.Outlined.Mic
    Mark.TEAM -> Icons.Outlined.Groups
    Mark.LAB -> Icons.Outlined.Science
    Mark.GAUGE -> Icons.Outlined.Speed
    Mark.CODE -> Icons.Outlined.Code
    Mark.LOCK -> Icons.Outlined.Lock
    Mark.PHONE -> Icons.Outlined.Smartphone
    Mark.GRID -> Icons.Outlined.GridView
    Mark.HEART -> Icons.Outlined.Favorite
    Mark.STAR -> Icons.Outlined.Star
    Mark.HOME -> Icons.Outlined.Home
    Mark.SPARK -> Icons.Outlined.AutoAwesome
    Mark.PEN -> Icons.Outlined.Edit
    Mark.GEAR -> Icons.Outlined.Settings
    Mark.MOON -> Icons.Outlined.DarkMode
    Mark.BOLT -> Icons.Outlined.Bolt
}

private val conversationSolid by lazy { conversationMark(true) }
private val conversationStroke by lazy { conversationMark(false) }

private fun conversationMark(solid: Boolean) = ImageVector.Builder(
    name = "Conversation", defaultWidth = 24.dp, defaultHeight = 24.dp,
    viewportWidth = 24f, viewportHeight = 24f
).apply {
    val ink = SolidColor(Color.Black)
    path(fill = if (solid) ink else null, stroke = ink, strokeLineWidth = if (solid) 1f else 1.7f,
        strokeLineJoin = StrokeJoin.Round) {
        moveTo(15.8f, 8f)
        curveTo(14.9f, 4.3f, 11.5f, 2.4f, 8.4f, 2.9f)
        curveTo(2.9f, 3.7f, .6f, 9.7f, 4f, 14.2f)
        lineTo(2f, 17f)
        lineTo(8f, 17f)
        curveTo(7.5f, 12f, 11f, 8.3f, 15.8f, 8f)
        close()
        moveTo(16f, 21f)
        curveTo(8.9f, 21f, 8.9f, 10.4f, 16f, 10.4f)
        curveTo(20.5f, 10.4f, 22.7f, 15.3f, 20.2f, 18.9f)
        lineTo(22f, 21f)
        close()
    }
}.build()

@Composable
private fun DockItem(tab: Shortcut, selected: Boolean, highlight: Boolean, dragging: Boolean,
                     prefs: DockPrefs, labels: Boolean, modifier: Modifier, prefix: String,
                     individual: Boolean, select: ((Place) -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val style = LocalStyle.current
    val ms = style.transitionMs
    val view = androidx.compose.ui.platform.LocalView.current
    val title = LocalDockTitles.current[tab.place] ?: tab.place.title
    val interaction = remember(tab.place) { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val active = if (prefs.capsule && !style.highContrast) colors.onSurface else colors.primary
    val ink by animateColorAsState(when {
        focused -> colors.primary
        highlight -> active
        style.highContrast -> colors.onSurface
        else -> colors.onSurfaceVariant
    }, animationSpec = if (ms == 0) snap() else tween(ms * 2 / 3), label = "Navigation ink")
    val scale by animateFloatAsState(when {
        ms == 0 -> 1f
        dragging -> if (highlight) 1.18f else .84f
        pressed -> .87f
        focused -> 1.12f
        else -> 1f
    }, animationSpec = if (ms == 0) snap() else tween(if (pressed || dragging) ms / 2 else ms,
        easing = LinearOutSlowInEasing), label = "Navigation scale")
    val action = if (select == null) Modifier else Modifier.testTag(prefix + tab.place.name)
        .selectable(selected = selected, role = Role.Tab, interactionSource = interaction,
            indication = null, onClick = {
                if (prefs.haptics && !selected) view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                select(tab.place)
            })
    val back = if (individual && prefs.capsule && selected)
        Modifier.background(colors.onSurface.copy(alpha = if (style.highContrast) .19f else .085f),
            RoundedCornerShape(50)) else Modifier
    val focusRing = if (focused) Modifier.border(2.dp, colors.primary, RoundedCornerShape(50)) else Modifier
    Column(modifier.heightIn(min = 48.dp).then(action).then(back).then(focusRing).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(if (highlight) tab.mark.vector else tab.mark.outline, if (labels) null else title,
            Modifier.size(prefs.iconSize.dp).scale(scale), tint = ink)
        if (labels) {
            Spacer(Modifier.height(3.dp))
            Text(title, color = ink, style = MaterialTheme.typography.labelMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

@Composable
internal fun DockPreview(prefs: DockPrefs) {
    var example by remember(prefs.tabs.map { it.place }) { mutableStateOf(prefs.tabs.first().place) }
    FloatingDock(false, example, prefs, {}, { example = it }, preview = true)
}

@Composable
internal fun FloatingDock(wide: Boolean, page: Place, prefs: DockPrefs, onHover: (Shortcut?) -> Unit = {}, select: ((Place) -> Unit)?) {
    FloatingDock(wide, page, prefs, onHover, select, preview = false)
}

@Composable
private fun FloatingDock(wide: Boolean, page: Place, prefs: DockPrefs, onHover: (Shortcut?) -> Unit, select: ((Place) -> Unit)?, preview: Boolean) {
    val style = LocalStyle.current
    val colors = MaterialTheme.colorScheme
    val special = style.finish == Finish.GLASS || style.finish == Finish.AURORA
    val count = prefs.tabs.size
    val frame = if (wide) Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp).width(92.dp)
        else Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
            .widthIn(max = (count * 80).dp).fillMaxWidth()
    val wash = if (special && !style.highContrast)
        Modifier.background(Brush.linearGradient(listOf(colors.primary.copy(alpha = .09f),
            Color.Transparent, colors.secondary.copy(alpha = .075f))), RoundedCornerShape(style.corner.dp))
        else Modifier
    val prefix = if (preview) "preview-dock-" else if (LocalDockTitles.current.isNotEmpty()) "setup-dock-" else "dock-"
    BoxWithConstraints(frame.then(wash).padding(4.dp)) {
        val slot = if (wide) maxWidth else maxWidth / count
        val label = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
        val measurer = rememberTextMeasurer()
        val titles = LocalDockTitles.current
        val labelPadding = with(androidx.compose.ui.platform.LocalDensity.current) { 6.dp.roundToPx() }
        val labels = prefs.labels && prefs.tabs.all {
            measurer.measure(titles[it.place] ?: it.place.title, style = label, maxLines = 1).size.width + labelPadding <=
                constraints.maxWidth / (if (wide) 1 else count)
        }
        if (wide) {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                prefs.tabs.forEach {
                    DockItem(it, page == it.place, page == it.place, false, prefs, labels,
                        Modifier.fillMaxWidth(), prefix, true, select)
                }
            }
        } else if (slot < 48.dp) {
            Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup()) {
                prefs.tabs.forEach {
                    DockItem(it, page == it.place, page == it.place, false, prefs, labels,
                        Modifier.width(48.dp), prefix, true, select)
                }
            }
        } else {
            DockRow(page, prefs, labels, prefix, onHover, select)
        }
    }
}

@Composable
private fun DockRow(page: Place, prefs: DockPrefs, labels: Boolean, prefix: String, onHover: (Shortcut?) -> Unit, select: ((Place) -> Unit)?) {
    val tabs = prefs.tabs
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val selected = tabs.indexOfFirst { it.place == page }
    val style = LocalStyle.current
    val ms = style.transitionMs
    val colors = MaterialTheme.colorScheme
    val fill = colors.onSurface.copy(alpha = if (style.highContrast) .19f else .085f * style.alpha)
    val navigate by rememberUpdatedState(select)
    val showPreview by rememberUpdatedState(onHover)
    val vibrate by rememberUpdatedState(prefs.haptics)
    val view = androidx.compose.ui.platform.LocalView.current
    var drag by remember(tabs, rtl) { mutableStateOf<Float?>(null) }
    val scrub = if (select == null) Modifier else Modifier.pointerInput(tabs, rtl) {
        val tracker = VelocityTracker()
        // Initial pass leaves taps to selectable(), then takes ownership only after
        // horizontal slop or a deliberate hold. One release commits one destination.
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            tracker.resetTracking()
            tracker.addPosition(down.uptimeMillis, down.position)
            var pos = down.position
            val horizontal = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                var accepted = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val touch = event.changes.singleOrNull() ?: break
                    if (touch.id != down.id || !touch.pressed || touch.isConsumed) break
                    pos = touch.position
                    tracker.addPosition(touch.uptimeMillis, pos)
                    val distance = pos - down.position
                    if (abs(distance.y) > viewConfiguration.touchSlop && abs(distance.y) > abs(distance.x)) break
                    if (abs(distance.x) > viewConfiguration.touchSlop) {
                        accepted = true
                        touch.consume()
                        break
                    }
                }
                accepted
            }
            if (horizontal == false) return@awaitEachGesture
            try {
                var last: Shortcut? = null
                while (true) {
                    drag = if (pos.y in -size.height.toFloat()..(size.height * 2f))
                        dockPosition(pos.x, size.width, tabs.size, rtl) else null
                    val next = drag?.let { tabs[it.roundToInt()] }
                    if (last != next) {
                        if (next != null && vibrate) view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        last = next
                        showPreview(next)
                    }
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val touch = event.changes.singleOrNull() ?: break
                    if (touch.id != down.id || touch.isConsumed) break
                    pos = touch.position
                    touch.consume()
                    tracker.addPosition(touch.uptimeMillis, pos)
                    if (!touch.pressed) {
                        if (pos.y in -size.height.toFloat()..(size.height * 2f)) {
                            val velocity = tracker.calculateVelocity().x * tabs.size / size.width.coerceAtLeast(1)
                            val target = dockRelease(dockPosition(pos.x, size.width, tabs.size, rtl),
                                if (rtl) -velocity else velocity, tabs.size)
                            navigate?.invoke(tabs[target].place)
                        }
                        break
                    }
                }
            } finally {
                drag = null
                showPreview(null)
            }
        }
    }
    val hover = drag?.roundToInt() ?: selected
    val marker by animateFloatAsState(drag ?: selected.coerceAtLeast(0).toFloat(),
        animationSpec = if (drag != null || ms == 0 || selected == -1) snap()
            else spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow), label = "Dock position")
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().testTag(prefix + "row").selectableGroup().then(scrub)
            .drawBehind {
                if (prefs.capsule && hover >= 0) {
                    val logical = if (ms == 0) hover.toFloat() else drag ?: marker
                    val slot = size.width / tabs.size
                    val cx = slot * (if (rtl) tabs.size - logical - .5f else logical + .5f)
                    val width = if (labels) slot else minOf(slot, 66.dp.toPx())
                    drawRoundRect(fill, Offset(cx - width / 2f, 0f), Size(width, size.height),
                        CornerRadius(size.height / 2f))
                }
            }, verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { i, tab ->
                DockItem(tab, i == selected, i == hover, drag != null, prefs, labels,
                    Modifier.weight(1f), prefix, false, select)
            }
        }
        drag?.let { position ->
            val dx = dockPreviewOffset(if (ms == 0) hover.toFloat() else position, tabs.size, constraints.maxWidth, rtl)
            val dy = with(androidx.compose.ui.platform.LocalDensity.current) {
                (if (labels) 62.dp else 51.dp).roundToPx()
            }
            Popup(alignment = Alignment.Center, offset = IntOffset(dx.roundToInt(), -dy),
                properties = PopupProperties(focusable = false, dismissOnClickOutside = false)) {
                Surface(shape = RoundedCornerShape(50), color = colors.inverseSurface,
                    contentColor = colors.inverseOnSurface, shadowElevation = 3.dp) {
                    Text(LocalDockTitles.current[tabs[hover].place] ?: tabs[hover].place.title, Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
