package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.player.SteadyBuffer.Entry
import tv.own.owntv.player.SteadyBuffer.Rule

class SteadyBufferRuleTest {
    private val hour = 60 * 60_000L

    @Test fun aHealthyChannelHasNoPreRollSoItsZapIsUnchanged() {
        assertEquals(0, Rule.secs(Entry().level))
        assertEquals(Entry(), Entry.decode(null))
    }

    @Test fun oneStallIsNotAPattern() {
        val after = Rule.afterStall(Entry(), stallsInWindow = 1, nowMs = 1_000L, starved = false)
        assertEquals(0, after.level)
        assertEquals(1_000L, after.lastStallAtMs)
    }

    @Test fun repeatedStallsGrowTheReserveAStepAtATimeUpToTenSeconds() {
        val first = Rule.afterStall(Entry(), 2, 1_000L, starved = false)
        assertEquals(5, Rule.secs(first.level))
        val second = Rule.afterStall(first, 2, 2_000L, starved = false)
        assertEquals(10, Rule.secs(second.level))
        val capped = Rule.afterStall(second, 5, 3_000L, starved = false)
        assertEquals(10, Rule.secs(capped.level))
    }

    @Test fun aStarvedStreamGetsNoReserveBecauseItWouldDrainAsFastAsItFills() {
        assertEquals(0, Rule.afterStall(Entry(), 3, 1_000L, starved = true).level)
    }

    @Test fun theReserveShrinksSlowlyOnceTheChannelHolds() {
        val grown = Entry(level = 2, lastStallAtMs = 0L, changedAtMs = 0L)
        assertEquals("too soon", 2, Rule.afterHealthy(grown, 5 * hour).level)
        val once = Rule.afterHealthy(grown, 6 * hour)
        assertEquals(1, once.level)
        assertEquals("one step per period", 1, Rule.afterHealthy(once, 6 * hour + 60_000L).level)
        assertEquals(0, Rule.afterHealthy(once, 12 * hour).level)
    }

    @Test fun aRecentStallKeepsTheReserve() {
        val grown = Entry(level = 1, lastStallAtMs = 10 * hour, changedAtMs = 0L)
        assertEquals(1, Rule.afterHealthy(grown, 11 * hour).level)
    }

    @Test fun aChannelExoPlayerCouldNotKeepUpWithStartsOnMpvForAWeek() {
        assertFalse(Rule.startsOnMpv(Entry(), 1_000L))
        val struggled = Entry(exoStruggledAtMs = 1_000L)
        assertTrue(Rule.startsOnMpv(struggled, 1_000L + 6 * 24 * hour))
        assertFalse("ExoPlayer gets a new try", Rule.startsOnMpv(struggled, 1_000L + SteadyBuffer.ENGINE_LESSON_MS))
    }

    @Test fun onMpvOnlyARebufferOfAPlayingLiveChannelCounts() {
        assertTrue(Rule.mpvRebuffer(pausedNow = true, wasPaused = false, live = true, opening = false, positionMs = 5_000L))
        assertFalse("its opening", Rule.mpvRebuffer(true, false, live = true, opening = true, positionMs = 5_000L))
        assertFalse("never played", Rule.mpvRebuffer(true, false, live = true, opening = false, positionMs = 0L))
        assertFalse("a film", Rule.mpvRebuffer(true, false, live = false, opening = false, positionMs = 5_000L))
        assertFalse("already paused", Rule.mpvRebuffer(true, true, live = true, opening = false, positionMs = 5_000L))
        assertFalse("refilled", Rule.mpvRebuffer(false, true, live = true, opening = false, positionMs = 5_000L))
    }

    @Test fun anOlderStoredEntryWithoutTheEngineLessonStillReads() {
        assertEquals(Entry(level = 1, lastStallAtMs = 2L, changedAtMs = 3L), Entry.decode("1|2|3"))
    }

    @Test fun theStoredFormRoundTripsAndToleratesDamage() {
        val e = Entry(level = 2, lastStallAtMs = 123L, changedAtMs = 456L, exoStruggledAtMs = 789L)
        assertEquals(e, Entry.decode(e.encode()))
        assertEquals(Entry(), Entry.decode("garbage"))
        assertEquals(2, Entry.decode("9|1|2").level) // clamped to the top level
    }
}
