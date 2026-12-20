package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.player.PlaybackFailure

class ReserveStreamTest {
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
}
