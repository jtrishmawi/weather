package dev.keyof.weather.widget

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/**
 * Shared state between the WebView app, the refresh worker and the widget.
 *
 * - The app (via @capacitor/preferences) writes the active city to the
 *   CapacitorStorage group; the worker reads it here. The group name and the
 *   file name are the plugin's storage layout — reading it directly keeps the
 *   web app free of any widget-specific plugin.
 * - The worker caches the last fetch in its own file so provideGlance never
 *   does network on the composition thread and the widget can render instantly.
 */
object WidgetStorage {

    /** SharedPreferences file written by @capacitor/preferences (default group). */
    private const val CAPACITOR_FILE = "CapacitorStorage"
    private const val KEY_CITY = "widget-city"

    /** SharedPreferences file owned by the widget side. */
    private const val CACHE_FILE = "WeatherWidgetCache"
    private const val KEY_CITY_NAME = "cityName"
    private const val KEY_TEMPERATURE = "temperature"
    private const val KEY_WEATHER_CODE = "weatherCode"
    private const val KEY_TMAX = "tmax"
    private const val KEY_TMIN = "tmin"
    private const val KEY_UPDATED_AT = "updatedAt"

    data class City(val name: String, val latitude: Double, val longitude: Double)

    data class Snapshot(
        val cityName: String,
        val temperature: Int,
        val weatherCode: Int,
        val tmax: Int,
        val tmin: Int,
        val updatedAt: Long,
    )

    /** The city the app currently displays, or null when never shared. */
    fun readCity(context: Context): City? {
        val raw =
            context.getSharedPreferences(CAPACITOR_FILE, Context.MODE_PRIVATE)
                .getString(KEY_CITY, null)
                ?: return null
        return runCatching {
                val json = JSONObject(raw)
                City(
                    name = json.getString("name"),
                    latitude = json.getDouble("latitude"),
                    longitude = json.getDouble("longitude"),
                )
            }
                .getOrNull()
    }

    fun writeSnapshot(context: Context, snapshot: Snapshot) {
        context.getSharedPreferences(CACHE_FILE, Context.MODE_PRIVATE).edit()
            .putString(KEY_CITY_NAME, snapshot.cityName)
            .putInt(KEY_TEMPERATURE, snapshot.temperature)
            .putInt(KEY_WEATHER_CODE, snapshot.weatherCode)
            .putInt(KEY_TMAX, snapshot.tmax)
            .putInt(KEY_TMIN, snapshot.tmin)
            .putLong(KEY_UPDATED_AT, snapshot.updatedAt)
            .apply()
    }

    fun readSnapshot(context: Context): Snapshot? {
        val prefs: SharedPreferences =
            context.getSharedPreferences(CACHE_FILE, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_CITY_NAME)) return null
        return Snapshot(
            cityName = prefs.getString(KEY_CITY_NAME, "")!!,
            temperature = prefs.getInt(KEY_TEMPERATURE, 0),
            weatherCode = prefs.getInt(KEY_WEATHER_CODE, 0),
            tmax = prefs.getInt(KEY_TMAX, 0),
            tmin = prefs.getInt(KEY_TMIN, 0),
            updatedAt = prefs.getLong(KEY_UPDATED_AT, 0L),
        )
    }
}