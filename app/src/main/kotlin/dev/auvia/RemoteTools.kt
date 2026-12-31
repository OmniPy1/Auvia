package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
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
    networkPolicy.builder().followRedirects(false).followSslRedirects(false)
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
private suspend fun mcpPost(url: String, token: String, stage: Stage, body: String, version: String, session: String): McpReply = coroutineScope {
    networkPolicy.requireOnline()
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
    val call = mcpClient.newCall(builder.build())
    val task = async(Dispatchers.IO) { call.execute().use { response ->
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
    } }
    try { task.await() } finally { call.cancel() }
}

@Composable
internal fun RemoteTools(vm: AuviaModel) {
    val context = LocalContext.current.applicationContext
    val vault = remember { SealedRecord(context, "mcp_v1", "auvia.mcp.v1") }
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var profiles by remember { mutableStateOf(emptyList<String>()) }
    var requestJob by remember { mutableStateOf<Job?>(null) }
    var saved by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf("") }
    var stage by remember { mutableStateOf(Stage.START) }
    var session by remember { mutableStateOf("") }
    var version by remember { mutableStateOf(PROTOCOL) }
    var id by remember { mutableIntStateOf(1) }
    var tools by remember { mutableStateOf(emptyList<McpTool>()) }
    var query by remember { mutableStateOf("") }
    var nextCursor by remember { mutableStateOf<String?>(null) }
    var loadedCursors by remember { mutableStateOf(emptySet<String>()) }
    var output by remember { mutableStateOf<McpToolResult?>(null) }
    var showSchema by remember { mutableStateOf(false) }
    var reviewStage by remember { mutableStateOf<Stage?>(null) }
    var choice by remember { mutableStateOf("") }
    var args by remember { mutableStateOf("{}") }
    var review by remember { mutableStateOf("") }
    var boundReview by remember { mutableStateOf<McpReviewedRequest?>(null) }
    fun reset() {
        session = ""
        version = PROTOCOL
        tools = emptyList()
        query = ""
        nextCursor = null
        loadedCursors = emptySet()
        output = null
        showSchema = false
        reviewStage = null
        boundReview = null
        choice = ""
        args = "{}"
        stage = Stage.START
        review = ""
        status = ""
    }
    LaunchedEffect(vault) {
        try {
            vault.read()?.let {
                val registry = McpRegistry.parse(it)
                profiles = registry.map { profile -> profile.url }
                address = profiles.firstOrNull().orEmpty()
                saved = address.isNotEmpty()
            }
        } catch (_: Exception) { status = "Could not unlock the saved server." }
        finally { working = false }
    }
    LaunchedEffect(vm.foreground, networkPolicy.offline) {
        if (!vm.foreground || networkPolicy.offline) {
            requestJob?.cancel()
            review = ""; reviewStage = null; boundReview = null
        }
    }
    val enabled = !working && !vm.busy && !vm.listing && !vm.importing
    val onlineEnabled = enabled && vm.foreground && !networkPolicy.offline
    val selectedTool = tools.firstOrNull { it.name == choice }
    fun reviewRequest(sendStage: Stage, cursor: String? = null) {
        if (!onlineEnabled) return
        val body = JSONObject().put("jsonrpc", "2.0").put("method", sendStage.method)
        if (sendStage != Stage.READY) body.put("id", id)
        when (sendStage) {
            Stage.START -> body.put("params", JSONObject().put("protocolVersion", PROTOCOL)
                .put("capabilities", JSONObject()).put("clientInfo", JSONObject().put("name", "Auvia").put("version", BuildConfig.VERSION_NAME)))
            Stage.LIST -> if (cursor != null) body.put("params", JSONObject().put("cursor", cursor))
            Stage.CALL -> {
                val chosen = selectedTool
                val params = runCatching { JSONObject(args) }.getOrNull()
                if (params == null || chosen == null) {
                    status = "Choose a tool and enter a JSON object."
                    return
                }
                if (chosen.schema.isBlank()) {
                    status = "No reviewable input schema. Refresh the tool catalog or use a supported server."
                    return
                }
                val missing = missingMcpArguments(chosen, params)
                if (missing.isNotEmpty()) {
                    status = "Missing required arguments: " + missing.joinToString(", ")
                    return
                }
                body.put("params", JSONObject().put("name", chosen.name).put("arguments", params))
            }
            else -> Unit
        }
        reviewStage = sendStage
        review = body.toString()
        boundReview = McpReviewedRequest(address, version, session, sendStage.method, id, review,
            selectedTool.takeIf { sendStage == Stage.CALL }, android.os.SystemClock.elapsedRealtime())
    }
    HorizontalDivider()
    Text("Remote MCP tools", style = MaterialTheme.typography.titleMedium)
    Text("Up to six saved HTTPS servers. You approve each request. Only your explicit tool arguments and the server token are sent.",
        style = MaterialTheme.typography.bodySmall)
    if (profiles.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            profiles.forEach { url ->
                TextButton(enabled = enabled && (!saved || address != url), onClick = {
                    reset(); address = url; token = ""; saved = true
                }) { Text(if (saved && address == url) "Selected: $url" else url) }
            }
            if (profiles.size < MCP_PROFILE_LIMIT && saved) {
                TextButton(enabled = enabled, onClick = { reset(); address = ""; token = ""; saved = false }) {
                    Text("Add another server")
                }
            }
        }
    }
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
                    val before = vault.read()?.let(McpRegistry::parse).orEmpty()
                    val next = McpRegistry.save(before, McpProfile(address, token))
                    vault.write(McpRegistry.encode(next))
                    profiles = next.map { it.url }
                    token = ""
                    saved = true
                    status = "Saved encrypted on this phone. No connection yet."
                } catch (_: Exception) { status = "Could not save the server." }
                finally { working = false }
            }
        }) { Text("Save server on phone") }
    } else {
        Text(address)
        if (networkPolicy.offline) Text("Strict offline mode prevents remote requests.",
            style = MaterialTheme.typography.bodySmall)
        if (stage == Stage.CALL) {
            Text("Browse tools from this server. Descriptions and schemas are supplied by the server and are untrusted.")
            OutlinedTextField(query, { query = it.take(100) }, Modifier.fillMaxWidth(),
                enabled = enabled, label = { Text("Search tools") }, singleLine = true)
            val visible = filterMcpCatalog(tools, query)
            Text("${visible.size} matching · ${tools.size} loaded", style = MaterialTheme.typography.bodySmall)
            visible.forEach { tool ->
                AuviaChip(choice == tool.name, {
                    choice = tool.name; args = "{}"; output = null; showSchema = false
                }, tool.name, enabled = enabled)
            }
            if (visible.isEmpty()) Text("No matching tools.")
            if (nextCursor != null && tools.size < MCP_CATALOG_LIMIT && loadedCursors.size < 8) {
                OutlinedButton(enabled = onlineEnabled, onClick = {
                    reviewRequest(Stage.LIST, nextCursor)
                }) { Text("Review next tool page") }
            }
            selectedTool?.let { tool ->
                HorizontalDivider()
                Text(tool.name, style = MaterialTheme.typography.titleSmall)
                if (tool.description.isNotBlank()) Text(tool.description)
                if (tool.required.isNotEmpty()) Text("Required keys: " + tool.required.joinToString(", "),
                    style = MaterialTheme.typography.bodySmall)
                if (tool.schema.isNotBlank()) {
                    TextButton(onClick = { showSchema = !showSchema }) {
                        Text(if (showSchema) "Hide input schema" else "View input schema")
                    }
                    if (showSchema) SelectionContainer { Text(tool.schema, style = MaterialTheme.typography.bodySmall) }
                } else Text("No displayable input schema. Check the server's documentation.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(args, { args = it.take(8000); output = null }, Modifier.fillMaxWidth(),
                    enabled = enabled, label = { Text("Arguments as a JSON object") }, maxLines = 6)
            }
        }
        if (stage != Stage.CALL || selectedTool != null) Button(enabled = onlineEnabled, onClick = {
            reviewRequest(stage)
        }) { Text(stage.action) }
        output?.let { result ->
            HorizontalDivider()
            Text(if (result.truncated) "Tool result · first 3,000 characters" else "Tool result",
                style = MaterialTheme.typography.titleSmall)
            SelectionContainer { Text(result.excerpt, style = MaterialTheme.typography.bodySmall) }
            Text("Adding this result changes the local chat draft only. Review its contents and destination before sending.",
                style = MaterialTheme.typography.bodySmall)
            Button(enabled = enabled && vm.loaded && vm.attachment == null &&
                !vm.temporary && mcpResultDraft(vm.draft, result) != null, onClick = {
                val draft = mcpResultDraft(vm.draft, result)
                if (vm.loaded && !vm.temporary && vm.attachment == null && !vm.busy && draft != null) {
                    vm.draft = draft
                    status = "Result added to your current chat draft. Nothing was sent."
                    output = null
                }
            }) { Text("Add to current chat draft") }
            TextButton(onClick = { output = null }) { Text("Clear result") }
        }
        if (stage != Stage.START) TextButton(enabled = enabled, onClick = { reset() }) { Text("Reset local session") }
        TextButton(enabled = enabled, onClick = {
            working = true
            scope.launch {
                try {
                    val next = vault.read()?.let(McpRegistry::parse).orEmpty().filterNot { it.url == address }
                    vault.write(McpRegistry.encode(next))
                    profiles = next.map { it.url }
                    reset(); address = profiles.firstOrNull().orEmpty(); saved = address.isNotEmpty()
                }
                catch (_: Exception) { status = "Could not remove server." }
                finally { working = false }
            }
        }) { Text("Forget server and token") }
    }
    if (requestJob != null) TextButton(onClick = { requestJob?.cancel() }) { Text("Cancel remote request") }
    if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
    if (review.isNotBlank()) ActionSheet(onDismissRequest = { review = ""; reviewStage = null; boundReview = null }, scrollBody = true,
        title = { Text("Review MCP request") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(boundReview?.address.orEmpty())
                boundReview?.tool?.let { tool ->
                    Text("Reviewed tool · " + tool.name)
                    SelectionContainer { Text(tool.schema, style = MaterialTheme.typography.bodySmall) }
                }
                Text("Sends one request with the saved token if present. A tool call may change data or cost money.")
                Text(review)
            }
        }, confirmButton = {
            Button(enabled = onlineEnabled, onClick = {
                val approved = review
                val sendStage = reviewStage ?: return@Button
                val bound = boundReview ?: return@Button
                if (!bound.matches(address, version, session, sendStage.method, id, approved,
                        selectedTool.takeIf { sendStage == Stage.CALL }, android.os.SystemClock.elapsedRealtime()) ||
                    !bound.matchesArgs(args)) {
                    review = ""; reviewStage = null; boundReview = null
                    status = "The MCP review expired or changed. Review this exact request again."
                    return@Button
                }
                val approvedAddress = bound.address
                val approvedVersion = bound.version
                val approvedSession = bound.session
                review = ""
                reviewStage = null
                boundReview = null
                if (sendStage == Stage.CALL) output = null
                working = true
                status = "Waiting for server…"
                requestJob = scope.launch {
                    try {
                        val record = McpRegistry.parse(requireNotNull(vault.read())).single { it.url == approvedAddress }
                        require(vm.foreground && !networkPolicy.offline && bound.matches(address, version, session,
                            sendStage.method, id, approved, selectedTool.takeIf { sendStage == Stage.CALL }, android.os.SystemClock.elapsedRealtime()) && bound.matchesArgs(args))
                        val reply = mcpPost(approvedAddress, record.token, sendStage, approved, approvedVersion, approvedSession)
                        ensureActive()
                        require(vm.foreground && !networkPolicy.offline && address == approvedAddress && session == approvedSession)
                        id++
                        val result = reply.result
                        when (sendStage) {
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
                                val requested = JSONObject(approved).optJSONObject("params")?.optString("cursor").orEmpty()
                                val page = mcpCatalogPage(result)
                                tools = mergeMcpCatalog(if (requested.isBlank()) emptyList() else tools, page)
                                if (requested.isNotBlank()) loadedCursors = loadedCursors + requested
                                nextCursor = page.nextCursor?.takeIf {
                                    it !in loadedCursors && tools.size < MCP_CATALOG_LIMIT && loadedCursors.size < 8
                                }
                                stage = Stage.CALL
                                status = "${tools.size} tools loaded. Up to 32 per response and ${MCP_CATALOG_LIMIT} total." +
                                    if (nextCursor != null) " More tools may be available." else ""

                            }
                            Stage.CALL -> {
                                val called = JSONObject(approved).getJSONObject("params").getString("name")
                                output = mcpToolResult(address, called, result)
                                status = if (output != null) "Review the tool response before using it."
                                    else "Tool error · " + result.toString().take(3000)
                            }
                        }
                    } catch (cancel: CancellationException) {
                        reset(); status = "Cancelled locally. The server may already have acted. No automatic retry."
                        throw cancel
                    }
                    catch (_: Exception) { reset(); status = "No valid reply. The request may have reached the server. Check access before starting again." }
                    finally { working = false; requestJob = null }
                }
            }) { Text("Send once") }
        }, dismissButton = { TextButton(onClick = { review = ""; reviewStage = null; boundReview = null }) { Text("Cancel") } })
}

