package com.guberdev.codexusage

import android.content.Context
import java.net.URL
import org.json.JSONObject

/**
 * Usage collected on the user's computer and published as a small JSON file.
 * The app never signs in to these services.
 */
enum class UsageFeed(val preferencesName: String, val titleId: Int, val logoId: Int) {
    CLAUDE("claude_usage", R.string.claude_title, R.drawable.ic_claude),
    ANTIGRAVITY("antigravity_usage", R.string.antigravity_title, R.drawable.ic_antigravity),
}

data class FeedGroup(
    val name: String?,
    val fiveHour: UsageWindow?,
    val week: UsageWindow?,
)

data class FeedSnapshot(
    val groups: List<FeedGroup>,
    val updatedAtEpochSeconds: Long,
)

object UsageFeedParser {
    fun parse(json: String): FeedSnapshot {
        val root = JSONObject(json)
        // A feed either lists named quota groups or holds the two windows at the top level.
        val array = root.optJSONArray("groups")
        val items = if (array == null) listOf(root)
            else (0 until array.length()).map { array.getJSONObject(it) }
        val groups = items.map {
            FeedGroup(
                name = it.optionalString("name"),
                fiveHour = window(it.optJSONObject("five_hour"), WidgetDisplay.FIVE_HOURS),
                week = window(it.optJSONObject("seven_day"), WidgetDisplay.WEEK),
            )
        }.filter { it.fiveHour != null || it.week != null }
        if (groups.isEmpty()) throw UsageParseException("The usage data does not contain a limit window")
        return FeedSnapshot(groups, root.getLong("updated_at"))
    }

    private fun window(json: JSONObject?, seconds: Long): UsageWindow? = json?.let {
        UsageWindow(
            remainingPercent = Math.round(100.0 - it.getDouble("used_percentage")).toInt().coerceIn(0, 100),
            resetAtEpochSeconds = it.getLong("resets_at"),
            windowSeconds = seconds,
        )
    }

    /** A window whose reset time has passed no longer describes current usage. */
    fun current(window: UsageWindow?, nowEpochSeconds: Long): UsageWindow? =
        window?.takeIf { (it.resetAtEpochSeconds ?: 0L) > nowEpochSeconds }
}

class FeedStore(context: Context, feed: UsageFeed) {
    private val preferences =
        context.applicationContext.getSharedPreferences(feed.preferencesName, Context.MODE_PRIVATE)

    var url: String?
        get() = preferences.getString(KEY_URL, null)
        set(value) {
            preferences.edit().clear().putString(KEY_URL, value).apply()
        }

    fun load(): FeedSnapshot? = preferences.getString(KEY_DATA, null)
        ?.let { runCatching { UsageFeedParser.parse(it) }.getOrNull() }

    /** Downloads and stores the latest values. Returns false if that failed. */
    fun refresh(): Boolean {
        val address = url ?: return false
        return runCatching {
            val body = CodexHttp.request(method = "GET", url = uncached(address, System.currentTimeMillis()))
            UsageFeedParser.parse(body)
            // The address may have changed while the request was running.
            if (url == address) preferences.edit().putString(KEY_DATA, body).apply()
        }.isSuccess
    }

    companion object {
        private const val KEY_URL = "url"
        private const val KEY_DATA = "data"

        /** Gists are cached for five minutes; a changing query gets the current file. */
        fun uncached(address: String, nowMillis: Long): String =
            address + (if ('?' in address) "&" else "?") + "t=" + nowMillis / 1_000

        fun isValidUrl(value: String): Boolean =
            runCatching { URL(value) }.getOrNull()
                ?.let { it.protocol == "https" && it.host.isNotEmpty() } == true
    }
}

internal fun hasUsageSource(context: Context): Boolean =
    UsageFeed.values().any { FeedStore(context, it).url != null } ||
        SecureTokenStore(context).load() != null
