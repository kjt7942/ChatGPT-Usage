package com.guberdev.codexusage

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

class ClaudeUsageWidgetProvider : AppWidgetProvider() {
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
        RefreshCoordinator.refresh(context) { pendingResult.finish() }
    }

    companion object {
        private const val ACTION_REFRESH = "com.guberdev.codexusage.action.REFRESH_CLAUDE_WIDGET"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, ClaudeUsageWidgetProvider::class.java),
            )
            if (ids.isEmpty()) return
            val store = ClaudeStore(context)
            val snapshot = store.load()
            val now = System.currentTimeMillis() / 1_000
            val status = when {
                store.url == null -> R.string.claude_widget_setup
                snapshot == null -> R.string.widget_wait
                else -> null
            }
            ids.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.codex_usage_widget).apply {
                    setTextViewText(R.id.widget_title, context.getString(R.string.claude_title))
                    setViewVisibility(R.id.widget_logo, View.GONE)
                    setViewVisibility(R.id.widget_status, if (status == null) View.GONE else View.VISIBLE)
                    if (status != null) setTextViewText(R.id.widget_status, context.getString(status))
                    showGauge(
                        context, ClaudeUsageParser.current(snapshot?.fiveHour, now), now,
                        R.id.widget_five_ring, R.id.widget_five_percent, R.id.widget_five_reset,
                    )
                    showGauge(
                        context, ClaudeUsageParser.current(snapshot?.week, now), now,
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
                            Intent(context, ClaudeUsageWidgetProvider::class.java)
                                .setAction(ACTION_REFRESH),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                }
                manager.updateAppWidget(widgetId, views)
            }
        }
    }
}
