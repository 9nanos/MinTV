package tv.own.owntv.features.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

/** Beta 6: OK on a title the provider lacks seemed to do nothing until a full rebuild. The mark shows at once. */
class WishMarkedAtOnceTest {
    private fun missing(tmdb: Int, wished: Boolean = false) = DiscoveryCard(-tmdb.toLong(), -1, "tmdb:MOVIE:$tmdb", MetadataType.MOVIE,
        "Film $tmdb", null, 2020, null, null, emptySet(), tmdb, external = true, wished = wished)
    private fun owned(id: Long) = DiscoveryCard(id, 1, "1:$id", MetadataType.MOVIE, "Egen $id", null, 2020, null, null, emptySet(), null)

    @Test fun okOnAMissingTitleMarksItInEveryRowAtOnce() {
        val shelf = DiscoveryShelf(listOf(
            DiscoveryRow(DiscoveryKind.MISSING, listOf(missing(1), missing(2))),
            DiscoveryRow(DiscoveryKind.COLLECTION, listOf(owned(10), missing(1)), collectionId = 7),
        ))
        val marked = ShelfWishMarks.apply(shelf, mapOf("tmdb:MOVIE:1" to true))
        assertEquals(listOf(true, false), marked.rows[0].cards.map { it.wished })
        assertEquals(listOf(false, true), marked.rows[1].cards.map { it.wished })
        // A second OK takes the mark off again.
        val off = ShelfWishMarks.apply(marked, mapOf("tmdb:MOVIE:1" to false))
        assertEquals(listOf(false, false), off.rows[0].cards.map { it.wished })
    }

    @Test fun ownedCardsAndAnEmptyMarkListAreLeftAlone() {
        val shelf = DiscoveryShelf(listOf(DiscoveryRow(DiscoveryKind.MISSING, listOf(owned(10)))))
        assertSame(shelf, ShelfWishMarks.apply(shelf, emptyMap()))
        assertEquals(false, ShelfWishMarks.apply(shelf, mapOf("1:10" to true)).rows[0].cards.single().wished)
    }

    @Test fun searchSuggestionsAreReMarkedWithoutAskingTmdbAgain() {
        val item = WishItem(MetadataType.TV, 5, "Serie", null, 2024, null, 1L)
        val shown = listOf(WishSuggestion(item, wished = false))
        assertEquals(listOf(true), WishSuggestions.marked(shown, listOf(item)).map { it.wished })
        assertEquals(listOf(false), WishSuggestions.marked(shown, emptyList()).map { it.wished })
    }
}
