package com.guberdev.codexusage

import android.content.Context
import java.net.URL
import org.json.JSONObject

/** Claude limits, collected on the user's computer. The app never signs in to Claude. */
data class ClaudeSnapshot(
    val fiveHour: UsageWindow?,
    val week: UsageWindow?,
    val updatedAtEpochSeconds: Long,
)

object ClaudeUsageParser {
    fun parse(json: String): ClaudeSnapshot {
        val root = JSONObject(json)
        val snapshot = ClaudeSnapshot(
            fiveHour = window(root.optJSONObject("five_hour"), WidgetDisplay.FIVE_HOURS),
            week = window(root.optJSONObject("seven_day"), WidgetDisplay.WEEK),
            updatedAtEpochSeconds = root.getLong("updated_at"),
        )
        if (snapshot.fiveHour == null && snapshot.week == null) {
            throw UsageParseException("The Claude data does not contain a limit window")
        }
        return snapshot
    }

    private fun window(json: JSONObject?, seconds: Long): UsageWindow? = json?.let {
        UsageWindow(
            remainingPercent = (100.0 - it.getDouble("used_percentage")).roundToPercent(),
            resetAtEpochSeconds = it.getLong("resets_at"),
            windowSeconds = seconds,
        )
    }

    private fun Double.roundToPercent(): Int = Math.round(this).toInt().coerceIn(0, 100)

    /** A window whose reset time has passed no longer describes current usage. */
    fun current(window: UsageWindow?, nowEpochSeconds: Long): UsageWindow? =
        window?.takeIf { (it.resetAtEpochSeconds ?: 0L) > nowEpochSeconds }
}

class ClaudeStore(context: Context) {
    private val preferences =
        context.applicationContext.getSharedPreferences("claude_usage", Context.MODE_PRIVATE)

    var url: String?
        get() = preferences.getString(KEY_URL, null)
        set(value) {
            preferences.edit().clear().putString(KEY_URL, value).apply()
        }

    fun load(): ClaudeSnapshot? = preferences.getString(KEY_DATA, null)
        ?.let { runCatching { ClaudeUsageParser.parse(it) }.getOrNull() }

    /** Downloads and stores the latest values. Returns false if that failed. */
    fun refresh(): Boolean {
        val address = url ?: return false
        return runCatching {
            val body = CodexHttp.request(method = "GET", url = address)
            ClaudeUsageParser.parse(body)
            // The address may have changed while the request was running.
            if (url == address) preferences.edit().putString(KEY_DATA, body).apply()
        }.isSuccess
    }

    companion object {
        private const val KEY_URL = "url"
        private const val KEY_DATA = "data"

        fun isValidUrl(value: String): Boolean =
            runCatching { URL(value) }.getOrNull()
                ?.let { it.protocol == "https" && it.host.isNotEmpty() } == true
    }
}

internal fun hasUsageSource(context: Context): Boolean =
    ClaudeStore(context).url != null || SecureTokenStore(context).load() != null
