package tv.own.owntv.features.eveningchannel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingChannelPlayTest {
    @Test fun theMarkedFilmStartsAsAChannel() {
        val pending = PendingChannelPlay()
        pending.mark(7, nowMs = 1_000)
        assertTrue(pending.take(7, nowMs = 1_400))
    }

    @Test fun aMarkIsForOneStartOnly() {
        val pending = PendingChannelPlay()
        pending.mark(7, nowMs = 1_000)
        assertTrue(pending.take(7, nowMs = 1_100))
        // Continuing the same film later from Film or Continue Watching saves its position again.
        assertFalse(pending.take(7, nowMs = 1_200))
    }

    @Test fun anotherFilmClearsTheMark() {
        val pending = PendingChannelPlay()
        pending.mark(7, nowMs = 1_000)
        assertFalse(pending.take(8, nowMs = 1_100))
        assertFalse(pending.take(7, nowMs = 1_200))
    }

    @Test fun anOldMarkWhoseStartNeverCameExpires() {
        val pending = PendingChannelPlay()
        pending.mark(7, nowMs = 1_000)
        assertFalse(pending.take(7, nowMs = 1_000 + PendingChannelPlay.TTL_MS + 1))
    }

    @Test fun noMarkIsANormalStart() {
        assertFalse(PendingChannelPlay().take(7))
    }
}
