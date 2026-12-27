package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class LocalProfileTest {
    @Test fun sourceLimitCheckedWhileReading() {
        val data = byteArrayOf(1, 2, 3)
        assertArrayEquals(data, profileBytes(data.inputStream(), 3))
        assertTrue(runCatching { profileBytes(data.inputStream(), 2) }.isFailure)
        assertTrue(runCatching { profileBytes(ByteArray(0).inputStream()) }.isFailure)
    }

    @Test fun dimensionsBoundedBeforeAllocatingImage() {
        assertEquals(1, profileSample(240, 240))
        assertEquals(4, profileSample(4000, 3000))
        assertEquals(8, profileSample(3000, 8000))
        assertTrue(runCatching { profileSample(-1, -1) }.isFailure)
        assertTrue(runCatching { profileSample(8000, 8000) }.isFailure)
        assertTrue(runCatching { profileSample(Int.MAX_VALUE, 1) }.isFailure)
    }
}
