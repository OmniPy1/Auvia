package dev.auvia

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun WorkflowSchedule(
    vm: AuviaModel, book: WorkflowBook, selected: Workflow?, controls: Boolean,
    onApplied: (WorkflowReview) -> Unit
) {
    val context = LocalContext.current.applicationContext
    val manager = remember(context) { WorkManager.getInstance(context) }
    val stream = remember(manager) { manager.getWorkInfosForUniqueWorkFlow(WORKFLOW_QUEUE) }
    val jobs by stream.collectAsStateWithLifecycle(initialValue = null)
    val running = jobs?.firstOrNull { !it.state.isFinished }
    // KEEP removes finished work when the next request is inserted. Fail closed on ambiguous history.
    val job = running ?: jobs?.singleOrNull()
    val scope = rememberCoroutineScope()
    val enabled by rememberUpdatedState(controls)
    val currentBook by rememberUpdatedState(book)
    var pending by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf("") }
    val chat = vm.chat
    val state = vm.state
    var review by remember(job, book, chat, state.recipes) { mutableStateOf<WorkflowReview?>(null) }
    var checking by remember(job, book, chat, state.recipes) { mutableStateOf(true) }
    var open by remember(review) { mutableStateOf(false) }

    fun available() = enabled && vm.loaded && !vm.busy && !vm.importing && !vm.temporary

    fun submit(action: suspend () -> Unit) {
        if (pending) return
        pending = true
        report = ""
        scope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                report = "Couldn’t confirm the operation. Check the workflow status and device storage."
            } finally {
                pending = false
            }
        }
    }

    fun schedule(minutes: Long) {
        val plan = selected ?: return
        if (!available() || vm.chat != chat || chat.draft.isBlank() || !plan.available(vm.state.recipes)) return
        vm.flush()
        val snapshot = vm.state
        submit {
            if (!vm.awaitWorkspaceSaved(snapshot) || readWorkflowBook(context).find(plan.name) != plan ||
                !available() || vm.state != snapshot || vm.chat != chat) {
                report = "Couldn’t confirm the saved workflow and draft. Check them before scheduling again."
                return@submit
            }
            val request = workflowRequest(chat, plan, minutes)
            withContext(Dispatchers.IO) {
                manager.enqueueUniqueWork(WORKFLOW_QUEUE, ExistingWorkPolicy.KEEP, request).result.get()
            }
        }
    }

    LaunchedEffect(job, book, chat, state.recipes) {
        if (job?.state == WorkInfo.State.SUCCEEDED) {
            review = withContext(Dispatchers.Default) {
                try {
                    job.workflowReview(state, book, chat.id)
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }
        checking = false
    }

    AuviaPanel {
        Text("Background workflow", style = MaterialTheme.typography.titleMedium)
        Text("One saved workflow at a time. Android may delay it. Return here to review each step. Nothing is applied or sent automatically.")
        when (job?.state) {
            WorkInfo.State.RUNNING -> {
                val stage = job.progress.getInt("stage", 0)
                Text(if (stage > 0) "Running step $stage" else "Opening saved inputs…")
            }
            WorkInfo.State.BLOCKED -> Text("Waiting for prerequisites")
            WorkInfo.State.ENQUEUED -> Text(if (job.runAttemptCount > 0) "Retry scheduled" else "Workflow queued")
            WorkInfo.State.CANCELLED -> Text("Workflow cancelled. Draft unchanged.")
            WorkInfo.State.FAILED -> Text(if (job.outputData.getBoolean("stale", false))
                "Stale workflow. The saved draft, workflow or skills changed. Review and schedule again."
                else "Workflow failed. Check storage and the 12,000-character limit for each step.")
            WorkInfo.State.SUCCEEDED -> {
                val result = review
                when {
                    checking -> Text("Verifying steps…")
                    result == null -> Text("Review unavailable. Return to the original chat. If the draft, workflow or skills changed, schedule again.")
                    result.before == result.after -> Text("Finished · ${result.plan.name} left the draft unchanged.")
                    else -> TextButton(enabled = controls && !pending, onClick = { open = true }) {
                        Text("Review background result · ${result.plan.name}")
                    }
                }
            }
            null -> if (jobs == null) Text("Checking queue…")
        }
        if (running != null) {
            OutlinedButton(enabled = !pending, onClick = {
                submit { withContext(Dispatchers.IO) { manager.cancelWorkById(running.id).result.get() } }
            }) { Text("Cancel workflow") }
        } else if (jobs != null) {
            if (selected == null || chat.draft.isBlank()) {
                Text("Select a saved workflow with matching skills and a nonblank draft. Save any editor changes first.")
            } else {
                Text("${selected.name} · ${selected.stages.size} steps")
                if (job?.state == WorkInfo.State.SUCCEEDED) Text("Scheduling again replaces the previous result.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = controls && !pending, onClick = { schedule(0) }) { Text("Queue now") }
                    OutlinedButton(enabled = controls && !pending, onClick = { schedule(15) }) { Text("In 15 minutes") }
                }
            }
        }
        if (report.isNotEmpty()) Text(report)
    }

    val result = review ?: return
    if (!open || job == null) return
    var page by remember(result) { mutableIntStateOf(result.results.size) }
    fun applicable() = available() && result.canApply(vm.chat, currentBook.find(result.plan.name), vm.state.recipes)
    ActionSheet(
        onDismissRequest = { if (!pending) open = false },
        title = { Text("Review " + result.plan.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WorkflowPages(result, page) { if (!pending) page = it }
                if (report.isNotEmpty()) Text(report)
            }
        },
        confirmButton = {
            TextButton(enabled = !pending && page == result.results.size && applicable(), onClick = {
                submit {
                    // Recheck the current unique work, sealed inputs and live editor after the user confirms.
                    val verified = withContext(Dispatchers.IO) {
                        val saved = WorkspaceStore(context).load()
                        val plans = readWorkflowBook(context)
                        manager.getWorkInfosForUniqueWork(WORKFLOW_QUEUE).get().singleOrNull()
                            ?.takeIf { it.id == job.id }?.workflowReview(saved, plans, result.chatId)
                    }
                    if (verified != null && verified.plan == result.plan && verified.before == result.before &&
                        verified.results == result.results && applicable()) {
                        vm.draft = result.after
                        vm.flush()
                        onApplied(result)
                        vm.notice = "Workflow applied to the draft. Nothing was sent."
                    } else {
                        report = "This review is stale. Check the saved inputs and schedule again."
                    }
                    open = false
                }
            }) { Text(if (pending) "Checking…" else "Apply final step") }
        },
        dismissButton = {
            TextButton(enabled = !pending, onClick = { open = false }) { Text("Keep draft") }
        }
    )
}
