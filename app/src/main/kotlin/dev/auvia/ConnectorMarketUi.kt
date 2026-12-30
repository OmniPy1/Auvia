package dev.auvia

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable
internal fun ConnectorMarketPanel(vm: AuviaModel, search: String, go: (Place) -> Unit) {
    val scope = rememberCoroutineScope()
    val registry = vm.connectorRegistry
    val uri = LocalUriHandler.current
    var book by remember { mutableStateOf<ConnectorBook?>(null) }
    var notice by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var form by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var endpoint by remember { mutableStateOf("") }
    var method by remember { mutableStateOf(ApiVerb.GET) }
    var auth by remember { mutableStateOf(ApiAuth.NONE) }
    var version by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var writes by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf<ApiProfile?>(null) }
    var reconcile by remember { mutableStateOf<ConnectorHistory?>(null) }
    var workflow by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    var executing by remember { mutableStateOf(false) }
    suspend fun reload() {
        try { book = registry.load() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { book = null; notice = "Could not open encrypted connector storage. No action was sent." }
    }
    LaunchedEffect(Unit) { reload(); vm.github.load() }
    fun mutate(action: suspend () -> ConnectorBook) {
        if (saving || executing || workflow) return
        saving = true
        scope.launch {
            try { book = action(); notice = "Saved on this device." }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { notice = "Could not confirm saved change. Reload to check."; reload() }
            finally { saving = false }
        }
    }
    fun start(preset: ApiPreset? = null) {
        name = preset?.name.orEmpty(); endpoint = preset?.url.orEmpty()
        method = preset?.method ?: ApiVerb.GET; auth = preset?.auth ?: ApiAuth.NONE
        version = preset?.version.orEmpty(); token = ""; writes = false; form = true
    }
    val enabled = book != null && !saving && !executing && !workflow
    val current = book
    HorizontalDivider()
    Text("Install direct API connectors", style = MaterialTheme.typography.titleMedium)
    Text("Install a specific HTTPS endpoint with a limited credential. No account is created and no request is sent during installation. A connector is configured, not verified, until you run it.")
    if (current == null) {
        TextButton(enabled = !saving, onClick = { scope.launch { reload() } }) { Text("Reload connector storage") }
    } else {
        Button(enabled = enabled && current.profiles.size < 16, onClick = { start() }, modifier = Modifier.testTag("connector-new-api")) {
            Text("Add custom API connector")
        }
        apiPresets().filter { search.isBlank() || (it.name + " " + it.summary).contains(search.trim(),true) }.forEach { preset ->
            AuviaPanel {
                Text(preset.name, style = MaterialTheme.typography.titleSmall)
                Text(preset.summary)
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(enabled = enabled && current.profiles.size < 16, onClick = { start(preset) }) { Text("Configure") }
                    TextButton(enabled = !networkPolicy.offline, onClick = { runCatching { openOnline { uri.openUri(preset.docs) } } }) { Text("API documentation") }
                }
            }
        }
        current.profiles.filter { search.isBlank() || (it.name + " " + it.endpoint).contains(search.trim(),true) }.forEach { profile ->
            AuviaPanel {
                Text(profile.name, style = MaterialTheme.typography.titleSmall)
                Text(profile.method.name + " · " + profile.endpoint)
                Text("Configured · " + profile.auth.name + if (profile.write) {
                    if (profile.writeAllowed) " · reviewed writes permitted" else " · writes disabled"
                } else " · read request")
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    if (profile.write && profile.writeAllowed) TextButton(enabled = enabled, onClick = {
                        mutate { registry.revokeWrites(profile) }
                    }) { Text("Revoke writes") }
                    TextButton(enabled = enabled, onClick = { remove = profile }) { Text("Disconnect") }
                }
            }
        }
        OutlinedButton(enabled = !saving && !executing && (current.profiles.isNotEmpty() || vm.github.identities.isNotEmpty()),
            onClick = { workflow = !workflow }, modifier = Modifier.testTag("connector-workflow")) { Text(if (workflow) "Close workflow" else "Build connector workflow") }
        if (workflow) ConnectorWorkflowPanel(vm,current, onExecuting = { executing = it }, refresh = { reload() })
        TextButton(enabled = !saving && !executing && !workflow, onClick = { history = !history }) {
            Text(if (history) "Hide execution history" else "Execution history (" + current.history.size + ")")
        }
        if (history) {
            Text("Encrypted local history retains HTTP outcome and destination host, not contents or credentials. HTTP acceptance is not proof of an external effect.")
            current.history.forEach { row ->
                AuviaPanel {
                    Text(row.label + " · " + row.method, style = MaterialTheme.typography.titleSmall)
                    Text(row.host + " · " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(row.time)))
                    Text(row.state.name.replace('_',' ') + if (row.http > 0) " · HTTP " + row.http else "")
                    if (row.state == ReceiptState.UNCERTAIN) TextButton(enabled = enabled, onClick = { reconcile = row }) { Text("Reconcile externally") }
                }
            }
            TextButton(enabled = enabled && current.history.any { it.state !in setOf(ReceiptState.PENDING,ReceiptState.UNCERTAIN) },
                onClick = { mutate { registry.clearSettled() } }) { Text("Clear settled history") }
        }
    }
    if (notice.isNotBlank()) Text(notice,style = MaterialTheme.typography.bodySmall)
    if (form) {
        val candidate = remember(name,endpoint,method,auth,version,writes) { newApiProfile(name,endpoint,method,auth,version,writes) }
        ActionSheet(onDismissRequest = { form = false; token = "" }, scrollBody = true,
            title = { Text("Configure direct API") }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Use only a trusted public HTTPS API endpoint. Never put a key in the URL, body or name. Credential will be bound to this one exact endpoint.")
                    OutlinedTextField(name,{ name = it.take(80) },Modifier.fillMaxWidth(),label = { Text("Connector name") })
                    OutlinedTextField(endpoint,{ endpoint = it.take(2000) },Modifier.fillMaxWidth(),label = { Text("Exact HTTPS endpoint") },maxLines = 3)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        ApiVerb.entries.forEach { item -> AuviaChip(method == item,{ method = item; writes = false },item.name) }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        ApiAuth.entries.forEach { item -> AuviaChip(auth == item,{ auth = item; token = "" },item.name) }
                    }
                    if (auth != ApiAuth.NONE) OutlinedTextField(token,{ token = it.trim().take(2048) },Modifier.fillMaxWidth(),
                        singleLine = true,visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),label = { Text("Scoped credential") })
                    if (apiEndpoint(endpoint)?.host == "api.notion.com") OutlinedTextField(version,{ version = it.take(10) },
                        Modifier.fillMaxWidth(),label = { Text("Notion-Version") },singleLine = true)
                    if (method != ApiVerb.GET) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Switch(writes,{ writes = it })
                        Text("Permit reviewed non-GET requests. These can modify data or incur charges.")
                    }
                    if (candidate == null) Text("Enter a valid name and public HTTPS endpoint. Local addresses, credential query parameters and nonstandard ports are not supported.")
                }
            }, confirmButton = { Button(enabled = enabled && candidate != null && validApiToken(auth,token),onClick = {
                val profile = candidate ?: return@Button
                val secret = token
                form = false; token = ""
                mutate { registry.install(profile,secret) }
            }) { Text("Install configuration only") } },dismissButton = { TextButton(onClick = { form = false; token = "" }) { Text("Cancel") } })
    }
    remove?.let { profile ->
        ActionSheet(onDismissRequest = { remove = null }, title = { Text("Disconnect " + profile.name + "?") },
            text = { Text("Remove configuration and its local encrypted credential. Revoke it separately at the provider.") },
            confirmButton = { Button(enabled = enabled,onClick = { remove = null; mutate { registry.remove(profile) } }) { Text("Disconnect") } },
            dismissButton = { TextButton(onClick = { remove = null }) { Text("Cancel") } })
    }
    reconcile?.let { row ->
        ActionSheet(onDismissRequest = { reconcile = null },title = { Text("Record independently verified outcome") },
            text = { Column { Text("Check the actual service, not the HTTP message alone. Select only an outcome you have independently confirmed. This does not send another request.")
                Text(row.label + " · " + row.host)
                TextButton(enabled = enabled,onClick = { reconcile = null; mutate { registry.reconcile(row.id,false) } }) { Text("Verified not applied") }
            } }, confirmButton = { Button(enabled = enabled,onClick = { reconcile = null; mutate { registry.reconcile(row.id,true) } }) { Text("Verified applied") } },
            dismissButton = { TextButton(onClick = { reconcile = null }) { Text("Still uncertain") } })
    }
}

