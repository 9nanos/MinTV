package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.player.PlaybackFailure

class ReserveStreamTest {
    @Test fun theSecondFreezeOfATuneSwitchesOnce() {
        assertFalse(ReserveStream.switchesOnFreeze(0))
        assertFalse(ReserveStream.switchesOnFreeze(1))
        assertTrue(ReserveStream.switchesOnFreeze(2))
        assertFalse(ReserveStream.switchesOnFreeze(3))
    }

    @Test fun onlyStreamFailuresSwitch() {
        assertTrue(ReserveStream.switches(PlaybackFailure.Channel))
        assertTrue(ReserveStream.switches(PlaybackFailure.StreamLink))
        assertTrue(ReserveStream.switches(PlaybackFailure.NotStreaming))
        assertFalse(ReserveStream.switches(PlaybackFailure.LostConnection))
        assertFalse(ReserveStream.switches(PlaybackFailure.DecoderBusy))
        assertFalse(ReserveStream.switches(PlaybackFailure.AudioNoVideo))
        assertFalse(ReserveStream.switches(null))
    }

    @Test fun switchesAtMostTwiceAndNeverBack() {
        var session = ReserveStream.start(1)
        val versions = listOf(1L, 2L, 3L, 4L)
        val first = ReserveStream.next(session, versions, held = null)
        assertEquals(2L, first)
        session = ReserveStream.advance(session, first!!)
        val second = ReserveStream.next(session, versions, held = null)
        assertEquals(3L, second)
        session = ReserveStream.advance(session, second!!)
        assertNull(ReserveStream.next(session, versions, held = null))
        assertTrue(session.owns(1) && session.owns(3) && !session.owns(4))
    }

    @Test fun triesTheVersionThatHeldFirst() {
        assertEquals(4L, ReserveStream.next(ReserveStream.start(1), listOf(1L, 2L, 3L, 4L), held = 4L))
        // A remembered version that is gone (hidden, synced away) is ignored.
        assertEquals(2L, ReserveStream.next(ReserveStream.start(1), listOf(1L, 2L), held = 9L))
    }

    @Test fun noOtherVersionNoSwitch() {
        assertNull(ReserveStream.next(ReserveStream.start(1), listOf(1L), held = null))
    }

    @Test fun onlyTheQaBuildHasItOnByDefault() {
        assertTrue(ReserveStream.enabledByDefault("qa"))
        assertFalse(ReserveStream.enabledByDefault("standard"))
    }

    @Test fun memoryIsBounded() {
        val memory = ReserveMemory()
        for (i in 1L..100L) memory.remember(i, i + 1000)
        assertNull(memory.held(1))
        assertEquals(1100L, memory.held(100))
    }

    @Test fun aStarvedStreamTriesTheNearestLighterVersionFirst() {
        // Steadiest first, as ChannelReliability ordered them.
        val ordered = listOf("SE: TV4 4K", "SE: TV4 SD", "SE: TV4 HD", "SE: TV4 FHD")
        assertEquals(
            listOf("SE: TV4 FHD", "SE: TV4 HD", "SE: TV4 SD", "SE: TV4 4K"),
            ReserveStream.lighterFirst(ordered, "SE: TV4 4K", starved = true) { it },
        )
        assertEquals(
            listOf("SE: TV4 HD", "SE: TV4 SD", "SE: TV4 4K", "SE: TV4 FHD"),
            ReserveStream.lighterFirst(ordered, "SE: TV4 FHD", starved = true) { it },
        )
    }

    @Test fun anUnevenStreamOrAnUnknownQualityKeepsTheSteadiestFirst() {
        val ordered = listOf("SE: TV4 HD", "SE: TV4 SD")
        assertEquals(ordered, ReserveStream.lighterFirst(ordered, "SE: TV4 FHD", starved = false) { it })
        assertEquals(ordered, ReserveStream.lighterFirst(ordered, "SE: TV4", starved = true) { it })
    }
}

class StallWatchTest {
    private val t0 = 1_000_000L

    @Test fun threeShortStallsInNinetySecondsSwitch() {
        val watch = StallWatch(t0)
        assertFalse(watch.ended(t0 + 20_000, t0 + 23_000))
        assertFalse(watch.ended(t0 + 40_000, t0 + 42_500))
        assertTrue(watch.ended(t0 + 70_000, t0 + 73_000))
    }

    @Test fun spreadOutOrTinyStallsDoNot() {
        val watch = StallWatch(t0)
        assertFalse(watch.ended(t0 + 20_000, t0 + 23_000))
        assertFalse(watch.ended(t0 + 40_000, t0 + 41_000)) // under 2 s
        assertFalse(watch.ended(t0 + 150_000, t0 + 153_000)) // the first has left the window
        assertFalse(watch.ended(t0 + 160_000, t0 + 163_000))
    }

    @Test fun theOpeningIsNotAStall() {
        val watch = StallWatch(t0)
        assertFalse(watch.ended(t0, t0 + 6_000))
        assertFalse(watch.ended(t0 + 5_000, t0 + 9_000))
        assertEquals(StallWatch.OPENING_STALL_MS, watch.longStallMs(t0 + 1_000))
        assertEquals(StallWatch.LONG_STALL_MS, watch.longStallMs(t0 + 30_000))
    }

    @Test fun aLostConnectionSwitchesOnlyWhileTheBoxIsOnline() {
        assertTrue(ReserveStream.switchesWhenOnline(PlaybackFailure.LostConnection, online = true))
        assertFalse(ReserveStream.switchesWhenOnline(PlaybackFailure.LostConnection, online = false))
        assertTrue(ReserveStream.switchesWhenOnline(PlaybackFailure.Channel, online = false))
        assertFalse(ReserveStream.switchesWhenOnline(PlaybackFailure.AccountInUse, online = true))
    }
}
