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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

internal val LocalDock = compositionLocalOf { DockPrefs() }

internal val Mark.vector: ImageVector get() = when (this) {
    Mark.CHAT -> Icons.Rounded.Forum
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

@Composable
private fun DockItem(tab: Shortcut, page: Place, prefs: DockPrefs, labels: Boolean,
                     modifier: Modifier, select: ((Place) -> Unit)?) {
    val selected = page == tab.place
    val colors = MaterialTheme.colorScheme
    val ms = LocalStyle.current.transitionMs
    val interaction = remember(tab.place) { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val inactive = if (LocalStyle.current.highContrast) colors.onSurface else colors.onSurface.copy(alpha = .78f)
    val ink by animateColorAsState(if (pressed) colors.secondary else if (selected) colors.primary else if (focused) colors.secondary else inactive,
        animationSpec = if (ms == 0) snap() else tween(ms), label = "Navigation ink")
    val size by animateFloatAsState(if (pressed) .89f else if (focused) 1.16f else if (selected) 1.07f else 1f,
        animationSpec = if (ms == 0) snap() else tween(ms), label = "Navigation size")
    val action = if (select == null) Modifier else Modifier.testTag("dock-" + tab.place.name)
        .selectable(selected = selected, role = Role.Tab, interactionSource = interaction,
            indication = null, onClick = { select(tab.place) })
    Column(modifier.heightIn(min = 48.dp).then(action).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(tab.mark.vector, if (labels) null else tab.place.title,
            Modifier.size(prefs.iconSize.dp).scale(size), tint = ink)
        if (labels) {
            Spacer(Modifier.height(3.dp))
            Text(tab.place.title, color = ink, style = MaterialTheme.typography.labelMedium,
                maxLines = 1, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

@Composable
internal fun DockPreview(prefs: DockPrefs) {
    Box(Modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = "Preview of " + prefs.tabs.joinToString { it.place.title + ", " + it.mark.title }
    }, contentAlignment = Alignment.Center) {
        FloatingDock(false, prefs.tabs.first().place, prefs, null)
    }
}

@Composable
internal fun FloatingDock(wide: Boolean, page: Place, prefs: DockPrefs, select: ((Place) -> Unit)?) {
    val style = LocalStyle.current
    val colors = MaterialTheme.colorScheme
    val glass = style.finish == Finish.GLASS
    val aurora = style.finish == Finish.AURORA
    val shape = RoundedCornerShape(style.corner.coerceIn(8, 40).dp)
    val frame = if (wide) Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp).width(92.dp)
        else Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
            .widthIn(max = (prefs.tabs.size * 104).dp).fillMaxWidth()
    Surface(modifier = frame, shape = shape, color = colors.surfaceContainerHigh.copy(alpha = style.alpha),
        shadowElevation = if (style.finish == Finish.MINIMAL) 2.dp else 7.dp,
        border = BorderStroke(1.dp, if (style.highContrast) colors.outlineVariant else colors.primary.copy(alpha = if (glass) .34f else .15f))) {
        val wash = Brush.linearGradient(if (style.highContrast) listOf(Color.Transparent, Color.Transparent) else listOf(
            colors.primary.copy(alpha = if (glass || aurora) .12f else .035f),
            Color.Transparent, colors.secondary.copy(alpha = if (aurora) .12f else .025f)))
        BoxWithConstraints(Modifier.background(wash).padding(4.dp)) {
            val slot = if (wide) maxWidth else maxWidth / prefs.tabs.size
            val label = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
            val measurer = rememberTextMeasurer()
            val labels = prefs.labels && prefs.tabs.all {
                measurer.measure(it.place.title, style = label, maxLines = 1).size.width + 6 <=
                    constraints.maxWidth / (if (wide) 1 else prefs.tabs.size)
            }
            if (wide) {
                Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                    prefs.tabs.forEach { DockItem(it, page, prefs, labels, Modifier.fillMaxWidth(), select) }
                }
            } else {
                val scroll = slot < 48.dp
                val row = if (scroll) Modifier.horizontalScroll(rememberScrollState()) else Modifier.fillMaxWidth()
                Row(row.selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                    prefs.tabs.forEach {
                        DockItem(it, page, prefs, labels, if (scroll) Modifier.width(48.dp) else Modifier.weight(1f), select)
                    }
                }
            }
        }
    }
}
