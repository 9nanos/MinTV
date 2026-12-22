package tv.own.owntv.features.movies

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FilmEndsTest {
    @Test fun aFreshFilmHasItsWholeLengthLeft() {
        assertEquals(7200L, FilmEnds.remainingSecs(7200, null, null))
        assertNull(FilmEnds.remainingSecs(null, null, null))
        assertNull(FilmEnds.remainingSecs(0, null, null))
    }

    @Test fun aHalfSeenFilmCountsFromWhereYouStopped() {
        // 2 h film, stopped at 1 h: 1 h left.
        assertEquals(3600L, FilmEnds.remainingSecs(7200, 3_600_000L, 7_200_000L))
        // No catalog length: the stored one stands in.
        assertEquals(1800L, FilmEnds.remainingSecs(null, 1_800_000L, 3_600_000L))
    }

    @Test fun aSeenFilmStartsOverFromTheTop() {
        assertEquals(7200L, FilmEnds.remainingSecs(7200, 7_000_000L, 7_200_000L))
    }

    @Test fun lessThanAMinuteLeftShowsNothing() {
        assertNull(FilmEnds.remainingSecs(50, null, null))
    }

    @Test fun theEndIsRoundedToTheWholeMinute() {
        val now = 60_000L * 16_666_667L + 20_000L // :20 into a minute
        assertEquals(now - 20_000L + 3_600_000L, FilmEnds.endsAtMs(now, 3600))
        assertEquals(now - 20_000L + 3_660_000L, FilmEnds.endsAtMs(now, 3640))
    }
}
