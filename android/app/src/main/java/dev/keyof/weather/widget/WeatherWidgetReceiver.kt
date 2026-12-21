package dev.keyof.weather.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

/**
 * Shared broadcast handling for the three weather-widget receivers: on placement
 * (and framework updates) it kicks off an immediate refresh and keeps the
 * periodic one alive; when the last instance of every variant is removed it
 * cancels the periodic work.
 *
 * Resizes need no override: each variant is a fixed size, and [SizeMode.Exact]
 * keeps the content measured at whatever cell the launcher allocates.
 */
abstract class BaseWeatherWidgetReceiver : GlanceAppWidgetReceiver() {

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
        // Stop the background refresh once no instance is left (any variant).
        if (WeatherWorker.noInstancesLeft(context)) WeatherWorker.cancelPeriodic(context)
    }
}

/** Small fixed widget (compact square). */
class WeatherSmallReceiver : BaseWeatherWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeatherSmallWidget()
}

/** Medium fixed widget (wide rectangle). */
class WeatherMediumReceiver : BaseWeatherWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeatherMediumWidget()
}

/** Large fixed widget (roomy square). */
class WeatherLargeReceiver : BaseWeatherWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeatherLargeWidget()
}