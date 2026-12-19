package dev.keyof.weather.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.updateAll
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Receives the widget broadcasts: on placement (and framework updates) it
 * kicks off an immediate refresh and keeps the periodic one alive; when the
 * last instance is removed it cancels the periodic work.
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

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        // Glance's options-change path only recomposes the previous tree, so
        // the layout would keep the size it was built for. A full update
        // re-runs provideGlance, which re-reads the cell size (and the cached
        // snapshot — no network here) and rebuilds the layout. updateAll is
        // the non-experimental entry point; every instance re-lays out at its
        // own size. (The receiver's own coroutineContext is @Experimental.)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { WeatherWidget().updateAll(context) }
        }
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