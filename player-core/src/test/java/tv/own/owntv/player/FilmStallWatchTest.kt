package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class FilmStallWatchTest {
    private fun FilmStallWatch.run(fromMs: Long, toMs: Long, positionMs: Long, playing: Boolean = true, used: Int = 0, lastAt: Long = 0L, budget: Int = 1): FilmStallWatch.Step {
        var step: FilmStallWatch.Step = FilmStallWatch.Step.Wait
        var t = fromMs
        while (t <= toMs) { step = tick(t, positionMs, playing, used, lastAt, budget); if (step != FilmStallWatch.Step.Wait) return step; t += 1_000L }
        return step
    }

    @Test fun aClockStillForTwentySecondsWhilePlayingReopensFromThatPlace() {
        val w = FilmStallWatch(startPositionMs = 600_000L)
        assertEquals(FilmStallWatch.Step.Wait, w.run(0L, 19_000L, positionMs = 600_000L))
        assertEquals(FilmStallWatch.Step.Reopen(positionMs = 600_000L, used = 1), w.run(20_000L, 20_000L, positionMs = 600_000L))
    }

    @Test fun aPausedFilmIsNeverFrozen() {
        val w = FilmStallWatch(startPositionMs = 600_000L)
        assertEquals(FilmStallWatch.Step.Wait, w.run(0L, 120_000L, positionMs = 600_000L, playing = false))
    }

    @Test fun aMovingClockIsNeverFrozen() {
        val w = FilmStallWatch(startPositionMs = 0L)
        for (s in 0..120) assertEquals(FilmStallWatch.Step.Wait, w.tick(s * 1_000L, s * 1_000L, true, 0, 0L, 1))
    }

    @Test fun theBudgetSpentEndsTheWatchInsteadOfReopeningForEver() {
        val w = FilmStallWatch(startPositionMs = 600_000L)
        // The one reopen was used 10 s of film ago.
        assertEquals(FilmStallWatch.Step.GiveUp, w.run(0L, 20_000L, positionMs = 600_000L, used = 1, lastAt = 590_000L))
    }

    @Test fun aMinuteOfPlaybackSinceTheLastReopenEarnsItBack() {
        val w = FilmStallWatch(startPositionMs = 700_000L)
        assertEquals(FilmStallWatch.Step.Reopen(700_000L, 1), w.run(0L, 20_000L, positionMs = 700_000L, used = 1, lastAt = 600_000L))
    }

    @Test fun bufferingWhileDataStillArrivesIsARefillNotAFreeze() {
        val w = FilmStallWatch(startPositionMs = 600_000L)
        for (s in 0..60) assertEquals(FilmStallWatch.Step.Wait, w.tick(s * 1_000L, 600_000L, true, 0, 0L, 1, receivingData = true))
        // The data stops: from then on it counts, and 20 s later it is frozen.
        for (s in 61..80) assertEquals(FilmStallWatch.Step.Wait, w.tick(s * 1_000L, 600_000L, true, 0, 0L, 1, receivingData = false))
        assertEquals(FilmStallWatch.Step.Reopen(600_000L, 1), w.tick(81_000L, 600_000L, true, 0, 0L, 1, receivingData = false))
    }
}
