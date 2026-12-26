package dev.keyof.weather.alerts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertRulesTest {
    private val t0 = 1_800_000_000L // on a quarter of an hour
    private val on = AlertSettings(enabled = true, quiet = false)

    /** One amount per quarter of an hour, starting at [t0]. */
    private fun slots(vararg amounts: Double, probability: Int? = 90): List<RainSlot> {
        val padded = amounts.toList() + List(32 - amounts.size) { 0.0 }
        return padded.mapIndexed { i, amount ->
            val chance = if (amount > 0) probability else 0
            RainSlot(t0 + i * 900, t0 + (i + 1) * 900, amount, chance)
        }
    }

    private fun check(
        slots: List<RainSlot>,
        settings: AlertSettings = on,
        state: AlertState = AlertState(),
        now: Long = t0 + 60,
        hour: Int = 12,
    ) = evaluateAlerts(now, slots, settings, state, hour)

    private fun quarters(n: Int) = DoubleArray(n)

    @Test
    fun rainIsAnnouncedOnlyWithinTheLeadTime() {
        val soon = check(slots(0.0, 0.0, 0.5, 0.5))
        assertEquals(t0 + 1800, (soon.alerts.single() as WeatherAlert.Rain).at)

        val later = slots(*quarters(8), 0.5)
        assertTrue(check(later).alerts.isEmpty())
        assertTrue(check(later, on.copy(leadMinutes = 60)).alerts.isEmpty())
        assertEquals(1, check(later, on.copy(leadMinutes = 60), now = t0 + 3600).alerts.size)
    }

    @Test
    fun theSameRainIsAnnouncedOnce() {
        val forecast = slots(0.0, 0.0, 0.5, 0.0, 0.0, 0.5)
        val first = check(forecast)
        assertEquals(1, first.alerts.size)
        assertTrue(check(forecast, state = first.state, now = t0 + 960).alerts.isEmpty())
        // The forecast slips by half an hour: still the same rain.
        val moved = slots(*quarters(4), 0.5, 0.5)
        assertTrue(check(moved, state = first.state, now = t0 + 1860).alerts.isEmpty())
    }

    @Test
    fun aNewRainAfterADryHourIsAnnounced() {
        val state = check(slots(0.0, 0.5)).state
        val next = slots(*quarters(12), 0.5)
        assertEquals(1, check(next, state = state, now = t0 + 10 * 900).alerts.size)
    }

    @Test
    fun rainThatNeverComesIsNotAnnounced() {
        assertTrue(check(slots()).alerts.isEmpty())
        assertTrue(check(emptyList()).alerts.isEmpty())
    }

    @Test
    fun sensitivityFiltersTheRain() {
        val drizzle = slots(0.0, 0.05, probability = 30)
        val downpour = slots(0.0, 1.0, probability = 30)
        fun count(s: Sensitivity, f: List<RainSlot>) = check(f, on.copy(sensitivity = s)).alerts.size
        assertEquals(1, count(Sensitivity.ANY, drizzle))
        assertEquals(0, count(Sensitivity.NORMAL, drizzle))
        assertEquals(0, count(Sensitivity.HEAVY, drizzle))
        Sensitivity.entries.forEach { assertEquals(1, count(it, downpour)) }
        // Unlikely light rain, then the same with an unknown probability.
        assertEquals(0, count(Sensitivity.NORMAL, slots(0.0, 0.1, probability = 20)))
        assertEquals(1, count(Sensitivity.NORMAL, slots(0.0, 0.1, probability = null)))
    }

    @Test
    fun quietHoursHoldTheAlertBackWithoutLosingIt() {
        val settings = on.copy(quiet = true, quietStart = 22, quietEnd = 7)
        val forecast = slots(0.0, 0.0, 0.5)
        val night = check(forecast, settings, hour = 6)
        assertTrue(night.alerts.isEmpty())
        assertEquals(1, check(forecast, settings, night.state, now = t0 + 960, hour = 7).alerts.size)
        assertTrue(settings.isQuiet(22) && settings.isQuiet(0) && settings.isQuiet(6))
        assertFalse(settings.isQuiet(7) || settings.isQuiet(21))
        assertFalse(settings.copy(quietStart = 7).isQuiet(7))
        assertTrue(settings.copy(quietStart = 13, quietEnd = 15).isQuiet(14))
    }

    @Test
    fun theEndOfTheRainIsAnnouncedOnce() {
        val forecast = slots(0.5, 0.5, 0.2)
        val first = check(forecast)
        assertEquals(t0 + 2700, (first.alerts.single() as WeatherAlert.Clearing).at)
        assertTrue(check(forecast, state = first.state, now = t0 + 960).alerts.isEmpty())
        // A short break is not the end of the rain.
        assertTrue(check(slots(0.5, 0.0, 0.0, 0.5, 0.5, 0.5, 0.5)).alerts.isEmpty())
    }

    @Test
    fun rainAlreadyFallingIsNotOnItsWay() {
        val falling = check(slots(0.5, 0.0, 0.0, 0.5), on.copy(clearing = false))
        assertTrue(falling.alerts.isEmpty())
        val resuming = check(
            slots(0.0, 0.0, 0.0, 0.5),
            on.copy(clearing = false),
            falling.state,
            now = t0 + 960,
        )
        assertTrue(resuming.alerts.isEmpty())
    }

    @Test
    fun eachKindOfAlertCanBeTurnedOff() {
        assertTrue(check(slots(0.0, 0.5), on.copy(rain = false)).alerts.isEmpty())
        assertTrue(check(slots(0.5), on.copy(clearing = false)).alerts.isEmpty())
        assertTrue(check(slots(0.0, 0.5), on.copy(enabled = false)).alerts.isEmpty())
    }
}
