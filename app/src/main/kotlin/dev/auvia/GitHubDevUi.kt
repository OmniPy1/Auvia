package dev.auvia

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable
internal fun GitHubDevPanel(vm: AuviaModel) {
    val service = vm.github
    val scope = rememberCoroutineScope()
    var accountId by remember { mutableStateOf<Long?>(null) }
    var repo by remember { mutableStateOf("") }
    var operation by remember { mutableStateOf(GitOperation.REPOSITORY) }
    var fields by remember { mutableStateOf(emptyMap<GitField, String>()) }
    var writes by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    var reviewed by remember { mutableStateOf<GitPlan?>(null) }
    var result by remember { mutableStateOf<Pair<GitPlan, GitActionResult>?>(null) }
    var status by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var evidence by remember { mutableStateOf<String?>(null) }
    val account = service.identities.firstOrNull { it.id == accountId }
    val plan = remember(account, repo, operation, fields) { account?.let { buildGitPlan(it, repo.trim(), operation, fields) } }
    fun reset() { reviewed = null; result = null; status = ""; evidence = null }
    fun ready(candidate: GitPlan) = vm.foreground && !vm.busy && !vm.importing && !networkPolicy.offline &&
        !service.waiting && service.identities.any { it == candidate.account } && candidate.account == account &&
        candidate.repo == repo.trim() && candidate == plan && (!candidate.operation.write || writes)
    LaunchedEffect(vm.foreground, networkPolicy.offline, account, service.waiting) {
        if (!vm.foreground || networkPolicy.offline || account == null || service.waiting) job?.cancel()
    }
    HorizontalDivider()
    Text("GitHub developer tools", style = MaterialTheme.typography.titleMedium)
    Text("Choose a repository-scoped token with only the required permissions. Each request is reviewed. Writes can change your repository or incur workflow costs.")
    if (service.identities.isEmpty()) {
        Text("Connect an account above before using developer tools.", Modifier.testTag("github-dev-no-account"))
        return
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        service.identities.forEach { item ->
            AuviaChip(item.id == accountId, { if (!running) { accountId = item.id; repo = ""; writes = false; fields = emptyMap(); operation = GitOperation.REPOSITORY; reset() } }, "@" + item.login)
        }
    }
    if (account == null) return
    OutlinedTextField(repo, { repo = it.take(140); writes = false; reset() }, Modifier.fillMaxWidth(),
        enabled = !running, singleLine = true, label = { Text("Repository owner/name") })
    if (service.selected?.id == account.id) Row(Modifier.horizontalScroll(rememberScrollState())) {
        service.results.forEach { name ->
            AuviaChip(repo == name, { if (!running) { repo = name; writes = false; reset() } }, name)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Switch(writes, { writes = it; reset(); if (!writes && operation.write) { operation = GitOperation.REPOSITORY; fields = emptyMap() } },
            enabled = !running && validGitRepo(repo.trim()))
        Column {
            Text("Allow reviewed writes for this repository")
            Text("Session only; GitHub still checks token permissions.", style = MaterialTheme.typography.bodySmall)
        }
    }
    OutlinedButton(enabled = !running, onClick = { picker = true }) { Text(operation.title) }
    if (picker) ActionSheet(onDismissRequest = { picker = false }, scrollBody = true,
        title = { Text("Choose GitHub operation") }, text = {
            Column {
                GitOperation.entries.filter { !it.write || writes }.forEach { item ->
                    TextButton(onClick = { operation = item; fields = emptyMap(); picker = false; reset() }) { Text(item.title) }
                }
            }
        }, confirmButton = { TextButton(onClick = { picker = false }) { Text("Close") } })
    Text(operation.permission, style = MaterialTheme.typography.bodySmall)
    operation.fields.forEach { field ->
        OutlinedTextField(fields[field].orEmpty(), { fields = fields + (field to it.take(field.cap)); reset() },
            Modifier.fillMaxWidth(), enabled = !running, singleLine = !field.multiline,
            minLines = if (field.multiline) 2 else 1, maxLines = if (field.multiline) 6 else 1,
            label = { Text(field.title + if (field.optional) " (optional)" else "") })
    }
    if (plan == null) Text("Enter valid repository and requested fields.", style = MaterialTheme.typography.bodySmall)
    Button(enabled = !running && plan?.let { ready(it) } == true, onClick = { reviewed = plan }) { Text("Review GitHub request") }
    reviewed?.let { approved ->
        ActionSheet(onDismissRequest = { reviewed = null }, scrollBody = true,
            title = { Text(if (approved.operation.write) "Review GitHub write" else "Review GitHub read") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("@" + approved.account.login + " · " + approved.repo)
                    Text(approved.method + " " + approved.url)
                    Text(approved.operation.permission)
                    if (approved.operation.write) {
                        Text("These exact values will be sent. A cancelled or interrupted write may already have reached GitHub. Verify its result before retrying.")
                        approved.fields.forEach { (name, value) ->
                            Text(name.title, style = MaterialTheme.typography.labelMedium)
                            SelectionContainer { Text(value.ifBlank { "(empty)" }) }
                        }
                    }
                }
            },
            confirmButton = { Button(enabled = !running && ready(approved), onClick = {
                if (!ready(approved)) return@Button
                reviewed = null; result = null; evidence = null; status = ""; running = true
                job = scope.launch {
                    try {
                        vm.connectorRegistry.load()
                        val receipt = vm.connectorRegistry.execute(ConnectorStep(git = approved),service) { ready(approved) }
                        val reply = GitActionResult(receipt.http,receipt.excerpt,receipt.truncated)
                        result = approved to reply
                        status = if (reply.accepted) "GitHub returned HTTP " + reply.status else
                            "GitHub returned HTTP " + reply.status + ". For a write, check GitHub before retrying."
                    } catch (e: CancellationException) {
                        status = "Cancelled locally. If this was a write, check GitHub before retrying."
                        throw e
                    } catch (_: Exception) {
                        status = if (approved.operation.write) "Outcome uncertain or history blocked. Check GitHub and Connector execution history before retrying. No automatic retry was made."
                            else "Request could not be completed. Verify account, permissions and connectivity."
                    } finally { running = false; job = null }
                }
            }) { Text(if (approved.operation.write) "Execute approved write once" else "Send read once") } },
            dismissButton = { TextButton(onClick = { reviewed = null }) { Text("Cancel") } })
    }
    if (running) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        TextButton(onClick = { job?.cancel() }) { Text("Cancel GitHub request") }
    }
    if (status.isNotBlank()) Text(status)
    result?.let { (approved, reply) ->
        Text(if (reply.truncated) "Response excerpt (truncated)" else "GitHub response", style = MaterialTheme.typography.titleSmall)
        val links = remember(approved, reply) {
            if (reply.accepted && !reply.truncated) gitRunLinks(approved.operation, reply.excerpt) else emptyList()
        }
        links.forEach { link ->
            Text(link.label, style = MaterialTheme.typography.bodyMedium)
            TextButton(enabled = !running && account == approved.account && repo.trim() == approved.repo,
                onClick = {
                    operation = link.next
                    fields = mapOf(GitField.ID to link.id)
                    reset()
                    status = "Review the next read before sending it."
                }) { Text(if (link.next == GitOperation.JOBS) "Prepare job list" else "Prepare log request") }
        }
        SelectionContainer { Text(reply.excerpt, style = MaterialTheme.typography.bodySmall) }
        if (reply.accepted && !approved.operation.write) TextButton(enabled = !vm.busy && !vm.temporary && vm.attachment == null,
            onClick = { evidence = if (approved.operation == GitOperation.LOG) gitFailureExcerpt(reply.excerpt) else reply.excerpt.take(6000) }) { Text("Prepare AI diagnosis") }
        TextButton(onClick = { reset() }) { Text("Clear response") }
        evidence?.let { excerpt ->
            ActionSheet(onDismissRequest = { evidence = null }, scrollBody = true,
                title = { Text("Review evidence for AI diagnosis") }, text = {
                    Column {
                        Text("Remove secrets and unrelated data. This only adds text to your current draft. You select the model and approve any later online send.")
                        OutlinedTextField(excerpt, { evidence = it.take(6000) }, Modifier.fillMaxWidth(),
                            label = { Text("Evidence excerpt") }, minLines = 4, maxLines = 8)
                    }
                }, confirmButton = { Button(enabled = gitDiagnosisDraft(vm.draft, approved, excerpt) != null && !vm.busy &&
                    !vm.temporary && vm.attachment == null, onClick = {
                    gitDiagnosisDraft(vm.draft, approved, excerpt)?.let {
                        vm.draft = it; vm.notice = "Review the diagnosis draft in Chat. Nothing was sent."; evidence = null
                    }
                }) { Text("Add to draft only") } }, dismissButton = { TextButton(onClick = { evidence = null }) { Text("Cancel") } })
        }
    }
}
