package tv.own.owntv.features.discovery

import org.junit.Assert.*
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

class LivingShelfTest {
    private val now = 1_800_000_000_000L
    private val day = 24 * 60 * 60_000L
    private fun card(id: Long, addedAt: Long?) = DiscoveryCard(id, 1, "1:$id", MetadataType.MOVIE, "Item $id",
        null, 2025, addedAt, null, emptySet(), null)
    private fun folderRow(id: Long, addedAt: Long?, pinned: Boolean = false) = DiscoveryRow(DiscoveryKind.PROVIDER,
        listOf(card(id, addedAt)), folder = ProviderFolder(id, 1, "folder:$id", "Folder $id", "Source", id.toInt(), pinned))
    private fun row(kind: DiscoveryKind, genre: String? = null) = DiscoveryRow(kind, listOf(card(900, now)), genre)

    @Test fun liveRowsLeadAndStaleProviderListsSinkToTheEnd() {
        val imdb = folderRow(1, now - 400 * day)
        val fresh = folderRow(2, now - 3 * day)
        val unknown = folderRow(3, null)
        val rows = listOf(row(DiscoveryKind.FAVORITES), imdb, fresh, unknown, row(DiscoveryKind.TOP),
            row(DiscoveryKind.TRENDING), row(DiscoveryKind.RECENT), row(DiscoveryKind.RATED),
            row(DiscoveryKind.RECOMMENDED), row(DiscoveryKind.GENRE, "Drama"))
        val arranged = LivingShelf.arrange(rows, now)
        assertEquals(listOf("FAVORITES:null", "TOP:null", "TRENDING:null", "RECENT:null", "RECOMMENDED:null",
            "provider:folder:2", "provider:folder:3", "RATED:null", "GENRE:Drama", "provider:folder:1"), arranged.map { it.key })
        assertEquals(rows.size, arranged.size)
    }
    @Test fun foldersPlacedByHandStayRightAfterPersonalRowsEvenWhenStale() {
        val pinned = folderRow(1, now - 400 * day, pinned = true)
        val arranged = LivingShelf.arrange(listOf(row(DiscoveryKind.TOP), pinned, row(DiscoveryKind.HISTORY)), now)
        assertEquals(listOf("HISTORY:null", "provider:folder:1", "TOP:null"), arranged.map { it.key })
    }
    @Test fun tonightOnTvComesRightAfterWishesAndBeforeThePersonalRows() {
        val arranged = LivingShelf.arrange(listOf(row(DiscoveryKind.TOP), row(DiscoveryKind.HISTORY),
            row(DiscoveryKind.ON_AIR), row(DiscoveryKind.WISHED)), now)
        assertEquals(listOf("WISHED:null", "ON_AIR:null", "HISTORY:null", "TOP:null"), arranged.map { it.key })
    }
    @Test fun secondsAndVariantsCountTowardsFreshness() {
        val seconds = folderRow(1, (now - 2 * day) / 1000)
        assertFalse(LivingShelf.stale(seconds, now))
        val oldWithFreshVariant = folderRow(2, now - 400 * day).let { r ->
            r.copy(cards = listOf(r.cards.single().copy(variants = listOf(card(3, now - day))))) }
        assertFalse(LivingShelf.stale(oldWithFreshVariant, now))
        assertTrue(LivingShelf.stale(folderRow(4, now - 61 * day), now))
    }
    @Test fun childrensShelvesStayButComeLast() {
        val kidsFolder = DiscoveryRow(DiscoveryKind.PROVIDER, listOf(card(1, now)),
            folder = ProviderFolder(1, 1, "folder:1", "MOVIES: Swedish (Kids)", "Source", 0))
        val kidsTheme = DiscoveryRow(DiscoveryKind.THEME, listOf(card(2, now)), theme = ShelfTheme.SWEDISH_KIDS)
        val swedish = DiscoveryRow(DiscoveryKind.THEME, listOf(card(3, now)), theme = ShelfTheme.SWEDISH)
        val family = row(DiscoveryKind.GENRE, "Familj")
        val old = folderRow(4, now - 400 * day)
        val arranged = LivingShelf.arrange(listOf(kidsFolder, kidsTheme, row(DiscoveryKind.TOP), swedish, family, old), now)
        assertEquals(listOf(DiscoveryKind.TOP, DiscoveryKind.THEME, DiscoveryKind.PROVIDER), arranged.take(3).map { it.kind })
        assertEquals(setOf(kidsFolder, kidsTheme, family), arranged.drop(3).toSet())
        assertEquals(swedish, arranged[1]); assertEquals(old, arranged[2])
    }
}
