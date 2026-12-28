package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class LabsTest {
    private val recipe = SkillRecipe("Shopping", 3, listOf(
        DraftStep.TRIM, DraftStep.REMOVE_EMPTY, DraftStep.UNIQUE, DraftStep.SORT, DraftStep.BULLETS
    ))

    @Test fun trimBeforeDeduplicationAndSort() {
        assertEquals("• Apple\n• Pear", recipe.run("Pear\r\n  Apple \n\nPear \n"))
        assertEquals(recipe, SkillRecipe.parse(recipe.encode().toString()))
        assertEquals("é", DraftStep.LOWER.apply("É"))
        assertEquals("HELLO", DraftStep.UPPER.apply("hello"))
        assertEquals("a".repeat(72) + "\na", DraftStep.WRAP.apply("a".repeat(73)))
        assertEquals("# Notes\nhello", DraftStep.HEADING.apply("hello"))
        assertEquals("# Notes\nhello", DraftStep.HEADING.apply("# Notes\nhello"))
        assertEquals("Meet 2026-12-28", DraftStep.DATES.apply("Meet 2026-12-28\nNo date here"))
        assertEquals("No dates found", DraftStep.DATES.apply("No date here"))
    }

    @Test fun rejectUnexpectedAuthorityAndUnknownSteps() {
        val data = recipe.encode().toString()
        listOf(
            data.replace("TRIM", "UPLOAD"),
            recipe.encode().put("url", "https://example.org").toString(),
            data + " other",
            recipe.encode().put("revision", "three").toString(),
            recipe.encode().put("format", "auvia-skill-2").toString(),
            "{}",
            "a".repeat(2049)
        ).forEach { assertTrue(runCatching { SkillRecipe.parse(it) }.isFailure) }
    }

    @Test fun boundInputStepsAndOutput() {
        assertTrue(runCatching { recipe.run(" ") }.isFailure)
        assertTrue(runCatching { recipe.run("z".repeat(12000)) }.isFailure)
        assertTrue(runCatching { recipe.copy(steps = List(7) { DraftStep.UPPER }) }.isFailure)
        assertTrue(runCatching { recipe.copy(steps = emptyList()) }.isFailure)
        assertTrue(runCatching { recipe.copy(name = "bad\nname") }.isFailure)
    }

    @Test fun stalePreviewAndUndoFailClosed() {
        val change = DraftPreview("one", recipe, " Apple")
        assertTrue(change.canApply("one", " Apple", recipe))
        assertFalse(change.canApply("two", " Apple", recipe))
        assertFalse(change.canApply("one", "Pear", recipe))
        assertFalse(change.canApply("one", " Apple", recipe.copy(revision = 4)))
        assertTrue(change.canUndo("one", "• Apple"))
        assertFalse(change.canUndo("two", change.after))
        assertFalse(change.canUndo("one", change.after + " now"))
    }
}
