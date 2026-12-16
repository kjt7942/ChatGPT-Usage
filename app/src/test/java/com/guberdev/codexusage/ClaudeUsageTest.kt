package com.guberdev.codexusage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaudeUsageTest {
    @Test
    fun parsesCollectorOutput() {
        val snapshot = ClaudeUsageParser.parse(
            """{"five_hour":{"used_percentage":23.5,"resets_at":2000},"updated_at":1000}""",
        )
        assertEquals(77, snapshot.fiveHour?.remainingPercent)
        assertEquals(2000L, snapshot.fiveHour?.resetAtEpochSeconds)
        assertNull(snapshot.week)
    }

    @Test(expected = UsageParseException::class)
    fun rejectsDataWithoutAnyWindow() {
        ClaudeUsageParser.parse("""{"updated_at":1000}""")
    }

    @Test
    fun expiredWindowIsNotCurrent() {
        assertNull(ClaudeUsageParser.current(UsageWindow(50, 1000L), 1000L))
    }

    @Test
    fun acceptsOnlyHttpsAddresses() {
        assertTrue(ClaudeStore.isValidUrl("https://example.com/claude-usage.json"))
        assertFalse(ClaudeStore.isValidUrl("http://example.com/claude-usage.json"))
        assertFalse(ClaudeStore.isValidUrl("claude"))
    }
}