@Composable
private fun ConnectorWorkflowPanel(vm: AuviaModel, book: ConnectorBook, onExecuting: (Boolean) -> Unit, refresh: suspend () -> Unit) {
    val scope = rememberCoroutineScope()
    var goal by remember { mutableStateOf("") }
    var ideas by remember { mutableStateOf(emptyList<String>()) }
    var queue by remember { mutableStateOf(emptyList<String>()) }
    var index by remember { mutableIntStateOf(0) }
    var picker by remember { mutableStateOf(false) }
    var planning by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var reviewed by remember { mutableStateOf<ConnectorStep?>(null) }
    var response by remember { mutableStateOf<ConnectorReceipt?>(null) }
    var status by remember { mutableStateOf("") }
    var blocked by remember { mutableStateOf(false) }
    val choices = remember(book.profiles,vm.github.identities) { connectorToolChoices(book.profiles,vm.github.identities.isNotEmpty()) }
    val currentId = queue.getOrNull(index)
    val profile = book.profiles.firstOrNull { "api:" + it.id == currentId }
    val git = GitOperation.entries.firstOrNull { "git:" + it.name == currentId }
    var accountId by remember(currentId,index) { mutableStateOf<Long?>(null) }
    var repo by remember(currentId,index) { mutableStateOf("") }
    var fields by remember(currentId,index) { mutableStateOf(emptyMap<GitField,String>()) }
    var body by remember(currentId,index) { mutableStateOf("") }
    var permitGit by remember(currentId,index) { mutableStateOf(false) }
    val identity = vm.github.identities.firstOrNull { it.id == accountId }
    val step = remember(profile,body,git,identity,repo,fields,permitGit) {
        profile?.let { buildApiPlan(it,body)?.let { plan -> ConnectorStep(api = plan) } } ?:
            if (git != null && identity != null && (!git.write || permitGit)) buildGitPlan(identity,repo.trim(),git,fields)?.let { ConnectorStep(git = it) }
            else null
    }
    val unresolved = book.history.any { it.write && it.state in setOf(ReceiptState.UNCERTAIN,ReceiptState.PENDING) }
    fun canSend(action: ConnectorStep) = vm.foreground && !networkPolicy.offline && !vm.busy && !vm.temporary &&
        !vm.importing && action == step && !blocked && action.valid() && !unresolved &&
        (action.git?.let { vm.github.identities.contains(it.account) && !vm.github.waiting && (!it.operation.write || permitGit) } ?: true)
    LaunchedEffect(vm.foreground,networkPolicy.offline) {
        if (!vm.foreground || (networkPolicy.offline && running)) job?.cancel()
    }
    DisposableEffect(Unit) { onDispose { job?.cancel(); onExecuting(false) } }
    HorizontalDivider()
    Text("Connector workflow",style = MaterialTheme.typography.titleMedium)
    Text("Up to five sequential actions. The offline model may suggest tool choices; all fields and every network request are reviewed individually. Previous results are not automatically sent to another service.")
    if (unresolved) Text("An earlier write is unresolved. Close this workflow and reconcile its history before sending anything else.",color = MaterialTheme.colorScheme.error)
    OutlinedTextField(goal,{ goal = it.take(1200); ideas = emptyList() },Modifier.fillMaxWidth(),enabled = !planning && !running,
        label = { Text("Goal for on-device AI tool selection") },maxLines = 4)
    Button(enabled = !running && !planning && !vm.busy && vm.foreground && !vm.temporary && vm.localOnly &&
        vm.localStatus == "Ready" && connectorPlanningPrompt(goal,choices) != null,onClick = {
        val captured = goal; val tools = choices
        planning = true; status = ""; ideas = emptyList(); onExecuting(true)
        job = scope.launch {
            try { ideas = vm.selectConnectorTools(captured,tools); status = "Review the suggested tool sequence." }
            catch (e: CancellationException) { status = "Planning stopped."; throw e }
            catch (_: Exception) { status = "The local model did not return a valid tool selection. Add steps manually." }
            finally { planning = false; job = null; onExecuting(false) }
        }
    }) { Text("Suggest tools using offline AI") }
    if (ideas.isNotEmpty()) {
        ideas.forEachIndexed { i,id -> Text((i+1).toString() + ". " + (choices.find { it.id == id }?.title ?: "Unavailable tool")) }
        TextButton(enabled = !running && !planning && index == 0 && !blocked && ideas.all { id -> choices.any { it.id == id } },
            onClick = { queue = ideas; ideas = emptyList(); response = null; reviewed = null }) { Text("Use suggested sequence") }
    }
    if (queue.isNotEmpty()) queue.forEachIndexed { i,id ->
        Text((if (i < index) "Completed · " else if (i == index) "Current · " else "Next · ") +
            (choices.find { it.id == id }?.title ?: "Unavailable tool"),style = MaterialTheme.typography.bodySmall)
    }
    if (index == 0 && !blocked) {
        OutlinedButton(enabled = !running && !planning && queue.size < 5 && choices.isNotEmpty(),onClick = { picker = true }) { Text("Add workflow step") }
        if (queue.isNotEmpty()) TextButton(enabled = !running && !planning,onClick = { queue = queue.dropLast(1); reviewed = null }) { Text("Remove last step") }
    }
    if (picker) ActionSheet(onDismissRequest = { picker = false },scrollBody = true,title = { Text("Choose a configured tool") },
        text = { Column { choices.forEach { choice -> TextButton(onClick = { queue = queue + choice.id; picker = false }) { Text(choice.title) } } } },
        confirmButton = { TextButton(onClick = { picker = false }) { Text("Close") } })
    if (currentId != null && !blocked) {
        Text("Step " + (index + 1) + " of " + queue.size,style = MaterialTheme.typography.titleSmall)
        if (profile != null) {
            Text(profile.method.name + " " + profile.endpoint)
            if (profile.write) OutlinedTextField(body,{ body = it.take(8000); reviewed = null },Modifier.fillMaxWidth(),
                enabled = !running,label = { Text("Exact JSON object body (empty = {})") },minLines = 2,maxLines = 8)
        }
        if (git != null) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                vm.github.identities.forEach { account ->
                    AuviaChip(account.id == accountId,{ if (!running) { accountId = account.id; permitGit = false; reviewed = null } },"@" + account.login)
                }
            }
            OutlinedTextField(repo,{ repo = it.take(140); permitGit = false; reviewed = null },Modifier.fillMaxWidth(),enabled = !running,
                label = { Text("Repository owner/name") },singleLine = true)
            git.fields.forEach { field ->
                OutlinedTextField(fields[field].orEmpty(),{ fields = fields + (field to it.take(field.cap)); reviewed = null },Modifier.fillMaxWidth(),
                    enabled = !running,label = { Text(field.title) },minLines = if (field.multiline) 2 else 1,maxLines = if (field.multiline) 6 else 1)
            }
            if (git.write) Row {
                Switch(permitGit,{ permitGit = it; reviewed = null },enabled = !running && identity != null && validGitRepo(repo.trim()))
                Text("Allow this reviewed GitHub write")
            }
        }
        Button(enabled = !running && !planning && step?.let(::canSend) == true,onClick = { reviewed = step }) { Text("Review next action") }
    }
    reviewed?.let { action ->
        ActionSheet(onDismissRequest = { reviewed = null },scrollBody = true,title = { Text("Review exact connector action") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(action.label)
                Text(action.method + " " + (action.api?.profile?.endpoint ?: action.git?.url.toString()))
                action.api?.let { Text("Authentication: " + it.profile.auth.name); if (it.profile.version.isNotBlank()) Text("Notion-Version: " + it.profile.version)
                    it.body?.let { value -> SelectionContainer { Text(value) } } }
                action.git?.let { plan ->
                    Text("@" + plan.account.login + " · " + plan.operation.permission)
                    plan.fields.forEach { (field,value) -> Text(field.title); SelectionContainer { Text(value) } }
                }
                Text("Only this request will run. If interrupted, an external modification may already have happened. Results remain here until you explicitly review another action.")
            } }, confirmButton = { Button(enabled = !running && canSend(action),onClick = {
                if (!canSend(action)) return@Button
                reviewed = null; running = true; response = null; status = ""; onExecuting(true)
                job = scope.launch {
                    try {
                        val result = vm.connectorRegistry.execute(action,vm.github) { canSend(action) }
                        response = result
                        if (result.accepted) { index++; status = "HTTP accepted. Inspect the result; approve the next step separately." }
                        else { blocked = true; status = "Action not confirmed. Workflow stopped. Check history and the service." }
                    } catch (e: CancellationException) {
                        blocked = true; status = "Stopped; any dispatched write may still have been applied."; throw e
                    } catch (_: Exception) {
                        blocked = true; status = "Request or history confirmation failed. Workflow stopped; check history and service."
                    } finally {
                        withContext(NonCancellable) { refresh() }
                        running = false; job = null; onExecuting(false)
                    }
                }
            }) { Text(if (action.write) "Execute approved write once" else "Send approved read once") } },
            dismissButton = { TextButton(onClick = { reviewed = null }) { Text("Cancel") } })
    }
    if (running || planning) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        TextButton(onClick = { job?.cancel() }) { Text("Stop") }
    }
    if (status.isNotBlank()) Text(status)
    response?.let {
        Text("HTTP " + it.http + if (it.truncated) " · truncated excerpt" else "")
        SelectionContainer { Text(it.excerpt,style = MaterialTheme.typography.bodySmall) }
    }
    if (queue.isNotEmpty() && !running && !planning) TextButton(onClick = {
        queue = emptyList(); index = 0; blocked = false; reviewed = null; response = null; status = ""; ideas = emptyList()
    }) { Text("Discard workflow plan") }
}
