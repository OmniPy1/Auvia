package dev.auvia

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatModelMenu(vm: AuviaModel, configure: () -> Unit, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    val ready = !vm.busy && vm.loaded && !vm.listing && !vm.importing
    val current = if (vm.localOnly) vm.localName else vm.model.ifBlank { vm.state.provider.label }
    Box(modifier) {
        Row(Modifier.heightIn(min = 48.dp).clickable(enabled = ready) { open = true },
            verticalAlignment = Alignment.CenterVertically) {
            Text(current, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Icon(Icons.Rounded.ExpandMore, "Choose model")
        }
    }
    if (open) ModalBottomSheet(onDismissRequest = { open = false },
        containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Model", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = { open = false }) { Icon(Icons.Rounded.Close, "Close model picker") }
            }
            Text("On this phone", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            ModelChoice("Download or import", "Free offline models · No account or key", false, ready) {
                open = false
                vm.setLocal(true)
                configure()
            }
            vm.deviceModels.installed.forEach { model ->
                ModelChoice(model.name, "Offline · " + model.mb + " MB", vm.localOnly && vm.state.weightId == model.id, ready) {
                    open = false
                    vm.useDevice(model.id)
                }
            }
            ModelChoice("Gemini Nano", "Android AICore · " + vm.availability, vm.localOnly && vm.state.weightId.isEmpty(), ready) {
                open = false
                vm.useDevice("")
                if (vm.availability != "Ready") { vm.checkDevice(false); configure() }
            }
            Spacer(Modifier.height(12.dp))
            Text("Online", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            (listOf(vm.model) + vm.models).filter(String::isNotBlank).distinct().take(12).forEach { name ->
                ModelChoice(name, vm.origin, !vm.localOnly && vm.model == name, ready) {
                    open = false
                    vm.setLocal(false)
                    vm.model = name
                }
            }
            ModelChoice("Cloud or private server", "OpenRouter needs a key · Servers need a URL", false, ready && !vm.deviceModels.installing) {
                open = false
                vm.setLocal(false)
                configure()
            }
            TextButton(enabled = ready, onClick = { open = false; configure() }) { Text("Model settings") }
        }
    }
}

@Composable
private fun ModelChoice(name: String, info: String, chosen: Boolean, enabled: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = choose).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium)
            Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (chosen) Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.primary)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f))
}

@Composable
internal fun Welcome(vm: AuviaModel, go: (Place) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val greeting = vm.state.persona?.greeting?.takeIf { it.isNotBlank() }
        ?: vm.profile.name.takeIf { it.isNotBlank() }?.let { "Hello, " + it.substringBefore(' ') }
        ?: "What’s on your mind?"
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        val ms = LocalStyle.current.transitionMs
        val bloom = remember { androidx.compose.animation.core.Animatable(if (ms > 0) 0f else 1f) }
        LaunchedEffect(ms) {
            if (ms == 0) bloom.snapTo(1f)
            else bloom.animateTo(1f, androidx.compose.animation.core.tween(ms * 2))
        }
        Canvas(Modifier.size(48.dp)) {
            val r = size.minDimension / 2
            val t = bloom.value
            val ink = colors.primary
            repeat(14) { i ->
                rotate(i * 360f / 14f - 24f * (1f - t)) {
                    val reach = if (i % 2 == 0) .92f else .66f
                    drawLine(ink, center - Offset(0f, .25f * r),
                        center - Offset(0f, reach * r * (.63f + .37f * t)), r * .135f, StrokeCap.Round)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(greeting, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        var ideas by remember { mutableStateOf(false) }
        if (vm.draft.isBlank()) {
            Box {
                TextButton(onClick = { ideas = true }, colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant)) {
                    Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Give me ideas")
                }
                DropdownMenu(ideas, { ideas = false }) {
                    listOf("Plan my week" to "Help me plan this week. My priorities are ",
                        "Refine a draft" to "Make this draft clear and warm while preserving my meaning.\n",
                        "Explore an idea" to "Give me three approaches to this problem and explain the tradeoffs.\n"
                    ).forEach { (title, seed) ->
                        DropdownMenuItem(text = { Text(title) }, onClick = { ideas = false; vm.draft = seed })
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
    Row(Modifier.fillMaxWidth().clickable(onClick = click).heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Icon(place.mark.vector, null)
        Column(Modifier.weight(1f)) {
            Text(if (place == Place.STUDIO) "Settings" else place.title, style = MaterialTheme.typography.titleMedium)
            Text(place.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = .7f))
        }
        Icon(Icons.Rounded.ChevronRight, null)
    }
}
