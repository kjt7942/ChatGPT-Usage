package com.guberdev.codexusage

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

abstract class FeedWidgetProvider(private val feed: UsageFeed) : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        render(context, feed, javaClass)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_REFRESH) return
        val pendingResult = goAsync()
        RefreshCoordinator.refresh(context) { pendingResult.finish() }
    }

    companion object {
        private const val ACTION_REFRESH = "com.guberdev.codexusage.action.REFRESH_FEED_WIDGET"

        fun providerClass(feed: UsageFeed): Class<out FeedWidgetProvider> = when (feed) {
            UsageFeed.CLAUDE -> ClaudeUsageWidgetProvider::class.java
            UsageFeed.ANTIGRAVITY -> AntigravityUsageWidgetProvider::class.java
        }

        fun updateAll(context: Context) {
            UsageFeed.values().forEach { render(context, it, providerClass(it)) }
        }

        private fun render(context: Context, feed: UsageFeed, provider: Class<*>) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, provider))
            if (ids.isEmpty()) return
            val store = FeedStore(context, feed)
            val snapshot = store.load()
            // The widget has room for one quota group; the app lists all of them.
            val group = snapshot?.groups?.firstOrNull()
            val now = System.currentTimeMillis() / 1_000
            val status = when {
                store.url == null -> R.string.feed_widget_setup
                snapshot == null -> R.string.widget_wait
                else -> null
            }
            ids.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.codex_usage_widget).apply {
                    setTextViewText(R.id.widget_title, context.getString(feed.titleId))
                    setViewVisibility(R.id.widget_logo, View.GONE)
                    setViewVisibility(R.id.widget_status, if (status == null) View.GONE else View.VISIBLE)
                    if (status != null) setTextViewText(R.id.widget_status, context.getString(status))
                    showGauge(
                        context, UsageFeedParser.current(group?.fiveHour, now), now,
                        R.id.widget_five_ring, R.id.widget_five_percent, R.id.widget_five_reset,
                    )
                    showGauge(
                        context, UsageFeedParser.current(group?.week, now), now,
                        R.id.widget_week_ring, R.id.widget_week_percent, R.id.widget_week_reset,
                    )
                    val openApp = PendingIntent.getActivity(
                        context,
                        widgetId,
                        Intent(context, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    setOnClickPendingIntent(R.id.widget_root, openApp)
                    setOnClickPendingIntent(
                        R.id.widget_refresh_container,
                        PendingIntent.getBroadcast(
                            context,
                            widgetId,
                            Intent(context, provider).setAction(ACTION_REFRESH),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                }
                manager.updateAppWidget(widgetId, views)
            }
        }
    }
}

class ClaudeUsageWidgetProvider : FeedWidgetProvider(UsageFeed.CLAUDE)

class AntigravityUsageWidgetProvider : FeedWidgetProvider(UsageFeed.ANTIGRAVITY)
