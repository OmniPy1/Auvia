package dev.auvia

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.unit.dp

// Keep the original hit bounds and semantics. Animate the content instead of drawing
// a rectangular Material ripple over text or across a section.
private fun Modifier.touchFeedback(action: (MutableInteractionSource) -> Modifier) = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val ms = LocalStyle.current.transitionMs
    val amount by animateFloatAsState(if (pressed) 1f else 0f,
        tween(if (pressed) ms / 3 else ms), label = "Press")
    val focus = if (focused) Modifier.border(2.dp, MaterialTheme.colorScheme.primary,
        MaterialTheme.shapes.medium) else Modifier
    this.then(focus).then(action(source)).graphicsLayer {
        alpha = 1f - .30f * amount
        if (ms > 0) {
            scaleX = 1f - .022f * amount
            scaleY = scaleX
        }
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
internal fun SectionTabs(labels: List<String>, selected: Int, enabled: Boolean = true, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { i, label ->
            val active = i == selected
            Box(Modifier.heightIn(min = 48.dp).softChoice(active, Role.Tab, enabled) { select(i) }
                .padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                Text(label, style = MaterialTheme.typography.titleSmall,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuviaSheet(onDismissRequest: () -> Unit, allowClose: Boolean = true,
                        content: @Composable ColumnScope.() -> Unit) {
    val canClose by rememberUpdatedState(allowClose)
    ModalBottomSheet(onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
            confirmValueChange = { it != SheetValue.Hidden || canClose }),
        containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp,
        dragHandle = null) {
        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
internal fun SheetHeader(close: () -> Unit, description: String = "Close", enabled: Boolean = true,
                         title: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = close, enabled = enabled) { Icon(Icons.Rounded.Close, description) }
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
        SheetHeader(onDismissRequest, enabled = allowClose, title = title)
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
