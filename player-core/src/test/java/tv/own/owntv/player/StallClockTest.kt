package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StallClockTest {
    private fun clock(start: Long = 5_000L) = StallClock(stallMs = 10_000L, startPositionMs = start)

    @Test
    fun movingPlaybackNeverStalls() {
        val c = clock()
        for (s in 1..60) assertFalse(c.tick(nowMs = s * 1_000L, positionMs = 5_000L + s * 1_000L, playing = true))
    }

    @Test
    fun aStuckClockStallsAfterTenSecondsCountedFromTheFirstStillTick() {
        val c = clock()
        // The first still tick only starts the count, as in the catch-up watch: 1 s + 10 s.
        for (s in 1..10) assertFalse("tick $s", c.tick(nowMs = s * 1_000L, positionMs = 5_000L, playing = true))
        assertEquals(9_000L, c.stillForMs)
        assertTrue(c.tick(nowMs = 11_000L, positionMs = 5_000L, playing = true))
        assertEquals(10_000L, c.stillForMs)
    }

    @Test
    fun aPauseRestartsTheCount() {
        val c = clock()
        for (s in 1..8) c.tick(nowMs = s * 1_000L, positionMs = 5_000L, playing = true)
        assertFalse(c.tick(nowMs = 9_000L, positionMs = 5_000L, playing = false))
        assertEquals(0L, c.stillForMs)
        for (s in 10..19) assertFalse("tick $s", c.tick(nowMs = s * 1_000L, positionMs = 5_000L, playing = true))
        assertTrue(c.tick(nowMs = 20_000L, positionMs = 5_000L, playing = true))
    }

    @Test
    fun anyMovementRestartsTheCountEvenBackwards() {
        val c = clock()
        for (s in 1..9) c.tick(nowMs = s * 1_000L, positionMs = 5_000L, playing = true)
        // A timestamp reset (the position jumps back) is movement too.
        assertFalse(c.tick(nowMs = 10_000L, positionMs = 0L, playing = true))
        assertFalse(c.tick(nowMs = 15_000L, positionMs = 0L, playing = true))
        assertFalse(c.tick(nowMs = 24_000L, positionMs = 0L, playing = true))
        assertTrue(c.tick(nowMs = 25_000L, positionMs = 0L, playing = true))
    }

    @Test
    fun theStartPositionCountsAsTheLastSeenPosition() {
        // Playback that never moves from where the watch began stalls without a first movement.
        val c = clock(start = 0L)
        assertFalse(c.tick(nowMs = 1_000L, positionMs = 0L, playing = true))
        assertTrue(c.tick(nowMs = 11_000L, positionMs = 0L, playing = true))
    }

    @Test
    fun aClockAtZeroIsAValidTime() {
        // The old loop used 0 as "not counting"; a real 0 ms tick must still start the count.
        val c = clock()
        assertFalse(c.tick(nowMs = 0L, positionMs = 5_000L, playing = true))
        assertTrue(c.tick(nowMs = 10_000L, positionMs = 5_000L, playing = true))
    }
}
