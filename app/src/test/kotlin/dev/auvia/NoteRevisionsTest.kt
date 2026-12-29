package dev.auvia

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NoteRevisionsTest {
    @Test fun historiesAreIndependentEvenForDuplicateNotesAndNewNotes() {
        val initial = Workspace(notes = listOf("Duplicate", "Duplicate", "Other"))
        val a = initial.editNote(0, "Duplicate", "Revised")
        val b = a.editNote(1, "Duplicate", "Different")
        val c = b.addNote("New")
        assertEquals(listOf("New", "Revised", "Different", "Other"), c.notes)
        assertEquals(listOf("Duplicate"), c.noteHistoryRows()[1].past)
        assertEquals(listOf("Duplicate"), c.noteHistoryRows()[2].past)
        assertTrue(c.noteHistoryRows()[0].past.isEmpty())
        val d = c.deleteNote(1, "Revised")
        assertEquals(listOf("New", "Different", "Other"), d.notes)
        assertEquals(listOf("Duplicate"), d.noteHistoryRows()[1].past)
        val e = d.undoNote(1, "Different")
        assertEquals(listOf("New", "Duplicate", "Other"), e.notes)
        assertEquals(listOf("Different"), e.noteHistoryRows()[1].future)
        assertEquals(e, Workspace.decode(e.encode()))
        assertEquals(d, e.undoNote(1, "Duplicate", redo = true))
    }

    @Test fun branchingClearsRedoAndCapsHistory() {
        val initial = Workspace().addNote("First")
        var note = initial
        repeat(20) { i -> note = note.editNote(0, note.notes[0], "Version $i") }
        assertEquals(NOTE_REVISION_LIMIT, note.noteHistoryRows().single().past.size)
        val undone = note.undoNote(0, "Version 19")
        assertEquals("Version 18", undone.notes.single())
        val branched = undone.editNote(0, "Version 18", "New branch")
        assertTrue(branched.noteHistoryRows().single().future.isEmpty())
        assertEquals("Version 18", branched.noteHistoryRows().single().past.first())
        assertEquals(branched, Workspace.decode(branched.encode()))
        assertEquals(Workspace(notes = listOf("New branch")), branched.clearNoteHistory(0, "New branch"))
        assertTrue(runCatching { branched.editNote(0, "Wrong", "Never saved") }.isFailure)
        assertTrue(runCatching { branched.deleteNote(0, "Wrong") }.isFailure)
    }

    @Test fun legacyCopiesRemainUnassignedAndCanBeRecoveredWithoutOverwriting() {
        val original = Workspace(notes = listOf("Present"), notePast = listOf("Old A", "Old B"))
        val legacy = JSONObject(original.encode()).put("version", 11).apply { remove("noteRevisions") }
        assertEquals(original, Workspace.decode(legacy.toString()))
        val recovered = Workspace.decode(legacy.toString()).recoverLegacyNote(1, "Old B")
        assertEquals(listOf("Old B", "Present"), recovered.notes)
        assertEquals(listOf("Old A"), recovered.notePast)
        assertTrue(recovered.noteHistoryRows().all { it.past.isEmpty() })
        assertEquals(recovered, Workspace.decode(recovered.encode()))
        assertTrue(runCatching { original.recoverLegacyNote(0, "Old B") }.isFailure)
    }

    @Test fun encryptedTransferDoesNotMixPrivateRevisionHistoryWithImportedNotes() {
        val original = Workspace().addNote("Original").editNote(0, "Original", "Current")
        val imported = Transfer(emptyList(), listOf("Current", "Import")).addTo(original)
        assertEquals(listOf("Current", "Current", "Import"), imported.notes)
        assertEquals(listOf("Original"), imported.noteHistoryRows()[0].past)
        assertEquals(NoteRevisions(), imported.noteHistoryRows()[1])
        assertEquals(NoteRevisions(), imported.noteHistoryRows()[2])
        assertEquals(imported, Workspace.decode(imported.encode()))
    }

    @Test fun malformedHistoryAndAggregateLimitsAreEnforced() {
        val original = Workspace().addNote("First")
        val corrupt = JSONObject(original.encode()).put("noteRevisions", JSONArray().put(NoteRevisions().encode()).put(NoteRevisions().encode()))
        assertTrue(runCatching { Workspace.decode(corrupt.toString()) }.isFailure)
        var full = Workspace(notes = List(41) { "x".repeat(4000) })
        repeat(40) { i -> full = full.editNote(i, full.notes[i], "Small $i") }
        assertTrue(runCatching { full.editNote(40, full.notes[40], "Small 40") }.isFailure)
        val cleared = full.clearNoteHistory(0, full.notes[0])
        assertEquals("Small 40", cleared.editNote(40, cleared.notes[40], "Small 40").notes[40])
    }
    @Test fun oldOversizedNotesRemainEditableAndRecoverable() {
        val old = "Long note " + "x".repeat(6000)
        val original = Workspace(notes = listOf(old) + List(50) { "Older $it" })
        val migrated = Workspace.decode(JSONObject(original.encode()).put("version", 11).apply { remove("noteRevisions") }.toString())
        val edited = migrated.editNote(0, old, "Short note")
        assertEquals(old, edited.noteHistoryRows()[0].past.single())
        assertEquals(edited, Workspace.decode(edited.encode()))
        assertEquals(old, edited.undoNote(0, "Short note").notes[0])
        assertEquals(50, edited.deleteNote(1, "Older 0").notes.size)
        assertTrue(runCatching { edited.addNote("Too many") }.isFailure)
    }
}
