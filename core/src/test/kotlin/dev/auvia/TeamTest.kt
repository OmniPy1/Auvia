package dev.auvia

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class TeamTest {
    private val a = Specialist("Analyst", "Look for missing data.")
    private val b = Specialist("Planner", "Estimate delivery time.")
    private val plan = TeamPlan("Evaluate the plan", listOf(a,b), true, 3)

    // The fixtures here complete synchronously and need no Android or coroutine runtime.
    private fun run(
        input: TeamPlan,
        progress: (String) -> Unit = {},
        generate: suspend (String) -> String
    ): List<Finding> {
        var outcome: Result<List<Finding>>? = null
        val invoke: suspend () -> List<Finding> = { runTeam(input, generate, progress) }
        invoke.startCoroutine(object : Continuation<List<Finding>> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(result: Result<List<Finding>>) { outcome = result }
        })
        return checkNotNull(outcome).getOrThrow()
    }

    @Test fun isolatedRolesAndAttributedReview() {
        val prompts = mutableListOf<String>()
        val events = mutableListOf<String>()
        val findings = run(plan, { events.add(it) }) { prompts.add(it); "evidence-" + prompts.size }
        assertEquals(listOf(a.name, b.name, "Synthesis"), findings.map { it.name })
        assertEquals(3, events.size)
        assertTrue(prompts.all { it.contains(plan.goal) })
        assertFalse(prompts[0].contains(b.instructions))
        assertFalse(prompts[1].contains(a.instructions))
        assertFalse(prompts[1].contains("evidence-1"))
        assertTrue(prompts[2].contains("evidence-1") && prompts[2].contains("evidence-2"))
        assertTrue(prompts[2].contains("disagreements"))
    }

    @Test fun invalidRequestsNeverDispatch() {
        var calls = 0
        val invalid = listOf(plan.copy(limit=2), plan.copy(limit=6), plan.copy(goal="  "),
            plan.copy(goal="x".repeat(2001)), plan.copy(members=emptyList()),
            plan.copy(members=List(5) { a }), plan.copy(members=listOf(a,a.copy(name="ANALYST"))),
            plan.copy(members=listOf(a.copy(name="Synthesis"))),
            plan.copy(members=listOf(a.copy(instructions="\u200B"))))
        invalid.forEach { bad ->
            assertTrue(runCatching { run(bad) { calls++; "response" } }.exceptionOrNull() is IllegalArgumentException)
        }
        assertEquals(0, calls)
    }

    @Test fun failuresAndCancellationStopSubsequentCalls() {
        var calls = 0
        val cancelled = runCatching { run(plan) { calls++; throw CancellationException() } }.exceptionOrNull()
        assertTrue(cancelled is CancellationException)
        assertEquals(1, calls)
        for (text in listOf("x".repeat(2001), "", "\u200B")) {
            calls = 0
            assertTrue(runCatching { run(plan) { calls++; text } }.exceptionOrNull() is IllegalStateException)
            assertEquals(1, calls)
        }
    }

    @Test fun maximumReviewFitsRequestAndMembershipIsFrozen() {
        val roles = MutableList(4) { Specialist("x".repeat(39) + it, "y".repeat(1000)) }
        val output = run(TeamPlan("z".repeat(2000), roles, true, 5), { roles.clear() }) {
            assertTrue(it.length <= 12000)
            "q".repeat(2000)
        }
        assertEquals(5, output.size)
    }

    @Test fun optionalReviewCostsNoExtraCallWhenDisabled() {
        assertEquals(2, run(plan.copy(review=false, limit=2)) { "result" }.size)
    }
}
