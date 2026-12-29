package dev.auvia

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatModelMenu(vm: AuviaModel, configure: () -> Unit, modifier: Modifier, showName: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    val ready = !vm.busy && vm.loaded && !vm.listing && !vm.importing && !vm.pictureBusy
    val current = if (vm.localOnly) vm.localName else vm.model.ifBlank { vm.state.provider.label }
    val displayName = showName || (if (vm.localOnly) vm.state.autoLocalModel || vm.state.weightId.isNotBlank() else vm.model.isNotBlank())
    val fill = MaterialTheme.colorScheme.onSurface.copy(alpha = .075f)
    Box(modifier) {
        if (displayName) {
            Row(Modifier.widthIn(min = 48.dp, max = 152.dp).heightIn(min = 48.dp)
                .semantics { stateDescription = current; contentDescription = "Choose model" }
                .softTap(enabled = ready) { open = true }, verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.background(fill, CircleShape).padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(current, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium)
                    Icon(Icons.Rounded.UnfoldMore, null, Modifier.size(16.dp))
                }
            }
        } else Box(Modifier.size(48.dp).semantics { stateDescription = current }
            .softTap(enabled = ready) { open = true }, contentAlignment = Alignment.Center) {
            Box(Modifier.size(40.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (vm.localOnly) Icons.Rounded.Layers else Icons.Rounded.CloudQueue,
                    "Choose model", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (ready) .84f else .44f))
            }
        }
        ComposerMenu(open, { open = false }) {
            SheetHeader({ open = false }, "Close model picker") {
                Text("Choose a model")
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Text("On this phone", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                ModelChoice("Download or import", "Free offline models · No account or key", false, ready) {
                    open = false
                    vm.setLocal(true)
                    configure()
                }
                ModelChoice("Auto · on device", "Choose a ready local model for each request",
                    vm.localOnly && vm.state.autoLocalModel, ready) {
                    open = false
                    vm.useAutoDevice(true)
                }
                vm.deviceModels.installed.forEach { model ->
                    ModelChoice(model.name, "Offline · " + model.mb + " MB", vm.localOnly && !vm.state.autoLocalModel && vm.state.weightId == model.id, ready) {
                        open = false
                        vm.useDevice(model.id)
                    }
                }
                ModelChoice("Gemini Nano", "Android AICore · " + vm.availability, vm.localOnly && !vm.state.autoLocalModel && vm.state.weightId.isEmpty(), ready) {
                    open = false
                    vm.useDevice("")
                    if (vm.availability != "Ready") { vm.checkDevice(false); configure() }
                }
                Spacer(Modifier.height(12.dp))
                Text("Online", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                ModelChoice("Online models", "Direct providers · Bring your own key",
                    false, ready && !vm.keyBusy && !vm.deviceModels.installing) {
                    open = false
                    vm.setLocal(false)
                    configure()
                }
                if (vm.model.isNotBlank() && (!vm.state.provider.direct || vm.hasKey)) {
                    ModelChoice(vm.model, vm.state.provider.label, !vm.localOnly, ready && !vm.keyBusy) {
                        open = false
                        vm.setLocal(false)
                    }
                }
                TextButton(enabled = ready, onClick = { open = false; configure() }) { Text("Model settings") }
            }
        }
    }
}

@Composable
internal fun ComposerMenu(expanded: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val screen = androidx.compose.ui.platform.LocalConfiguration.current
    val w = minOf(328.dp, (screen.screenWidthDp - 32).coerceAtLeast(1).dp)
    DropdownMenu(expanded = expanded, onDismissRequest = dismiss,
        modifier = Modifier.width(w).heightIn(max = (screen.screenHeightDp * .58f).dp),
        shape = RoundedCornerShape(26.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        offset = androidx.compose.ui.unit.DpOffset(0.dp, 8.dp)) {
        Column(Modifier.width(w), content = content)
    }
}

@Composable
private fun ModelChoice(name: String, info: String, chosen: Boolean, enabled: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().softTap(enabled = enabled, onClick = choose).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        val symbol = when (name) {
            "Download or import" -> Icons.Rounded.Download
            "Online models" -> Icons.Rounded.CloudQueue
            "Gemini Nano" -> Icons.Rounded.AutoAwesome
            else -> Icons.Rounded.Layers
        }
        Icon(symbol, null, Modifier.size(22.dp), tint = if (chosen) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (chosen) Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.primary)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f))
}

