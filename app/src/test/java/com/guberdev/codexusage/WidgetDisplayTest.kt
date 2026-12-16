package com.guberdev.codexusage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetDisplayTest {
    @Test
    fun `widget shows used percentages by window duration`() {
        val snapshot = UsageSnapshot(
            planType = "plus",
            primary = UsageWindow(88, null, WidgetDisplay.WEEK),
            secondary = UsageWindow(87, null, WidgetDisplay.FIVE_HOURS),
            additionalLimits = emptyList(),
            creditBalance = null,
        )

        assertEquals(87, WidgetDisplay.remainingPercent(WidgetDisplay.window(snapshot, WidgetDisplay.FIVE_HOURS)))
        assertEquals(88, WidgetDisplay.remainingPercent(WidgetDisplay.window(snapshot, WidgetDisplay.WEEK)))
        assertNull(WidgetDisplay.window(snapshot.copy(secondary = null), WidgetDisplay.FIVE_HOURS))
        assertNull(WidgetDisplay.remainingPercent(null))
    }

    @Test
    fun `widget rounds up the remaining time and marks stale resets`() {
        assertEquals("1분", WidgetDisplay.resetRemaining(102, 100, korean = true))
        assertEquals("1시간 1분", WidgetDisplay.resetRemaining(3_701, 100, korean = true))
        assertEquals("3일 2시간", WidgetDisplay.resetRemaining(266_500, 100, korean = true))
        assertEquals("갱신 대기", WidgetDisplay.resetRemaining(100, 100, korean = true))
        assertEquals("1h 1m", WidgetDisplay.resetRemaining(3_701, 100))
        assertEquals("—", WidgetDisplay.resetRemaining(null, 100, korean = true))
    }
}
