package dev.keyof.weather.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AppWidgetId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.LocalAppWidgetOptions
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.TextAlign
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import dev.keyof.weather.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Home-screen widget: current temperature for the city shown in the app.
 * Renders the snapshot the worker stores in the widget's Glance state (no
 * network here) and opens the app on click.
 *
 * The layout adapts to the cell size the launcher reports, and the text
 * palette follows day/night — black text on the dark home screen was
 * unreadable before.
 */
class WeatherWidget : GlanceAppWidget() {

    // Glance's default (Single) never re-renders on resize: resize() returns
    // early, and update() recomposes the tree that was captured when the
    // session started. Exact keeps the options-change path alive — the
    // session re-provides LocalAppWidgetOptions on every resize, so the
    // layout below re-runs with the new cell size.
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // The snapshot comes from the widget's Glance state, which the
        // session loads before composing and reloads on every update() —
        // nothing to read here. The launcher's cell size is read directly
        // because the options handed to a freshly created session can be
        // empty; later resizes arrive through LocalAppWidgetOptions.
        val appWidgetId = (id as? AppWidgetId)?.appWidgetId ?: 0
        val initialSize = withContext(Dispatchers.IO) { readSize(context, appWidgetId) }
        provideContent { WeatherContent(initialSize) }
    }

    @Composable
    private fun WeatherContent(initialSize: WidgetSize) {
        // The session re-provides this local on every options change (resize),
        // so the layout re-runs with the new cell size — no re-render needed.
        val options = LocalAppWidgetOptions.current
        val size = sizeFromOptions(options) ?: initialSize
        // The worker writes the snapshot into the widget's Glance state; this
        // read is what ties the layout to fresh data on every recomposition.
        val snapshot =
            currentState(WidgetStorage.KEY_SNAPSHOT)?.let { WidgetStorage.Snapshot.fromJson(it) }
        val compact = size.isCompact()
        val large = size.isLarge()
        Column(
            modifier =
                GlanceModifier
                    .clickable(actionStartActivity<MainActivity>())
                    .fillMaxSize()
                    .background(GlanceTheme.colors.widgetBackground)
                    .cornerRadius(16.dp)
                    .padding(
                        when {
                            compact -> 8.dp
                            large -> 16.dp
                            else -> 12.dp
                        }
                    ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (snapshot == null) {
                Text(
                    text = placeholderText(),
                    style = TextStyle(color = secondaryColor, fontSize = 12.sp),
                    maxLines = 1,
                )
                return@Column
            }
            if (compact) {
                // Short or narrow cell: the temperature alone (plus the city
                // when there is a second line to spare). 18sp keeps the line
                // inside the 40dp minimum resize height.
                Text(
                    text = "${wmoEmoji(snapshot.weatherCode)} ${snapshot.temperature}°",
                    style =
                        TextStyle(
                            color = primaryColor,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    maxLines = 1,
                )
                if (size.heightDp >= COMPACT_CITY_MIN_HEIGHT_DP) {
                    Text(
                        text = truncate(snapshot.cityName, 10),
                        style = TextStyle(color = secondaryColor, fontSize = 12.sp),
                        maxLines = 1,
                        modifier = GlanceModifier.padding(top = 2.dp),
                    )
                }
            } else {
                if (large) {
                    // Roomy cell: date and clock on top (asked for on the
                    // phone — there is space next to the big temperature).
                    Text(
                        text = dateTimeText(),
                        style =
                            TextStyle(
                                color = secondaryColor,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                            ),
                        maxLines = 1,
                        modifier = GlanceModifier.fillMaxWidth(),
                    )
                }
                Text(
                    text = truncate(snapshot.cityName, if (large) 24 else 18),
                    style =
                        TextStyle(
                            color = secondaryColor,
                            fontSize = if (large) 16.sp else 14.sp,
                            textAlign = TextAlign.Center,
                        ),
                    maxLines = 1,
                    modifier = GlanceModifier.fillMaxWidth(),
                )
                Text(
                    text = "${wmoEmoji(snapshot.weatherCode)} ${snapshot.temperature}°",
                    style =
                        TextStyle(
                            color = primaryColor,
                            fontSize = if (large) 40.sp else 28.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    maxLines = 1,
                )
                Text(
                    text = "↓ ${snapshot.tmin}°   ↑ ${snapshot.tmax}°",
                    style =
                        TextStyle(
                            color = secondaryColor,
                            fontSize = if (large) 18.sp else 14.sp,
                        ),
                    maxLines = 1,
                    modifier = GlanceModifier.padding(top = 4.dp),
                )
            }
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

// Day/night palette. The widget background follows the launcher (system theme
// or its own container), so only the text needs explicit variants: black on
// the dark home screen was unreadable in dark mode.
private val primaryColor = ColorProvider(Color(0xFF1C1B1F), Color(0xFFE6E1E5))
private val secondaryColor = ColorProvider(Color(0xFF49454F), Color(0xFFCAC4D0))

// Size buckets, in dp. Below COMPACT_* the cell is a single row (or a narrow
// column): show the temperature, and the city when the height allows a second
// line. LARGE_* gets bigger type plus the date/clock line. Anything else (the
// default 2x2) keeps the three-line layout.
private const val COMPACT_MAX_HEIGHT_DP = 110
private const val COMPACT_MAX_WIDTH_DP = 150
private const val COMPACT_CITY_MIN_HEIGHT_DP = 60
private const val LARGE_MIN_HEIGHT_DP = 170
private const val LARGE_MIN_WIDTH_DP = 220

// Used when the launcher reports no size (older launchers, previews).
private const val FALLBACK_WIDTH_DP = 160
private const val FALLBACK_HEIGHT_DP = 140

/** Cell size in dp as reported by the launcher; fallbacks applied. */
private data class WidgetSize(val widthDp: Int, val heightDp: Int) {
    fun isCompact(): Boolean =
        heightDp < COMPACT_MAX_HEIGHT_DP || widthDp < COMPACT_MAX_WIDTH_DP

    fun isLarge(): Boolean = heightDp >= LARGE_MIN_HEIGHT_DP && widthDp >= LARGE_MIN_WIDTH_DP
}

/**
 * The launcher's options carry the cell size in dp (set on placement and
 * updated on every resize). Null or zero values mean "no size reported".
 */
private fun sizeFromOptions(options: Bundle?): WidgetSize? {
    if (options == null) return null
    val width = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
    val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
    if (width <= 0 || height <= 0) return null
    return WidgetSize(width, height)
}

/**
 * Reads the launcher's cell size for [appWidgetId]. Missing or zero values
 * fall back to a mid-size cell, i.e. the layout the widget had before size
 * awareness.
 */
private fun readSize(context: Context, appWidgetId: Int): WidgetSize {
    val fallback = WidgetSize(FALLBACK_WIDTH_DP, FALLBACK_HEIGHT_DP)
    if (appWidgetId <= 0) return fallback
    val options =
        runCatching { AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId) }
            .getOrNull()
    return sizeFromOptions(options) ?: fallback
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