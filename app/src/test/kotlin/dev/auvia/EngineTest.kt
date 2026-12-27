package dev.auvia

import org.junit.Assert.*
import org.junit.Test

class EngineTest {
    @Test fun acceptsCompleteMessage() {
        assertEquals("Welcome", parseReply("""{"done":true,"message":{"role":"assistant","content":"Welcome"}}"""))
    }
    @Test fun rejectsPartialAndMalformed() {
        listOf("{}", """{"done":false}""",
            """{"done":true,"message":{"role":"user","content":"Hi"}}"""
        ).forEach { assertTrue(runCatching { parseReply(it) }.isFailure) }
    }
}
