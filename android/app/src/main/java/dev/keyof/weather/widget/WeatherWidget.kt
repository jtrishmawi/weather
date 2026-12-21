package dev.keyof.weather.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import dev.keyof.weather.MainActivity
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The three fixed widget sizes offered in the widget menu. */
enum class WidgetVariant {
    SMALL,
    MEDIUM,
    LARGE,
}

/**
 * Home-screen widget showing the current temperature for the city picked in
 * the app. Three fixed-size variants (small / medium / large) are offered in
 * the widget menu; each renders a layout tuned for its own cell and reads the
 * snapshot the worker stores in the widget's Glance state (no network here).
 *
 * Because every variant has a fixed size, there is no runtime size detection:
 * each layout is deterministic and hand-tuned, so it stays readable at its
 * size. [SizeMode.Exact] only makes Glance measure the content at the cell the
 * launcher actually allocates (the old code instead read the option bounds by
 * hand, which launchers do not fill with the current size). The text palette
 * follows day/night — black text on the dark home screen was unreadable.
 */
class WeatherSmallWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { WeatherContent(WidgetVariant.SMALL) }
    }
}

class WeatherMediumWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { WeatherContent(WidgetVariant.MEDIUM) }
    }
}

class WeatherLargeWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { WeatherContent(WidgetVariant.LARGE) }
    }
}

@Composable
private fun WeatherContent(variant: WidgetVariant) {
    // The worker writes the snapshot into the widget's Glance state; this read
    // is what ties the layout to fresh data on every recomposition.
    val snapshot =
        currentState(WidgetStorage.KEY_SNAPSHOT)?.let { WidgetStorage.Snapshot.fromJson(it) }
    Column(
        modifier =
            GlanceModifier
                .clickable(actionStartActivity<MainActivity>())
                .fillMaxSize()
                .background(GlanceTheme.colors.widgetBackground)
                .cornerRadius(16.dp)
                .padding(paddingFor(variant)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (snapshot == null) {
            Text(
                text = placeholderText(),
                style = TextStyle(color = secondaryColor, fontSize = 12.sp, textAlign = TextAlign.Center),
                maxLines = 2,
            )
            return@Column
        }
        when (variant) {
            WidgetVariant.SMALL -> smallContent(snapshot)
            WidgetVariant.MEDIUM -> mediumContent(snapshot)
            WidgetVariant.LARGE -> largeContent(snapshot)
        }
    }
}

/** Compact square: temperature first, icon beside it, city below. */
@Composable
private fun smallContent(snapshot: WidgetStorage.Snapshot) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "${snapshot.temperature}°",
            style = TextStyle(color = primaryColor, fontSize = 30.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.width(4.dp))
        Text(
            text = wmoEmoji(snapshot.weatherCode),
            style = TextStyle(fontSize = 22.sp),
            maxLines = 1,
        )
    }
    Text(
        text = truncate(snapshot.cityName, 12),
        style = TextStyle(color = secondaryColor, fontSize = 12.sp),
        maxLines = 1,
        modifier = GlanceModifier.padding(top = 2.dp),
    )
}

/** Wide rectangle: city, temperature + icon, then min/max and rain. */
@Composable
private fun mediumContent(snapshot: WidgetStorage.Snapshot) {
    Text(
        text = truncate(snapshot.cityName, 20),
        style = TextStyle(color = secondaryColor, fontSize = 13.sp, textAlign = TextAlign.Center),
        maxLines = 1,
        modifier = GlanceModifier.fillMaxWidth(),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "${snapshot.temperature}°",
            style = TextStyle(color = primaryColor, fontSize = 28.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.width(6.dp))
        Text(
            text = wmoEmoji(snapshot.weatherCode),
            style = TextStyle(fontSize = 22.sp),
            maxLines = 1,
        )
    }
    Row(modifier = GlanceModifier.padding(top = 4.dp)) {
        Text(
            text = "↓ ${snapshot.tmin}°  ↑ ${snapshot.tmax}°",
            style = TextStyle(color = secondaryColor, fontSize = 13.sp),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.width(10.dp))
        Text(
            text = "💧 ${snapshot.rainProbability}%",
            style = TextStyle(color = secondaryColor, fontSize = 13.sp),
            maxLines = 1,
        )
    }
}

/** Roomy square: date/clock on top, bigger type, then min/max and rain. */
@Composable
private fun largeContent(snapshot: WidgetStorage.Snapshot) {
    Text(
        text = dateTimeText(),
        style = TextStyle(color = secondaryColor, fontSize = 12.sp, textAlign = TextAlign.Center),
        maxLines = 1,
        modifier = GlanceModifier.fillMaxWidth(),
    )
    Text(
        text = truncate(snapshot.cityName, 24),
        style = TextStyle(color = secondaryColor, fontSize = 16.sp, textAlign = TextAlign.Center),
        maxLines = 1,
        modifier = GlanceModifier.fillMaxWidth(),
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = "${snapshot.temperature}°",
            style = TextStyle(color = primaryColor, fontSize = 44.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.width(8.dp))
        Text(
            text = wmoEmoji(snapshot.weatherCode),
            style = TextStyle(fontSize = 32.sp),
            maxLines = 1,
        )
    }
    Text(
        text = "↓ ${snapshot.tmin}°   ↑ ${snapshot.tmax}°",
        style = TextStyle(color = secondaryColor, fontSize = 16.sp),
        maxLines = 1,
        modifier = GlanceModifier.padding(top = 4.dp),
    )
    Text(
        text = "💧 ${snapshot.rainProbability}%",
        style = TextStyle(color = secondaryColor, fontSize = 14.sp),
        maxLines = 1,
        modifier = GlanceModifier.padding(top = 2.dp),
    )
}

// Neutral, language-detected hint shown before the first fetch.
private fun placeholderText(): String =
    when (java.util.Locale.getDefault().language) {
        "fr" -> "Ouvrez l'appli pour choisir une ville"
        "ar" -> "افتح التطبيق لاختيار مدينة"
        else -> "Open the app to choose a city"
    }

// Day/night palette. The widget background follows the launcher (system theme
// or its own container), so only the text needs explicit variants: black on
// the dark home screen was unreadable in dark mode.
private val primaryColor = ColorProvider(Color(0xFF1C1B1F), Color(0xFFE6E1E5))
private val secondaryColor = ColorProvider(Color(0xFF49454F), Color(0xFFCAC4D0))

private fun paddingFor(variant: WidgetVariant): Dp =
    when (variant) {
        WidgetVariant.SMALL -> 8.dp
        WidgetVariant.MEDIUM -> 12.dp
        WidgetVariant.LARGE -> 16.dp
    }

/** "sam. 19 déc. · 21:45" — locale-aware date and clock line. */
private fun dateTimeText(): String {
    val locale = Locale.getDefault()
    val now = Date()
    val date = SimpleDateFormat("EEE d MMM", locale).format(now)
    val time = DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(now)
    return "$date · $time"
}

/** Keeps the city name inside the cell: long names are cut, not wrapped. */
private fun truncate(text: String, max: Int): String =
    if (text.length <= max) text else text.take(max - 1) + "…"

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