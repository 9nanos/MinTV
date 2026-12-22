package tv.own.owntv.features.eveningchannel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EveningScheduleWindowTest {
    private val films = listOf(
        EveningFilm(11, "A", 90 * 60),
        EveningFilm(12, "B", 120 * 60),
        EveningFilm(13, "C", 95 * 60),
        EveningFilm(14, "D", null),
    )
    private val seed = EveningChannelKind.HORROR.seed
    private val t = 1_766_250_000_000L
    private val hour = 3_600_000L
    private val day = 24 * hour

    @Test fun emptyChannelOrWindowHasNoSlots() {
        assertTrue(EveningSchedule.between(emptyList(), seed, t, t + hour).isEmpty())
        assertTrue(EveningSchedule.between(films, seed, t, t).isEmpty())
        assertTrue(EveningSchedule.between(films, seed, t + hour, t).isEmpty())
    }

    @Test fun firstSlotIsTheOneOnAtTheWindowStartEvenIfItBeganBefore() {
        val slots = EveningSchedule.between(films, seed, t, t + 6 * hour)
        val on = EveningSchedule.at(films, seed, t)!!
        assertEquals(on.current, slots.first())
        assertTrue(slots.first().startMs <= t)
        assertEquals(on.next, slots[1])
    }

    @Test fun slotsCoverTheWindowEndToEndAndStopAtItsEnd() {
        val from = t
        val to = t + 6 * hour
        val slots = EveningSchedule.between(films, seed, from, to)
        slots.zipWithNext().forEach { (a, b) -> assertEquals(a.endMs, b.startMs) }
        assertTrue(slots.all { it.endMs > from && it.startMs < to })
        assertTrue(slots.last().endMs >= to)
    }

    @Test fun windowEdgesAreExclusiveAtTheEnd() {
        val on = EveningSchedule.at(films, seed, t)!!
        // A window that ends exactly where the current film ends holds only that film.
        assertEquals(listOf(on.current), EveningSchedule.between(films, seed, t, on.current.endMs))
        // A window that starts exactly at a film's end starts with the next one.
        assertEquals(on.next, EveningSchedule.between(films, seed, on.current.endMs, on.current.endMs + 1).single())
    }

    @Test fun severalDaysMatchTheTablaAtEveryPoint() {
        val slots = EveningSchedule.between(films, seed, t, t + 3 * day)
        assertTrue(slots.size > 3 * 24 * 60 / 120)
        for (slot in slots.drop(1)) assertEquals(slot, EveningSchedule.at(films, seed, slot.startMs)!!.current)
        // The same window always gives the same tablå.
        assertEquals(slots, EveningSchedule.between(films.reversed(), seed, t, t + 3 * day))
    }

    @Test fun limitCapsTheSlots() {
        assertEquals(5, EveningSchedule.between(films, seed, t, t + 30 * day, limit = 5).size)
        val tiny = (1L..50L).map { EveningFilm(it, "f$it", 1) }
        assertEquals(EveningSchedule.MAX_WINDOW_SLOTS, EveningSchedule.between(tiny, seed, t, t + day).size)
    }
}
