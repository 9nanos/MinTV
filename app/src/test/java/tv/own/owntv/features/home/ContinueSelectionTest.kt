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
        assertEquals(ContinuePick.Resume(42_000), ContinueSelection.movie(42_000, 0))
        assertEquals(ContinuePick.Resume(0), ContinueSelection.movie(0, 0))
    }

    @Test fun thresholdMatchesCoreNinetyFivePercent() {
        assertTrue(ContinueSelection.isCompleted(950, 1_000))
        assertFalse(ContinueSelection.isCompleted(949, 1_000))
    }
}
