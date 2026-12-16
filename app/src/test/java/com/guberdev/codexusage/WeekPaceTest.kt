package com.guberdev.codexusage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeekPaceTest {
    private val day = 24 * 60 * 60L
    private val now = 1_000_000L

    private fun week(remaining: Int, daysLeft: Long) =
        UsageWindow(remaining, now + daysLeft * day, WidgetDisplay.WEEK)

    @Test
    fun reportsWhatWillBeLeftWhenTheWeekLasts() {
        // 20% used in 2 days is 50% more in the 5 days ahead.
        val pace = WeekPace.of(week(80, 5), now)!!
        assertEquals(71, pace.timeLeftPercent)
        assertEquals(30, pace.sparePercent)
        assertNull(pace.shortSeconds)
    }

    @Test
    fun reportsHowMuchTooEarlyItRunsOut() {
        // 40% used in 2 days: the other 60% lasts 3 of the 5 days.
        assertEquals(2 * day, WeekPace.of(week(60, 5), now)!!.shortSeconds)
        assertEquals(5 * day, WeekPace.of(week(0, 5), now)!!.shortSeconds)
    }

    @Test
    fun saysNothingWithoutADayOfHistory() {
        assertNull(WeekPace.of(week(90, 7), now))
        assertNull(WeekPace.of(week(90, 0), now))
        assertNull(WeekPace.of(UsageWindow(90, null, WidgetDisplay.WEEK), now))
        assertNull(WeekPace.of(null, now))
    }
}
