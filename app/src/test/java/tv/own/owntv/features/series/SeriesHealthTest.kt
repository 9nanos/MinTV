package tv.own.owntv.features.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.series.SeriesHealth.TmdbEpisode

class SeriesHealthTest {
    private val today = "2026-12-20"

    private fun season(season: Int, count: Int, airDate: String? = "2020-01-01") =
        (1..count).map { TmdbEpisode(season, it, airDate) }

    private fun local(season: Int, vararg episodes: Int) = episodes.map { season to it }

    @Test
    fun completeShowHasNoGaps() {
        val tmdb = season(1, 3) + season(2, 3)
        val gaps = SeriesHealth.gaps(local(1, 1, 2, 3) + local(2, 1, 2, 3), tmdb, listOf(1, 2, 3, 4), today)
        assertTrue(gaps.isEmpty())
    }

    @Test
    fun missingEpisodesBecomeRanges() {
        val tmdb = season(1, 8)
        val gaps = SeriesHealth.gaps(local(1, 1, 2, 3, 6, 8), tmdb, listOf(1), today)
        assertEquals(listOf(SeriesHealth.SeasonGap(1, listOf(4..5, 7..7), wholeSeason = false)), gaps)
    }

    @Test
    fun aSeasonTheProviderNeverAddedIsWhole() {
        val tmdb = season(1, 2) + season(2, 2) + season(3, 2)
        val gaps = SeriesHealth.gaps(local(1, 1, 2) + local(2, 1, 2), tmdb, SeriesHealth.seasonsToCheck(listOf(1, 2)), today)
        assertEquals(listOf(SeriesHealth.SeasonGap(3, listOf(1..2), wholeSeason = true)), gaps)
    }

    @Test
    fun freshAndUnairedEpisodesAreNotMissing() {
        val tmdb = season(1, 2) + listOf(TmdbEpisode(1, 3, "2026-12-15"), TmdbEpisode(1, 4, null)) +
            season(2, 4, airDate = "2027-02-01")
        assertTrue(SeriesHealth.gaps(local(1, 1, 2), tmdb, listOf(1, 2, 3), today).isEmpty())
    }

    @Test
    fun numberingThatDoesNotFitTmdbSaysNothing() {
        // Absolute numbering: the provider puts 40 episodes in season 1, TMDB has 4 seasons of 10.
        val tmdb = (1..4).flatMap { season(it, 10) }
        val gaps = SeriesHealth.gaps((1..30).map { 1 to it }, tmdb, listOf(1, 2, 3), today)
        assertTrue(gaps.isEmpty())
    }

    @Test
    fun specialsAreNeverJudged() {
        val tmdb = season(0, 5) + season(1, 2)
        val gaps = SeriesHealth.gaps(local(0, 9) + local(1, 1, 2), tmdb, listOf(1, 2, 3), today)
        assertTrue(gaps.isEmpty())
    }

    @Test
    fun seasonsToCheckLooksAheadAndStaysWithinTmdbsLimit() {
        assertEquals(listOf(1, 2, 3, 4, 5), SeriesHealth.seasonsToCheck(listOf(0, 1, 3)))
        val long = SeriesHealth.seasonsToCheck(listOf(30))
        assertEquals(SeriesHealth.MAX_SEASONS, long.size)
        assertEquals(32, long.last())
        assertTrue(SeriesHealth.seasonsToCheck(listOf(0)).isEmpty())
    }

    @Test
    fun wholeSeasonsNextToEachOtherMerge() {
        val gaps = listOf(
            SeriesHealth.SeasonGap(1, listOf(1..8), true),
            SeriesHealth.SeasonGap(2, listOf(1..8), true),
            SeriesHealth.SeasonGap(4, listOf(2..2), false),
            SeriesHealth.SeasonGap(6, listOf(1..8), true),
        )
        assertEquals(listOf(1..2, 6..6), SeriesHealth.wholeSeasonRanges(gaps))
    }
}
