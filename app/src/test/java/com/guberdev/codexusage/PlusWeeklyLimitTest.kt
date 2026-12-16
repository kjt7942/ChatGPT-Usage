package com.guberdev.codexusage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlusWeeklyLimitTest {
    @Test
    fun `plus weekly balance reaches displays independently of five hour balance`() {
        val snapshot = UsageParser().parse(
            """{
                "plan_type": "plus",
                "rate_limit": {
                    "primary_window": {"used_percent": 25, "limit_window_seconds": 18000, "reset_at": 1785611900},
                    "secondary_window": {"used_percent": 60, "limit_window_seconds": 604800, "reset_at": 1786216700}
                }
            }""",
        )

        val fiveHours = WidgetDisplay.window(snapshot, WidgetDisplay.FIVE_HOURS)
        val week = WidgetDisplay.window(snapshot, WidgetDisplay.WEEK)
        assertEquals(75, WidgetDisplay.remainingPercent(fiveHours))
        assertEquals(40, WidgetDisplay.remainingPercent(week))
        assertEquals(UsageWindow(40, 1786216700L, 604800L), snapshot.secondary)
        assertEquals("5h 75% · Weekly 40%", MonitorDisplay.title(snapshot))
        assertEquals("Spark unavailable", MonitorDisplay.content(snapshot))
        assertEquals(1785611900L, fiveHours?.resetAtEpochSeconds)
        assertEquals(1786216700L, week?.resetAtEpochSeconds)
    }

    @Test
    fun `missing or null secondary window does not invent a weekly balance`() {
        for (secondary in listOf("", ",\"secondary_window\":null")) {
            val snapshot = UsageParser().parse(
                """{"rate_limit":{"primary_window":{"used_percent":25}$secondary}}""",
            )
            assertNull(snapshot.secondary)
            assertEquals("Spark unavailable", MonitorDisplay.content(snapshot))
            assertNull(WidgetDisplay.window(snapshot, WidgetDisplay.WEEK))
        }
    }

    @Test
    fun `balance titles describe the period using the available window duration`() {
        assertEquals("5-hour balance", UsageText.balanceTitle(18_000))
        assertEquals("Weekly balance", UsageText.balanceTitle(604_800))
        assertEquals("Current balance", UsageText.balanceTitle(null))
    }
}
