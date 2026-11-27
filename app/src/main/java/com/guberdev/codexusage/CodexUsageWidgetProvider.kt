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
import android.widget.RemoteViews

internal object WidgetDisplay {
    const val FIVE_HOURS = 5 * 60 * 60L
    const val WEEK = 7 * 24 * 60 * 60L

    fun window(snapshot: UsageSnapshot?, duration: Long): UsageWindow? =
        listOfNotNull(snapshot?.primary, snapshot?.secondary)
            .firstOrNull { it.windowSeconds == duration }

    fun usedPercent(window: UsageWindow?): Int? =
        window?.let { 100 - it.remainingPercent.coerceIn(0, 100) }

    fun resetRemaining(resetAt: Long?, now: Long): String {
        if (resetAt == null) return "—"
        val seconds = resetAt - now
        if (seconds <= 0) return "갱신 대기"
        val minutes = (seconds - 1) / 60 + 1
        val days = minutes / 1_440
        val hours = minutes / 60 % 24
        return when {
            days > 0 -> if (hours > 0) "${days}일 ${hours}시간" else "${days}일"
            hours > 0 -> if (minutes % 60 > 0) "${hours}시간 ${minutes % 60}분" else "${hours}시간"
            else -> "${minutes}분"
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
        RefreshCoordinator.refresh(context) {
            pendingResult.finish()
        }
    }

    companion object {
        private const val ACTION_REFRESH = "com.guberdev.codexusage.action.REFRESH_WIDGET"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, CodexUsageWidgetProvider::class.java)
            render(context, manager, manager.getAppWidgetIds(component))
        }

        private fun render(
            context: Context,
            manager: AppWidgetManager,
            widgetIds: IntArray,
        ) {
            if (widgetIds.isEmpty()) return
            val snapshot = UsageStore(context).load()
            widgetIds.forEach { widgetId ->
                val views = RemoteViews(context.packageName, R.layout.codex_usage_widget).apply {
                    val now = System.currentTimeMillis() / 1_000
                    showGauge(
                        context, WidgetDisplay.window(snapshot, WidgetDisplay.FIVE_HOURS), now,
                        R.id.widget_five_ring, R.id.widget_five_percent, R.id.widget_five_reset,
                    )
                    showGauge(
                        context, WidgetDisplay.window(snapshot, WidgetDisplay.WEEK), now,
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
                        R.id.widget_refresh,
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
            setTextViewText(resetId, WidgetDisplay.resetRemaining(window?.resetAtEpochSeconds, now))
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
