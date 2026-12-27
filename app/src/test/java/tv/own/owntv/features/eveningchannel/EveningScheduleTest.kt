package tv.own.owntv.features.eveningchannel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EveningScheduleTest {
    private val films = listOf(
        EveningFilm(11, "A", 90 * 60),
        EveningFilm(12, "B", 120 * 60),
        EveningFilm(13, "C", 95 * 60),
        EveningFilm(14, "D", null),
        EveningFilm(15, "E", 0),
    )
    private val seed = EveningChannelKind.HORROR.seed
    private val t = 1_766_250_000_000L // a December 2025 evening, any fixed instant works

    @Test fun emptyListHasNothingOn() {
        assertNull(EveningSchedule.at(emptyList(), seed, t))
    }

    @Test fun sameTimeGivesSameAnswer() {
        val first = EveningSchedule.at(films, seed, t)
        assertEquals(first, EveningSchedule.at(films, seed, t))
        // Input order and duplicates do not move the tablå.
        assertEquals(first, EveningSchedule.at(films.reversed() + films.first(), seed, t))
    }

    @Test fun timeMovesThroughTheSameFilm() {
        val now = EveningSchedule.at(films, seed, t)!!
        val later = EveningSchedule.at(films, seed, t + 60_000)!!
        if (now.remainingMs > 60_000) {
            assertEquals(now.current, later.current)
            assertEquals(now.positionMs + 60_000, later.positionMs)
        }
        assertTrue(now.positionMs in 0 until now.current.durationMs)
        assertEquals(now.current.durationMs, now.positionMs + now.remainingMs)
    }

    @Test fun filmChangeIsExact() {
        val now = EveningSchedule.at(films, seed, t)!!
        val end = now.current.endMs
        val lastMs = EveningSchedule.at(films, seed, end - 1)!!
        assertEquals(now.current, lastMs.current)
        assertEquals(1L, lastMs.remainingMs)
        val atChange = EveningSchedule.at(films, seed, end)!!
        assertEquals(now.next, atChange.current)
        assertEquals(0L, atChange.positionMs)
        assertEquals(end, atChange.current.startMs)
    }

    @Test fun nextFollowsCurrentInTheLoop() {
        val loop = EveningSchedule.order(films, seed)
        val now = EveningSchedule.at(films, seed, t)!!
        val index = loop.indexOf(now.current.film)
        assertEquals(loop[(index + 1) % loop.size], now.next.film)
        assertEquals(now.current.endMs, now.next.startMs)
        assertEquals(EveningSchedule.durationMs(now.next.film), now.next.durationMs)
    }

    @Test fun unknownLengthCountsAsDefault() {
        val default = EveningSchedule.DEFAULT_DURATION_SECS * 1000L
        assertEquals(default, EveningSchedule.durationMs(EveningFilm(1, "x", null)))
        assertEquals(default, EveningSchedule.durationMs(EveningFilm(1, "x", 0)))
        assertEquals(default, EveningSchedule.durationMs(EveningFilm(1, "x", -5)))
        val anchor = EveningSchedule.anchorMs(seed, default)
        val only = EveningSchedule.at(listOf(EveningFilm(1, "x", null)), seed, anchor)!!
        assertEquals(default, only.current.durationMs)
        assertEquals(only.current.film, only.next.film)
        assertEquals(anchor + default, only.next.startMs)
    }

    @Test fun loopRepeatsAfterOneCycle() {
        val cycle = films.sumOf { EveningSchedule.durationMs(it) }
        val now = EveningSchedule.at(films, seed, t)!!
        val nextCycle = EveningSchedule.at(films, seed, t + cycle)!!
        assertEquals(now.current.film, nextCycle.current.film)
        assertEquals(now.positionMs, nextCycle.positionMs)
        assertEquals(now.current.startMs + cycle, nextCycle.current.startMs)
    }

    @Test fun timesBeforeTheAnchorStillWork() {
        val anchor = EveningSchedule.anchorMs(seed, films.sumOf { EveningSchedule.durationMs(it) })
        val now = EveningSchedule.at(films, seed, anchor - 1)!!
        assertEquals(anchor, now.current.endMs)
        assertEquals(1L, now.remainingMs)
        assertTrue(EveningSchedule.at(films, seed, -1) != null)
    }

    @Test fun channelsWithoutLengthsDoNotAllChangeFilmAtOnce() {
        // Beta 8: four channels of films without a length all said "36 min kvar" at the same moment.
        val unknown = (1L..20L).map { EveningFilm(it, "F$it", null) }
        val left = listOf("tonight", "swedish", "1990s", "2000s").map { key ->
            EveningSchedule.at(unknown, EveningSchedule.seedOf(key), t)!!.remainingMs
        }
        assertTrue(left.distinct().size > 1)
    }

    @Test fun channelsShuffleDifferently() {
        val many = (1L..30L).map { EveningFilm(it, "F$it", 100 * 60) }
        val a = EveningSchedule.order(many, EveningChannelKind.HORROR.seed)
        val b = EveningSchedule.order(many, EveningChannelKind.SWEDISH.seed)
        assertEquals(many.toSet(), a.toSet())
        assertNotEquals(a, b)
        assertEquals(a, EveningSchedule.order(many.shuffled(java.util.Random(7)), EveningChannelKind.HORROR.seed))
    }

    @Test fun minutesLeftRoundsUp() {
        assertEquals(1, minutesLeft(1))
        assertEquals(1, minutesLeft(60_000))
        assertEquals(2, minutesLeft(60_001))
        assertEquals(1, minutesLeft(0))
    }
}
