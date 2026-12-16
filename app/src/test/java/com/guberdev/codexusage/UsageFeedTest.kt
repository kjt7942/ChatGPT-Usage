package com.guberdev.codexusage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageFeedTest {
    @Test
    fun parsesTopLevelWindows() {
        val group = UsageFeedParser.parse(
            """{"five_hour":{"used_percentage":23.5,"resets_at":2000},"updated_at":1000}""",
        ).groups.single()
        assertEquals(77, group.fiveHour?.remainingPercent)
        assertEquals(2000L, group.fiveHour?.resetAtEpochSeconds)
        assertNull(group.week)
        assertNull(group.name)
    }

    @Test
    fun parsesNamedGroups() {
        val snapshot = UsageFeedParser.parse(
            """{"groups":[{"name":"Gemini Models","seven_day":{"used_percentage":0,"resets_at":9}}],"updated_at":1}""",
        )
        assertEquals("Gemini Models", snapshot.groups.single().name)
        assertEquals(100, snapshot.groups.single().week?.remainingPercent)
    }

    @Test(expected = UsageParseException::class)
    fun rejectsDataWithoutAnyWindow() {
        UsageFeedParser.parse("""{"updated_at":1000}""")
    }

    @Test
    fun expiredWindowIsNotCurrent() {
        assertNull(UsageFeedParser.current(UsageWindow(50, 1000L), 1000L))
    }

    @Test
    fun addsCacheBustingQuery() {
        assertEquals("https://example.com/a?t=5", FeedStore.uncached("https://example.com/a", 5_000))
        assertEquals("https://example.com/a?x=1&t=5", FeedStore.uncached("https://example.com/a?x=1", 5_000))
    }

    @Test
    fun acceptsOnlyHttpsAddresses() {
        assertTrue(FeedStore.isValidUrl("https://example.com/claude-usage.json"))
        assertFalse(FeedStore.isValidUrl("http://example.com/claude-usage.json"))
        assertFalse(FeedStore.isValidUrl("claude"))
    }
}
