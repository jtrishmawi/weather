package dev.keyof.weather.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import dev.keyof.weather.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Home-screen widget: current temperature for the city shown in the app.
 * Renders the worker's cache (no network here) and opens the app on click.
 */
class WeatherWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // SharedPreferences disk read: keep it off the composition thread.
        val snapshot = withContext(Dispatchers.IO) { WidgetStorage.readSnapshot(context) }
        provideContent { WeatherContent(snapshot) }
    }

    @Composable
    private fun WeatherContent(snapshot: WidgetStorage.Snapshot?) {
        Column(
            modifier =
                GlanceModifier
                    .clickable(actionStartActivity<MainActivity>())
                    .fillMaxSize()
                    .background(GlanceTheme.colors.widgetBackground)
                    .cornerRadius(16.dp)
                    .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (snapshot == null) {
                Text(text = placeholderText())
                return@Column
            }
            Text(
                text = snapshot.cityName,
                maxLines = 1,
                modifier = GlanceModifier.fillMaxWidth(),
            )
            Text(
                text = "${wmoEmoji(snapshot.weatherCode)} ${snapshot.temperature}°",
                style = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold),
            )
            Text(
                text = "↓ ${snapshot.tmin}°   ↑ ${snapshot.tmax}°",
                modifier = GlanceModifier.padding(top = 4.dp),
            )
        }
    }

    // Neutral, language-detected hint shown before the first fetch.
    private fun placeholderText(): String =
        when (java.util.Locale.getDefault().language) {
            "fr" -> "Ouvrez l'appli pour choisir une ville"
            "ar" -> "افتح التطبيق لاختيار مدينة"
            else -> "Open the app to choose a city"
        }
}

/** Emoji for a WMO weather code, matching the app's icon language. */
internal fun wmoEmoji(code: Int): String =
    when (code) {
        0 -> "☀️"
        1, 2 -> "🌤️"
        3 -> "☁️"
        45, 48 -> "🌫️"
        51, 53, 55, 56, 57 -> "🌦️"
        61, 63, 65, 66, 67 -> "🌧️"
        71, 73, 75, 77 -> "🌨️"
        80, 81, 82 -> "🌦️"
        85, 86 -> "🌨️"
        95, 96, 99 -> "⛈️"
        else -> "🌍"
    }