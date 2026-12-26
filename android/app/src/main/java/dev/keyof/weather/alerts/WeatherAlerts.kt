package dev.keyof.weather.alerts

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.keyof.weather.MainActivity
import dev.keyof.weather.R
import dev.keyof.weather.widget.WidgetStorage
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Weather alerts, checked by WeatherWorker each time it fetches the forecast,
 * whether the app is open or not. The settings come from the web app
 * (src/services/weather-alerts.ts) through @capacitor/preferences.
 */
object WeatherAlerts {

    /** Query parameters the alerts need, on top of the hourly probability. */
    const val QUERY = "&minutely_15=precipitation,snowfall&forecast_minutely_15=32"

    private const val STATE_FILE = "weather-alerts-state"
    private const val CHANNEL = "weather-alerts"
    private const val RAIN_ID = 7110
    private const val CLEARING_ID = 7111
    private const val HOUR = 3600L
    private const val QUARTER = 900L
    private val clock = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    fun readSettings(context: Context): AlertSettings {
        val raw =
            WidgetStorage.appPreferences(context).getString(WidgetStorage.KEY_ALERTS, null)
                ?: return AlertSettings()
        return runCatching {
                val json = JSONObject(raw)
                val defaults = AlertSettings()
                AlertSettings(
                    enabled = json.optBoolean("enabled", defaults.enabled),
                    sensitivity =
                        when (json.optString("sensitivity")) {
                            "any" -> Sensitivity.ANY
                            "heavy" -> Sensitivity.HEAVY
                            else -> Sensitivity.NORMAL
                        },
                    leadMinutes = json.optInt("leadMinutes", defaults.leadMinutes),
                    quiet = json.optBoolean("quiet", defaults.quiet),
                    quietStart = json.optInt("quietStart", defaults.quietStart),
                    quietEnd = json.optInt("quietEnd", defaults.quietEnd),
                    rain = json.optBoolean("rain", defaults.rain),
                    clearing = json.optBoolean("clearing", defaults.clearing),
                    lang = json.optString("lang", defaults.lang),
                )
            }
            .getOrDefault(AlertSettings())
    }

    /** Checks [forecast] and posts what is new. Serialized: two workers may overlap. */
    @Synchronized
    fun check(context: Context, city: WidgetStorage.City, forecast: JSONObject) {
        val settings = readSettings(context)
        // Nothing is marked as announced while notifications are blocked.
        if (!settings.enabled) return
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val offset = ZoneOffset.ofTotalSeconds(forecast.optInt("utc_offset_seconds", 0))
        val store = context.getSharedPreferences(STATE_FILE, Context.MODE_PRIVATE)
        // Another city starts afresh.
        val place = "${city.latitude},${city.longitude}"
        val state =
            if (store.getString("place", null) == place)
                AlertState(store.getLong("rainUntil", 0), store.getLong("clearedUntil", 0))
            else AlertState()

        val decision =
            evaluateAlerts(
                now = System.currentTimeMillis() / 1000,
                slots = rainSlots(forecast, offset),
                settings = settings,
                state = state,
                hourOfDay = LocalTime.now().hour,
            )
        decision.alerts.forEach { post(context, it, city.name, settings.lang, offset) }
        store
            .edit()
            .putString("place", place)
            .putLong("rainUntil", decision.state.rainUntil)
            .putLong("clearedUntil", decision.state.clearedUntil)
            .apply()
    }

    /**
     * 15-minute amounts, each with the probability of its hour. Open-Meteo
     * stamps both with the END of the period they cover.
     */
    internal fun rainSlots(forecast: JSONObject, offset: ZoneOffset): List<RainSlot> {
        val quarters = forecast.optJSONObject("minutely_15") ?: return emptyList()
        fun epoch(iso: String) = LocalDateTime.parse(iso).toEpochSecond(offset)

        val probabilities = HashMap<Long, Int>()
        val hourly = forecast.optJSONObject("hourly")
        val hours = hourly?.optJSONArray("time")
        val values = hourly?.optJSONArray("precipitation_probability")
        if (hours != null && values != null) {
            for (i in 0 until hours.length()) {
                if (!values.isNull(i)) probabilities[epoch(hours.getString(i))] = values.getInt(i)
            }
        }

        val times = quarters.getJSONArray("time")
        val amounts = quarters.getJSONArray("precipitation")
        val snowfall = quarters.optJSONArray("snowfall")
        return (0 until times.length()).mapNotNull { i ->
            if (amounts.isNull(i)) return@mapNotNull null
            val end = epoch(times.getString(i))
            RainSlot(
                start = end - QUARTER,
                end = end,
                amount = amounts.getDouble(i),
                probability = probabilities[Math.floorDiv(end + HOUR - 1, HOUR) * HOUR],
                snow = (snowfall?.optDouble(i, 0.0) ?: 0.0) > 0.0,
            )
        }
    }

    // Callers check areNotificationsEnabled(), which covers the permission.
    @SuppressLint("MissingPermission")
    private fun post(
        context: Context,
        alert: WeatherAlert,
        city: String,
        lang: String,
        offset: ZoneOffset,
    ) {
        val notifications = NotificationManagerCompat.from(context)
        context
            .getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(
                    CHANNEL,
                    AlertTexts.channel(lang),
                    NotificationManager.IMPORTANCE_HIGH,
                ),
            )
        val texts = AlertTexts.of(alert, city, lang) { at ->
            LocalDateTime.ofEpochSecond(at, 0, offset).format(clock)
        }
        val open =
            PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        val (id, until) =
            when (alert) {
                is WeatherAlert.Rain -> RAIN_ID to alert.until
                is WeatherAlert.Clearing -> CLEARING_ID to alert.at + HOUR
            }
        // The end of the rain replaces the announcement of its arrival.
        if (alert is WeatherAlert.Clearing) notifications.cancel(RAIN_ID)
        notifications.notify(
            id,
            NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_weather)
                .setContentTitle(texts.title)
                .setContentText(texts.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(texts.body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(open)
                .setAutoCancel(true)
                // Gone by itself once it is out of date.
                .setTimeoutAfter((until * 1000 - System.currentTimeMillis()).coerceAtLeast(60_000))
                .build(),
        )
    }
}
