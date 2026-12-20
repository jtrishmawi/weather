package dev.keyof.weather.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

/**
 * Receives the widget broadcasts: on placement (and framework updates) it
 * kicks off an immediate refresh and keeps the periodic one alive; when the
 * last instance is removed it cancels the periodic work.
 *
 * Resizes need no override: with SizeMode.Exact the base options-change path
 * pushes the new cell size into the running session, which re-provides
 * LocalAppWidgetOptions and re-lays the widget out.
 */
class WeatherWidgetReceiver : GlanceAppWidgetReceiver() {

    override val glanceAppWidget: GlanceAppWidget = WeatherWidget()

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        // Glance must compose first; then refresh the data in the background.
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WeatherWorker.schedulePeriodic(context)
        WorkManager.getInstance(context).enqueueUniqueWork(
            "weather-widget-refresh-now",
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<WeatherWorker>().build(),
        )
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        // Stop the background refresh once no instance is left.
        val remaining =
            AppWidgetManager.getInstance(context)
                .getAppWidgetIds(ComponentName(context, WeatherWidgetReceiver::class.java))
        if (remaining.isEmpty()) WeatherWorker.cancelPeriodic(context)
    }
}