package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/** Fixed direct providers. Keys stay on-device. No middleman. */
internal data class DirectProvider(
    val id: String,
    val label: String,
    val host: String,
    val chatPath: String,
    val modelsPath: String,
    val docs: String,
    val auth: AuthStyle,
    val keyHint: String = "API key",
    val openAiCompatible: Boolean = true
)

internal enum class AuthStyle { BEARER, X_API_KEY, QUERY_KEY }

internal val DIRECT_PROVIDERS = listOf(
    DirectProvider("openai", "OpenAI", "https://api.openai.com",
        "/v1/chat/completions", "/v1/models", "https://platform.openai.com/api-keys", AuthStyle.BEARER, "sk-..."),
    DirectProvider("anthropic", "Anthropic", "https://api.anthropic.com",
        "/v1/messages", "/v1/models", "https://console.anthropic.com/settings/keys", AuthStyle.X_API_KEY, "sk-ant-...", openAiCompatible = false),
    DirectProvider("gemini", "Google Gemini", "https://generativelanguage.googleapis.com",
        "/v1beta/models", "/v1beta/models", "https://aistudio.google.com/apikey", AuthStyle.QUERY_KEY, "AIza...", openAiCompatible = false),
    DirectProvider("xai", "xAI Grok", "https://api.x.ai",
        "/v1/chat/completions", "/v1/models", "https://console.x.ai", AuthStyle.BEARER, "xai-..."),
    DirectProvider("groq", "Groq", "https://api.groq.com",
        "/openai/v1/chat/completions", "/openai/v1/models", "https://console.groq.com/keys", AuthStyle.BEARER, "gsk_..."),
    DirectProvider("mistral", "Mistral", "https://api.mistral.ai",
        "/v1/chat/completions", "/v1/models", "https://console.mistral.ai/api-keys", AuthStyle.BEARER, "sk-..."),
    DirectProvider("deepseek", "DeepSeek", "https://api.deepseek.com",
        "/v1/chat/completions", "/v1/models", "https://platform.deepseek.com/api_keys", AuthStyle.BEARER),
    DirectProvider("together", "Together", "https://api.together.xyz",
        "/v1/chat/completions", "/v1/models", "https://api.together.ai/settings/api-keys", AuthStyle.BEARER)
)

internal fun providerOf(id: String) = DIRECT_PROVIDERS.find { it.id == id }

internal fun validProviderKey(value: String) = value.length in 8..512 && value.all { it.code in 33..126 }

@Composable
internal fun ProvidersScreen(vm: AuviaModel, onChat: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Direct providers", style = MaterialTheme.typography.titleLarge)
        Text("Enter a key for each provider. It stays sealed on this phone. Auvia talks straight to the provider — no OpenRouter, no server.",
            style = MaterialTheme.typography.bodyMedium)
        DIRECT_PROVIDERS.forEach { provider ->
            ProviderCard(vm, provider, onChat)
        }
        CustomAndMcp(vm)
    }
}

@Composable
private fun ProviderCard(vm: AuviaModel, provider: DirectProvider, onChat: () -> Unit) {
    val links = LocalUriHandler.current
    val hasKey = vm.providerKeys[provider.id].isNullOrBlank().not()
    var draft by remember(provider.id) { mutableStateOf("") }
    val enabled = !vm.busy && !vm.listing && !vm.keyBusy
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Key, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(provider.label, style = MaterialTheme.typography.titleMedium)
            }
            if (hasKey) {
                Text("Key saved on this device", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = enabled, onClick = { vm.discoverProvider(provider) }) { Text("Load models") }
                    TextButton(enabled = enabled, onClick = { vm.saveProviderKey(provider.id, "") }) { Text("Remove key") }
                }
                val models = vm.providerModels[provider.id].orEmpty()
                if (models.isNotEmpty()) {
                    Text("${models.size} models", style = MaterialTheme.typography.labelMedium)
                    models.take(6).forEach { id ->
                        Text(id, style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.softTap(enabled = enabled) {
                                vm.selectProviderModel(provider, id)
                                onChat()
                            })
                    }
                }
            } else {
                OutlinedTextField(
                    draft, { draft = it.trim().take(513) },
                    Modifier.fillMaxWidth(), singleLine = true,
                    shape = fieldShape(),
                    label = { Text(provider.keyHint) },
                    enabled = enabled,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation()
                )
                TextButton(onClick = {
                    runCatching { links.openUri(provider.docs) }
                        .onFailure { vm.notice = "Open ${provider.docs} in your browser." }
                }) { Text("Get a ${provider.label} key") }
                Button(enabled = enabled && draft.isNotBlank() && validProviderKey(draft), onClick = {
                    vm.saveProviderKey(provider.id, draft)
                    draft = ""
                }) { Text("Connect") }
            }
        }
    }
}

