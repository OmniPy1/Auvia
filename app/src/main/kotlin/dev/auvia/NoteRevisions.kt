package dev.auvia

import org.json.JSONArray

internal const val NOTE_LIMIT = 50
internal const val NOTE_CHARS = 4000
internal const val NOTE_REVISION_LIMIT = 8
internal const val NOTE_REVISION_CHARS = 160_000

/** Parallel to the note list; all note mutations go through the functions below. */
data class NoteRevisions(val past: List<String> = emptyList(), val future: List<String> = emptyList()) {
    init {
        require(past.size + future.size <= NOTE_REVISION_LIMIT)
        require((past + future).all { validRevisionText(it) })
    }
    internal fun encode() = JSONArray().put(JSONArray(past)).put(JSONArray(future))
    companion object {
        internal fun decode(row: JSONArray): NoteRevisions {
            require(row.length() == 2)
            fun list(index: Int): List<String> = row.getJSONArray(index).let { a ->
                require(a.length() <= NOTE_REVISION_LIMIT)
                List(a.length()) { a.getString(it) }
            }
            return NoteRevisions(list(0), list(1))
        }
    }
}

// Some earlier AI-note saves exceeded the 4,000 character current-note limit. Preserve
// those original versions too if editing one, subject to the aggregate history cap.
private fun validRevisionText(text: String) = text.length <= NOTE_REVISION_CHARS
internal fun validNoteText(text: String) = text.isNotBlank() && text.length <= NOTE_CHARS

internal fun Workspace.noteHistoryRows(): List<NoteRevisions> {
    require(noteRevisions.isEmpty() || noteRevisions.size == notes.size)
    return noteRevisions.ifEmpty { List(notes.size) { NoteRevisions() } }
}

private fun Workspace.withNotes(next: List<String>, history: List<NoteRevisions>): Workspace {
    // Legacy workspaces could hold more than 50 notes; editing/deleting those notes
    // remains possible without losing text. New notes and imports still obey the limit.
    require(next.size <= maxOf(NOTE_LIMIT, notes.size) && next.size == history.size)
    require(history.sumOf { row -> (row.past + row.future).sumOf { it.length.toLong() } } <= NOTE_REVISION_CHARS) {
        "Note history is full. Clear one note's history before saving."
    }
    return copy(notes = next, noteRevisions = history.takeUnless { rows -> rows.all { it == NoteRevisions() } }.orEmpty())
}

internal fun Workspace.addNote(text: String): Workspace {
    require(notes.size < NOTE_LIMIT && validNoteText(text))
    return withNotes(listOf(text) + notes, listOf(NoteRevisions()) + noteHistoryRows())
}

/** Imported histories remain attached to their selected copies. Existing histories are unchanged. */
internal fun Workspace.appendImportedNotes(incoming: List<String>, histories: List<NoteRevisions> = emptyList()): Workspace {
    require(incoming.isEmpty() || (notes.size + incoming.size <= NOTE_LIMIT && incoming.all { it.length <= NOTE_CHARS }))
    require(histories.isEmpty() || histories.size == incoming.size)
    return withNotes(notes + incoming, noteHistoryRows() + histories.ifEmpty { List(incoming.size) { NoteRevisions() } })
}

internal fun Workspace.editNote(index: Int, expected: String, next: String): Workspace {
    require(notes.getOrNull(index) == expected && validNoteText(next) && next != expected)
    val rows = noteHistoryRows().toMutableList()
    rows[index] = NoteRevisions(past = (listOf(expected) + rows[index].past).take(NOTE_REVISION_LIMIT))
    return withNotes(notes.mapIndexed { i, text -> if (i == index) next else text }, rows)
}

internal fun Workspace.undoNote(index: Int, expected: String, redo: Boolean = false): Workspace {
    require(notes.getOrNull(index) == expected)
    val rows = noteHistoryRows().toMutableList()
    val row = rows[index]
    val next: String
    if (redo) {
        next = row.future.first()
        rows[index] = NoteRevisions(listOf(expected) + row.past, row.future.drop(1))
    } else {
        next = row.past.first()
        rows[index] = NoteRevisions(row.past.drop(1), listOf(expected) + row.future)
    }
    return withNotes(notes.mapIndexed { i, text -> if (i == index) next else text }, rows)
}

internal fun Workspace.clearNoteHistory(index: Int, expected: String): Workspace {
    require(notes.getOrNull(index) == expected)
    val rows = noteHistoryRows().toMutableList()
    rows[index] = NoteRevisions()
    return withNotes(notes, rows)
}

internal fun Workspace.deleteNote(index: Int, expected: String): Workspace {
    require(notes.getOrNull(index) == expected)
    return withNotes(notes.filterIndexed { i, _ -> i != index }, noteHistoryRows().filterIndexed { i, _ -> i != index })
}

/** Old app versions had a global history without a note identifier. Recover as a new note only. */
internal fun Workspace.recoverLegacyNote(index: Int, expected: String): Workspace {
    require(notePast.getOrNull(index) == expected)
    return addNote(expected).copy(notePast = notePast.filterIndexed { i, _ -> i != index })
}
