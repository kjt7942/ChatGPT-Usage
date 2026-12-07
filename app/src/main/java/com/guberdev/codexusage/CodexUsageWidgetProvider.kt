package com.guberdev.codexusage

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews

internal object WidgetDisplay {
    const val FIVE_HOURS = 5 * 60 * 60L
    const val WEEK = 7 * 24 * 60 * 60L

    fun window(snapshot: UsageSnapshot?, duration: Long): UsageWindow? =
        listOfNotNull(snapshot?.primary, snapshot?.secondary)
            .firstOrNull { it.windowSeconds == duration }

    fun usedPercent(window: UsageWindow?): Int? =
        window?.let { 100 - it.remainingPercent.coerceIn(0, 100) }

    fun resetRemaining(resetAt: Long?, now: Long, korean: Boolean = false): String {
        if (resetAt == null) return "—"
        val seconds = resetAt - now
        if (seconds <= 0) return if (korean) "갱신 대기" else "Awaiting refresh"
        val minutes = (seconds - 1) / 60 + 1
        val days = minutes / 1_440
        val hours = minutes / 60 % 24
        val minutePart = minutes % 60
        val dayText = if (korean) "${days}일" else "${days}d"
        val hourText = if (korean) "${hours}시간" else "${hours}h"
        val minuteText = if (korean) "${minutePart}분" else "${minutePart}m"
        return when {
            days > 0 -> if (hours > 0) "$dayText $hourText" else dayText
            hours > 0 -> if (minutePart > 0) "$hourText $minuteText" else hourText
            else -> minuteText
        }
    }
}

class CodexUsageWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        render(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != ACTION_REFRESH) return
        val pendingResult = goAsync()
        showRefreshing(context)
        RefreshCoordinator.refresh(context) {
            pendingResult.finish()
        }
    }

    companion object {
        private const val ACTION_REFRESH = "com.guberdev.codexusage.action.REFRESH_WIDGET"

        fun updateAll(context: Context, refreshFailed: Boolean = false) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, CodexUsageWidgetProvider::class.java)
            render(context, manager, manager.getAppWidgetIds(component), refreshFailed)
        }

        private fun showRefreshing(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, CodexUsageWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val views = RemoteViews(context.packageName, R.layout.codex_usage_widget).apply {
                setViewVisibility(R.id.widget_refresh, View.GONE)
                setViewVisibility(R.id.widget_refresh_progress, View.VISIBLE)
            }
            manager.partiallyUpdateAppWidget(ids, views)
        }

        private fun render(
            context: Context,
            manager: AppWidgetManager,
            widgetIds: IntArray,
            refreshFailed: Boolean = false,
        ) {
            if (widgetIds.isEmpty()) return
            val snapshot = UsageStore(context).load()
            val fiveHours = WidgetDisplay.window(snapshot, WidgetDisplay.FIVE_HOURS)
            val week = WidgetDisplay.window(snapshot, WidgetDisplay.WEEK)
            val status = when {
                fiveHours != null || week != null -> null
                SecureTokenStore(context).load() == null -> R.string.widget_login
                refreshFailed || snapshot != null -> R.string.widget_missing
                else -> R.string.widget_wait
            }
            widgetIds.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.codex_usage_widget).apply {
                    setTextViewText(R.id.widget_five_label, context.getString(R.string.widget_five_hours))
                    setTextViewText(R.id.widget_week_label, context.getString(R.string.widget_week))
                    setContentDescription(R.id.widget_refresh_container, context.getString(R.string.widget_refresh))
                    setViewVisibility(R.id.widget_refresh, View.VISIBLE)
                    setViewVisibility(R.id.widget_refresh_progress, View.GONE)
                    setViewVisibility(R.id.widget_status, if (status == null) View.GONE else View.VISIBLE)
                    if (status != null) setTextViewText(R.id.widget_status, context.getString(status))
                    val now = System.currentTimeMillis() / 1_000
                    showGauge(
                        context, fiveHours, now,
                        R.id.widget_five_ring, R.id.widget_five_percent, R.id.widget_five_reset,
                    )
                    showGauge(
                        context, week, now,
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
                    setOnClickPendingIntent(R.id.widget_title, openApp)
                    setOnClickPendingIntent(R.id.widget_five_percent, openApp)
                    setOnClickPendingIntent(R.id.widget_week_percent, openApp)
                    setOnClickPendingIntent(
                        R.id.widget_refresh_container,
                        PendingIntent.getBroadcast(
                            context,
                            widgetId,
                            Intent(context, CodexUsageWidgetProvider::class.java)
                                .setAction(ACTION_REFRESH),
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        ),
                    )
                }
                manager.updateAppWidget(widgetId, views)
            }
        }

        private fun RemoteViews.showGauge(
            context: Context,
            window: UsageWindow?,
            now: Long,
            ringId: Int,
            percentId: Int,
            resetId: Int,
        ) {
            val used = WidgetDisplay.usedPercent(window)
            setImageViewBitmap(ringId, ring(context, used ?: 0))
            setTextViewText(percentId, used?.let { "$it%" } ?: "—")
            val korean = context.resources.configuration.locales[0].language == "ko"
            setTextViewText(resetId, WidgetDisplay.resetRemaining(window?.resetAtEpochSeconds, now, korean))
        }

        private fun ring(context: Context, used: Int): Bitmap {
            val size = 144
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            val bounds = RectF(10f, 10f, size - 10f, size - 10f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 10f
                strokeCap = Paint.Cap.ROUND
                color = context.getColor(R.color.widget_border)
            }
            canvas.drawOval(bounds, paint)
            if (used > 0) {
                paint.color = context.getColor(R.color.widget_accent)
                canvas.drawArc(bounds, -90f, used * 3.6f, false, paint)
            }
            return bitmap
        }
    }
}
