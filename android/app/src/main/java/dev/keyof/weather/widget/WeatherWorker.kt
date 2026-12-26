package dev.keyof.weather.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.glance.appwidget.AppWidgetId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.state.GlanceState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.keyof.weather.alerts.WeatherAlerts
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

/**
 * Refreshes the home-screen widget and checks the weather alerts: reads the
 * city shared by the app, fetches the forecast from Open-Meteo (same public
 * API as the web app, no key needed), stores it in each widget instance's
 * Glance state, then hands it to [WeatherAlerts].
 *
 * Scheduled every [PERIOD_MINUTES] while a widget is placed or the alerts are
 * on (see [syncSchedule]).
 */
class WeatherWorker(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val city = WidgetStorage.readCity(applicationContext) ?: return Result.success()
        if (!isNeeded(applicationContext)) return Result.success()
        val json = fetchWeather(city.latitude, city.longitude) ?: return Result.retry()

        // Alerts first, and on their own: a widget problem must not silence them.
        runCatching { WeatherAlerts.check(applicationContext, city, json) }
            .onFailure { Log.w(UNIQUE_WORK_NAME, "alert check failed", it) }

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
                feelsLike = roundedOrNull(current, "apparent_temperature"),
                windKmh = roundedOrNull(current, "wind_speed_10m"),
                hours = nextHours(json.optJSONObject("hourly")),
                days = nextDays(daily),
            )
        refreshWidgetInstances(applicationContext, snapshot)
        return Result.success()
    }

    private fun roundedOrNull(json: JSONObject, key: String): Int? =
        json.optDouble(key).takeUnless { it.isNaN() }?.let { Math.round(it).toInt() }

    /** Hours after the current one (index 0); empty if the block is unusable. */
    private fun nextHours(hourly: JSONObject?): List<WidgetStorage.Hour> =
        runCatching {
                val times = hourly!!.getJSONArray("time")
                val temperatures = hourly.getJSONArray("temperature_2m")
                val codes = hourly.getJSONArray("weather_code")
                (1 until times.length()).map {
                    WidgetStorage.Hour(
                        time = times.getString(it).substringAfter('T'),
                        temperature = Math.round(temperatures.getDouble(it)).toInt(),
                        weatherCode = codes.getInt(it),
                    )
                }
            }
            .getOrDefault(emptyList())

    /** Days after today (index 0); empty if the block is unusable. */
    private fun nextDays(daily: JSONObject): List<WidgetStorage.Day> =
        runCatching {
                val dates = daily.getJSONArray("time")
                val tmin = daily.getJSONArray("temperature_2m_min")
                val tmax = daily.getJSONArray("temperature_2m_max")
                val codes = daily.getJSONArray("weather_code")
                val rain = daily.getJSONArray("precipitation_probability_max")
                (1 until dates.length()).map {
                    WidgetStorage.Day(
                        date = dates.getString(it),
                        tmin = Math.round(tmin.getDouble(it)).toInt(),
                        tmax = Math.round(tmax.getDouble(it)).toInt(),
                        weatherCode = codes.getInt(it),
                        rainProbability = rain.optInt(it, 0),
                    )
                }
            }
            .getOrDefault(emptyList())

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
        // Every widget is refreshed from the same snapshot.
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
                        "&current=temperature_2m,weather_code,apparent_temperature,wind_speed_10m" +
                        "&hourly=temperature_2m,weather_code,precipitation_probability" +
                        WeatherAlerts.QUERY +
                        "&daily=weather_code,temperature_2m_max,temperature_2m_min," +
                        "precipitation_probability_max" +
                        "&forecast_hours=9&forecast_days=6&timezone=auto",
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

        /** The weather widgets paired with their receivers. */
        fun widgetTargets(context: Context): List<Pair<GlanceAppWidget, ComponentName>> =
            listOf(
                WeatherSmallWidget() to ComponentName(context, WeatherSmallReceiver::class.java),
                WeatherMediumWidget() to
                    ComponentName(context, WeatherMediumReceiver::class.java),
                WeatherLargeWidget() to ComponentName(context, WeatherLargeReceiver::class.java),
            )

        /** True when no instance of any weather-widget variant remains. */
        private fun noInstancesLeft(context: Context): Boolean {
            val manager = AppWidgetManager.getInstance(context)
            return widgetTargets(context).all { (_, component) ->
                manager.getAppWidgetIds(component).isEmpty()
            }
        }

        /** The worker serves the widgets and the alerts: without either, it rests. */
        private fun isNeeded(context: Context): Boolean =
            !noInstancesLeft(context) || WeatherAlerts.readSettings(context).enabled

        /** Starts or stops the periodic refresh to match what is in use. */
        fun syncSchedule(context: Context) {
            if (isNeeded(context)) schedulePeriodic(context) else cancelPeriodic(context)
        }

        /** Syncs the schedule and refreshes at once. */
        @JvmStatic
        fun refreshNow(context: Context) {
            syncSchedule(context)
            WorkManager.getInstance(context)
                .enqueueUniqueWork(
                    "$UNIQUE_WORK_NAME-now",
                    ExistingWorkPolicy.REPLACE,
                    OneTimeWorkRequestBuilder<WeatherWorker>().setConstraints(online).build(),
                )
        }

        /** Called when the web app writes [key] in the shared preferences. */
        @JvmStatic
        fun onAppDataChanged(context: Context, key: String?) {
            if (key == WidgetStorage.KEY_CITY || key == WidgetStorage.KEY_ALERTS) refreshNow(context)
        }

        private val online =
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Idempotent: UPDATE keeps the running schedule and applies the constraints. */
        private fun schedulePeriodic(context: Context) {
            val request =
                PeriodicWorkRequestBuilder<WeatherWorker>(PERIOD_MINUTES, TimeUnit.MINUTES)
                    .setConstraints(online)
                    .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        private fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}