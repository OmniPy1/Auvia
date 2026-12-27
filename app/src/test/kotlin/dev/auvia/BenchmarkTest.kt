package dev.auvia

import java.util.concurrent.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BenchmarkTest {
    @Test fun exactScoringAndMeasuredDuration() = runBlocking {
        var clock = 0L
        val session = BenchmarkSession { clock }
        val questions = mutableListOf<String>()
        session.run { prompt ->
            questions += prompt
            clock += 15
            when (questions.size) {
                1 -> " 111\n"
                2 -> "ben"
                3 -> "L4."
                else -> "16"
            }
        }
        assertEquals(deviceSuite.map { it.prompt }, questions)
        assertEquals(listOf(true, false, false, true), session.results.map { it.passed })
        assertEquals(60L, session.results.sumOf { it.durationMs })
        assertEquals(" 111\n", session.results.first().reply)
        assertTrue(session.previous.isEmpty())
        assertFalse(session.running)
    }

    @Test fun abortedRunsDoNotReplaceBaselineOrInventRows() = runBlocking {
        val session = BenchmarkSession()
        session.run { "fixture" }
        val first = session.results
        var calls = 0
        val cancelled = runCatching {
            session.run { if (++calls == 2) throw CancellationException() else "111" }
        }
        assertTrue(cancelled.exceptionOrNull() is CancellationException)
        assertEquals(2, calls)
        assertEquals(1, session.results.size)
        assertEquals(first, session.previous)
        assertFalse(session.running)
        assertTrue(runCatching { session.run { "" } }.isFailure)
        assertEquals(first, session.previous)
        assertTrue(session.results.isEmpty())
        session.clear()
        assertTrue(session.previous.isEmpty())
        assertTrue(session.status.isEmpty())
    }
}
