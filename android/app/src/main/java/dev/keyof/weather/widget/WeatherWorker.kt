package dev.keyof.weather.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.AppWidgetId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.state.GlanceState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Refreshes the home-screen widget: reads the city shared by the app, fetches
 * the current conditions from Open-Meteo (same public API as the web app, no
 * key needed) and stores the result in each widget instance's Glance state.
 *
 * Scheduled every [PERIOD_MINUTES] while at least one widget instance exists
 * (the receiver cancels it when the last one is removed).
 */
class WeatherWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val city = WidgetStorage.readCity(applicationContext) ?: return Result.success()
        val json = fetchWeather(city.latitude, city.longitude) ?: return Result.retry()

        val current = json.getJSONObject("current")
        val daily = json.getJSONObject("daily")
        val rainProb = daily.optJSONArray("precipitation_probability_max")
        val snapshot =
            WidgetStorage.Snapshot(
                cityName = city.name,
                temperature = Math.round(current.getDouble("temperature_2m")).toInt(),
                weatherCode = current.getInt("weather_code"),
                tmax = Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0)).toInt(),
                tmin = Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0)).toInt(),
                rainProbability =
                    if (rainProb != null && rainProb.length() > 0)
                        Math.round(rainProb.getDouble(0)).toInt()
                    else 0,
                updatedAt = System.currentTimeMillis(),
            )
        refreshWidgetInstances(applicationContext, snapshot)
        return Result.success()
    }

    /**
     * Stores the snapshot in every instance's Glance state and re-renders it.
     *
     * The write must go through [GlanceState] (the same ConfigManager the
     * sessions use, so the cached per-id DataStore is shared) and the key
     * must match the session's: Glance derives it from the app-widget id as
     * "appWidget-<id>" (AppWidgetUtils.toSessionKey, internal — replicated
     * here). Without the following update() call the running session would
     * keep showing the state captured when it started: update() is what
     * makes it reload.
     *
     * The ids are enumerated directly from AppWidgetManager instead of using
     * Glance's updateAll(): with Glance 1.2.0 that resolves instances through
     * a DataStore registry which is not reliably populated, so the refresh
     * would silently be a no-op.
     */
    private suspend fun refreshWidgetInstances(
        context: Context,
        snapshot: WidgetStorage.Snapshot,
    ) {
        val manager = AppWidgetManager.getInstance(context)
        val json = snapshot.toJson()
        // Every fixed-size variant is refreshed from the same snapshot.
        for ((widget, component) in widgetTargets(context)) {
            manager.getAppWidgetIds(component).forEach { appWidgetId ->
                GlanceState.updateValue(
                    context,
                    PreferencesGlanceStateDefinition,
                    "appWidget-$appWidgetId",
                ) { prefs ->
                    prefs.toMutablePreferences().apply { this[WidgetStorage.KEY_SNAPSHOT] = json }
                }
                widget.update(context, AppWidgetId(appWidgetId))
            }
        }
    }

    private fun fetchWeather(latitude: Double, longitude: Double): JSONObject? =
        runCatching {
            val url =
                URL(
                    "https://api.open-meteo.com/v1/forecast" +
                        "?latitude=$latitude&longitude=$longitude" +
                        "&current=temperature_2m,weather_code" +
                        "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
                        "&forecast_days=1&timezone=auto",
                )
            val connection = url.openConnection() as HttpURLConnection
            connection.connectTimeout = TIME_OUT_MS
            connection.readTimeout = TIME_OUT_MS
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
                connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            } finally {
                connection.disconnect()
            }
        }.getOrNull()

    companion object {
        const val PERIOD_MINUTES = 15L
        const val UNIQUE_WORK_NAME = "weather-widget-refresh"
        private const val TIME_OUT_MS = 15_000

        /** The three fixed-size weather widgets paired with their receivers. */
        fun widgetTargets(context: Context): List<Pair<GlanceAppWidget, ComponentName>> =
            listOf(
                WeatherSmallWidget() to ComponentName(context, WeatherSmallReceiver::class.java),
                WeatherMediumWidget() to
                    ComponentName(context, WeatherMediumReceiver::class.java),
                WeatherLargeWidget() to ComponentName(context, WeatherLargeReceiver::class.java),
            )

        /** True when no instance of any weather-widget variant remains. */
        fun noInstancesLeft(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            return widgetTargets(context).all { (_, component) ->
                manager.getAppWidgetIds(component).isEmpty()
            }
        }

        /** Keeps the periodic refresh alive; idempotent (KEEP policy). */
        fun schedulePeriodic(context: Context) {
            val request =
                PeriodicWorkRequestBuilder<WeatherWorker>(PERIOD_MINUTES, TimeUnit.MINUTES)
                    .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}