/** Custom OpenAI-compatible endpoint. User supplies the base URL and key. */
internal data class CustomEndpoint(val url: String, val key: String, val label: String = "Custom")

/** Remote MCP server. Optional token. */
internal data class McpServer(val url: String, val token: String = "", val label: String = "MCP")

internal fun validEndpointUrl(value: String) = value.length in 12..256 && value.startsWith("https://") && validOrigin(value.substringBeforeLast('/').ifEmpty { value })

@Composable
internal fun CustomAndMcp(vm: AuviaModel) {
    val enabled = !vm.busy && !vm.listing && !vm.keyBusy
    var customUrl by remember { mutableStateOf("") }
    var customKey by remember { mutableStateOf("") }
    var mcpUrl by remember { mutableStateOf("") }
    var mcpToken by remember { mutableStateOf("") }
    HorizontalDivider()
    Text("Custom endpoint", style = MaterialTheme.typography.titleMedium)
    Text("Any OpenAI-compatible API. Enter the base URL and key. Stays on this phone.",
        style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(customUrl, { customUrl = it.trim().take(257) }, Modifier.fillMaxWidth(),
        singleLine = true, shape = fieldShape(), label = { Text("Base URL") }, enabled = enabled)
    OutlinedTextField(customKey, { customKey = it.trim().take(513) }, Modifier.fillMaxWidth(),
        singleLine = true, shape = fieldShape(), label = { Text("API key") }, enabled = enabled,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password))
    Button(enabled = enabled && validEndpointUrl(customUrl) && validProviderKey(customKey),
        onClick = { vm.saveCustomEndpoint(customUrl, customKey); customUrl = ""; customKey = "" }) { Text("Save endpoint") }
    if (vm.customEndpoints.isNotEmpty()) {
        Text("${vm.customEndpoints.size} saved", style = MaterialTheme.typography.labelMedium)
        vm.customEndpoints.forEach { ep ->
            Text(ep.label + " · " + ep.url, style = MaterialTheme.typography.bodySmall)
        }
    }
    HorizontalDivider()
    Text("MCP server", style = MaterialTheme.typography.titleMedium)
    Text("Remote Model Context Protocol server. Enter the HTTPS URL and optional token.",
        style = MaterialTheme.typography.bodySmall)
    OutlinedTextField(mcpUrl, { mcpUrl = it.trim().take(257) }, Modifier.fillMaxWidth(),
        singleLine = true, shape = fieldShape(), label = { Text("MCP server URL") }, enabled = enabled)
    OutlinedTextField(mcpToken, { mcpToken = it.trim().take(513) }, Modifier.fillMaxWidth(),
        singleLine = true, shape = fieldShape(), label = { Text("Token (optional)") }, enabled = enabled,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password))
    Button(enabled = enabled && validEndpointUrl(mcpUrl),
        onClick = { vm.saveMcpServer(mcpUrl, mcpToken); mcpUrl = ""; mcpToken = "" }) { Text("Save MCP server") }
    if (vm.mcpServers.isNotEmpty()) {
        Text("${vm.mcpServers.size} saved", style = MaterialTheme.typography.labelMedium)
        vm.mcpServers.forEach { s ->
            Text(s.label + " · " + s.url, style = MaterialTheme.typography.bodySmall)
        }
    }
}
