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

}
