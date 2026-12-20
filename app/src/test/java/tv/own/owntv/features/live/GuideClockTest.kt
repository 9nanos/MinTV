package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.features.live.GuideClock.Slot

class GuideClockTest {
    private val min = 60_000L
    private val evening = listOf("Rapport" to 0L, "Vädret" to 15L, "Bron" to 20L, "Sportnytt" to 80L, "Kulturnyheterna" to 95L)

    private fun slots(shiftMin: Long, rows: List<Pair<String, Long>> = evening) = rows.map { (t, m) -> Slot(t, 1_000_000_000L + (m + shiftMin) * min) }

    @Test
    fun anHourOffIsFound() {
        assertEquals(60, GuideClock.residualMinutes(stored = slots(0), provider = slots(60)))
        assertEquals(-30, GuideClock.residualMinutes(stored = slots(0), provider = slots(-30)))
    }

    @Test
    fun agreeingGuidesAndRoundingSayZero() {
        assertEquals(0, GuideClock.residualMinutes(slots(0), slots(0)))
        assertEquals(0, GuideClock.residualMinutes(slots(0), slots(2)))
    }

    @Test
    fun aStrayDifferenceIsNotAClock() {
        assertNull(GuideClock.residualMinutes(slots(0), slots(20)))
    }

    @Test
    fun tooLittleOrMixedEvidenceSaysNothing() {
        assertNull(GuideClock.residualMinutes(slots(0), slots(60, evening.take(2))))
        val mixed = slots(60, evening.take(2)) + slots(0, evening.drop(2))
        assertNull(GuideClock.residualMinutes(slots(0), mixed))
        assertNull(GuideClock.residualMinutes(slots(0, listOf("A" to 0L, "B" to 30L, "C" to 60L)), slots(60, listOf("X" to 0L, "Y" to 30L, "Z" to 60L))))
    }

    @Test
    fun repeatedTitlesUseTheClosestMatch() {
        val news = listOf("Nyheter" to 0L, "Nyheter" to 60L, "Nyheter" to 120L, "Nyheter" to 180L)
        assertEquals(0, GuideClock.residualMinutes(slots(0, news), slots(0, news)))
        assertEquals(30, GuideClock.residualMinutes(slots(0, news), slots(30, news)))
    }

    @Test
    fun suggestionAddsToTheCurrentShiftWithinRange() {
        assertEquals(60, GuideClock.suggestion(0, 60))
        assertEquals(30, GuideClock.suggestion(60, -30))
        assertNull(GuideClock.suggestion(60, 0))
        assertNull(GuideClock.suggestion(0, null))
        assertNull(GuideClock.suggestion(14 * 60, 30))
    }
}
