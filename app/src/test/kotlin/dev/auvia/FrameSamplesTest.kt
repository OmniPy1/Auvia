package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class FrameSamplesTest {
    @Test fun usesEachFramesOwnDeadlineAndAccountsForMissingData() {
        val samples = FrameSamples()
        samples.add(9, 8, 2)
        samples.add(9, 16, 0)
        samples.add(8, 8, 0)
        samples.add(-1, 10, 0)
        assertEquals(FrameReport(3, 1, 3L, 9L), samples.report())
    }
    @Test fun nearestRankPercentile() {
        val samples = FrameSamples()
        assertEquals(0L, samples.report().p95Nanos)
        for (i in 100L downTo 1L) samples.add(i, 100, 0)
        assertEquals(95L, samples.report().p95Nanos)
    }
}
