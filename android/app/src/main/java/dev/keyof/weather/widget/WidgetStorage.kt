package dev.keyof.weather.widget

import android.content.Context
import androidx.datastore.preferences.core.stringPreferencesKey
import org.json.JSONObject

/**
 * State shared between the WebView app and the widget side.
 *
 * - The app (via @capacitor/preferences) writes the active city to the
 *   CapacitorStorage group; the worker reads it here. The group name and the
 *   file name are the plugin's storage layout — reading it directly keeps the
 *   web app free of any widget-specific plugin.
 * - The weather snapshot lives in each widget instance's Glance state (the
 *   worker writes it as JSON under [KEY_SNAPSHOT]), so the widget session
 *   loads it at creation and Glance's update() reloads it afterwards.
 */
object WidgetStorage {

    /** SharedPreferences file written by @capacitor/preferences (default group). */
    private const val CAPACITOR_FILE = "CapacitorStorage"
    private const val KEY_CITY = "widget-city"

    /**
     * Preferences key under which the worker stores the snapshot JSON in the
     * widget's Glance state. Shared by the worker (writer) and the widget
     * content (reader).
     */
    val KEY_SNAPSHOT = stringPreferencesKey("weather-snapshot")

    data class City(val name: String, val latitude: Double, val longitude: Double)

    data class Snapshot(
        val cityName: String,
        val temperature: Int,
        val weatherCode: Int,
        val tmax: Int,
        val tmin: Int,
        val rainProbability: Int,
        val updatedAt: Long,
    ) {
        /** Serializes to the JSON stored in the Glance state. */
        fun toJson(): String =
            JSONObject()
                .put("cityName", cityName)
                .put("temperature", temperature)
                .put("weatherCode", weatherCode)
                .put("tmax", tmax)
                .put("tmin", tmin)
                .put("rainProbability", rainProbability)
                .put("updatedAt", updatedAt)
                .toString()

        companion object {
            /** Parses the state JSON; null when absent or malformed. */
            fun fromJson(json: String?): Snapshot? =
                runCatching {
                        val o = JSONObject(json)
                        Snapshot(
                            cityName = o.getString("cityName"),
                            temperature = o.getInt("temperature"),
                            weatherCode = o.getInt("weatherCode"),
                            tmax = o.getInt("tmax"),
                            tmin = o.getInt("tmin"),
                            // optInt: snapshots written before the rain field existed
                            // still parse (rain shows as 0 rather than dropping out).
                            rainProbability = o.optInt("rainProbability", 0),
                            updatedAt = o.getLong("updatedAt"),
                        )
                    }
                    .getOrNull()
        }
    }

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
}