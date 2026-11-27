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

        assertEquals(13, WidgetDisplay.usedPercent(WidgetDisplay.window(snapshot, WidgetDisplay.FIVE_HOURS)))
        assertEquals(12, WidgetDisplay.usedPercent(WidgetDisplay.window(snapshot, WidgetDisplay.WEEK)))
        assertNull(WidgetDisplay.window(snapshot.copy(secondary = null), WidgetDisplay.FIVE_HOURS))
        assertNull(WidgetDisplay.usedPercent(null))
    }

    @Test
    fun `widget rounds up the remaining time and marks stale resets`() {
        assertEquals("1분", WidgetDisplay.resetRemaining(102, 100))
        assertEquals("1시간 1분", WidgetDisplay.resetRemaining(3_701, 100))
        assertEquals("3일 2시간", WidgetDisplay.resetRemaining(266_500, 100))
        assertEquals("갱신 대기", WidgetDisplay.resetRemaining(100, 100))
        assertEquals("—", WidgetDisplay.resetRemaining(null, 100))
    }
}
