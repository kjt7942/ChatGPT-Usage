package com.guberdev.codexusage

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

/** One widget with Claude, ChatGPT and Gemini (Antigravity) side by side. */
class AllUsageWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        updateAll(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_REFRESH) return
        val pendingResult = goAsync()
        showRefreshing(context)
        RefreshCoordinator.refresh(context) { pendingResult.finish() }
    }

    private class Panel(
        val title: String,
        val logoId: Int,
        val fiveHour: UsageWindow?,
        val week: UsageWindow?,
        val statusId: Int?,
    )

    companion object {
        private const val ACTION_REFRESH = "com.guberdev.codexusage.action.REFRESH_ALL_WIDGET"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, AllUsageWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val now = System.currentTimeMillis() / 1_000
            val panels = listOf(
                feedPanel(context, UsageFeed.CLAUDE, context.getString(R.string.claude_title), R.drawable.ic_claude, now),
                chatGptPanel(context),
                feedPanel(context, UsageFeed.ANTIGRAVITY, context.getString(R.string.gemini_title), R.drawable.ic_gemini, now),
            )
            ids.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.all_usage_widget).apply {
                    setViewVisibility(R.id.widget_refresh, View.VISIBLE)
                    setViewVisibility(R.id.widget_refresh_progress, View.GONE)
                    removeAllViews(R.id.widget_panels)
                    panels.forEach { addView(R.id.widget_panels, panelViews(context, it, now)) }
                    setOnClickPendingIntent(
                        R.id.widget_root,
                        PendingIntent.getActivity(
                            context,
                            widgetId,
                            Intent(context, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                    setOnClickPendingIntent(
                        R.id.widget_refresh_container,
                        PendingIntent.getBroadcast(
                            context,
                            widgetId,
                            Intent(context, AllUsageWidgetProvider::class.java).setAction(ACTION_REFRESH),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                }
                manager.updateAppWidget(widgetId, views)
            }
        }

        private fun chatGptPanel(context: Context): Panel {
            val snapshot = UsageStore(context).load()
            val fiveHour = WidgetDisplay.window(snapshot, WidgetDisplay.FIVE_HOURS)
            val week = WidgetDisplay.window(snapshot, WidgetDisplay.WEEK)
            val status = when {
                fiveHour != null || week != null -> null
                SecureTokenStore(context).load() == null -> R.string.widget_login
                else -> R.string.widget_wait
            }
            return Panel(context.getString(R.string.widget_title), R.drawable.ic_chatgpt_blossom, fiveHour, week, status)
        }

        private fun feedPanel(context: Context, feed: UsageFeed, title: String, logoId: Int, now: Long): Panel {
            val store = FeedStore(context, feed)
            val snapshot = store.load()
            // Antigravity can list several quota groups; prefer the Gemini one.
            val group = snapshot?.groups?.firstOrNull { it.name?.contains("Gemini") == true }
                ?: snapshot?.groups?.firstOrNull()
            val status = when {
                store.url == null -> R.string.feed_widget_setup
                snapshot == null -> R.string.widget_wait
                else -> null
            }
            return Panel(
                title,
                logoId,
                UsageFeedParser.current(group?.fiveHour, now),
                UsageFeedParser.current(group?.week, now),
                status,
            )
        }

        private fun panelViews(context: Context, panel: Panel, now: Long) =
            RemoteViews(context.packageName, R.layout.all_usage_panel).apply {
                setImageViewResource(R.id.panel_logo, panel.logoId)
                setTextViewText(R.id.panel_title, panel.title)
                setViewVisibility(R.id.panel_status, if (panel.statusId == null) View.GONE else View.VISIBLE)
                if (panel.statusId != null) {
                    setTextViewText(R.id.panel_status, context.getString(panel.statusId))
                }
                showGauge(context, panel.fiveHour, panel.week, now)
            }

        private fun showRefreshing(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, AllUsageWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = RemoteViews(context.packageName, R.layout.all_usage_widget).apply {
                setViewVisibility(R.id.widget_refresh, View.GONE)
                setViewVisibility(R.id.widget_refresh_progress, View.VISIBLE)
            }
            manager.partiallyUpdateAppWidget(ids, views)
        }
    }
}
