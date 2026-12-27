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

@Composable
internal fun ChatModelMenu(vm: AuviaModel, configure: () -> Unit, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    val ready = !vm.busy && vm.loaded && !vm.listing && !vm.importing
    val current = if (vm.localOnly) "Gemini Nano" else vm.model.ifBlank { vm.state.provider.label }
    Box(modifier) {
        Row(Modifier.heightIn(min = 48.dp).clickable(enabled = ready) { open = true },
            verticalAlignment = Alignment.CenterVertically) {
            Text(current, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Icon(Icons.Rounded.ExpandMore, "Choose model")
        }
        DropdownMenu(open, { open = false }, Modifier.widthIn(max = 300.dp).heightIn(max = 380.dp)) {
            DropdownMenuItem(text = {
                Text("Gemini Nano · No key · " + vm.availability)
            }, leadingIcon = { Icon(if (vm.localOnly) Icons.Rounded.Check else Icons.Rounded.Smartphone, null) },
                onClick = {
                    open = false
                    vm.setLocal(true)
                    if (vm.availability != "Ready") configure()
                })
            val names = (listOf(vm.model) + vm.models).filter { it.isNotBlank() }.distinct().take(12)
            if (names.isEmpty()) {
                DropdownMenuItem(text = { Text("Choose free, paid or server models") }, leadingIcon = { Icon(Icons.Rounded.Cloud, null) },
                    onClick = { open = false; vm.setLocal(false); configure() })
            } else {
                Text(vm.origin, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(14.dp))
                names.forEach { model ->
                    DropdownMenuItem(text = { Text(model + if (vm.state.provider == Route.ROUTER) " · Key required" else "") }, leadingIcon = {
                        Icon(if (!vm.localOnly && model == vm.model) Icons.Rounded.Check else Icons.Rounded.Cloud, null)
                    }, onClick = {
                        open = false
                        vm.setLocal(false)
                        vm.model = model
                    })
                }
            }
            HorizontalDivider()
            DropdownMenuItem(text = { Text("Model settings") }, leadingIcon = { Icon(Icons.Rounded.Tune, null) },
                onClick = { open = false; configure() })
        }
    }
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
