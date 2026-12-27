package tv.own.owntv.features.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.CollectionPart
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.MovieCollection

class FilmSeriesShelfTest {
    private val spy = MovieCollection(7, "Agent Collection", null, null, listOf(
        CollectionPart(1, "First Mission", null, 1962, null),
        CollectionPart(2, "Tomorrow Comes", null, 1997, null),
        CollectionPart(3, "Last Call", null, 2021, null),
    ))

    private fun card(id: Long, name: String, year: Int?, tmdb: Int?, completed: Boolean = false) =
        DiscoveryCard(id, 1, "1:$id", MetadataType.MOVIE, name, null, year, null, null, emptySet(), tmdb, completed)

    @Test fun theScanKeepsPartsByIdOrByTitleInTheirYear() {
        val wanted = FilmSeriesShelf.Wanted(listOf(spy))
        assertTrue(wanted.keeps(card(1, "Whatever", null, 2)))
        // A cached id that names no part does not hide the exact title in its year (beta 8: GoldenEye); the matcher decides.
        assertTrue(wanted.keeps(card(2, "Tomorrow Comes", 1997, 99)))
        assertTrue(wanted.keeps(card(3, "4K| Tomorrow Comes [1997]", 1997, null)))
        assertFalse(wanted.keeps(card(4, "Tomorrow Comes", 2005, null)))
        assertFalse(wanted.keeps(card(5, "Tomorrow Comes", null, null)))
        assertTrue(FilmSeriesShelf.Wanted(emptyList()).isEmpty)
    }

    @Test fun aRowListsEachPartOnceInReleaseOrderWithTheSeenMark() {
        val cards = listOf(
            card(30, "Last Call", 2021, 3),
            card(10, "First Mission", 1962, 1, completed = true),
            card(11, "First Mission [EN]", 1962, null),
            card(12, "Nothing", 2000, null),
        )
        val rows = FilmSeriesShelf.rows(listOf(spy), cards)
        assertEquals(1, rows.size)
        assertEquals("Agent", rows[0].label)
        assertEquals("collection:7", rows[0].key)
        // The whole series in release order, the seen one marked where it belongs (beta 8).
        assertEquals(listOf(10L, 30L), rows[0].cards.map { it.id })
        assertTrue(rows[0].cards[0].completed)
    }

    @Test fun noRowForOneFilmOrASeriesAlreadySeen() {
        assertTrue(FilmSeriesShelf.rows(listOf(spy), listOf(card(10, "First Mission", 1962, 1))).isEmpty())
        val seen = listOf(card(10, "First Mission", 1962, 1, true), card(20, "Tomorrow Comes", 1997, 2, true))
        assertTrue(FilmSeriesShelf.rows(listOf(spy), seen).isEmpty())
    }

    @Test fun missingFilmsFollowThePlayableOnesAndNeverReachAChildrensProfile() {
        val series = spy.copy(parts = spy.parts + CollectionPart(4, "Coming Soon", null, 2031, null) + CollectionPart(5, "Undated", null, null, null))
        val cards = listOf(card(10, "First Mission", 1962, 1), card(30, "Last Call", 2021, 3))
        val row = FilmSeriesShelf.rows(listOf(series), cards, showMissing = true, thisYear = 2026).single()
        assertEquals(listOf(10L, 30L, -2L), row.cards.map { it.id })
        val missing = row.cards.last()
        assertTrue(missing.external)
        assertEquals(2, missing.tmdbId)
        assertFalse(row.cards.take(2).any { it.external })
        assertFalse(missing.wished)
        // OK watched it: the card says "Bevakas" from the next build on.
        val watched = FilmSeriesShelf.rows(listOf(series), cards, showMissing = true, thisYear = 2026, wished = setOf(2)).single()
        assertTrue(watched.cards.last().wished)
        // A children's profile (showMissing false) sees only what it can play.
        assertEquals(listOf(10L, 30L), FilmSeriesShelf.rows(listOf(series), cards, showMissing = false).single().cards.map { it.id })
    }

    @Test fun theSeriesNameLeavesTheFilmsTitles() {
        assertEquals("A View To A Kill", FilmSeriesShelf.withoutSeries("James Bond A View To A Kill [Multi-Subs] [1985]", "James Bond"))
        assertEquals("Goldeneye", FilmSeriesShelf.withoutSeries("Goldeneye (1995)", "James Bond"))
        assertEquals("James Bond", FilmSeriesShelf.withoutSeries("James Bond", "James Bond"))
        assertEquals("Harry Potter", FilmSeriesShelf.withoutSeries("Harry Potter", "Harry Potter"))
        assertEquals("Spectre", FilmSeriesShelf.withoutSeries("James Bond: Spectre", "James Bond"))
    }
}
