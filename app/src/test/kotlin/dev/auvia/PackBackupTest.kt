package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class PackBackupTest {
    private val pass = "Synthetic example phrase".toCharArray()
    private val fact = MemoryFact("22222222-2222-4222-8222-222222222222", "Likes tea")
    private val recipe = SkillRecipe("Trim", 1, listOf(DraftStep.TRIM))

    private fun workspace() = Workspace(
        chats = listOf(Conversation(title = "Project", folder = "Past", draft = "Draft", pinned = true,
            turns = listOf(Turn("First", "Answer", "https://private.example.test")))),
        notes = listOf("Private note"),
        summary = "Personal memory phrase for the sealed pack",
        useSummary = true,
        facts = listOf(fact),
        projectBriefs = mapOf("Past" to "Be brief", "Missing" to "Drop me"),
        recipes = listOf(recipe),
        origin = "https://private.example.test",
        model = "secret-model"
    )

    @Test fun packKeepsUserTextAndDropsSecrets() {
        val source = workspace()
        val sealed = PackBackup.seal(source.toPack(Transfer(source.chats, source.notes)), pass)
        val visible = sealed.toString(Charsets.ISO_8859_1)
        assertFalse(visible.contains("Personal memory phrase"))
        assertFalse(visible.contains("private.example.test"))
        assertFalse(visible.contains("secret-model"))
        assertTrue(runCatching { TextBackup.open(sealed.inputStream(), pass) }.isFailure)
        val opened = PackBackup.open(sealed.inputStream(), pass)
        assertEquals("Personal memory phrase for the sealed pack", opened.summary)
        assertEquals(listOf(fact), opened.facts)
        assertEquals(mapOf("Past" to "Be brief", "Missing" to "Drop me"), opened.briefs)
        assertEquals(listOf(recipe), opened.recipes)
        assertTrue(opened.useSummary)
        assertEquals("Imported copy", opened.transfer.chats.single().turns.single().via)
        assertFalse(opened.transfer.chats.single().pinned)
        assertFalse(opened.look.contains("private.example.test"))
        assertFalse(opened.look.contains("secret-model"))
        val again = PackBackup.seal(opened, pass)
        assertFalse(sealed.contentEquals(again))
        assertTrue(runCatching { PackBackup.open(sealed.inputStream(), "Other example phrase".toCharArray()) }.isFailure)
    }

    @Test fun olderTextCopiesStillOpenAndDoNotInventMemory() {
        val source = workspace()
        val legacy = TextBackup.seal(Transfer(source.chats, source.notes), pass)
        val opened = openCopy(legacy, pass)
        assertFalse(opened.hasExtras())
        assertEquals("Private note", opened.transfer.notes.single())
        assertEquals(listOf("Chats and notes only. Nothing in this file is run."), opened.notices())
    }

    @Test fun importKeepsExistingMemoryAndMatchingProjectInstructions() {
        val incoming = workspace().toPack(Transfer(workspace().chats, emptyList()))
        val current = Workspace(
            chats = listOf(Conversation(folder = "Past", title = "Already")),
            summary = "Already saved",
            facts = listOf(MemoryFact("33333333-3333-4333-8333-333333333333", "Kept")),
            projectBriefs = mapOf("Past" to "Do not replace"),
            recipes = listOf(recipe)
        )
        val merged = PackBackup.open(PackBackup.seal(incoming, pass).inputStream(), pass).addTo(current)
        assertEquals("Already saved", merged.summary)
        assertEquals(2, merged.facts.size)
        assertEquals("Do not replace", merged.projectBriefs["Past"])
        assertFalse(merged.projectBriefs.containsKey("Missing"))
        assertEquals(1, merged.recipes.size)
        assertEquals("Kept", merged.facts.first().text)
    }

    @Test fun settingsRestoreOnlyOntoAnUntouchedDevice() {
        val styled = workspace().copy(appearance = Appearance(typePercent = 120), voice = VoicePrefs(speed = 120))
        val opened = PackBackup.open(PackBackup.seal(styled.toPack(Transfer(styled.chats, styled.notes)), pass).inputStream(), pass)
        val fresh = opened.addTo(Workspace())
        assertEquals(120, fresh.appearance.typePercent)
        assertEquals(120, fresh.voice.speed)
        assertEquals("", fresh.origin)
        val kept = opened.addTo(Workspace(appearance = Appearance(typePercent = 110)))
        assertEquals(110, kept.appearance.typePercent)
        assertEquals(100, kept.voice.speed)
        val briefed = workspace().copy(morningHour = 7, appearance = Appearance(typePercent = 120))
        val restored = PackBackup.open(PackBackup.seal(briefed.toPack(Transfer(emptyList(), emptyList())), pass).inputStream(), pass)
            .addTo(Workspace())
        assertEquals(7, restored.morningHour)
    }

    @Test fun allMemoryAndExpiryMetadataSurviveEncryptedCopy() {
        val source = (1..80).fold(Workspace(useSummary = true)) { state, i ->
            state.withFact("Memory item $i", source = MemorySource.CHAT, now = 1000L, expiresAt = 2000L)
        }
        val sealed = PackBackup.seal(source.toPack(Transfer(emptyList(), emptyList())), pass)
        val opened = PackBackup.open(sealed.inputStream(), pass)
        assertEquals(source.facts, opened.facts)
        assertEquals(source.facts, opened.addTo(Workspace()).facts)
        assertEquals(source.facts, opened.addTo(source).facts)
        val other = Workspace().withFact("Different fact")
        assertTrue(runCatching { opened.addTo(other) }.isFailure)
    }

    @Test fun selectedNoteHistorySurvivesEncryptedCopyWithoutMixingDuplicateNotes() {
        val original = Workspace(notes = listOf("Same", "Same"),
            noteRevisions = listOf(NoteRevisions(listOf("First old")), NoteRevisions(listOf("Second old"), listOf("Second redo"))))
        val transfer = Transfer(emptyList(), original.notes, original.noteHistoryRows()).selected(setOf(1))
        assertTrue(transfer.includesHistory)
        val pack = original.toPack(transfer)
        assertTrue(pack.hasExtras())
        assertTrue(runCatching { TextBackup.seal(transfer, pass) }.isFailure)
        val opened = PackBackup.open(PackBackup.seal(pack, pass).inputStream(), pass)
        assertEquals(transfer.noteHistories, opened.transfer.noteHistories)
        val existing = Workspace(notes = listOf("Existing"), noteRevisions = listOf(NoteRevisions(listOf("Kept"))))
        val imported = opened.addTo(existing)
        assertEquals(listOf("Existing", "Same"), imported.notes)
        assertEquals(listOf(NoteRevisions(listOf("Kept")), transfer.noteHistories.single()), imported.noteHistoryRows())
        assertEquals("Second old", imported.undoNote(1, "Same").notes[1])
        assertEquals("Second redo", imported.undoNote(1, "Same", redo = true).notes[1])
    }

    @Test fun noteHistoryCanBeExcludedAndLegacyFilesHaveNoHistory() {
        val original = Workspace(notes = listOf("New"), noteRevisions = listOf(NoteRevisions(listOf("Old"))))
        val transfer = Transfer(emptyList(), original.notes, original.noteHistoryRows()).copy(noteHistories = emptyList())
        assertFalse(original.toPack(transfer).hasExtras())
        val opened = openCopy(TextBackup.seal(transfer, pass), pass)
        assertFalse(opened.transfer.includesHistory)
        assertEquals(listOf(NoteRevisions()), opened.addTo(Workspace()).noteHistoryRows())
    }

    @Test fun settingsOnlyBackupKeepsSelectedVisualWithoutOverwritingCustomizedDevice() {
        val source = Workspace(appearance = Appearance(typePercent = 120), autoLocalModel = true)
        val pack = source.toPack(Transfer(emptyList(), emptyList()))
        assertTrue(pack.hasExtras())
        val restored = openCopy(PackBackup.seal(pack, pass), pass)
        assertEquals(120, restored.addTo(Workspace()).appearance.typePercent)
        assertTrue(restored.addTo(Workspace()).autoLocalModel)
        val existing = Workspace(morningHour = 8)
        assertEquals(existing.appearance, restored.addTo(existing).appearance)
        assertEquals(8, restored.addTo(existing).morningHour)
    }

    @Test fun selectedTextExcludesUnselectedWorkspaceDataAndKeepsOptionalHistory() {
        val source = workspace().copy(appearance = Appearance(typePercent = 120),
            noteRevisions = listOf(NoteRevisions(listOf("Old note"))))
        val onlyNote = Transfer(source.chats, source.notes, source.noteHistoryRows()).selected(setOf(1))
        val exported = source.toPack(onlyNote, includeWorkspaceExtras = false)
        assertFalse(exported.hasWorkspaceExtras())
        assertTrue(exported.hasExtras())
        val opened = openCopy(PackBackup.seal(exported, pass), pass)
        assertEquals(emptyList<Conversation>(), opened.transfer.chats)
        assertEquals(listOf("Private note"), opened.transfer.notes)
        assertEquals(onlyNote.noteHistories, opened.transfer.noteHistories)
        assertEquals("", opened.summary)
        assertEquals(emptyList<MemoryFact>(), opened.facts)
        assertEquals("", opened.look)
        val imported = source.toPack(onlyNote).selectedCopy(onlyNote, includeWorkspaceExtras = false).addTo(Workspace())
        assertTrue(imported.recipes.isEmpty())
        assertTrue(imported.projectBriefs.isEmpty())
        assertTrue(imported.facts.isEmpty())
        assertFalse(imported.useSummary)
        assertEquals(Appearance(), imported.appearance)
        assertEquals(onlyNote.noteHistories, imported.noteHistoryRows())

        val current = Workspace(projectBriefs = mapOf("Kept" to "Existing instructions"),
            summary = "Existing memory", recipes = listOf(recipe))
        val merged = exported.addTo(current)
        assertEquals(current.projectBriefs, merged.projectBriefs)
        assertEquals(current.summary, merged.summary)
        assertEquals(current.recipes, merged.recipes)
    }

    @Test fun olderCopiesCannotEnableNetworkOrAutomaticVoiceActions() {
        val source = Workspace(localOnly = false,
            voice = VoicePrefs(speed = 120, chatWake = true, voiceAutoSend = true))
        val look = org.json.JSONObject(source.lookJson()).apply {
            put("localOnly", false)
            put("voice", source.voice.encode())
        }.toString()
        val oldPack = WorkspacePack(Transfer(emptyList(), emptyList()), look = look)
        val fresh = oldPack.addTo(Workspace())
        assertTrue(fresh.localOnly)
        assertFalse(fresh.voice.chatWake)
        assertFalse(fresh.voice.voiceAutoSend)
        assertEquals(120, fresh.voice.speed)
        assertEquals(Workspace(origin = "https://private.example.test"),
            oldPack.addTo(Workspace(origin = "https://private.example.test")))
        val safeLook = org.json.JSONObject(source.lookJson())
        assertFalse(safeLook.has("localOnly"))
        assertFalse(VoicePrefs.decode(safeLook.getJSONObject("voice")).voiceAutoSend)
        assertFalse(VoicePrefs.decode(safeLook.getJSONObject("voice")).chatWake)
    }

    @Test fun transferRejectsUnalignedAndOversizedNoteHistory() {
        assertTrue(runCatching { Transfer(emptyList(), listOf("one"), listOf(NoteRevisions(), NoteRevisions())) }.isFailure)
        val row = NoteRevisions(listOf("x".repeat(NOTE_REVISION_CHARS)))
        assertTrue(runCatching { Transfer(emptyList(), listOf("one", "two"), listOf(row, row)) }.isFailure)
    }

    @Test fun projectOnlyRecoveryRetainsInstructionsAndVerifiesWithoutImporting() {
        val source = requireNotNull(Workspace(chats = listOf(Conversation(folder = "Research")),
            projectBriefs = mapOf("Research" to "Private instructions"))
            .newProjectWork("Research", "Saved work", "Private text", 1L)).copy(chats = emptyList())
        val pack = source.toPack(Transfer(emptyList(), emptyList()))
        val opened = openCopy(PackBackup.seal(pack, pass), pass)
        val restored = opened.addTo(Workspace())
        assertEquals(setOf("Research"), restored.knowledgeProjectNames())
        assertEquals("Private instructions", restored.projectBriefs["Research"])
        assertEquals(source.projectKnowledge, restored.projectKnowledge)
        val summary = verifiedBackupSummary(opened)
        assertTrue(summary.contains("0 chats · 0 notes · 1 project items"))
        assertFalse(summary.contains("Private"))
        assertTrue(summary.contains("Nothing was imported"))
    }

}

