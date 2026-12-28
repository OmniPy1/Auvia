package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

private const val PROTOCOL = "2025-11-25"
private val supportedVersions = setOf(PROTOCOL, "2025-06-18", "2025-03-26")
internal fun mcpAddress(value: String) = runCatching {
    val uri = URI(value)
    value.length in 10..512 && uri.scheme == "https" && uri.rawUserInfo == null &&
        uri.rawQuery == null && uri.rawFragment == null && Route.CUSTOM.accepts("https://" + uri.rawAuthority) &&
        value.toHttpUrl().toString().removeSuffix("/") == value.removeSuffix("/")
}.getOrDefault(false)

private enum class Stage(val method: String, val action: String) {
    START("initialize", "Start session"),
    READY("notifications/initialized", "Confirm session"),
    LIST("tools/list", "List tools"),
    CALL("tools/call", "Review tool call")
}

private val mcpClient by lazy {
    OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(35, TimeUnit.SECONDS)
        .addNetworkInterceptor { chain ->
            val once = requireNotNull(chain.request().tag(AtomicBoolean::class.java))
            require(once.compareAndSet(false, true))
            chain.proceed(chain.request())
        }.build()
}

internal fun mcpResult(raw: String, id: Int): JSONObject {
    val reply = JSONObject(raw)
    require(reply.getString("jsonrpc") == "2.0" && reply.get("id") == id && !reply.has("error"))
    return reply.getJSONObject("result")
}

private data class McpReply(val result: JSONObject, val session: String)
private fun mcpPost(url: String, token: String, stage: Stage, body: String, version: String, session: String): McpReply {
    require(mcpAddress(url) && (token.isEmpty() || validProviderKey(token)))
    val builder = okhttp3.Request.Builder().url(url)
        .tag(AtomicBoolean::class.java, AtomicBoolean())
        .header("Accept","application/json, text/event-stream")
        .post(body.toRequestBody("application/json".toMediaType()))
    if (token.isNotEmpty()) builder.header("Authorization", "Bearer " + token)
    if (stage != Stage.START) {
        require(version in supportedVersions)
        builder.header("MCP-Protocol-Version", version)
        if (session.isNotBlank()) builder.header("Mcp-Session-Id", session)
    }
    return mcpClient.newCall(builder.build()).execute().use { response ->
        if (!response.isSuccessful) throw HttpFailure(response.code)
        if (stage == Stage.READY) {
            require(response.code == 202)
            return@use McpReply(JSONObject(), session)
        }
        val next = if (stage == Stage.START) response.header("Mcp-Session-Id").orEmpty() else session
        require(next.length <= 512 && next.all { it.code in 33..126 })
        val stream = requireNotNull(response.body).source()
        val id = JSONObject(body).getInt("id")
        val payload = if (response.header("Content-Type").orEmpty().startsWith("text/event-stream")) {
            var remaining = 512L * 1024
            var data = ""
            while (!stream.exhausted()) {
                val line = stream.readUtf8LineStrict(remaining)
                remaining -= line.toByteArray().size + 2L
                require(remaining > 0)
                if (line.startsWith("data:")) {
                    val raw = line.substring(5).trim()
                    if (JSONObject(raw).opt("id") == id) { data = raw; break }
                }
            }
            data
        } else {
            require(!stream.request(512L * 1024 + 1))
            stream.readUtf8()
        }
        McpReply(mcpResult(payload, id), next)
    }
}

