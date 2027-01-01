package dev.auvia

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val QUEUE = "auvia.local.skill.v1"

// WorkManager stores only opaque IDs and bindings. Include the complete recipe so a removed
// and re-created skill cannot silently reuse an old name and revision with different behavior.
internal fun skillBinding(nonce: String, id: String, skill: SkillRecipe, value: String): String {
    return draftBinding(listOf(nonce, id, skill.name, skill.revision.toString(), skill.steps.joinToString { it.name }, value))
}

internal fun draftBinding(fields: List<String>): String {
    val digest = MessageDigest.getInstance("SHA-256")
    for (field in fields) {
        digest.update(field.length.toString().toByteArray())
        digest.update(':'.code.toByte())
        digest.update(field.toByteArray())
    }
    return skillHex(digest.digest())
}

private fun skillHex(bytes: ByteArray): String = buildString {
    val alphabet = "0123456789abcdef"
    for (b in bytes) {
        append(alphabet[(b.toInt() and 255) ushr 4])
        append(alphabet[b.toInt() and 15])
    }
}

internal data class SkillTicket(val nonce: String, val chatId: String, val binding: String) {
    fun evaluate(state: Workspace): DraftPreview? {
        val draft = state.chats.singleOrNull { it.id == chatId }?.draft ?: return null
        if (draft.isBlank()) return null
        val skill = state.recipes.singleOrNull { skillBinding(nonce, chatId, it, draft) == binding }
            ?: return null
        return DraftPreview(chatId, skill, draft)
    }

    fun receipt(change: DraftPreview): String =
        skillBinding(nonce + "-output", chatId, change.recipe, change.after)

    fun verify(state: Workspace, active: String, proof: String): DraftPreview? {
        if (chatId != active) return null
        val result = evaluate(state) ?: return null
        return result.takeIf { receipt(it) == proof }
    }
}

class DraftSkillWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val ticket = SkillTicket(
            inputData.getString("nonce") ?: return Result.failure(),
            inputData.getString("chat") ?: return Result.failure(),
            inputData.getString("binding") ?: return Result.failure()
        )
        return try {
            val state = WorkspaceStore(applicationContext).load()
            val change = ticket.evaluate(state) ?: return Result.failure()
            coroutineContext.ensureActive()
            Result.success(workDataOf(
                "nonce" to ticket.nonce, "chat" to ticket.chatId, "binding" to ticket.binding,
                "proof" to ticket.receipt(change)
            ))
        } catch (e: CancellationException) {
            throw e
        } catch (_: java.io.IOException) {
            if (runAttemptCount < 2) Result.retry() else Result.failure()
        } catch (_: Exception) {
            Result.failure()
        }
    }
}

private fun WorkInfo.review(state: Workspace, chatId: String): DraftPreview? {
    val receipt = outputData
    val ticket = SkillTicket(receipt.getString("nonce") ?: return null,
        receipt.getString("chat") ?: return null, receipt.getString("binding") ?: return null)
    val proof = receipt.getString("proof") ?: return null
    return runCatching { ticket.verify(state, chatId, proof) }.getOrNull()
}

