package dev.auvia

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.RoundedCornerShape

// Keep the original hit bounds and semantics. Animate the content instead of drawing
// a rectangular Material ripple over text or across a section.
private fun Modifier.touchFeedback(action: (MutableInteractionSource) -> Modifier) = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val ms = LocalStyle.current.transitionMs
    val amount by animateFloatAsState(if (pressed) 1f else 0f,
        if (ms == 0) snap() else if (pressed) tween((ms / 3).coerceAtLeast(1), easing = motionImmediate)
        else tween((ms * 2 / 3).coerceAtLeast(1), easing = motionSubtle), label = "Press")
    val focus = if (focused) Modifier.border(2.dp, MaterialTheme.colorScheme.primary,
        MaterialTheme.shapes.medium) else Modifier
    this.then(focus).then(action(source)).graphicsLayer {
        alpha = 1f - .15f * amount.coerceIn(0f, 1f)
    }
}

internal fun Modifier.softTap(enabled: Boolean = true, role: Role? = Role.Button, onClickLabel: String? = null, onClick: () -> Unit) =
    touchFeedback { Modifier.clickable(it, indication = null, enabled = enabled, onClickLabel = onClickLabel, role = role, onClick = onClick) }

internal fun Modifier.softChoice(selected: Boolean, role: Role, enabled: Boolean = true, onClick: () -> Unit) =
    touchFeedback { Modifier.selectable(selected, enabled = enabled, interactionSource = it, indication = null, role = role, onClick = onClick) }

internal fun Modifier.softSwitch(value: Boolean, onValueChange: (Boolean) -> Unit) =
    touchFeedback { Modifier.toggleable(value, interactionSource = it, indication = null,
        role = Role.Switch, onValueChange = onValueChange) }

