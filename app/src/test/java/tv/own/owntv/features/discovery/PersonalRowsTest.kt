package tv.own.owntv.features.discovery

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

class PersonalRowsTest {
    private fun card(id: Long) = DiscoveryCard(id, 1, "1:$id", MetadataType.TV, "Show $id", null, 2020, null, null, emptySet(), null)
    private fun row(kind: DiscoveryKind, vararg ids: Long) = DiscoveryRow(kind, ids.map(::card))
    private fun shape(rows: List<DiscoveryRow>) = rows.map { it.kind to it.cards.map { c -> c.id } }

    @Test fun oneRowEachTitleOnceFavouritesBeforeHistoryAfterContinue() {
        val rows = listOf(row(DiscoveryKind.WISHED, 9), row(DiscoveryKind.FAVORITES, 1, 2, 3), row(DiscoveryKind.HISTORY, 1, 2, 6, 7),
            row(DiscoveryKind.TOP, 1))
        assertEquals(listOf(DiscoveryKind.WISHED to listOf(9L), DiscoveryKind.MINE to listOf(2L, 3L, 6L, 7L), DiscoveryKind.TOP to listOf(1L)),
            shape(PersonalRows.tidy(rows, resumed = setOf(1L))))
    }

    @Test fun aCutOffListKeepsShowAllOnTheMergedRow() {
        val full = DiscoveryRow(DiscoveryKind.FAVORITES, (1L..tv.own.owntv.features.home.PERSONAL_ROW_LIMIT.toLong()).map(::card))
        val mine = PersonalRows.tidy(listOf(full, row(DiscoveryKind.HISTORY, 40)), resumed = emptySet()).single()
        assertEquals(DiscoveryKind.FAVORITES, mine.showAllAs)
        val history = DiscoveryRow(DiscoveryKind.HISTORY, (1L..tv.own.owntv.features.home.PERSONAL_ROW_LIMIT.toLong()).map(::card))
        assertEquals(DiscoveryKind.HISTORY, PersonalRows.tidy(listOf(row(DiscoveryKind.FAVORITES, 40), history), emptySet()).single().showAllAs)
        assertEquals(null, PersonalRows.tidy(listOf(row(DiscoveryKind.FAVORITES, 1, 2)), emptySet()).single().showAllAs)
    }

    @Test fun theOneShowAlreadyInContinueLeavesNoRow() {
        val rows = listOf(row(DiscoveryKind.FAVORITES, 1), row(DiscoveryKind.HISTORY, 1), row(DiscoveryKind.RECENT, 5))
        assertEquals(listOf(DiscoveryKind.RECENT to listOf(5L)), shape(PersonalRows.tidy(rows, resumed = setOf(1L))))
    }
}
