package dev.auvia

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.work.*
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class LocalWorkTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun workerRefusesStaleDraftAndLeavesOriginalUntouched() {
        lateinit var vm: AuviaModel
        ui.activityRule.scenario.onActivity { vm = ViewModelProvider(it)[AuviaModel::class.java] }
        ui.waitUntil(15000) { vm.loaded }
        val original = ui.runOnIdle { vm.state }
        val context = ui.activity.application
        val manager = WorkManager.getInstance(context)
        val skill = SkillRecipe("Clean", 1, listOf(DraftStep.TRIM))
        val chat = Conversation(draft = "  Synthetic words  ")
        val seed = original.copy(chats = listOf(chat), active = chat.id, recipes = listOf(skill))
        fun perform(ticket: SkillTicket): WorkInfo {
            val job = OneTimeWorkRequestBuilder<DraftSkillWorker>().setInputData(
                workDataOf("chat" to ticket.chatId, "nonce" to ticket.nonce, "binding" to ticket.binding)
            ).build()
            manager.enqueue(job).result.get(10, TimeUnit.SECONDS)
            fun current() = requireNotNull(manager.getWorkInfoById(job.id).get(5, TimeUnit.SECONDS))
            ui.waitUntil(30000) { current().state.isFinished }
            return current()
        }
        try {
            ui.runOnIdle { vm.update(seed) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
            val ticket = SkillTicket("test", chat.id, skillBinding("test", chat.id, skill, chat.draft))
            val result = perform(ticket)
            assertEquals(WorkInfo.State.SUCCEEDED, result.state)
            val proof = requireNotNull(result.outputData.getString("proof"))
            assertEquals("Synthetic words", ticket.verify(seed, chat.id, proof)?.after)
            val stale = ticket.copy(binding = skillBinding("test", chat.id, skill, "older draft"))
            assertEquals(WorkInfo.State.FAILED, perform(stale).state)
            assertEquals(seed, runBlocking { WorkspaceStore(context).load() })
        } finally {
            ui.runOnIdle { vm.update(original) }
            ui.waitUntil(15000) { vm.storage.isEmpty() }
        }
    }

    @Test fun separateEncryptedFieldsAndTextTransfer() {
        val app = ui.activity.application
        val a = SealedRecord(app, "instrument_a", "test.auvia.a")
        val b = SealedRecord(app, "instrument_b", "test.auvia.b")
        runBlocking {
            a.write("First test")
            b.write("Second test")
            assertEquals("First test", a.read())
            assertEquals("Second test", b.read())
        }
        val fixture = Transfer(emptyList(), listOf("synthetic text"))
        val password = "instrumentation fixture".toCharArray()
        val encoded = TextBackup.seal(fixture, password)
        assertEquals(fixture, TextBackup.open(encoded.inputStream(), password))
    }
}