@Composable
internal fun AuviaChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    toggle: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val ms = LocalStyle.current.transitionMs
    val fill by animateColorAsState(if (selected) colors.primaryContainer else colors.surfaceContainerLow,
        if (ms == 0 || !enabled) snap() else tween((ms * 3 / 4).coerceAtLeast(1), easing = motionSubtle), label = "Chip fill")
    Surface(
        modifier.softChoice(selected, if (toggle) Role.Checkbox else Role.RadioButton, enabled, onClick),
        shape = RoundedCornerShape(50),
        color = fill,
        border = BorderStroke(1.dp, if (selected) colors.primary else colors.outlineVariant.copy(alpha = .55f))
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            color = if (selected) colors.primary else colors.onSurface,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
internal fun SectionTabs(labels: List<String>, selected: Int, enabled: Boolean = true, select: (Int) -> Unit) {
    // Measure the bold state for every tab so selecting a new one never shifts the row.
    // Pair or regroup labels at large font scales instead of clipping the last destination.
    val measurer = rememberTextMeasurer()
    val type = MaterialTheme.typography
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
        val room = constraints.maxWidth
        val minWidth = with(density) { 48.dp.roundToPx() }
        val padding = with(density) { 8.dp.roundToPx() }
        fun widths(style: androidx.compose.ui.text.TextStyle) = labels.map { label ->
            val width = measurer.measure(label, style.copy(fontWeight = FontWeight.Bold), maxLines = 1).size.width
            maxOf(minWidth, width + padding)
        }
        val primary = widths(type.titleSmall)
        val style = if (primary.sum() <= room) type.titleSmall else type.labelLarge
        val sizes = if (primary.sum() <= room) primary else widths(style)
        val count = (labels.size downTo 1).first { n ->
            n == 1 || (labels.size % n == 0 && sizes.chunked(n).all { it.sum() <= room })
        }.let { n ->
            if (n == 1 && labels.size == 3 && sizes.take(2).sum() <= room) 2 else n
        }
        val limit = if (constraints.hasBoundedHeight) (maxHeight * .4f).coerceIn(48.dp, 156.dp) else 156.dp
        Column(Modifier.fillMaxWidth().heightIn(max = limit).verticalScroll(rememberScrollState())) {
            labels.indices.chunked(count).forEach { row ->
                val ms = LocalStyle.current.transitionMs
                val total = row.sumOf { sizes[it] }.toFloat()
                val index = selected.coerceIn(row.first(), row.last())
                val start = row.takeWhile { it < index }.sumOf { sizes[it] } / total
                val span = sizes[index] / total
                val motion = if (ms == 0) snap<Float>() else tween<Float>(ms, easing = motionSettle)
                val left by animateFloatAsState(start, motion, label = "Tab position")
                val width by animateFloatAsState(span, motion, label = "Tab width")
                val opacity by animateFloatAsState(if (selected in row) .14f else 0f, motion, label = "Tab visibility")
                Box(Modifier.fillMaxWidth()) {
                    Box(Modifier.matchParentSize()) {
                        Box(Modifier.offset { androidx.compose.ui.unit.IntOffset((left * room).toInt(), 0) }
                            .fillMaxWidth(width.coerceIn(0f, 1f)).fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = opacity.coerceIn(0f, 1f)),
                                MaterialTheme.shapes.large))
                    }
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { i ->
                            val active = i == selected
                            Box(Modifier.weight(sizes[i].toFloat()).heightIn(min = 48.dp)
                                .softChoice(active, Role.Tab, enabled) { select(i) },
                                contentAlignment = Alignment.Center) {
                                Text(labels[i], Modifier.padding(horizontal = 4.dp), style = style, textAlign = TextAlign.Center,
                                    maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val LocalCloseSheet = staticCompositionLocalOf<((() -> Unit) -> Unit)?> { null }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuviaSheet(onDismissRequest: () -> Unit, allowClose: Boolean = true, secure: Boolean = false,
                        content: @Composable ColumnScope.() -> Unit) {
    val canClose by rememberUpdatedState(allowClose)
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { it != SheetValue.Hidden || canClose })
    val scope = rememberCoroutineScope()
    val hide: (() -> Unit) -> Unit = { close ->
        scope.launch {
            if (canClose) state.hide()
            if (canClose && !state.isVisible) close()
        }
    }
    val corner = LocalStyle.current.corner.dp
    ModalBottomSheet(onDismissRequest = onDismissRequest, sheetState = state,
        properties = ModalBottomSheetProperties(securePolicy = if (secure)
            androidx.compose.ui.window.SecureFlagPolicy.SecureOn else androidx.compose.ui.window.SecureFlagPolicy.Inherit),
        shape = RoundedCornerShape(topStart = corner, topEnd = corner),
        containerColor = if (secure) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface, tonalElevation = 0.dp,
        scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = .62f),
        dragHandle = {
            Box(Modifier.padding(top = 10.dp).size(36.dp, 4.dp)
                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .32f), RoundedCornerShape(50)))
        }) {
        CompositionLocalProvider(LocalCloseSheet provides hide) {
            Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

@Composable
internal fun SheetDoneButton(close: () -> Unit) {
    val hide = LocalCloseSheet.current
    Button(onClick = { if (hide == null) close() else hide(close) }, modifier = Modifier.fillMaxWidth()) { Text("Done") }
}

@Composable
internal fun SheetHeader(close: () -> Unit, description: String = "Close", enabled: Boolean = true, animateClose: Boolean = true,
                         title: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val hide = LocalCloseSheet.current.takeIf { animateClose }
        IconButton(onClick = { if (hide == null) close() else hide(close) }, enabled = enabled) { Icon(Icons.Rounded.Close, description) }
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold), title)
        }
        Spacer(Modifier.width(48.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ActionSheet(onDismissRequest: () -> Unit, title: @Composable () -> Unit,
                         text: @Composable () -> Unit, confirmButton: @Composable () -> Unit,
                         dismissButton: (@Composable () -> Unit)? = null,
                         scrollBody: Boolean = false, allowClose: Boolean = true) {
    AuviaSheet(onDismissRequest, allowClose) {
        SheetHeader(onDismissRequest, enabled = allowClose, animateClose = false, title = title)
        val scroll = if (scrollBody) Modifier.verticalScroll(rememberScrollState()) else Modifier
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().then(scroll)) {
            ProvideTextStyle(MaterialTheme.typography.bodyMedium, text)
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            dismissButton?.invoke()
            confirmButton()
        }
    }
}
