package tv.own.owntv.features.discovery

import org.junit.Assert.*
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

class ShelfVarietyTest {
    private fun card(id: Long, tmdb: Int = id.toInt()) =
        DiscoveryCard(id, 1, "1:$id", MetadataType.MOVIE, "Film $id", null, 2020, id, null, emptySet(), tmdb)
    private fun row(kind: DiscoveryKind, vararg ids: Long, genre: String? = null) = DiscoveryRow(kind, ids.map { card(it) }, genre)

    @Test fun composedRowsSkipWhatAnEarlierRowShows() {
        val varied = ShelfVariety.vary(listOf(
            row(DiscoveryKind.MINE, 1), row(DiscoveryKind.TOP, 2, 3),
            row(DiscoveryKind.GENRE, 1, 2, 4, 5, 6, 7, genre = "Action"),
            row(DiscoveryKind.GENRE, 4, 5, 8, 9, 10, 11, genre = "Thriller")))
        assertEquals(listOf(4L, 5L, 6L, 7L), varied.single { it.genre == "Action" }.cards.map { it.id })
        assertEquals(listOf(8L, 9L, 10L, 11L), varied.single { it.genre == "Thriller" }.cards.map { it.id })
    }

    @Test fun aRowLeftThinIsDroppedButNewArrivalsAndProviderFoldersStay() {
        val folder = DiscoveryRow(DiscoveryKind.PROVIDER, listOf(card(1), card(2)),
            folder = ProviderFolder(9, 1, "folder:9", "IMDb Top 250", "Source", 0))
        val varied = ShelfVariety.vary(listOf(row(DiscoveryKind.TOP, 1, 2, 3), folder,
            row(DiscoveryKind.RECENT, 1, 2, 3, 4), row(DiscoveryKind.RATED, 1, 2, 3, 4, 5)))
        assertEquals(listOf(1L, 2L), varied.single { it.kind == DiscoveryKind.PROVIDER }.cards.map { it.id })
        assertEquals(listOf(1L, 2L, 3L, 4L), varied.single { it.kind == DiscoveryKind.RECENT }.cards.map { it.id })
        assertTrue(varied.none { it.kind == DiscoveryKind.RATED })
    }

    @Test fun copiesCountAsTheSameWork() {
        val varied = ShelfVariety.vary(listOf(DiscoveryRow(DiscoveryKind.TOP, listOf(card(1, tmdb = 50))),
            DiscoveryRow(DiscoveryKind.GENRE, listOf(card(2, tmdb = 50), card(3), card(4), card(5), card(6)), "Drama")))
        assertEquals(listOf(3L, 4L, 5L, 6L), varied.single { it.kind == DiscoveryKind.GENRE }.cards.map { it.id })
    }
}
