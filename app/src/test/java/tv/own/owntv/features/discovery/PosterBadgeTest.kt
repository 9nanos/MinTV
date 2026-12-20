package tv.own.owntv.features.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

/** Levande hyllor step 2 (F1): at most one mark per poster, and only when it is true. */
class PosterBadgeTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60_000
    private val since = now - 2 * day

    @Test fun titleAddedSinceTheLastVisitIsNew() {
        assertEquals(PosterBadge.New, PosterBadges.of(MetadataType.MOVIE, now - day, false, since, now, null))
    }

    @Test fun providerStampsInSecondsCount() {
        assertEquals(PosterBadge.New, PosterBadges.of(MetadataType.MOVIE, (now - day) / 1000, false, since, now, null))
    }

    @Test fun olderThanTheVisitOrAWeekIsNotNew() {
        assertNull(PosterBadges.of(MetadataType.MOVIE, since - 1, false, since, now, null))
        assertNull(PosterBadges.of(MetadataType.MOVIE, now - 8 * day, false, now - 30 * day, now, null))
    }

    @Test fun firstVisitWatchedOrFinishedTitlesHaveNoNewMark() {
        assertNull(PosterBadges.of(MetadataType.MOVIE, now - day, false, null, now, null))
        assertNull(PosterBadges.of(MetadataType.MOVIE, now - day, true, since, now, null))
        assertNull(PosterBadges.of(MetadataType.MOVIE, now - day, false, since, now, now - 3 * day))
    }

    @Test fun aStampFarInTheFutureIsNotNew() {
        assertNull(PosterBadges.of(MetadataType.MOVIE, now + 3 * day, false, since, now, null))
    }

    @Test fun followedSeriesThatGainedEpisodesSaysHowMany() {
        assertEquals(PosterBadge.NewEpisodes(3), PosterBadges.of(MetadataType.TV, now - day, false, since, now, now - 5 * day, newEpisodes = 3))
        // Episodes not cached since the last open: still "Nytt avsnitt", never zero.
        assertEquals(PosterBadge.NewEpisodes(1), PosterBadges.of(MetadataType.TV, now - day, false, since, now, now - 5 * day))
    }

    @Test fun followedSeriesWithNothingNewAndWatchedMoviesHaveNoMark() {
        assertNull(PosterBadges.of(MetadataType.TV, now - 6 * day, false, since, now, now - 5 * day, newEpisodes = 2))
        assertNull(PosterBadges.of(MetadataType.MOVIE, now - day, false, since, now, now - 5 * day))
    }
}
