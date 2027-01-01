package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    private val pass = "Synthetic example phrase".toCharArray()
    private val original = Conversation(
        title = "Project", folder = "Past", pinned = true, draft = "Draft ☀",
        turns = listOf(Turn("First", "Answer", "private provider address", 9, 3))
    )
    private val archive = Transfer(listOf(original), listOf("Private note", "Another"))

    @Test fun selectedCopiesOmitAuthorityAndPreserveWorkspace() {
        val bytes = TextBackup.seal(archive.selected(setOf(0, 2)), pass)
        val decoded = TextBackup.open(bytes.inputStream(), pass)
        assertEquals(listOf("Another"), decoded.notes)
        val workspace = Workspace(chats = listOf(original), active = original.id,
            notes = listOf("Existing"), model = "existing", origin = "https://example.org")
        val merged = decoded.selected(setOf(0)).addTo(workspace)
        val copy = merged.chats.last()
        assertNotEquals(original.id, copy.id)
        assertFalse(copy.pinned)
        assertEquals(original.draft, copy.draft)
        assertEquals(original.folder, copy.folder)
        assertEquals(listOf(Turn("First", "Answer", "Imported copy")), copy.turns)
        assertEquals(workspace, merged.copy(chats = merged.chats.dropLast(1)))
    }

    @Test fun encryptionIsFreshAndRequiresAuthenticInput() {
        val a = TextBackup.seal(archive, pass)
        val b = TextBackup.seal(archive, pass)
        assertFalse(a.contentEquals(b))
        assertTrue(runCatching { TextBackup.open(a.inputStream(), "Other example phrase".toCharArray()) }.isFailure)
        a[a.lastIndex] = (a.last().toInt() xor 1).toByte()
        assertTrue(runCatching { TextBackup.open(a.inputStream(), pass) }.isFailure)
    }

    @Test fun boundsAndExplicitSelection() {
        assertTrue(runCatching { archive.selected(emptySet()) }.isFailure)
        assertTrue(runCatching { archive.selected(setOf(3)) }.isFailure)
        assertTrue(runCatching { archive.addTo(Workspace(notes = List(49) { "Existing" })) }.isFailure)
        assertTrue(runCatching { TextBackup.seal(archive, "short".toCharArray()) }.isFailure)
        assertTrue(runCatching { TextBackup.seal(Transfer(emptyList(), listOf("A".repeat(4001))), pass) }.isFailure)
        assertTrue(runCatching { TextBackup.open("Invalid file".byteInputStream(), pass) }.isFailure)
    }

    @Test fun filePickerReadsOnlyABoundedBackup() {
        val limit = 4 * 1024 * 1024
        assertEquals(40, boundedBackupBytes(ByteArray(40).inputStream()).size)
        assertEquals(limit, boundedBackupBytes(ByteArray(limit).inputStream()).size)
        assertTrue(runCatching { boundedBackupBytes(ByteArray(39).inputStream()) }.isFailure)
        assertTrue(runCatching { boundedBackupBytes(ByteArray(limit + 1).inputStream()) }.isFailure)
    }


    @Test fun readBackRejectsMissingAndChangedBytes() {
        val bytes = TextBackup.seal(archive, pass)
        assertTrue(verifyWrittenCopy(bytes, bytes.inputStream()))
        assertFalse(verifyWrittenCopy(bytes, bytes.copyOf(bytes.size - 1).inputStream()))
        assertFalse(verifyWrittenCopy(bytes, bytes.clone().also { it[0] = (it[0].toInt() xor 1).toByte() }.inputStream()))
    }

    @Test fun duplicatePreviewMatchesRestoredTextAndKeepsChangedDrafts() {
        val existing = archive.addTo(Workspace())
        assertEquals(setOf(0, 1, 2), archive.existingItems(existing))
        val changed = archive.copy(chats = listOf(original.copy(draft = "revised")), notes = listOf("Another", "new"))
        assertEquals(setOf(1), changed.existingItems(existing))
        assertTrue(changed.existingItems(Workspace()).isEmpty())
    }

    @Test fun newTextSelectionKeepsFirstCopyAndDistinctDrafts() {
        val data = Transfer(listOf(original, original.copy(draft = "changed"), original),
            listOf("new", "new", "existing"))
        val current = Workspace(notes = listOf("existing"))
        assertEquals(setOf(2, 4), data.repeatedTextIndices())
        val selected = data.selected((0 until data.size).toSet() - data.existingItems(current) - data.repeatedTextIndices())
        assertEquals(listOf(original.draft, "changed"), selected.chats.map { it.draft })
        assertEquals(listOf("new"), selected.notes)
        assertEquals(6, data.size)
    }

    @Test fun restoreReceiptCountsOnlyAddedItemsWithoutExposingContent() {
        val before = Workspace(notes = listOf("existing"))
        val receipt = restoreReceipt(before, archive.addTo(before))
        assertTrue(receipt.contains("1 chat · 2 notes"))
        assertFalse(receipt.contains("Private note"))
        assertFalse(receipt.contains(original.draft))
    }
}