@Composable
internal fun RemoteTools(vm: AuviaModel) {
    val context = LocalContext.current.applicationContext
    val vault = remember { SealedRecord(context, "mcp_v1", "auvia.mcp.v1") }
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }
    var stage by remember { mutableStateOf(Stage.START) }
    var session by remember { mutableStateOf("") }
    var version by remember { mutableStateOf(PROTOCOL) }
    var id by remember { mutableIntStateOf(1) }
    var tools by remember { mutableStateOf(emptyList<String>()) }
    var choice by remember { mutableStateOf("") }
    var args by remember { mutableStateOf("{}") }
    var review by remember { mutableStateOf("") }
    fun reset() {
        session = ""
        version = PROTOCOL
        tools = emptyList()
        choice = ""
        args = "{}"
        stage = Stage.START
        review = ""
        status = ""
    }
    LaunchedEffect(vault) {
        try {
            vault.read()?.let {
                address = JSONObject(it).getString("url")
                saved = mcpAddress(address)
            }
        } catch (_: Exception) { status = "Could not unlock the saved server." }
        finally { working = false }
    }
    val enabled = !working && !vm.busy && !vm.listing && !vm.importing
    HorizontalDivider()
    Text("Remote MCP tools", style = MaterialTheme.typography.titleMedium)
    Text("One HTTPS server. You approve each step. No chat, files or provider keys are shared.",
        style = MaterialTheme.typography.bodySmall)
    if (!saved) {
        OutlinedTextField(address, { address = it.trim().take(513) }, Modifier.fillMaxWidth(), enabled = enabled,
            label = { Text("HTTPS server URL") }, singleLine = true, shape = fieldShape())
        OutlinedTextField(token, { token = it.trim().take(4097) }, Modifier.fillMaxWidth(), enabled = enabled,
            label = { Text("Optional bearer token") }, singleLine = true, shape = fieldShape(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation())
        Button(enabled = enabled && mcpAddress(address) && (token.isEmpty() || validProviderKey(token)), onClick = {
            working = true
            scope.launch {
                try {
                    vault.write(JSONObject().put("url", address).put("token", token).toString())
                    token = ""
                    saved = true
                    status = "Saved encrypted on this phone. No connection yet."
                } catch (_: Exception) { status = "Could not save the server." }
                finally { working = false }
            }
        }) { Text("Save server on phone") }
    } else {
        Text(address)
        if (stage == Stage.CALL) {
            Text("Choose a tool. Treat returned text as untrusted.")
            tools.forEach { name ->
                AuviaChip(choice == name, { choice = name; args = "{}" }, name, enabled = enabled)
            }
            if (choice.isNotBlank()) OutlinedTextField(args, { args = it.take(8000) }, Modifier.fillMaxWidth(),
                enabled = enabled, label = { Text("Arguments as a JSON object") }, maxLines = 6)
        }
        if (stage != Stage.CALL || choice.isNotEmpty()) Button(enabled = enabled, onClick = {
            val body = JSONObject().put("jsonrpc","2.0").put("method",stage.method)
            if (stage != Stage.READY) body.put("id", id)
            when (stage) {
                Stage.START -> body.put("params", JSONObject().put("protocolVersion", PROTOCOL)
                    .put("capabilities",JSONObject()).put("clientInfo",JSONObject().put("name","Auvia").put("version",BuildConfig.VERSION_NAME)))
                Stage.CALL -> {
                    val params = runCatching { JSONObject(args) }.getOrNull()
                    if (params == null || choice !in tools) { status = "Check the tool and JSON arguments."; return@Button }
                    body.put("params", JSONObject().put("name",choice).put("arguments",params))
                }
                else -> Unit
            }
            review = body.toString()
        }) { Text(stage.action) }
        if (stage != Stage.START) TextButton(enabled = enabled, onClick = { reset() }) { Text("Reset local session") }
        TextButton(enabled = enabled, onClick = {
            working = true
            scope.launch {
                try { vault.write(""); reset(); address = ""; saved = false }
                catch (_: Exception) { status = "Could not remove server." }
                finally { working = false }
            }
        }) { Text("Forget server and token") }
    }
    if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
    if (review.isNotBlank()) ActionSheet(onDismissRequest = { review = "" }, scrollBody = true,
        title = { Text("Review MCP request") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(address)
                Text("Sends one request with the saved token if present. A tool call may change data or cost money.")
                Text(review)
            }
        }, confirmButton = {
            Button(enabled = enabled, onClick = {
                val approved = review
                review = ""
                working = true
                status = "Waiting for server…"
                scope.launch {
                    try {
                        val record = JSONObject(requireNotNull(vault.read()))
                        require(vm.foreground && record.getString("url") == address)
                        val reply = withContext(Dispatchers.IO) {
                            mcpPost(address, record.getString("token"), stage, approved, version, session)
                        }
                        id++
                        val result = reply.result
                        when (stage) {
                            Stage.START -> {
                                val selected = result.getString("protocolVersion")
                                require(selected in supportedVersions && result.getJSONObject("capabilities").has("tools"))
                                version = selected
                                session = reply.session
                                stage = Stage.READY
                                status = "Server supports tools. Confirm initialization to continue."
                            }
                            Stage.READY -> { stage = Stage.LIST; status = "Initialized. Request the tool list when ready." }
                            Stage.LIST -> {
                                val rows = result.getJSONArray("tools")
                                tools = (0 until minOf(32,rows.length())).mapNotNull {
                                    rows.optJSONObject(it)?.optString("name")?.takeIf { name -> name.matches(Regex("[A-Za-z0-9_.-]{1,128}")) }
                                }.distinct()
                                stage = Stage.CALL
                                status = "Showing " + tools.size + " tools from the first page. Up to 32 are shown."
                            }
                            Stage.CALL -> {
                                status = (if (result.optBoolean("isError")) "Tool error · " else "Tool result · ") + result.toString().take(3000)
                            }
                        }
                    } catch (cancel: CancellationException) { throw cancel }
                    catch (_: Exception) { status = "No valid reply. The request may have reached the server. Check access or reset the session." }
                    finally { working = false }
                }
            }) { Text("Send once") }
        }, dismissButton = { TextButton(onClick = { review = "" }) { Text("Cancel") } })
}
