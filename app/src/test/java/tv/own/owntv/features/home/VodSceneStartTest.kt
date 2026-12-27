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

    @Test fun tonightOnTvNoLongerRepeatsAPersonalTitleAboveMySeries() {
        val tonight = tv.own.owntv.features.discovery.SeriesAiring(1_000, 2_000, "Kanal 5")
        val rows = listOf(DiscoveryRow(DiscoveryKind.ON_AIR, listOf(card(7, "Example Deck").copy(airing = tonight),
            card(8, "Other Show").copy(airing = tonight), card(30, "Quiz Night").copy(airing = tonight)))) + page()
        val result = vodPage(rows, listOf(started))
        // My series leads; tonight keeps only what is not already there; the airings move onto the personal cards.
        assertEquals(listOf(DiscoveryKind.MINE, DiscoveryKind.ON_AIR, DiscoveryKind.RECENT), result.rows.map { it.kind })
        assertEquals(listOf(30L), result.rows[1].cards.map { it.id })
        assertEquals(tonight, result.rows[0].cards.single { it.id == 8L }.airing)
        assertEquals(tonight, result.airings[7L])
        // Focus and the scene start on the continue card at the head of My series.
        assertEquals(result.rows[0], vodMergedMine(result.rows, listOf(started)))
        assertEquals(7L, vodSceneStart(result.rows, listOf(started), MetadataType.TV)!!.first.id)
        // Each title once above the rest: continue card, My series, then tonight's other shows.
        val top = listOf(7L) + result.rows[0].cards.map { it.id } + result.rows[1].cards.map { it.id }
        assertEquals(top.distinct(), top)
    }

    @Test fun tonightOnTvWithOnlyPersonalTitlesDisappears() {
        val tonight = tv.own.owntv.features.discovery.SeriesAiring(1_000, 2_000, "Kanal 5")
        val rows = listOf(DiscoveryRow(DiscoveryKind.ON_AIR, listOf(card(7, "Example Deck").copy(airing = tonight)))) + page()
        assertEquals(listOf(DiscoveryKind.MINE, DiscoveryKind.RECENT), vodPage(rows, listOf(started)).rows.map { it.kind })
    }

    @Test fun withoutContinueTheSceneShowsTheFirstShelf() {
        val scene = vodSceneStart(page(), emptyList(), MetadataType.TV)!!
        assertEquals(8L, scene.first.id)
    }
}
