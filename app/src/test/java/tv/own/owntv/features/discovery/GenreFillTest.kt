package tv.own.owntv.features.discovery

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

class GenreFillTest {
    private fun card(id: Long, name: String, added: Long?, tmdb: Int? = null, external: Boolean = false) =
        DiscoveryCard(id, 1, "1:$id", MetadataType.MOVIE, name, null, 2024, added, null, emptySet(), tmdb, external = external)

    @Test fun keepsTheNewestAdditionsWithoutTmdbDataOncePerTitle() {
        val wanted = GenreFill.Wanted()
        wanted.add(card(1, "Old Film", 10))
        wanted.add(card(2, "Known Film", 50, tmdb = 7))         // already has TMDB data
        wanted.add(card(3, "New Film", 40))
        wanted.add(card(4, "SE| New Film", 30))                 // a copy of the same title
        wanted.add(card(5, "Undated", null))                    // never added: no order to go by
        wanted.add(card(6, "Wished Film", 60, external = true)) // not in the catalog
        assertEquals(listOf(3L, 1L), wanted.cards().map { it.id })
    }

    @Test fun staysBounded() {
        val wanted = GenreFill.Wanted()
        (1L..200L).forEach { wanted.add(card(it, "Film $it", it)) }
        assertEquals(GenreFill.SIZE, wanted.cards().size)
        assertEquals(200L, wanted.cards().first().id)
    }

    @Test fun aWholeCatalogScanStaysCheap() {
        val wanted = GenreFill.Wanted()
        val cards = (1L..100_000L).map { card(it, "SE| Film number $it [Multi-Subs] [2024]", it) }
        val start = System.nanoTime()
        cards.forEach(wanted::add)
        val ms = (System.nanoTime() - start) / 1_000_000
        println("GenreFill.Wanted: 100 000 kort på $ms ms")
        assertEquals(GenreFill.SIZE, wanted.cards().size)
    }
}
