package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class GitRunReviewTest {
    @Test fun runToJobsAndJobsToLogUseOnlyValidatedIds() {
        val rows = """[{"id":123,"name":"Build","status":"completed","conclusion":"failure"},{"id":"../bad"},{"id":123}]"""
        val run = gitRunLinks(GitOperation.RUNS, """{"workflow_runs":$rows}""").single()
        assertEquals("123", run.id)
        assertEquals(GitOperation.JOBS, run.next)
        assertTrue(run.label.contains("failure"))
        assertEquals(GitOperation.LOG, gitRunLinks(GitOperation.JOBS, """{"jobs":$rows}""").single().next)
        assertTrue(gitRunLinks(GitOperation.FILE, """{"jobs":$rows}""").isEmpty())
        assertTrue(gitRunLinks(GitOperation.JOBS, "{").isEmpty())
    }

    @Test fun evidenceFindsLateFailureAndPreservesFollowingContext() {
        val raw = "setup\n".repeat(1300) + "Test FAILED\nmissing label"
        val evidence = gitFailureExcerpt(raw)
        assertTrue(evidence.contains("missing label"))
        assertFalse(evidence.contains("setup"))
        assertTrue(gitFailureExcerpt("x".repeat(7000)).length <= 6000)
    }
}
