package com.guberdev.codexusage

import android.content.Context
import kotlin.math.roundToInt

/** Whether the week lasts until its reset at the average speed used so far. */
data class WeekPace(
    /** Share of the week still ahead. Less than this much left means running short. */
    val timeLeftPercent: Int,
    /** Expected to be left over at the reset, when the week lasts. */
    val sparePercent: Int,
    /** How long before the reset it runs out, or null when the week lasts. */
    val shortSeconds: Long?,
) {
    companion object {
        /** A shorter history swings too much to say anything. */
        private const val MIN_ELAPSED_SECONDS = 24 * 60 * 60L

        fun of(week: UsageWindow?, now: Long): WeekPace? {
            val resetAt = week?.resetAtEpochSeconds ?: return null
            val timeLeft = resetAt - now
            val elapsed = WidgetDisplay.WEEK - timeLeft
            if (timeLeft <= 0 || elapsed < MIN_ELAPSED_SECONDS) return null
            val remaining = week.remainingPercent.coerceIn(0, 100)
            val used = 100 - remaining
            val lasts = remaining * elapsed >= used * timeLeft
            return WeekPace(
                timeLeftPercent = (timeLeft * 100.0 / WidgetDisplay.WEEK).roundToInt(),
                sparePercent = if (lasts) (remaining - used * timeLeft.toDouble() / elapsed).roundToInt() else 0,
                shortSeconds = if (lasts) null else timeLeft - remaining * elapsed / used,
            )
        }
    }
}

/** What the widgets show about the weekly pace, chosen on the app screen. */
class WidgetSettings(context: Context) {
    private val preferences =
        context.applicationContext.getSharedPreferences("widget_settings", Context.MODE_PRIVATE)

    var paceLine: Boolean
        get() = preferences.getBoolean("pace_line", true)
        set(value) = preferences.edit().putBoolean("pace_line", value).apply()

    var paceText: Boolean
        get() = preferences.getBoolean("pace_text", true)
        set(value) = preferences.edit().putBoolean("pace_text", value).apply()
}
