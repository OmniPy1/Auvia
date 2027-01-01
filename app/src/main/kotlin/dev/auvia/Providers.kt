package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

private val keyPages = linkedMapOf(
    Route.OPENAI to "https://platform.openai.com/api-keys",
    Route.ANTHROPIC to "https://console.anthropic.com/settings/keys",
    Route.GEMINI to "https://aistudio.google.com/apikey",
    Route.XAI to "https://console.x.ai",
    Route.GROQ to "https://console.groq.com/keys",
    Route.MISTRAL to "https://console.mistral.ai/api-keys",
    Route.DEEPSEEK to "https://platform.deepseek.com/api_keys",
    Route.TOGETHER to "https://api.together.ai/settings/api-keys",
    Route.COHERE to "https://dashboard.cohere.com/api-keys",
    Route.PERPLEXITY to "https://www.perplexity.ai/settings/api",
    Route.FIREWORKS to "https://fireworks.ai",
    Route.CEREBRAS to "https://cloud.cerebras.ai",
    Route.OPENROUTER to "https://openrouter.ai/settings/keys"
)

@Composable
internal fun OnlineControls(vm: AuviaModel) {
    val enabled = !vm.busy && !vm.listing && !vm.keyBusy && !vm.importing && !vm.pictureBusy
    val route = vm.state.provider
    val host = vm.serverHost
    val colors = MaterialTheme.colorScheme
    var picker by remember { mutableStateOf(false) }
    if (!vm.temporary && vm.attachment == null) {
        val recommendation = recommendLocalModel(vm.draft, vm.state.freeOnly, vm.availability == "Ready", vm.deviceModels.installed)
        if (recommendation != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Suggested · " + recommendation.name, style = MaterialTheme.typography.titleSmall)
                    Text(recommendation.reason, style = MaterialTheme.typography.bodySmall)
                }
                TextButton(enabled = enabled, onClick = { vm.useDevice(recommendation.id) }) { Text("Use offline") }
            }
        }
    }
    Text("Provider", style = MaterialTheme.typography.labelLarge, color = colors.primary)
    Surface(onClick = { picker = true }, enabled = enabled, shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(route.label, style = MaterialTheme.typography.titleMedium)
                if (route.fixedOrigin.isNotEmpty()) Text(host.removePrefix("https://"), style = MaterialTheme.typography.bodySmall)
            }
            Icon(Icons.Rounded.ExpandMore, "Choose provider")
        }
    }
    if (picker) AuviaSheet({ picker = false }) {
        SheetHeader({ picker = false }) { Text("Choose provider") }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
            var providerSearch by remember { mutableStateOf("") }
            OutlinedTextField(providerSearch, { providerSearch = it.take(100) }, Modifier.fillMaxWidth(),
                label = { Text("Search providers") }, singleLine = true)
            (keyPages.keys + listOf(Route.CUSTOM, Route.WEBUI, Route.OLLAMA, Route.LLAMA)).filter {
                it.label.contains(providerSearch.trim(), true)
            }.forEach { item ->
                if (item == Route.CUSTOM) {
                    HorizontalDivider()
                    Text("Your own endpoint", Modifier.padding(vertical = 12.dp), color = colors.primary)
                }
                SheetAction(item.label, if (route == item) Icons.Rounded.Check else Icons.Rounded.CloudQueue, enabled) {
                    picker = false
                    vm.switchProtocol(item)
                }
            }
        }
    }
    if (route.fixedOrigin.isEmpty()) {
        OutlinedTextField(vm.origin, { vm.changeOrigin(it.take(256)) }, Modifier.fillMaxWidth(), singleLine = true,
            enabled = enabled, shape = fieldShape(), label = { Text("HTTPS origin") },
            placeholder = { Text("https://your-server.example") })
        Text("Trusted origins only. Chat uses " + route.chatPath + ".", style = MaterialTheme.typography.bodySmall)
    }
    if (route == Route.CUSTOM && host.isNotEmpty() && !route.accepts(host)) {
        Text("Use an HTTPS origin, optionally ending in /v1. Remove other paths, credentials and query parameters.",
            style = MaterialTheme.typography.bodySmall, color = colors.error)
    }
    key(route, host) {
        if (route.direct) {
            if (route == Route.OPENROUTER) Text("Optional gateway. OpenRouter and a downstream inference provider receive your input. Auto never selects this route.",
                style = MaterialTheme.typography.bodyMedium)
            ProviderKey(vm, route, host, enabled)
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Block unverified charges", style = MaterialTheme.typography.titleSmall)
                    Text("Direct model prices are unknown. Turn this on to block direct chat and images.",
                        style = MaterialTheme.typography.bodySmall)
                }
                Switch(vm.state.freeOnly, { vm.dismiss(); vm.update(vm.state.copy(freeOnly = it)) }, enabled = enabled)
            }
        } else if (route == Route.WEBUI) WebKey(vm)
        else Text("This connection sends no API key. Use only a trusted server.")
        val canList = route.accepts(host) && when {
            route.direct -> vm.hasKey
            route == Route.WEBUI -> vm.webReady
            else -> true
        }
        var review by remember { mutableStateOf(false) }
        var choosing by remember { mutableStateOf(false) }
        HorizontalDivider()
        OutlinedTextField(vm.model, vm::chooseModel, Modifier.fillMaxWidth(), enabled = enabled && canList,
            shape = fieldShape(), label = { Text("Text model ID") }, singleLine = true)
        Text(when (route) {
            Route.PERPLEXITY -> "Choose a Perplexity model (perplexity/…). Requests use your Perplexity account."
            Route.FIREWORKS -> "Browse the public catalog or enter a deployed model ID. Some listed models require deployment."
            Route.COHERE -> "Browse compatible chat models or enter an ID from your account."
            else -> "Enter an ID or load the provider’s list. Some listed models may not support chat."
        },
            style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { review = true }, enabled = enabled && canList) {
            Text(if (vm.listing) "Loading…" else "Load models")
        }
        if (canList && !vm.temporary && !vm.localOnly && !networkPolicy.offline && vm.model.isNotBlank())
            ProviderCheck(vm, route, host, vm.model.trim(), enabled)
        if (review) ActionSheet(onDismissRequest = { review = false }, scrollBody = true,
            title = { Text("Load models from " + route.label + "?") },
            text = {
                Column {
                    Text(runCatching { catalogEndpoint(host, route).toString() }.getOrDefault(host + route.catalogPath))
                    Text(if (route.direct || route == Route.WEBUI) "One request with this provider’s key. No chat or files."
                        else "One request without a key, chat or files.")
                }
            },
            confirmButton = { Button(enabled = enabled && canList, onClick = {
                review = false
                vm.discover(route, host)
            }) { Text("Request once") } },
            dismissButton = { TextButton(onClick = { review = false }) { Text("Cancel") } })
        if (vm.models.isNotEmpty()) {
            Button(enabled = enabled, onClick = { choosing = true }) { Text("Choose model · " + vm.models.size) }
            if (choosing) AuviaSheet({ choosing = false }) {
                SheetHeader({ choosing = false }) { Text(route.label + " models") }
                var search by remember { mutableStateOf("") }
                var favoritesOnly by remember { mutableStateOf(false) }
                var detail by remember { mutableStateOf<String?>(null) }
                OutlinedTextField(search, { search = it.take(128) }, Modifier.fillMaxWidth(),
                    shape = fieldShape(), singleLine = true, label = { Text("Search models") })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = favoritesOnly, onClick = { favoritesOnly = !favoritesOnly }, label = { Text("Favorites") })
                }
                Text("Loaded from the selected provider. Online models run remotely; selecting a model does not download weights or send a chat. Prices and access depend on your account.",
                    style = MaterialTheme.typography.bodySmall)
                val matches = onlineModelMatches(vm.models, vm.descriptions, search).filter { id ->
                    !favoritesOnly || onlineFavoriteKey(route, host, id)?.let { it in vm.state.favorites } == true
                }
                if (matches.isEmpty()) Text("No matches. Try another search or enter the ID manually.")
                if (route == Route.COHERE || route == Route.FIREWORKS) Text(
                    "One catalog page is loaded. Use the official provider catalog for additional models.",
                    style = MaterialTheme.typography.bodySmall)
                androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth()) {
                    items(matches.size) { i ->
                        val id = matches[i]
                        val favoriteKey = onlineFavoriteKey(route, host, id)
                        val starred = favoriteKey != null && favoriteKey in vm.state.favorites
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(id, style = MaterialTheme.typography.titleSmall)
                                    Text(vm.descriptions[id]?.take(240) ?: "Provider listing · details not reported",
                                        style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = { detail = id }, enabled = enabled) { Text(if (id == vm.model) "Selected · details" else "Model details") }
                                }
                                IconButton(enabled = enabled && favoriteKey != null && (starred || vm.state.favorites.size < 50), onClick = {
                                    if (favoriteKey != null) {
                                        val favorites = vm.state.favorites
                                        vm.update(vm.state.copy(favorites = if (starred) favorites - favoriteKey else (favorites + favoriteKey).distinct()))
                                    }
                                }) {
                                    Icon(if (starred) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                        if (starred) "Remove favorite $id" else "Favorite $id")
                                }
                            }
                        }
                    }
                }
                detail?.let { id ->
                    ActionSheet(onDismissRequest = { detail = null }, scrollBody = true, title = { Text(id) },
                        text = {
                            Text(route.label + " · " + host)
                            Text(vm.descriptions[id] ?: "The provider did not return detailed model metadata.")
                            Text("Remote inference. Account access, pricing, context and feature support must be confirmed with the provider. Selecting sends no chat text.")
                        }, confirmButton = {
                            Button(enabled = enabled && id in vm.models && route == vm.state.provider && host == vm.serverHost, onClick = {
                                detail = null
                                vm.chooseModel(id)
                                choosing = false
                            }) { Text("Use model") }
                        }, dismissButton = { TextButton(onClick = { detail = null }) { Text("Back") } })
                }
            }
        }
    }
}

