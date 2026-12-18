package tv.own.owntv.features.more

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.model.MediaType

class FavouriteVodTest {
    private val movies = listOf(
        MovieEntity(id = 7, sourceId = 1, name = "Film", posterUrl = "p", streamUrl = "u"),
    )
    private val series = listOf(
        SeriesEntity(id = 7, sourceId = 1, name = "Show"),
    )

    @Test fun allShowsFilmsFirstThenShows() {
        val rows = favouriteVodRows(movies, series, showMovies = true, showSeries = true)
        assertEquals(listOf(MediaType.MOVIE, MediaType.SERIES), rows.map { it.type })
        assertEquals(listOf("Film", "Show"), rows.map { it.name })
        assertEquals(listOf("p", null), rows.map { it.posterUrl })
        assertTrue(rows[0].isMovie)
        assertFalse(rows[1].isMovie)
    }

    @Test fun sameIdAcrossTypesGivesDistinctKeys() {
        val keys = favouriteVodRows(movies, series, showMovies = true, showSeries = true).map { it.key }
        assertEquals(listOf("MOVIE7", "SERIES7"), keys)
    }

    @Test fun filtersPickOneKind() {
        assertEquals(listOf(MediaType.MOVIE), favouriteVodRows(movies, series, true, false).map { it.type })
        assertEquals(listOf(MediaType.SERIES), favouriteVodRows(movies, series, false, true).map { it.type })
        assertTrue(favouriteVodRows(movies, series, false, false).isEmpty())
    }
}
