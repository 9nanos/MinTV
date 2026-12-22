package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** "Ends 22:47" in the player: now plus what is left, at the speed it plays. */
class VodEndsAtTest {
    private val now = 1_000_000L

    @Test fun whatIsLeftFromNow() = assertEquals(now + 30 * 60_000, vodEndsAt(90 * 60_000, 120 * 60_000, 1.0, now))

    @Test fun fasterSpeedEndsSooner() = assertEquals(now + 20 * 60_000, vodEndsAt(90 * 60_000, 120 * 60_000, 1.5, now))

    @Test fun nothingWithoutLengthAtTheEndOrStopped() {
        assertNull(vodEndsAt(0, 0, 1.0, now))
        assertNull(vodEndsAt(120 * 60_000, 120 * 60_000, 1.0, now))
        assertNull(vodEndsAt(10, 120 * 60_000, 0.0, now))
    }
}
