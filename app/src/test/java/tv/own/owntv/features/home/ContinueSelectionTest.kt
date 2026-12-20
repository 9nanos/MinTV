package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.EpisodeEntity

class ContinueSelectionTest {
    private fun ep(id: Long, season: Int, number: Int) =
        EpisodeEntity(id = id, seriesId = 7, seasonNumber = season, episodeNumber = number, name = "E$id", streamUrl = "https://example.invalid/$id")

    // Deliberately unordered: the selection must sort by season/episode itself.
    private val show = listOf(ep(21, 2, 1), ep(11, 1, 1), ep(12, 1, 2), ep(22, 2, 2), ep(13, 1, 3))

    @Test fun finishedEpisodeHandsOverToNextEpisode() {
        assertEquals(ContinuePick.NextEpisode(12), ContinueSelection.episode(11, 2_850_000, 3_000_000) { show })
    }

    @Test fun finishedSeasonFinaleMovesToNextSeason() {
        assertEquals(ContinuePick.NextEpisode(21), ContinueSelection.episode(13, 3_000_000, 3_000_000) { show })
    }

    @Test fun finishedSeriesFinaleIsHidden() {
        assertEquals(ContinuePick.Hidden, ContinueSelection.episode(22, 2_990_000, 3_000_000) { show })
    }

    @Test fun markedWatchedSentinelCountsAsFinished() {
        assertEquals(ContinuePick.NextEpisode(12), ContinueSelection.episode(11, 1, 1) { show })
    }

    @Test fun partlyWatchedEpisodeStaysWithoutReadingEpisodeList() {
        var read = false
        val pick = ContinueSelection.episode(12, 600_000, 3_000_000) { read = true; show }
        assertEquals(ContinuePick.Resume(600_000), pick)
        assertFalse(read)
    }

    @Test fun finishedEpisodeMissingFromListIsHidden() {
        assertEquals(ContinuePick.Hidden, ContinueSelection.episode(99, 3_000_000, 3_000_000) { show })
    }

    @Test fun finishedMovieIsHidden() {
        assertEquals(ContinuePick.Hidden, ContinueSelection.movie(5_700_000, 6_000_000))
        assertEquals(ContinuePick.Hidden, ContinueSelection.movie(1, 1))
    }

    @Test fun partlyWatchedMovieStays() {
        assertEquals(ContinuePick.Resume(5_600_000), ContinueSelection.movie(5_600_000, 6_000_000))
        // Unknown duration is never "finished".
        assertEquals(ContinuePick.Resume(150_000), ContinueSelection.movie(150_000, 0))
        assertEquals(ContinuePick.Resume(0), ContinueSelection.movie(0, 0))
    }

    @Test fun underThreeMinutesLeftHandsOverBeforeNinetyFivePercent() {
        // 45-minute episode at 42:30 (94 %): Core would still resume it, the chip already moves on.
        assertTrue(ContinueSelection.isCompleted(2_550_000, 2_700_000))
        assertEquals(ContinuePick.NextEpisode(12), ContinueSelection.episode(11, 2_550_000, 2_700_000) { show })
        assertFalse(ContinueSelection.isCompleted(2_510_000, 2_700_000))
    }

    @Test fun notYetStartedPlaysFromTheStartLikeTheRowsThatHideIt() {
        // 1:59 into an episode is not started (the row drops it), so the chip plays it from 0, not "resume 1:59".
        assertEquals(ContinuePick.Resume(0), ContinueSelection.episode(12, 119_000, 2_700_000) { show })
        assertEquals(ContinuePick.Resume(121_000), ContinueSelection.episode(12, 121_000, 2_700_000) { show })
        // Short film: 3 % of 30 min is 54 s.
        assertEquals(ContinuePick.Resume(0), ContinueSelection.movie(54_000, 1_800_000))
        assertEquals(ContinuePick.Resume(55_000), ContinueSelection.movie(55_000, 1_800_000))
        // Unknown length: only the 2-minute rule.
        assertEquals(ContinuePick.Resume(0), ContinueSelection.movie(42_000, 0))
    }
}
