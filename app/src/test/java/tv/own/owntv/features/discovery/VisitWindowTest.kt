package tv.own.owntv.features.discovery

import org.junit.Assert.*
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

class VisitWindowTest {
    private val hour = 60 * 60_000L
    private fun card(id: Long, addedAt: Long?, completed: Boolean = false) = DiscoveryCard(id, 1, "1:$id", MetadataType.MOVIE,
        "Item $id", null, 2026, addedAt, null, emptySet(), null, completed)

    @Test fun firstVisitHasNoBaselineAndAnEveningKeepsTheSameRow() {
        val first = VisitWindow.advance(null, 100 * hour)
        assertNull(first.since)
        val sameEvening = VisitWindow.advance(VisitWindow(50 * hour, 100 * hour), 102 * hour)
        assertEquals(50 * hour, sameEvening.since)
        assertEquals(102 * hour, sameEvening.lastOpen)
        val nextDay = VisitWindow.advance(sameEvening, 120 * hour)
        assertEquals(102 * hour, nextDay.since)
    }
    @Test fun newSinceReplacesRecentNewestFirstAndSkipsSeenOrFutureDates() {
        val base = 1_800_000_000_000L; val now = base + 200 * hour; val since = base + 100 * hour
        val acc = DiscoveryAccumulator(emptyList(), emptySet(), now = now, since = since)
        acc.add(card(1, base + 90 * hour)); acc.add(card(2, base + 150 * hour)); acc.add(card(3, (base + 180 * hour) / 1000))
        acc.add(card(4, base + 160 * hour, completed = true)); acc.add(card(5, now + 100 * hour))
        val rows = acc.rows()
        assertEquals(listOf(3L, 2L), rows.single { it.kind == DiscoveryKind.NEW_SINCE }.cards.map { it.id })
        assertTrue(rows.none { it.kind == DiscoveryKind.RECENT })
    }
    @Test fun withoutAnythingNewTheRecentRowStays() {
        val base = 1_800_000_000_000L
        val acc = DiscoveryAccumulator(emptyList(), emptySet(), now = base + 200 * hour, since = base + 150 * hour)
        acc.add(card(1, base + 90 * hour))
        assertEquals(listOf(DiscoveryKind.RECENT), acc.rows().map { it.kind })
        assertEquals(listOf(DiscoveryKind.NEW_SINCE, DiscoveryKind.TOP),
            LivingShelf.arrange(listOf(DiscoveryRow(DiscoveryKind.TOP, listOf(card(1, 1))), DiscoveryRow(DiscoveryKind.NEW_SINCE, listOf(card(2, 1)))), 0).map { it.kind })
    }
    @Test fun newEpisodesOfAFollowedSeriesLeadTheWeekEvenFromBeforeTheVisit() {
        val base = 1_800_000_000_000L; val now = base + 200 * hour; val since = base + 190 * hour
        val acc = DiscoveryAccumulator(emptyList(), emptySet(), now = now, since = since)
        fun followed(id: Long, addedAt: Long) = card(id, addedAt).copy(type = MetadataType.TV, badge = PosterBadge.NewEpisodes(2))
        acc.add(card(1, base + 195 * hour))          // new since the visit
        acc.add(followed(2, base + 150 * hour))      // new episodes this week, before the visit
        acc.add(followed(3, base - 10 * 24 * hour))  // new episodes, but long ago: not this week
        assertEquals(listOf(2L, 1L), acc.rows().single { it.kind == DiscoveryKind.NEW_SINCE }.cards.map { it.id })
    }
}
