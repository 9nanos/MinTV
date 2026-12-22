package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.features.discovery.DiscoveryCard
import tv.own.owntv.features.discovery.DiscoveryKind
import tv.own.owntv.features.discovery.DiscoveryRow
import tv.own.owntv.features.discovery.PersonalRows

/**
 * Owner's beta-3 report: a series that is both started and a favourite stood three times at the top of
 * Serier (the scene, "Recently watched" and "Favourites"). Above the rest of the catalogue it must show once.
 */
class VodSceneStartTest {
    private fun card(id: Long, name: String) = DiscoveryCard(id, 1, "1:$id", MetadataType.TV, name, null, 2020, null, null, emptySet(), null)
    private val started = SmartResume(key = "episode:7", kind = SmartResumeKind.EPISODE, itemId = 70, seriesId = 7,
        title = "Example Deck S10E10", seriesTitle = "Example Deck", season = 10, episode = 10, playedAt = 2, position = 600_000, duration = 2_600_000)

    private fun page(): List<DiscoveryRow> = PersonalRows.tidy(listOf(
        DiscoveryRow(DiscoveryKind.FAVORITES, listOf(card(7, "Example Deck"), card(8, "Other Show"))),
        DiscoveryRow(DiscoveryKind.HISTORY, listOf(card(7, "Example Deck"), card(9, "Third Show"))),
        DiscoveryRow(DiscoveryKind.RECENT, listOf(card(20, "New Show")))), resumed = setOf(started.seriesId!!))

    @Test fun aStartedFavouriteShowsOnceAboveTheCatalogue() {
        val rows = page()
        val mine = rows.single { it.kind == DiscoveryKind.MINE }
        // The row leaves it out (its continue card leads the row instead) and there is no favourites or history row.
        assertEquals(listOf(8L, 9L), mine.cards.map { it.id })
        assertEquals(listOf(DiscoveryKind.MINE, DiscoveryKind.RECENT), rows.map { it.kind })
        // The scene shows the same continue title that focus starts on, not a second personal title.
        val scene = vodSceneStart(rows, listOf(started), MetadataType.TV)!!
        assertEquals(7L, scene.first.id)
        assertEquals("Example Deck", scene.first.name)
        // Titles at the top: scene and the row's lead are the same focused card; every other personal title once.
        val personal = listOf(scene.first.id) + mine.cards.map { it.id }
        assertEquals(personal.distinct(), personal)
    }

    @Test fun withoutContinueTheSceneShowsTheFirstShelf() {
        val scene = vodSceneStart(page(), emptyList(), MetadataType.TV)!!
        assertEquals(8L, scene.first.id)
    }
}
