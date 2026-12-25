package dev.keyof.weather.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetLayoutTest {
    private fun plan(w: Int, h: Int) = planFor(w.toFloat(), h.toFloat(), 8, 5)

    @Test
    fun sectionsAlwaysFillTheHeight() {
        for (w in 110..700 step 10) for (h in 40..800 step 10) for (data in listOf(0 to 0, 8 to 5)) {
            val p = planFor(w.toFloat(), h.toFloat(), data.first, data.second)
            val used =
                if (p.band) p.heroHeight
                else
                    p.heroHeight +
                        (if (p.hourlyHeight > 0f) p.hourlyHeight + p.gap else 0f) +
                        (if (p.showDetails) DETAILS_HEIGHT + p.gap else 0f) +
                        (if (p.dayCount > 0) p.dayCount * p.dayRowHeight + p.gap else 0f)
            assertEquals("$w x $h", h - 2 * p.padding, used, 0.01f)
            if (!p.band) assertTrue("hero too small at $w x $h", p.heroHeight >= 45f)
            if (p.dayCount > 0) assertTrue("row too small at $w x $h", p.dayRowHeight >= 28f)
        }
    }

    @Test
    fun contentGrowsWithTheWidget() {
        assertEquals(0, plan(165, 90).hourCount)
        assertEquals(2, plan(165, 200).dayCount)
        assertTrue(plan(165, 310).dayCount >= 3)
        assertTrue(plan(350, 90).hourCount >= 3)
        assertTrue(plan(350, 200).hourCount >= 6)
        assertTrue(plan(350, 310).dayCount >= 3)
        assertTrue(plan(350, 420).let { it.showDetails && it.dayCount >= 4 })
    }
}