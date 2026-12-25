package dev.keyof.weather.widget

import kotlin.math.min

/** Everything the widget needs to draw itself; all sizes in dp. */
data class WidgetPlan(
    val band: Boolean,
    val wide: Boolean,
    val padding: Float,
    val gap: Float,
    val innerWidth: Float,
    val heroHeight: Float,
    val hourCount: Int,
    val hourlyHeight: Float,
    val hourlyWidth: Float,
    val showDetails: Boolean,
    val dayCount: Int,
    val dayRowHeight: Float,
)

const val LINE = 1.33f // height of a text line / its font size
const val DETAILS_HEIGHT = 30f

/**
 * Splits the real widget size (dp) into sections. Sections other than the
 * hero have an explicit height; the hero takes the rest, so the sum always
 * equals the widget height. Pure function: covered by WidgetLayoutTest.
 */
fun planFor(width: Float, height: Float, hours: Int, days: Int): WidgetPlan {
    val padding = (min(width, height) * 0.06f).coerceIn(8f, 16f)
    val w = (width - 2 * padding).coerceAtLeast(1f)
    val h = (height - 2 * padding).coerceAtLeast(1f)
    val gap = (h * 0.03f).coerceIn(4f, 8f)
    val wide = w >= 200f

    if (h < 110f) {
        // One line: current weather, then the next hours if there is room.
        val count = if (w >= 280f && h >= 50f) min(((w * 0.55f) / 46f).toInt(), min(hours, 6)) else 0
        val hourlyWidth = if (count > 0) w * 0.55f else 0f
        return WidgetPlan(true, wide, padding, gap, w, h, count, h, hourlyWidth, false, 0, 0f)
    }

    if (!wide) {
        // Narrow column: current weather, then the next days.
        val room = h - (h * 0.42f).coerceIn(112f, 180f) - gap
        val rows = min((room / 28f).toInt(), min(days, 5)).let { if (it < 2) 0 else it }
        val rowHeight = if (rows > 0) min(room / rows, maxOf(42f, h * 0.10f)) else 0f
        val hero = h - rows * rowHeight - (if (rows > 0) gap else 0f)
        return WidgetPlan(false, false, padding, gap, w, hero, 0, 0f, 0f, false, rows, rowHeight)
    }

    val hourCount = min((w / 48f).toInt().coerceIn(4, 8), hours)
    val details = h >= 300f
    val detailsRoom = if (details) DETAILS_HEIGHT + gap else 0f
    val stripWithDays = if (hourCount > 0) (h * 0.42f).coerceIn(56f, maxOf(92f, h * 0.20f)) else 0f
    val stripRoom = if (hourCount > 0) stripWithDays + gap else 0f
    val room = h - (h * 0.30f).coerceIn(52f, maxOf(124f, h * 0.24f)) - stripRoom - detailsRoom - gap
    val rows = min((room / 28f).toInt(), min(days, 5)).let { if (it < 2) 0 else it }
    val rowHeight = if (rows > 0) min(room / rows, maxOf(42f, h * 0.10f)) else 0f
    val strip =
        when {
            hourCount == 0 -> 0f
            rows > 0 -> stripWithDays
            else -> (h * 0.45f).coerceIn(56f, 110f)
        }
    val hero =
        h - detailsRoom - (if (strip > 0f) strip + gap else 0f) - (if (rows > 0) rows * rowHeight + gap else 0f)
    return WidgetPlan(false, true, padding, gap, w, hero, hourCount, strip, w, details, rows, rowHeight)
}

/** Width of a temperature such as "-12°" in bold, per dp of font size. */
fun tempWidthFactor(text: String): Float =
    text.sumOf { if (it.isDigit()) 0.60 else 0.42 }.toFloat()

/** Biggest temperature font that fits [height] and leaves room for the emoji in [width]. */
fun tempFont(text: String, width: Float, height: Float): Float =
    min(height / LINE, width / (tempWidthFactor(text) + EMOJI_RATIO * 1.30f)).coerceIn(12f, 96f)

const val EMOJI_RATIO = 0.80f