@Composable
fun BackgroundSkills(vm: AuviaModel) {
    val context = LocalContext.current.applicationContext
    val manager = remember(context) { WorkManager.getInstance(context) }
    val stream = remember(manager) { manager.getWorkInfosForUniqueWorkFlow(QUEUE) }
    val jobs by stream.collectAsStateWithLifecycle(initialValue = emptyList<WorkInfo>())
    val scope = rememberCoroutineScope()
    val running = jobs.firstOrNull { !it.state.isFinished }
    var submitting by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf("") }
    var reviewing by remember { mutableStateOf<UUID?>(null) }
    Text("Background skill check", style = MaterialTheme.typography.titleMedium)
    Text("Check a saved skill against this draft on device. The job never changes your draft. Android may delay it, especially after a force-stop.")
    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) queueReminder(manager, vm) { report = it }
        else report = "Notifications are off. The draft was not changed."
    }
    OutlinedButton(enabled = !vm.busy && !vm.importing && !vm.temporary && vm.draft.isNotBlank(), onClick = {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else queueReminder(manager, vm) { report = it }
    }) { Text("Remind me in 15 minutes") }
    if (running != null) {
        Text(when (running.state) {
            WorkInfo.State.RUNNING -> "Checking the saved draft"
            WorkInfo.State.BLOCKED -> "Waiting for prerequisites"
            else -> if (running.runAttemptCount > 0) "Retry scheduled" else "Queued"
        })
        OutlinedButton(onClick = { manager.cancelWorkById(running.id) }) { Text("Cancel check") }
    } else if (vm.temporary || vm.draft.isBlank() || vm.state.recipes.isEmpty()) {
        Text("Use a regular chat with a draft and save a tested skill in Auvia Labs first.")
    } else {
        var menu by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(enabled = !submitting && !vm.busy && !vm.importing,
                onClick = { menu = true }) { Text("Queue a skill check") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false },
                modifier = Modifier.heightIn(max = 260.dp)) {
                vm.state.recipes.forEach { skill ->
                    DropdownMenuItem(text = { Text(skill.name + " · v" + skill.revision) }, onClick = {
                        menu = false
                        if (!vm.temporary && !vm.busy && !vm.importing && vm.draft.isNotBlank()) {
                            vm.flush()
                            val nonce = UUID.randomUUID().toString()
                            val id = vm.chat.id
                            val binding = skillBinding(nonce, id, skill, vm.draft)
                            val job = OneTimeWorkRequestBuilder<DraftSkillWorker>()
                                .setInitialDelay(5, TimeUnit.SECONDS)
                                .setInputData(workDataOf("nonce" to nonce, "chat" to id, "binding" to binding))
                                .build()
                            submitting = true
                            report = ""
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) {
                                        manager.enqueueUniqueWork(QUEUE, ExistingWorkPolicy.KEEP, job).result.get()
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    report = "Queue could not be confirmed. Check status before retrying."
                                } finally {
                                    submitting = false
                                }
                            }
                        }
                    })
                }
            }
        }
    }
    if (report.isNotEmpty()) Text(report)
    if (vm.temporary || running != null) return
    val completed = jobs.firstOrNull { it.state.isFinished } ?: return
    val current = remember(completed, vm.state, vm.chat.id) {
        completed.review(vm.state, vm.chat.id)
    }
    when (completed.state) {
        WorkInfo.State.CANCELLED -> Text("Check cancelled. No change was applied.")
        WorkInfo.State.FAILED -> Text("Couldn’t verify the saved draft and skill. Check storage, text length and skill version before retrying.")
        WorkInfo.State.SUCCEEDED -> when {
            current == null -> Text("Check finished. Review requires the original chat, unchanged draft and same skill.")
            current.before == current.after -> Text("Check finished. The draft already matches the requested format.")
            else -> {
                Text("Verified locally · " + current.recipe.name + " v" + current.recipe.revision)
                TextButton(onClick = { reviewing = completed.id }) { Text("Review proposed draft") }
            }
        }
        else -> Unit
    }
    if (reviewing == completed.id && current != null) {
        ActionSheet(
            onDismissRequest = { reviewing = null },
            title = { Text("Replace this draft?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Current")
                    SelectionContainer { Text(current.before) }
                    HorizontalDivider(Modifier.padding(vertical = 10.dp))
                    Text("Proposed")
                    SelectionContainer { Text(current.after) }
                }
            },
            confirmButton = {
                TextButton(enabled = !vm.busy && !vm.importing, onClick = {
                    if (!vm.temporary && !vm.busy && !vm.importing &&
                        completed.review(vm.state, vm.chat.id) == current && vm.draft == current.before) {
                        vm.draft = current.after
                        vm.flush()
                        vm.notice = "Draft updated. Nothing was sent."
                    }
                    reviewing = null
                }) { Text("Apply draft") }
            },
            dismissButton = { TextButton(onClick = { reviewing = null }) { Text("Keep current") } }
        )
    }
}

private const val REMIND = "auvia.remind.draft.v1"

private fun queueReminder(manager: WorkManager, vm: AuviaModel, report: (String) -> Unit) {
    if (vm.temporary || vm.draft.isBlank()) {
        report("The draft was not changed.")
        return
    }
    val job = OneTimeWorkRequestBuilder<SkillReminderWorker>()
        .setInitialDelay(15, TimeUnit.MINUTES)
        .setInputData(workDataOf("text" to "Your draft was not changed. Open Auvia when you want to review it."))
        .build()
    manager.enqueueUniqueWork(REMIND, ExistingWorkPolicy.REPLACE, job)
    report("Reminder queued for about 15 minutes. Android may delay it. The draft was not changed.")
}

class SkillReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        if (Build.VERSION.SDK_INT >= 33 &&
            applicationContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            return Result.failure()
        }
        val text = inputData.getString("text") ?: return Result.failure()
        val channel = "auvia.reminders"
        val notifications = applicationContext.getSystemService(NotificationManager::class.java) ?: return Result.failure()
        notifications.createNotificationChannel(
            NotificationChannel(channel, "Auvia reminders", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val notice = Notification.Builder(applicationContext, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Auvia reminder")
            .setContentText(text.take(140))
            .setAutoCancel(true)
            .build()
        return runCatching {
            notifications.notify(715, notice)
            Result.success()
        }.getOrDefault(Result.failure())
    }
}
