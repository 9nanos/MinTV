package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.launcher.LauncherContinuationKind.EPISODE
import tv.own.owntv.core.launcher.LauncherContinuationKind.LIVE
import tv.own.owntv.core.launcher.LauncherContinuationKind.MOVIE
import tv.own.owntv.core.launcher.LauncherWatchNextType.CONTINUE
import tv.own.owntv.core.launcher.LauncherWatchNextType.NEXT
import tv.own.owntv.features.home.WatchNextRules.RowDecision

class WatchNextRulesTest {
    private val min = 60_000L
    private val sec = 1_000L
    private val episode45 = 45 * min
    private val movie120 = 120 * min

    @Test fun episodeStartsAfterTwoMinutes() {
        assertFalse(WatchNextRules.isStarted(1 * min + 59 * sec, episode45, movie = false))
        assertFalse(WatchNextRules.isStarted(2 * min, episode45, movie = false))
        assertTrue(WatchNextRules.isStarted(2 * min + 1 * sec, episode45, movie = false))
    }

    @Test fun longMovieStartsAtTwoMinutesBecauseThatComesBeforeThreePercent() {
        // 3 % of 120 minutes is 3:36, so the 2-minute rule comes first.
        assertFalse(WatchNextRules.isStarted(1 * min + 59 * sec, movie120, movie = true))
        assertTrue(WatchNextRules.isStarted(2 * min + 1 * sec, movie120, movie = true))
    }

    @Test fun shortMovieStartsAtThreePercent() {
        // 30-minute film: 3 % is 54 s, well before 2 minutes.
        val film = 30 * min
        assertFalse(WatchNextRules.isStarted(54 * sec, film, movie = true))
        assertTrue(WatchNextRules.isStarted(55 * sec, film, movie = true))
        // The 3 % rule is for movies only.
        assertFalse(WatchNextRules.isStarted(55 * sec, film, movie = false))
    }

    @Test fun finishedWhenUnderThreeMinutesLeft() {
        assertTrue(WatchNextRules.isFinished(episode45 - (2 * min + 59 * sec), episode45))
        assertFalse(WatchNextRules.isFinished(episode45 - (3 * min + 1 * sec), episode45))
        val movie60 = 60 * min
        assertTrue(WatchNextRules.isFinished(movie60 - (2 * min + 59 * sec), movie60))
        assertFalse(WatchNextRules.isFinished(movie60 - (3 * min + 1 * sec), movie60))
    }

    @Test fun longContentAlsoFinishesAtCoresNinetyFivePercent() {
        // Past an hour, 95 % leaves more than 3 minutes. Core (locked) already drops those cards, and the
        // app cannot show what Core leaves out, so the chip and ✓ marks follow 95 % there too.
        assertTrue(WatchNextRules.isFinished(movie120 - 6 * min, movie120))
        assertFalse(WatchNextRules.isFinished(movie120 - 6 * min - 1 * sec, movie120))
    }

    @Test fun unknownLengthIsNeverFinishedAndStartsOnTimeAlone() {
        assertFalse(WatchNextRules.isFinished(99 * min, 0))
        assertFalse(WatchNextRules.isFinished(99 * min, -1))
        assertFalse(WatchNextRules.isStarted(1 * min + 59 * sec, 0, movie = true))
        assertTrue(WatchNextRules.isStarted(2 * min + 1 * sec, 0, movie = true))
    }

    @Test fun shortContentIsNotFinishedTheMomentItStarts() {
        // A 4-minute clip has under 3 minutes left after 1:01, but it is not finished before halfway…
        val clip = 4 * min
        assertFalse(WatchNextRules.isFinished(1 * min + 1 * sec, clip))
        assertFalse(WatchNextRules.isFinished(2 * min, clip))
        // …and is finished past it.
        assertTrue(WatchNextRules.isFinished(2 * min + 1 * sec, clip))
    }

    @Test fun ninetyFivePercentAndMarkedWatchedSentinelStillCount() {
        assertTrue(WatchNextRules.isFinished(1, 1))
        assertTrue(WatchNextRules.isFinished(950, 1_000))
        assertTrue(WatchNextRules.isFinished(episode45, episode45))
    }

    @Test fun everythingCoreCallsCompleteIsFinishedHere() {
        // Core: complete at ≥95 %. Its rows can therefore only be narrowed, never widened.
        for (duration in listOf(1L, 30 * sec, 4 * min, episode45, movie120, 600 * min)) {
            val p = (duration * 0.95f).toLong()
            assertTrue("duration $duration", WatchNextRules.isFinished(p, duration))
        }
    }

    @Test fun rowDecisions() {
        // Core still shows 1:30 into an episode (its floor is 10 s): not started here.
        assertEquals(RowDecision.DROP, WatchNextRules.decide(EPISODE, CONTINUE, 90 * sec, episode45))
        assertEquals(RowDecision.DROP, WatchNextRules.decide(MOVIE, CONTINUE, 90 * sec, movie120))
        assertEquals(RowDecision.KEEP, WatchNextRules.decide(EPISODE, CONTINUE, 20 * min, episode45))
        // 2:30 left of 45 min is 94.4 %: Core keeps the resume card, here it hands over / goes away.
        assertEquals(RowDecision.NEXT_EPISODE, WatchNextRules.decide(EPISODE, CONTINUE, episode45 - 150 * sec, episode45))
        assertEquals(RowDecision.DROP, WatchNextRules.decide(MOVIE, CONTINUE, movie120 - 150 * sec, movie120))
        // Core's own hand-over cards (position 0) and live are left alone.
        assertEquals(RowDecision.KEEP, WatchNextRules.decide(EPISODE, NEXT, 0, episode45))
        assertEquals(RowDecision.KEEP, WatchNextRules.decide(LIVE, CONTINUE, 0, 0))
    }
}