internal fun openingLine(greeting: String?, name: String): String =
    greeting?.takeIf { it.isNotBlank() }
        ?: name.trim().takeIf { it.isNotBlank() }?.let { "Warm wishes, " + it }
        ?: "What’s on your mind?"

@Composable
internal fun Welcome(vm: AuviaModel, go: (Place) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val greeting = openingLine(vm.state.persona?.greeting, vm.profile.name)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        val ms = LocalStyle.current.transitionMs
        val carried = vm.openedFromSetup
        val bloom = remember { androidx.compose.animation.core.Animatable(if (carried || ms == 0) 1f else 0f) }
        LaunchedEffect(ms, carried) {
            if (carried || ms == 0) {
                if (carried) vm.openedFromSetup = false
                bloom.snapTo(1f)
            } else bloom.animateTo(1f, androidx.compose.animation.core.tween(ms * 2))
        }
        val defaultInk = LocalStyle.current.finish == Finish.MIDNIGHT &&
            vm.state.palette == Finish.MIDNIGHT.tint && !LocalStyle.current.highContrast
        val arrival = LocalArrivalTarget.current
        val mark = Modifier.size(48.dp).graphicsLayer { alpha = bloom.value }
        Canvas(if (arrival == null) mark else mark.onGloballyPositioned {
            arrival.value = it.boundsInRoot().center
        }) {
            val r = size.minDimension / 2
            val t = bloom.value
            val ink = if (defaultInk) Color(0xFFD97D5D) else colors.primary
            drawWelcomeMark(ink, center, r, t)
        }
        Spacer(Modifier.height(12.dp))
        Text(greeting, Modifier.padding(horizontal = 18.dp).graphicsLayer {
            val t = bloom.value
            alpha = t
            translationY = (1f - t) * 8.dp.toPx()
        }, fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        if (vm.draft.isBlank()) {
            var ideas by rememberSaveable(vm.chat.id) { mutableStateOf(false) }
            BackHandler(ideas) { ideas = false }
            Row(Modifier.heightIn(min = 48.dp)
                .semantics { stateDescription = if (ideas) "Expanded" else "Collapsed" }
                .softTap { ideas = !ideas }.padding(vertical = 4.dp)
                .background(colors.onSurface.copy(alpha = .075f), CircleShape)
                .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp))
                Text("Give me ideas", style = MaterialTheme.typography.labelLarge)
                Icon(if (ideas) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, Modifier.size(18.dp))
            }
            AnimatedVisibility(ideas, enter = expandVertically(tween(ms), expandFrom = Alignment.Top),
                exit = shrinkVertically(tween(ms), shrinkTowards = Alignment.Top)) {
                Column(Modifier.widthIn(max = 292.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Triple("Plan my week", Icons.Rounded.DateRange, "Help me plan this week. My priorities are "),
                        Triple("Refine a draft", Icons.Rounded.Edit, "Make this draft clear and warm while preserving my meaning.\n"),
                        Triple("Explore an idea", Icons.Rounded.Lightbulb, "Give me three approaches to this problem and explain the tradeoffs.\n")
                    ).forEach { (title, icon, seed) ->
                        Surface(onClick = { ideas = false; if (vm.draft.isBlank()) vm.draft = seed },
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                            color = colors.surfaceContainerHigh) {
                            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(icon, null, Modifier.size(20.dp), tint = colors.primary)
                                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Icon(Icons.Rounded.NorthWest, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        } else if (!vm.temporary) {
            TextButton(onClick = { go(Place.AGENTS) }) { Text("Try this draft with agents") }
        }
    }
}

@Composable
internal fun ToolLine(place: Place, click: () -> Unit) {
    Row(Modifier.fillMaxWidth().softTap(onClick = click).heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(place.mark.vector, null)
        Column(Modifier.weight(1f)) {
            Text(if (place == Place.STUDIO) "Settings" else place.title, style = MaterialTheme.typography.titleMedium)
        }
        Icon(Icons.Rounded.ChevronRight, null)
    }
}
