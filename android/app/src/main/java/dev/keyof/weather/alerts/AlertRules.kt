package dev.keyof.weather.alerts

/**
 * Rules of the weather alerts. Pure Kotlin (no Android, no clock, no storage)
 * so AlertRulesTest can cover them. Instants are epoch seconds.
 */

/** Forecast for a short period; [amount] is the precipitation over it, in mm. */
data class RainSlot(
    val start: Long,
    val end: Long,
    val amount: Double,
    val probability: Int?,
    val snow: Boolean = false,
)

/**
 * A slot counts as wet when it has [minAmount] with at least [minProbability],
 * or either of the "sure" values on its own.
 */
enum class Sensitivity(
    private val minAmount: Double,
    private val minProbability: Int,
    private val sureAmount: Double,
    private val sureProbability: Int,
) {
    ANY(0.05, 0, 0.05, 50),
    NORMAL(0.1, 40, 0.3, 75),
    HEAVY(0.75, 0, 0.75, 101);

    fun isWet(slot: RainSlot): Boolean =
        (slot.amount >= minAmount && (slot.probability ?: 100) >= minProbability) ||
            slot.amount >= sureAmount ||
            (slot.probability ?: 0) >= sureProbability
}

data class AlertSettings(
    val enabled: Boolean = false,
    val sensitivity: Sensitivity = Sensitivity.NORMAL,
    val leadMinutes: Int = 30,
    val quiet: Boolean = true,
    val quietStart: Int = 22,
    val quietEnd: Int = 7,
    val rain: Boolean = true,
    val clearing: Boolean = true,
    val lang: String = "en",
) {
    fun isQuiet(hourOfDay: Int): Boolean =
        when {
            !quiet || quietStart == quietEnd -> false
            quietStart < quietEnd -> hourOfDay in quietStart until quietEnd
            else -> hourOfDay >= quietStart || hourOfDay < quietEnd
        }
}

/** What was already announced: the end of the last rain, for each kind of alert. */
data class AlertState(val rainUntil: Long = 0, val clearedUntil: Long = 0)

sealed interface WeatherAlert {
    data class Rain(val at: Long, val until: Long, val probability: Int?, val snow: Boolean) :
        WeatherAlert

    data class Clearing(val at: Long, val snow: Boolean) : WeatherAlert
}

data class AlertDecision(val alerts: List<WeatherAlert>, val state: AlertState)

/** Dry time that separates two rains; a shorter break belongs to the same one. */
private const val DRY_GAP = 60 * 60L

/** The check runs about every 15 minutes: look that much further than the lead time. */
private const val CHECK_PERIOD = 15 * 60L

/** Rain is falling from the first millimetre fraction, whatever the sensitivity. */
private const val DRY_AMOUNT = 0.1

fun evaluateAlerts(
    now: Long,
    slots: List<RainSlot>,
    settings: AlertSettings,
    state: AlertState,
    hourOfDay: Int,
): AlertDecision {
    val upcoming = slots.filter { it.end > now }.sortedBy { it.start }
    if (!settings.enabled || upcoming.isEmpty()) return AlertDecision(emptyList(), state)

    val quiet = settings.isQuiet(hourOfDay)
    val horizon = now + settings.leadMinutes * 60L + CHECK_PERIOD
    val alerts = mutableListOf<WeatherAlert>()
    var rainUntil = state.rainUntil
    var clearedUntil = state.clearedUntil

    val wet = settings.sensitivity::isWet
    val first = upcoming.indexOfFirst(wet)
    if (first >= 0) {
        val slot = upcoming[first]
        val until = endOfRain(upcoming, first, wet)
        if (slot.start <= now || slot.start <= rainUntil + DRY_GAP) {
            // Already falling, or already announced: follow it, say nothing.
            rainUntil = maxOf(rainUntil, until)
        } else if (settings.rain && !quiet && slot.start <= horizon) {
            alerts += WeatherAlert.Rain(slot.start, until, slot.probability, slot.snow)
            rainUntil = until
        }
    }

    val falling = { slot: RainSlot -> slot.amount >= DRY_AMOUNT }
    if (settings.clearing && !quiet && upcoming[0].start <= now && falling(upcoming[0])) {
        val until = endOfRain(upcoming, 0, falling)
        val dryAfterwards = upcoming.last().end >= until + DRY_GAP
        if (dryAfterwards && until <= horizon && until > clearedUntil + DRY_GAP) {
            alerts += WeatherAlert.Clearing(until, upcoming[0].snow)
            clearedUntil = until
        }
    }

    return AlertDecision(alerts, AlertState(rainUntil, clearedUntil))
}

/** End of the rain that includes slot [from], bridging breaks shorter than [DRY_GAP]. */
private fun endOfRain(slots: List<RainSlot>, from: Int, wet: (RainSlot) -> Boolean): Long {
    var end = slots[from].end
    for (i in from + 1 until slots.size) {
        if (slots[i].start - end >= DRY_GAP) break
        if (wet(slots[i])) end = slots[i].end
    }
    return end
}
