package tv.own.owntv.features.eveningchannel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class EveningSeenTest {
    private val zone = ZoneId.of("Europe/Stockholm")
    private val day = 20_000L
    private val start = EveningSeen.dayStartMs(day, zone)
    private val hour = 60L * 60 * 1000
    private fun films(range: LongRange) = range.map { EveningFilm(it, "f$it", null) }

    @Test fun theEveningDayStartsAtFiveLocalTime() {
        val at = LocalDateTime.ofEpochSecond(start / 1000, 0, zone.rules.getOffset(java.time.Instant.ofEpochMilli(start)))
        assertEquals(5, at.hour)
        assertEquals(day, EveningTonight.dayOf(start, zone))
        assertEquals(day - 1, EveningTonight.dayOf(start - 1, zone))
    }

    @Test fun aFilmSeenLastWeekStaysOffItsChannelOnly() {
        val entries = listOf(SeenFilm("h", 1, start - 3 * 24 * hour), SeenFilm("s", 2, start - hour))
        assertEquals(setOf(1L), EveningSeen.hiddenOn(entries, "h", start))
        assertEquals(setOf(2L), EveningSeen.hiddenOn(entries, "s", start))
    }

    @Test fun aFilmSeenTonightStaysUntilTomorrowSoTheTablaHoldsStill() {
        val entries = listOf(SeenFilm("h", 1, start + 2 * hour))
        assertTrue(EveningSeen.hiddenOn(entries, "h", start).isEmpty())
        assertEquals(setOf(1L), EveningSeen.hiddenOn(entries, "h", start + 24 * hour))
    }

    @Test fun afterAWeekTheFilmComesBack() {
        val entries = listOf(SeenFilm("h", 1, start - EveningSeen.WEEK_MS - 1))
        assertTrue(EveningSeen.hiddenOn(entries, "h", start).isEmpty())
    }

    @Test fun aSmallChannelLetsSeenFilmsBackRatherThanGoDark() {
        assertEquals(listOf(1L, 3L), EveningSeen.withoutSeen(films(1L..3L), setOf(2L), min = 2).map { it.id })
        assertEquals(listOf(1L, 2L), EveningSeen.withoutSeen(films(1L..3L), setOf(1L, 2L, 3L), min = 2).map { it.id })
        assertEquals(listOf(1L, 3L), EveningSeen.withoutSeen(films(1L..3L), setOf(1L, 2L), min = 2).map { it.id })
    }

    @Test fun onlyAFilmWatchedFromItsFirstHalfCountsAsSeen() {
        assertTrue(EveningSeen.countsAsSeen(0, 100_000))
        assertTrue(EveningSeen.countsAsSeen(50_000, 100_000))
        assertFalse(EveningSeen.countsAsSeen(60_000, 100_000))
        assertFalse(EveningSeen.countsAsSeen(0, 0))
    }

    @Test fun theMemoryForgetsOldEntriesAndToleratesABrokenOne() {
        val now = start
        val old = SeenFilm("h", 1, now - EveningSeen.WEEK_MS - 2 * 24 * hour)
        val kept = SeenFilm("h", 2, now - hour)
        val again = SeenFilm("h", 2, now)
        assertEquals(listOf(again), EveningSeen.record(listOf(old, kept), again, now))
        val raw = EveningSeen.encode(listOf(kept)) + "\u001Ebroken"
        assertEquals(listOf(kept), EveningSeen.decode(raw))
        assertTrue(EveningSeen.decode(null).isEmpty())
    }
}
