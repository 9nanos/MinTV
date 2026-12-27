package tv.own.owntv.features.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

class ShelfHideTest {
    private fun card(id: Long, category: Long?, external: Boolean = false, variants: List<DiscoveryCard> = emptyList()) =
        DiscoveryCard(id, 1, "1:film$id", MetadataType.MOVIE, "Film $id", null, 2000, null, null, emptySet(), null,
            categoryId = category, external = external, variants = variants)

    private val folder = ProviderFolder(20, 1, "1:locked", "Locked", "Source", 0)
    private val mine = DiscoveryRow(DiscoveryKind.MINE, listOf(card(1, 10), card(2, 20), card(3, null)))
    private val series = DiscoveryRow(DiscoveryKind.COLLECTION, listOf(card(4, 10), card(-5, null, external = true)), label = "Agent", collectionId = 7)
    private val onlyLocked = DiscoveryRow(DiscoveryKind.GENRE, listOf(card(6, 20)), genre = "Drama")
    private val lockedFolder = DiscoveryRow(DiscoveryKind.PROVIDER, listOf(card(7, 20)), folder = folder)
    private val shelf = DiscoveryShelf(listOf(mine, series, onlyLocked, lockedFolder), hero = DiscoveryHero(card(2, 20)))

    @Test fun aNewlyLockedCategoryLeavesAtOnceAndTheRestStaysInPlace() {
        val after = ShelfHide.without(shelf, hiddenCategoryIds = setOf(20L), hiddenItems = emptySet())
        assertEquals(listOf("MINE:null", "collection:7"), after.rows.map { it.key })
        assertEquals(listOf(1L, 3L), after.rows[0].cards.map { it.id })
        // An untouched row is the same object, so its focus and scroll stay where they were.
        assertSame(series, after.rows[1])
        assertNull(after.hero)
    }

    @Test fun aHiddenFilmAndAHiddenCopyGoButAMissingFilmIsNeverACategorysToHide() {
        val withCopy = DiscoveryShelf(listOf(DiscoveryRow(DiscoveryKind.RECENT, listOf(card(8, 10, variants = listOf(card(9, 20)))))))
        val after = ShelfHide.without(withCopy, setOf(20L), emptySet())
        assertEquals(emptyList<DiscoveryCard>(), after.rows.single().cards.single().variants)
        val hiddenOne = ShelfHide.without(shelf, emptySet(), setOf("1:film1", "1:film-5"))
        assertEquals(listOf(2L, 3L), hiddenOne.rows[0].cards.map { it.id })
        assertEquals(listOf(4L, -5L), hiddenOne.rows[1].cards.map { it.id })
    }

    @Test fun nothingHiddenChangesNothing() {
        assertSame(shelf, ShelfHide.without(shelf, emptySet(), emptySet()))
    }
}
