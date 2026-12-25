package dev.keyof.weather.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import dev.keyof.weather.MainActivity
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min

/**
 * Responsive home-screen widget: one content for every size. Glance composes
 * it at the real size(s) reported by the launcher ([SizeMode.Exact]), read
 * through [LocalSize], and [planFor] turns that size into sections that
 * always add up to the full height. Never read OPTION_APPWIDGET_MIN_* here:
 * those are lower bounds, not the current size.
 *
 * The three classes only exist because each receiver needs its own: widgets
 * already placed keep working.
 */
abstract class ResponsiveWeatherWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { WeatherContent() }
    }
}

class WeatherSmallWidget : ResponsiveWeatherWidget()

class WeatherMediumWidget : ResponsiveWeatherWidget()

class WeatherLargeWidget : ResponsiveWeatherWidget()

@Composable
private fun WeatherContent() {
    // The worker writes the snapshot into the widget's Glance state; this read
    // is what ties the layout to fresh data on every recomposition.
    val snapshot =
        currentState(WidgetStorage.KEY_SNAPSHOT)?.let { WidgetStorage.Snapshot.fromJson(it) }
    val size = LocalSize.current
    val plan =
        planFor(
            size.width.value,
            size.height.value,
            snapshot?.hours?.size ?: 0,
            snapshot?.days?.size ?: 0,
        )
    Box(
        modifier =
            GlanceModifier
                .clickable(actionStartActivity<MainActivity>())
                .fillMaxSize()
                .background(GlanceTheme.colors.widgetBackground)
                .cornerRadius(16.dp)
                .padding(plan.padding.dp),
        contentAlignment = Alignment.Center,
    ) {
        when {
            snapshot == null ->
                Label(placeholderText(), (min(size.width.value, size.height.value) * 0.12f).coerceIn(12f, 20f), lines = 3)
            plan.band -> BandContent(snapshot, plan)
            else -> StackContent(snapshot, plan)
        }
    }
}

/** Low widget (2x1, 4x1): a single line over the whole width. */
@Composable
private fun BandContent(snapshot: WidgetStorage.Snapshot, plan: WidgetPlan) {
    Row(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        WideHero(
            snapshot,
            plan.innerWidth - plan.hourlyWidth - (if (plan.hourCount > 0) plan.gap else 0f),
            plan.heroHeight,
            false,
            GlanceModifier.defaultWeight().fillMaxHeight(),
        )
        if (plan.hourCount > 0) {
            Spacer(modifier = GlanceModifier.width(plan.gap.dp))
            HourlyStrip(
                snapshot,
                plan,
                GlanceModifier.width(plan.hourlyWidth.dp).fillMaxHeight(),
            )
        }
    }
}

/** Every other size: sections stacked from top to bottom, the hero takes the rest. */
@Composable
private fun StackContent(snapshot: WidgetStorage.Snapshot, plan: WidgetPlan) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        val hero = GlanceModifier.fillMaxWidth().defaultWeight()
        if (plan.wide) {
            WideHero(snapshot, plan.innerWidth, plan.heroHeight, plan.showDetails, hero)
        } else {
            NarrowHero(snapshot, plan.innerWidth, plan.heroHeight, hero)
        }
        if (plan.hourCount > 0) {
            Spacer(modifier = GlanceModifier.height(plan.gap.dp))
            HourlyStrip(snapshot, plan, GlanceModifier.fillMaxWidth().height(plan.hourlyHeight.dp))
        }
        if (plan.showDetails) {
            Spacer(modifier = GlanceModifier.height(plan.gap.dp))
            DetailsRow(snapshot, GlanceModifier.fillMaxWidth().height(DETAILS_HEIGHT.dp))
        }
        if (plan.dayCount > 0) {
            Spacer(modifier = GlanceModifier.height(plan.gap.dp))
            // Nested column: a Glance container accepts 10 children at most.
            Column(modifier = GlanceModifier.fillMaxWidth()) {
                snapshot.days.take(plan.dayCount).forEach { DayRow(it, plan) }
            }
        }
    }
}

/** Emoji and temperature on one side, city and min/max on the other. */
@Composable
private fun WideHero(
    snapshot: WidgetStorage.Snapshot,
    width: Float,
    height: Float,
    rainShownElsewhere: Boolean,
    modifier: GlanceModifier,
) {
    val temperature = "${snapshot.temperature}°"
    val font = tempFont(temperature, width * 0.52f, height * 0.88f)
    val roomy = width >= 260f
    val lines = if (height >= (if (roomy) 84f else 66f)) 3 else 2
    val textWidth = width - font * (tempWidthFactor(temperature) + EMOJI_RATIO * 1.30f) - 6f
    val small = min(height / (lines * 1.45f), textWidth / (if (roomy && lines == 3) 9.5f else 6.2f)).coerceIn(10f, 20f)
    val minMax = "↓${snapshot.tmin}° ↑${snapshot.tmax}°"
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Label(wmoEmoji(snapshot.weatherCode), font * EMOJI_RATIO)
        Label(temperature, font, primary = true, bold = true)
        Spacer(modifier = GlanceModifier.width(6.dp))
        Column(modifier = GlanceModifier.defaultWeight(), horizontalAlignment = Alignment.End) {
            val line = GlanceModifier.fillMaxWidth()
            Label(snapshot.cityName, small * 1.1f, line, TextAlign.End, primary = true)
            Label(
                if (roomy && lines == 3 && !rainShownElsewhere) "$minMax 💧${snapshot.rainProbability}%" else minMax,
                small * 0.95f,
                line,
                TextAlign.End,
            )
            if (lines == 3) {
                val last = if (roomy) dateTimeText() else "💧 ${snapshot.rainProbability}%"
                Label(last, small * (if (roomy) 0.85f else 0.95f), line, TextAlign.End)
            }
        }
    }
}

