package com.guberdev.codexusage

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

internal object WidgetDisplay {
    const val FIVE_HOURS = 5 * 60 * 60L
    const val WEEK = 7 * 24 * 60 * 60L

    fun window(snapshot: UsageSnapshot?, duration: Long): UsageWindow? =
        listOfNotNull(snapshot?.primary, snapshot?.secondary)
            .firstOrNull { it.windowSeconds == duration }

    fun remainingPercent(window: UsageWindow?): Int? =
        window?.remainingPercent?.coerceIn(0, 100)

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
            AllUsageWidgetProvider.updateAll(context)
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
                    setContentDescription(R.id.widget_refresh_container, context.getString(R.string.widget_refresh))
                    setViewVisibility(R.id.widget_refresh, View.VISIBLE)
                    setViewVisibility(R.id.widget_refresh_progress, View.GONE)
                    setViewVisibility(R.id.widget_status, if (status == null) View.GONE else View.VISIBLE)
                    if (status != null) setTextViewText(R.id.widget_status, context.getString(status))
                    val now = System.currentTimeMillis() / 1_000
                    showGauge(context, fiveHours, week, now)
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
    }
}

/** One gauge: the ring is what is used of the 5-hour limit, the water is what is left of the week. */
internal fun RemoteViews.showGauge(
    context: Context,
    fiveHour: UsageWindow?,
    week: UsageWindow?,
    now: Long,
) {
    val fiveUsed = WidgetDisplay.remainingPercent(fiveHour)?.let { 100 - it }
    val weekLeft = WidgetDisplay.remainingPercent(week)
    val fiveLabel = context.getString(R.string.widget_five_hours)
    val weekLabel = context.getString(R.string.widget_week)
    val korean = context.resources.configuration.locales[0].language == "ko"
    fun resetLine(label: String, window: UsageWindow?): String =
        "$label: ${WidgetDisplay.resetRemaining(window?.resetAtEpochSeconds, now, korean)}"

    val settings = WidgetSettings(context)
    val pace = WeekPace.of(week, now)
    val short = pace?.shortSeconds != null
    setImageViewBitmap(
        R.id.widget_five_ring,
        gauge(
            context,
            fiveUsed ?: 0,
            weekLeft ?: 0,
            paceMark = pace?.timeLeftPercent?.takeIf { settings.paceLine },
            short = short && settings.paceLine,
        ),
    )
    // The row stays even without a pace, so that all gauges keep the same size.
    setViewVisibility(R.id.widget_pace, if (settings.paceText) View.VISIBLE else View.GONE)
    val shortSeconds = pace?.shortSeconds
    setTextViewText(
        R.id.widget_pace,
        when {
            week == null -> "—"
            weekLeft == 100 -> context.getString(R.string.pace_unused)
            pace == null -> context.getString(R.string.pace_measuring)
            shortSeconds == null -> context.getString(R.string.pace_spare, pace.sparePercent)
            else -> context.getString(R.string.pace_short, WidgetDisplay.resetRemaining(now + shortSeconds, now, korean))
        },
    )
    setTextColor(
        R.id.widget_pace,
        context.getColor(if (short) R.color.widget_warning else R.color.widget_secondary),
    )
    setTextViewText(R.id.widget_five_percent, fiveUsed?.let { "$it%" } ?: "—")
    setTextViewText(R.id.widget_week_percent, "$weekLabel ${weekLeft?.let { "$it%" } ?: "—"}")
    setTextViewText(R.id.widget_five_reset, resetLine(fiveLabel, fiveHour))
    setTextViewText(R.id.widget_week_reset, resetLine(weekLabel, week))
}

private fun gauge(context: Context, ringUsed: Int, waterLeft: Int, paceMark: Int?, short: Boolean): Bitmap {
    val size = 192
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val accent = context.getColor(R.color.widget_accent)
    val water = if (short) context.getColor(R.color.widget_warning) else accent
    if (waterLeft > 0) drawWater(canvas, size, waterLeft, water)
    if (paceMark != null) drawPaceLine(canvas, size, paceMark, context.getColor(R.color.widget_primary))

    val bounds = RectF(10f, 10f, size - 10f, size - 10f)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 12f
        strokeCap = Paint.Cap.ROUND
        color = context.getColor(R.color.widget_border)
    }
    canvas.drawOval(bounds, paint)
    if (ringUsed > 0) {
        paint.color = accent
        canvas.drawArc(bounds, -90f, ringUsed * 3.6f, false, paint)
    }
    return bitmap
}

private const val WATER_INSET = 22f

/** A dashed line at the height the water would have at an even pace. */
private fun drawPaceLine(canvas: Canvas, size: Int, percent: Int, color: Int) {
    val radius = size / 2f - WATER_INSET
    val y = WATER_INSET + radius * 2 * (1f - percent / 100f)
    val fromCenter = y - size / 2f
    val half = sqrt((radius * radius - fromCenter * fromCenter).coerceAtLeast(0f))
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        this.color = color
        alpha = 150
        pathEffect = DashPathEffect(floatArrayOf(9f, 6f), 0f)
    }
    canvas.drawLine(size / 2f - half, y, size / 2f + half, y, paint)
}

private fun drawWater(canvas: Canvas, size: Int, left: Int, color: Int) {
    val inset = WATER_INSET
    val diameter = size - inset * 2
    val level = inset + diameter * (1f - left / 100f)
    // A full circle has a flat surface, so that no gap shows at the top.
    val wave = if (left >= 100) 0f else 5f
    val surface = Path().apply {
        moveTo(inset, level)
        var x = inset
        while (x <= size - inset) {
            lineTo(x, level + wave * sin((x - inset) / diameter * 4f * PI.toFloat()))
            x += 4f
        }
        lineTo(size - inset, size - inset)
        lineTo(inset, size - inset)
        close()
    }
    val circle = Path().apply { addCircle(size / 2f, size / 2f, diameter / 2f, Path.Direction.CW) }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        // Translucent so the percentages stay readable over the water.
        alpha = 80
    }
    canvas.save()
    canvas.clipPath(circle)
    canvas.drawPath(surface, paint)
    canvas.restore()
}
