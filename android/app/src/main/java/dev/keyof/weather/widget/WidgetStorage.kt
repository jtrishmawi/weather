package dev.keyof.weather.widget

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import org.json.JSONArray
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
    const val KEY_CITY = "widget-city"

    /** Alert settings (JSON), written by src/services/weather-alerts.ts. */
    const val KEY_ALERTS = "weather-alerts"

    @JvmStatic
    fun appPreferences(context: Context): SharedPreferences =
        context.getSharedPreferences(CAPACITOR_FILE, Context.MODE_PRIVATE)

    /**
     * Preferences key under which the worker stores the snapshot JSON in the
     * widget's Glance state. Shared by the worker (writer) and the widget
     * content (reader).
     */
    val KEY_SNAPSHOT = stringPreferencesKey("weather-snapshot")

    data class City(val name: String, val latitude: Double, val longitude: Double)

    /** One upcoming hour; [time] is already "HH:mm" in the city's time zone. */
    data class Hour(val time: String, val temperature: Int, val weatherCode: Int)

    /** One upcoming day; [date] is "yyyy-MM-dd". */
    data class Day(
        val date: String,
        val tmin: Int,
        val tmax: Int,
        val weatherCode: Int,
        val rainProbability: Int,
    )

    data class Snapshot(
        val cityName: String,
        val temperature: Int,
        val weatherCode: Int,
        val tmax: Int,
        val tmin: Int,
        val rainProbability: Int,
        val updatedAt: Long,
        val feelsLike: Int? = null,
        val windKmh: Int? = null,
        val hours: List<Hour> = emptyList(),
        val days: List<Day> = emptyList(),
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
                .putOpt("feelsLike", feelsLike)
                .putOpt("windKmh", windKmh)
                .put("hours", hoursToJson())
                .put("days", daysToJson())
                .toString()

        private fun hoursToJson(): JSONArray {
            val array = JSONArray()
            hours.forEach {
                array.put(
                    JSONObject()
                        .put("time", it.time)
                        .put("temperature", it.temperature)
                        .put("weatherCode", it.weatherCode),
                )
            }
            return array
        }

        private fun daysToJson(): JSONArray {
            val array = JSONArray()
            days.forEach {
                array.put(
                    JSONObject()
                        .put("date", it.date)
                        .put("tmin", it.tmin)
                        .put("tmax", it.tmax)
                        .put("weatherCode", it.weatherCode)
                        .put("rainProbability", it.rainProbability),
                )
            }
            return array
        }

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
                            // Absent from snapshots written by older versions.
                            feelsLike = if (o.has("feelsLike")) o.getInt("feelsLike") else null,
                            windKmh = if (o.has("windKmh")) o.getInt("windKmh") else null,
                            hours =
                                objects(o.optJSONArray("hours")).map {
                                    Hour(
                                        it.getString("time"),
                                        it.getInt("temperature"),
                                        it.getInt("weatherCode"),
                                    )
                                },
                            days =
                                objects(o.optJSONArray("days")).map {
                                    Day(
                                        it.getString("date"),
                                        it.getInt("tmin"),
                                        it.getInt("tmax"),
                                        it.getInt("weatherCode"),
                                        it.getInt("rainProbability"),
                                    )
                                },
                        )
                    }
                    .getOrNull()

            private fun objects(array: JSONArray?): List<JSONObject> =
                if (array == null) emptyList()
                else (0 until array.length()).map { array.getJSONObject(it) }
        }
    }

    /** The city the app currently displays, or null when never shared. */
    fun readCity(context: Context): City? {
        val raw =
            appPreferences(context).getString(KEY_CITY, null)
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