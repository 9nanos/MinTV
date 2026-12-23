package tv.own.owntv.features.shell.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeriesPlaceTest {
    private fun part(title: String, current: Boolean = false, movieId: Long? = null) =
        MediaSeriesPart(title, 2000, null, movieId != null || current, false, current, movieId)

    @Test fun theOpenFilmsPlaceAndTheNextFilmTheProviderHas() {
        val parts = listOf(part("One", movieId = 1), part("Two", current = true), part("Three"), part("Four", movieId = 4))
        assertEquals(2 to 4, SeriesPlace.position(parts))
        assertEquals("Four", SeriesPlace.next(parts)?.title)
    }

    @Test fun nothingNextAtTheEndOrOutsideTheSeries() {
        assertNull(SeriesPlace.next(listOf(part("One", movieId = 1), part("Two", current = true))))
        assertNull(SeriesPlace.position(listOf(part("One", movieId = 1))))
        assertNull(SeriesPlace.next(listOf(part("One", movieId = 1))))
    }
}