@Composable
private fun ProviderKey(vm: AuviaModel, route: Route, host: String, enabled: Boolean) {
    val links = LocalUriHandler.current
    var draft by remember { mutableStateOf("") }
    if (vm.hasKey) {
        Text("Key saved on this phone", style = MaterialTheme.typography.bodyMedium)
        TextButton(enabled = enabled, onClick = { vm.saveKey("") }) { Text("Remove key") }
    } else {
        OutlinedTextField(draft, { draft = it.trim().take(4097) }, Modifier.fillMaxWidth(), singleLine = true,
            enabled = enabled, shape = fieldShape(), label = { Text(route.label + " API key") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation())
        Text(if (route == Route.CUSTOM) "Saving replaces the previous custom key. This key is used only for this exact origin."
            else "Saved encrypted on this phone. Saving sends nothing.", style = MaterialTheme.typography.bodySmall)
        if (route != Route.CUSTOM) Text("Use an API key from your own provider account. A chat subscription may not include API access.",
            style = MaterialTheme.typography.bodySmall)
        Button(enabled = enabled && route.accepts(host) && validRouteKey(route, draft), onClick = {
            vm.saveKey(draft)
            draft = ""
        }) { Text("Save key on phone") }
        keyPages[route]?.let { url ->
            TextButton(enabled = enabled, onClick = {
                runCatching { openOnline { links.openUri(url) } }.onFailure { vm.notice = if (networkPolicy.offline) OFFLINE_NOTICE else "Could not open the provider’s site." }
            }) { Text("Open " + route.label + " key page in browser") }
        }
    }
}
