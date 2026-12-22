package tv.own.owntv.core.metadata

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefusalPauseTest {
    private var clock = 1_000L
    private val pause = RefusalPause(pauseMs = 60_000, now = { clock })

    @Test fun aRefusalPausesThatEndpointOnlyAndOnlyForAWhile() {
        assertTrue(pause.record(1, 403))
        assertTrue(pause.paused(1))
        assertFalse("another key or server is asked at once", pause.paused(2))
        clock += 60_000
        assertFalse(pause.paused(1))
    }

    @Test fun aRepeatedRefusalIsLoggedOnceAndOtherFailuresPauseNothing() {
        assertTrue(pause.record(1, 401))
        assertFalse(pause.record(1, 401))
        assertFalse(pause.record(2, 500))
        assertFalse(pause.paused(2))
        assertFalse(pause.record(2, 404))
        assertFalse(pause.paused(2))
    }

    @Test fun aWorkingCallClearsTheRefusal() {
        pause.record(1, 403)
        pause.clear(2)
        assertTrue(pause.paused(1))
        pause.clear(1)
        assertFalse(pause.paused(1))
    }
}
