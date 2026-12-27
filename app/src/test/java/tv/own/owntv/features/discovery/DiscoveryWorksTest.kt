package tv.own.owntv.features.discovery

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

class DiscoveryWorksTest {
    private fun card(id: Long, name: String, year: Int?, added: Long = id, tmdb: Int? = null) =
        DiscoveryCard(id, 1, "1:$id", MetadataType.MOVIE, name, null, year, added, null, emptySet(), tmdb)

    private fun recent(vararg cards: DiscoveryCard): List<DiscoveryCard> {
        val acc = DiscoveryAccumulator(emptyList(), emptySet(), lens = CopyLens(listOf("sv")))
        cards.forEach(acc::add)
        return acc.rows().single { it.kind == DiscoveryKind.RECENT }.cards
    }

    @Test fun copiesOfOneFilmShareACardWithTheProfilesCopyInFront() {
        val row = recent(card(1, "4K| Pizza Night [2024]", 2024), card(2, "Pizza Night [Multi-Subs] [2024]", 2024),
            card(3, "SE| Pizza Night [2024]", 2024), card(4, "Other Film [2024]", 2024))
        assertEquals(2, row.size)
        val pizza = row.single { it.id != 4L }
        assertEquals(3L, pizza.id)
        assertEquals(setOf(1L, 2L), pizza.variants.map { it.id }.toSet())
    }

    @Test fun sameNameInAnotherYearOrWithoutYearStaysApart() {
        val row = recent(card(1, "Dune", 1984), card(2, "Dune", 2021), card(3, "Dune", null), card(4, "Dune", null))
        assertEquals(4, row.size)
    }

    @Test fun aVerifiedTmdbIdJoinsCopiesWhateverTheirNames() {
        val row = recent(card(1, "Pizza Night", 2024, tmdb = 77), card(2, "Pizzanatten", 2024, tmdb = 77))
        assertEquals(1, row.size)
        assertEquals(1, row.single().variants.size)
    }

    @Test fun aTmdbIdJoinsACopyWithoutYearToo() {
        val row = recent(card(1, "James Bond Octopussy [Multi-Subs]", null, tmdb = 700), card(2, "Octopussy [1983]", 1983, tmdb = 700))
        assertEquals(1, row.size)
    }

    @Test fun aGenreRowNeedsFourFilmsAndCountsCopiesOnce() {
        fun genreCard(id: Long, tmdb: Int) = DiscoveryCard(id, 1, "1:$id", MetadataType.MOVIE, "Film $id", null, null, id, null, setOf("Action"), tmdb)
        val thin = DiscoveryAccumulator(emptyList(), emptySet())
        thin.add(genreCard(1, 700)); thin.add(genreCard(2, 700)); thin.add(genreCard(3, 701))
        assertEquals(emptyList<DiscoveryRow>(), thin.rows().filter { it.kind == DiscoveryKind.GENRE })
        val full = DiscoveryAccumulator(emptyList(), emptySet())
        (1L..5L).forEach { full.add(genreCard(it, 700 + it.toInt())) }
        assertEquals(5, full.rows().single { it.kind == DiscoveryKind.GENRE }.cards.size)
    }
}
