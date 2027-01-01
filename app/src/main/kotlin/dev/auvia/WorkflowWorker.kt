package dev.auvia

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

internal const val WORKFLOW_QUEUE = "auvia.local.workflow.v1"
internal val workflowLock = Mutex()
internal fun workflowVault(context: Context) = SealedRecord(context, "workflows_v1", "auvia.workflows.v1")

internal suspend fun readWorkflowBook(context: Context) = withContext(Dispatchers.IO) {
    workflowLock.withLock { WorkflowBook.decode(workflowVault(context).read()) }
}

private fun Data.ticket(id: UUID): WorkflowTicket? {
    val target = getString("target") ?: return null
    val binding = getString("binding") ?: return null
    return WorkflowTicket(id.toString(), target, binding)
}

internal fun workflowRequest(chat: Conversation, plan: Workflow, minutes: Long): androidx.work.OneTimeWorkRequest {
    val id = UUID.randomUUID()
    val ticket = WorkflowTicket.create(id.toString(), chat, plan)
    return OneTimeWorkRequestBuilder<WorkflowWorker>()
        .setId(id)
        .setInitialDelay(minutes, TimeUnit.MINUTES)
        .keepResultsForAtLeast(7, TimeUnit.DAYS)
        .setInputData(workDataOf("target" to ticket.target, "binding" to ticket.binding))
        .build()
}

internal fun WorkInfo.workflowReview(state: Workspace, book: WorkflowBook, active: String): WorkflowReview? {
    if (this.state != WorkInfo.State.SUCCEEDED) return null
    val proof = outputData.getString("proof") ?: return null
    return outputData.ticket(id)?.verify(state, book, active, proof)
}

// One bounded, deterministic run. If Android interrupts it, replay from sealed inputs.
// Only WorkManager owns the result, so cancellation cannot leave a separate pending draft.
class WorkflowWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val ticket = inputData.ticket(id) ?: return Result.failure()
        return try {
            val state = WorkspaceStore(applicationContext).load()
            val book = readWorkflowBook(applicationContext)
            val jobContext = coroutineContext
            val result = ticket.evaluate(state, book) { index ->
                jobContext.ensureActive()
                setProgressAsync(workDataOf("stage" to index + 1))
            } ?: return Result.failure(workDataOf("stale" to true))
            jobContext.ensureActive()
            Result.success(workDataOf(
                "target" to ticket.target, "binding" to ticket.binding, "proof" to ticket.receipt(result)
            ))
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        } catch (_: Exception) {
            Result.failure()
        }
    }
}
