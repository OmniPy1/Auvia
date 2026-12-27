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
import androidx.compose.ui.graphics.drawscope.Stroke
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
            Column(Modifier.weight(1f, fill = false)) {
                Text(if (vm.temporary) "Temporary" else vm.state.persona?.name ?: "Auvia",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(current, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = .72f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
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
        Canvas(Modifier.size(82.dp)) {
            val w = size.width
            val arch = Path().apply {
                moveTo(.15f*w, .78f*w)
                cubicTo(.30f*w, .48f*w, .375f*w, .16f*w, .5f*w, .16f*w)
                cubicTo(.625f*w, .16f*w, .7f*w, .48f*w, .85f*w, .78f*w)
            }
            drawCircle(Brush.radialGradient(listOf(colors.primary.copy(alpha = .15f),
                Color.Transparent), radius = .7f*w), radius = .7f*w)
            drawPath(arch, Brush.linearGradient(listOf(colors.primary, colors.secondary)),
                style = Stroke(width = .088f*w, cap = StrokeCap.Round))
            for ((i, h) in listOf(.10f,.30f,.16f).withIndex()) {
                val x = (.385f+i*.115f)*w
                drawLine(colors.secondary, Offset(x,(.68f-h/2)*w), Offset(x,(.68f+h/2)*w), .069f*w, StrokeCap.Round)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(greeting, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        var ideas by remember { mutableStateOf(false) }
        if (vm.draft.isBlank()) {
            Box {
                FilledTonalButton(onClick = { ideas = true }) {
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
