package dev.keyof.weather.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * Shared broadcast handling for the three weather-widget receivers: on placement
 * (and framework updates) it kicks off an immediate refresh and keeps the
 * periodic one alive; when the last instance of every variant is removed the
 * periodic work stops, unless the weather alerts still need it.
 *
 * Resizes need no override: Glance recomposes the widget at its new size
 * ([ResponsiveWeatherWidget] uses SizeMode.Exact).
 */
abstract class BaseWeatherWidgetReceiver : GlanceAppWidgetReceiver() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        // Glance must compose first; then refresh the data in the background.
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        WeatherWorker.refreshNow(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        // Stop the background refresh once nothing needs it.
        WeatherWorker.syncSchedule(context)
    }
}

/** Kept for widgets already placed; hidden from the widget menu. */
class WeatherSmallReceiver : BaseWeatherWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeatherSmallWidget()
}

/** The one offered in the widget menu. */
class WeatherMediumReceiver : BaseWeatherWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeatherMediumWidget()
}

/** Kept for widgets already placed; hidden from the widget menu. */
class WeatherLargeReceiver : BaseWeatherWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeatherLargeWidget()
}