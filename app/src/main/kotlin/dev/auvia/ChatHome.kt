package dev.auvia

import kotlin.math.roundToInt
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatModelMenu(vm: AuviaModel, configure: () -> Unit, modifier: Modifier, showLabel: Boolean = false) {
    var open by remember(vm.chat.id) { mutableStateOf(false) }
    val ready = !vm.busy && vm.loaded && !vm.listing && !vm.importing && !vm.pictureBusy &&
        !vm.keyBusy && !vm.voice.capturing && !vm.deviceModels.installing
    val current = if (vm.localOnly) vm.localName else vm.model.ifBlank { vm.state.provider.label }
    val fill = MaterialTheme.colorScheme.onSurface.copy(alpha = .075f)
    Box(modifier) {
        Row(Modifier.heightIn(min = 48.dp).semantics { stateDescription = current }
            .softTap(enabled = ready) { open = true }.padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
                Icon(if (vm.localOnly) Icons.Rounded.Layers else Icons.Rounded.CloudQueue,
                    "Choose model", tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (ready) .84f else .44f))
            }
            if (showLabel) Column(Modifier.widthIn(max = 104.dp).padding(start = 6.dp, end = 2.dp)) {
                Text(current, style = MaterialTheme.typography.labelMedium, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(vm.state.reasoning.label, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary)
            }
        }
        ComposerMenu(open, { open = false }) {
            SheetHeader({ open = false }, "Close model picker") {
                Text("Choose a model")
            }
            Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
                ReasoningControl(vm, current, ready)
                Spacer(Modifier.height(16.dp))
                Text("On this phone", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                ModelChoice("Download or import", "Free offline models · No account or key", false, ready) {
                    open = false
                    vm.setLocal(true)
                    configure()
                }
                ModelChoice("Auto · on device", "Choose a ready local model for each request",
                    vm.localOnly && vm.state.autoLocalModel, ready) {
                    vm.useAutoDevice(true)
                }
                vm.deviceModels.installed.forEach { model ->
                    ModelChoice(model.name, "Offline · " + model.mb + " MB", vm.localOnly && !vm.state.autoLocalModel && vm.state.weightId == model.id, ready) {
                        vm.useDevice(model.id)
                    }
                }
                ModelChoice("Gemini Nano", "Android AICore · " + vm.availability, vm.localOnly && !vm.state.autoLocalModel && vm.state.weightId.isEmpty(), ready) {
                    vm.useDevice("")
                    if (vm.availability != "Ready") { open = false; vm.checkDevice(false); configure() }
                }
                Spacer(Modifier.height(12.dp))
                Text("Online", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                ModelChoice("Online models", "Direct providers · Bring your own key",
                    false, ready && !networkPolicy.offline) {
                    open = false
                    vm.setLocal(false)
                    configure()
                }
                if (networkPolicy.offline) Text("Strict offline mode is on.", style = MaterialTheme.typography.bodySmall)
                val choices = (listOf(vm.model) + vm.models).filter(String::isNotBlank).distinct()
                if (choices.isNotEmpty() && (!vm.state.provider.direct || vm.hasKey)) {
                    var query by remember(vm.state.provider) { mutableStateOf("") }
                    if (choices.size > 8) OutlinedTextField(query, { query = it.take(128) },
                        Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Search available models") })
                    val filtered = choices.filter { it.contains(query.trim(), ignoreCase = true) }
                    filtered.take(60).forEach { name ->
                        ModelChoice(name, vm.state.provider.label, !vm.localOnly && vm.model == name,
                            ready && !networkPolicy.offline && (!vm.state.provider.direct || !vm.state.freeOnly)) {
                            vm.setLocal(false)
                            if (!vm.localOnly) vm.chooseModel(name)
                        }
                    }
                    if (filtered.size > 60) Text("Search to narrow the model list.", style = MaterialTheme.typography.bodySmall)
                    if (filtered.isEmpty()) Text("No matching models.", style = MaterialTheme.typography.bodySmall)
                }
                val saved = Route.entries.filter { it != vm.state.provider && it.direct &&
                    !vm.state.directModels[it.name].isNullOrBlank() }
                if (saved.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("Saved providers", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    saved.forEach { route ->
                        ModelChoice(vm.state.directModels.getValue(route.name), route.label + " · Saved model",
                            false, ready && !networkPolicy.offline && !vm.state.freeOnly) {
                            vm.chooseSavedProvider(route)
                        }
                    }
                }
                TextButton(enabled = ready, onClick = { open = false; configure() }) { Text("Model settings") }
            }
            SheetDoneButton({ open = false })
        }
    }
}

@Composable
private fun ReasoningControl(vm: AuviaModel, current: String, enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    val levels = ReasoningLevel.entries
    val selected = vm.state.reasoning
    var position by remember(selected) { mutableFloatStateOf(selected.ordinal.toFloat()) }
    val preview = levels[position.roundToInt().coerceIn(0, levels.lastIndex)]
    val duration = LocalStyle.current.transitionMs
    Card(colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerHigh),
        shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Current · $current", style = MaterialTheme.typography.titleMedium, maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(if (vm.supportsThinkingEffort) "Thinking effort" else "Answer depth",
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
            Text(preview.label, style = MaterialTheme.typography.headlineSmall, color = colors.primary)
            Slider(value = position, onValueChange = { position = it },
                onValueChangeFinished = { vm.setReasoning(levels[position.roundToInt().coerceIn(0, levels.lastIndex)]) },
                enabled = enabled, valueRange = 0f..levels.lastIndex.toFloat(), steps = levels.size - 2,
                modifier = Modifier.fillMaxWidth().testTag("chat-reasoning-slider")
                    .semantics { stateDescription = preview.label },
                colors = SliderDefaults.colors(thumbColor = colors.primary, activeTrackColor = colors.primary,
                    inactiveTrackColor = colors.outlineVariant))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                levels.forEach { level ->
                    val tint by androidx.compose.animation.animateColorAsState(
                        if (level == preview) colors.primaryContainer else colors.surfaceContainer,
                        tween(duration, easing = motionSettle), label = "Reasoning selection")
                    Surface(onClick = { position = level.ordinal.toFloat(); vm.setReasoning(level) },
                        enabled = enabled, color = tint, shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).padding(horizontal = 2.dp)
                            .testTag("chat-reasoning-" + level.name.lowercase())
                            .semantics { stateDescription = if (level == preview) "Selected" else "Not selected" }) {
                        Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 2.dp), contentAlignment = Alignment.Center) {
                            Text(level.label, style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center, color = colors.onSurface)
                        }
                    }
                }
            }
            val explanation = if (vm.supportsThinkingEffort) when (preview) {
                ReasoningLevel.DEFAULT -> "Use the provider’s default effort."
                ReasoningLevel.QUICK -> "Lower effort for everyday questions."
                ReasoningLevel.BALANCED -> "Medium effort for multi-step tasks."
                ReasoningLevel.DEEP -> "Higher effort for complex tasks. May take longer and cost more."
            } else when (preview) {
                ReasoningLevel.DEFAULT -> "Use the model’s default response style."
                ReasoningLevel.QUICK -> "Request a concise answer."
                ReasoningLevel.BALANCED -> "Request detail and relevant tradeoffs."
                ReasoningLevel.DEEP -> "Request a thorough analysis with assumptions and alternatives."
            }
            Text(explanation, style = MaterialTheme.typography.bodySmall)
            if (!vm.supportsThinkingEffort) Text(
                "This model has no verified native effort control here. Auvia guides the answer using instructions; device and model limits still apply.",
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun ComposerMenu(expanded: Boolean, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (expanded) AuviaSheet(dismiss, content = content)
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
internal fun Welcome(vm: AuviaModel) {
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
        val arrival = LocalArrivalTarget.current
        val turn = LocalBackdropTurn.current
        val art = brandArtwork()
        val highContrast = LocalStyle.current.highContrast
        val mark = Modifier.fillMaxWidth().height(48.dp).testTag("home-backdrop")
        Box(if (arrival == null) mark else mark.onGloballyPositioned {
            val bounds = it.boundsInRoot()
            arrival.value = BackdropAnchor(bounds.center, bounds.height / 2f, bounds.width)
        }, contentAlignment = Alignment.Center) {
            // The existing logo footprint stays put. The translucent wave has a larger
            // layer behind it and may flow across the full empty conversation.
            Canvas(Modifier.fillMaxWidth().requiredHeight(176.dp)) {
                // Arrival owns the sole visible artwork until its exact final
                // anchor and animation phase transfer here.
                if (arrival == null) drawBrandArtwork(art, center, 24.dp.toPx(),
                    size.width, turn?.value ?: 0f, highContrast, alpha = bloom.value)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(greeting, Modifier.padding(horizontal = 18.dp).graphicsLayer {
            val t = bloom.value
            alpha = t
            translationY = (1f - t) * 8.dp.toPx()
        }, fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
            style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        if (vm.draft.isBlank()) {
            Spacer(Modifier.height(28.dp))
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

