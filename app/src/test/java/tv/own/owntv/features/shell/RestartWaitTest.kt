package tv.own.owntv.features.shell

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RestartWaitTest {
    private val now = 1_800_000_000_000L

    @Test fun anUnknownStartIsNeverOffered() {
        assertNull(restartWaitMs(0L, now))
    }

    @Test fun aProgrammeThatJustBeganWaitsUntilTwoMinutes() {
        assertEquals(90_000L, restartWaitMs(now - 30_000L, now))
    }

    @Test fun aProgrammePastTwoMinutesIsOfferedAtOnce() {
        assertEquals(0L, restartWaitMs(now - RESTART_AFTER_MS, now))
        assertEquals(0L, restartWaitMs(now - 40 * 60_000L, now))
    }
}