/** Narrow widget (2x2 and taller): city, big temperature, min/max and rain. */
@Composable
private fun NarrowHero(
    snapshot: WidgetStorage.Snapshot,
    width: Float,
    height: Float,
    modifier: GlanceModifier,
) {
    val small = min(height * 0.12f, width / 9f).coerceIn(11f, 18f)
    val temperature = "${snapshot.temperature}°"
    val font = tempFont(temperature, width, height - 3 * small * LINE)
    val line = GlanceModifier.fillMaxWidth()
    Column(modifier = modifier) {
        Label(snapshot.cityName, small, line, TextAlign.Center, primary = true)
        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Label(wmoEmoji(snapshot.weatherCode), font * EMOJI_RATIO)
            Label(temperature, font, primary = true, bold = true)
        }
        Label("↓ ${snapshot.tmin}°  ↑ ${snapshot.tmax}°", small, line, TextAlign.Center)
        Label("💧 ${snapshot.rainProbability}%", small, line, TextAlign.Center)
    }
}

/** Next hours, spread evenly over the width. */
@Composable
private fun HourlyStrip(
    snapshot: WidgetStorage.Snapshot,
    plan: WidgetPlan,
    modifier: GlanceModifier,
) {
    val h = plan.hourlyHeight
    val cell = plan.hourlyWidth / plan.hourCount
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        snapshot.hours.take(plan.hourCount).forEach { hour ->
            Column(
                modifier = GlanceModifier.defaultWeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Label(hour.time, min(h * 0.17f, cell * 0.29f).coerceIn(9f, 15f))
                Label(wmoEmoji(hour.weatherCode), min(h * 0.27f, cell * 0.60f).coerceIn(12f, 30f))
                Label("${hour.temperature}°", min(h * 0.20f, cell * 0.40f).coerceIn(10f, 18f), primary = true)
            }
        }
    }
}

/** Feels-like temperature, rain and wind. */
@Composable
private fun DetailsRow(snapshot: WidgetStorage.Snapshot, modifier: GlanceModifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        val cell = GlanceModifier.defaultWeight()
        snapshot.feelsLike?.let { Label("${feelsLikeText()} $it°", 14f, cell, TextAlign.Center) }
        Label("💧 ${snapshot.rainProbability}%", 14f, cell, TextAlign.Center)
        snapshot.windKmh?.let { Label("💨 $it km/h", 14f, cell, TextAlign.Center) }
    }
}

/** One forecast day: name, sky, rain, min and max. */
@Composable
private fun DayRow(day: WidgetStorage.Day, plan: WidgetPlan) {
    val font = min(plan.dayRowHeight * 0.50f, plan.innerWidth / 11f).coerceIn(11f, 18f)
    Row(
        modifier = GlanceModifier.fillMaxWidth().height(plan.dayRowHeight.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val cell = GlanceModifier.defaultWeight()
        Label(dayName(day.date), font, cell, TextAlign.Start, primary = true)
        Label(wmoEmoji(day.weatherCode), font * 1.15f, if (plan.wide) cell else GlanceModifier, TextAlign.Center)
        if (plan.wide) Label("💧 ${day.rainProbability}%", font, cell, TextAlign.Center)
        Label("${day.tmin}° ${day.tmax}°", font, cell, TextAlign.End, primary = true)
    }
}

/** Single text; [size] is in dp so the system font scale cannot overflow the plan. */
@Composable
private fun Label(
    text: String,
    size: Float,
    modifier: GlanceModifier = GlanceModifier,
    align: TextAlign = TextAlign.Center,
    primary: Boolean = false,
    bold: Boolean = false,
    lines: Int = 1,
) {
    val fontScale = LocalContext.current.resources.configuration.fontScale.coerceAtLeast(0.5f)
    val fontSize: TextUnit = (size / fontScale).sp
    Text(
        text = text,
        modifier = modifier,
        style =
            TextStyle(
                color = if (primary) primaryColor else secondaryColor,
                fontSize = fontSize,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                textAlign = align,
            ),
        maxLines = lines,
    )
}

// Neutral, language-detected hint shown before the first fetch.
private fun placeholderText(): String =
    when (Locale.getDefault().language) {
        "fr" -> "Ouvrez l'appli pour choisir une ville"
        "ar" -> "افتح التطبيق لاختيار مدينة"
        else -> "Open the app to choose a city"
    }

private fun feelsLikeText(): String =
    when (Locale.getDefault().language) {
        "fr" -> "Ressenti"
        "ar" -> "المحسوسة"
        else -> "Feels"
    }

// Day/night palette. The widget background follows the launcher (system theme
// or its own container), so only the text needs explicit variants: black on
// the dark home screen was unreadable in dark mode.
private val primaryColor = ColorProvider(Color(0xFF1C1B1F), Color(0xFFE6E1E5))
private val secondaryColor = ColorProvider(Color(0xFF49454F), Color(0xFFCAC4D0))

/** "sam. 19 déc. · 21:45" — locale-aware date and clock line. */
private fun dateTimeText(): String {
    val locale = Locale.getDefault()
    val now = Date()
    val date = SimpleDateFormat("EEE d MMM", locale).format(now)
    val time = DateFormat.getTimeInstance(DateFormat.SHORT, locale).format(now)
    return "$date · $time"
}

/** "2026-12-26" -> "sam." in the phone language. */
private fun dayName(date: String): String =
    runCatching {
            val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date)!!
            SimpleDateFormat("EEE", Locale.getDefault()).format(day)
        }
        .getOrDefault(date)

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