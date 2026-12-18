package dev.keyof.weather.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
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
 * key needed) and caches the result for the widget to render.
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
        WidgetStorage.writeSnapshot(
            applicationContext,
            WidgetStorage.Snapshot(
                cityName = city.name,
                temperature = Math.round(current.getDouble("temperature_2m")).toInt(),
                weatherCode = current.getInt("weather_code"),
                tmax = Math.round(daily.getJSONArray("temperature_2m_max").getDouble(0)).toInt(),
                tmin = Math.round(daily.getJSONArray("temperature_2m_min").getDouble(0)).toInt(),
                updatedAt = System.currentTimeMillis(),
            ),
        )
        WeatherWidget().updateAll(applicationContext)
        return Result.success()
    }

    private fun fetchWeather(latitude: Double, longitude: Double): JSONObject? =
        runCatching {
            val url =
                URL(
                    "https://api.open-meteo.com/v1/forecast" +
                        "?latitude=$latitude&longitude=$longitude" +
                        "&current=temperature_2m,weather_code" +
                        "&daily=temperature_2m_max,temperature_2m_min" +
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