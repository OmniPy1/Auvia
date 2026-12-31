package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class ReplyToolsTest {
    private val thread = Conversation(draft = "A newer draft")
    private val workspace = Workspace(chats = listOf(thread), active = thread.id)
    private val entry = InterruptedReply("first", thread.id, "Original", "partial", "Device")

    @Test fun checkpointRestoresOnceWithoutChangingCurrentDraft() {
        val latest = entry.copy(fragment = "longer partial")
        val restored = Workspace.decode(workspace.checkpoint(entry).checkpoint(latest).encode())
        assertEquals(listOf(latest), restored.interrupted)
        assertEquals(thread, restored.chats.single())
        assertEquals(workspace.chats, restored.finishReply(entry.id).chats)
        assertTrue(restored.finishReply(entry.id).interrupted.isEmpty())
    }

    @Test fun deletedChatsAndLegacyWorkspacesHaveNoOrphanedFragments() {
        val saved = workspace.checkpoint(entry)
        val removed = saved.copy(chats = emptyList(), active = "")
        assertFalse(removed.encode().contains(entry.fragment))
        val legacy = org.json.JSONObject(saved.encode()).apply { remove("interrupted") }
        assertTrue(Workspace.decode(legacy.toString()).interrupted.isEmpty())
        assertTrue(workspace.checkpoint(entry.copy(thread = "other")).interrupted.isEmpty())
    }

    @Test fun boundedHistoryAndNoBrokenEmoji() {
        var saved = workspace
        repeat(12) { saved = saved.checkpoint(entry.copy(id = it.toString())) }
        assertEquals(8, saved.interrupted.size)
        assertEquals("11", saved.interrupted.first().id)
        val big = entry.copy(fragment = "a".repeat(31999) + "😀")
        assertEquals(31999, saved.checkpoint(big).interrupted.first().fragment.length)
    }

    @Test fun comparisonQuotesBothResponsesAndNeverTruncates() {
        val first = Turn("why", "one\ntwo", "private origin")
        val second = Turn("how", "three", "private origin")
        val text = requireNotNull(synthesisDraft(first, second))
        assertTrue(text.contains("> one\n> two"))
        assertTrue(text.contains("> three"))
        assertFalse(text.contains("private origin"))
        assertNull(synthesisDraft(first, second.copy(answer = "a".repeat(12000))))
    }

    @Test fun cameraReviewCannotOverwriteAnotherChatOrLaterDraft() {
        val target = ScanTarget(thread.id, thread.draft)
        assertNull(target.combine(thread.copy(draft = "changed"), "scan"))
        assertNull(target.combine(thread.copy(id = "second"), "scan"))
        assertNull(target.combine(thread, "x".repeat(12000)))
        assertEquals(thread.draft + "\n\nscan", target.combine(thread, "scan"))
    }
}
