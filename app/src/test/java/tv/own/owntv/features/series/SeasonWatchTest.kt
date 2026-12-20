package tv.own.owntv.features.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.features.discovery.DiscoveryAccumulator
import tv.own.owntv.features.discovery.DiscoveryCard
import tv.own.owntv.features.discovery.DiscoveryKind

class SeasonWatchTest {
    private val now = 1_800_000_000_000L
    private val hour = 60 * 60_000L

    @Test fun togglesAndRoundTrips() {
        val on = SeasonWatchCodec.toggle(emptyList(), 7, 6, "Show", now)
        assertTrue(SeasonWatchCodec.watching(on, 7, 6))
        assertEquals(on, SeasonWatchCodec.decode(SeasonWatchCodec.encode(on)))
        assertTrue(SeasonWatchCodec.toggle(on, 7, 6, "Show", now).isEmpty())
        assertTrue(SeasonWatchCodec.decode("not json").isEmpty())
    }

    @Test fun staysBounded() {
        var items = emptyList<SeasonWatchItem>()
        for (id in 1L..40L) items = SeasonWatchCodec.toggle(items, id, 2, "S$id", now + id)
        assertEquals(SeasonWatchCodec.MAX, items.size)
        assertEquals(40L, items.first().seriesId)
    }

    @Test fun checksAtMostEverySixHoursAndStampsArrivals() {
        val items = SeasonWatchCodec.toggle(emptyList(), 7, 6, "Show", now)
        assertEquals(1, SeasonWatchCodec.due(items, now).size)
        val notYet = SeasonWatchCodec.checked(items, 7, setOf(1, 2, 3, 4, 5), now)
        assertTrue(SeasonWatchCodec.due(notYet, now + hour).isEmpty())
        assertEquals(1, SeasonWatchCodec.due(notYet, now + 7 * hour).size)
        val came = SeasonWatchCodec.checked(notYet, 7, setOf(1, 2, 3, 4, 5, 6), now + 7 * hour)
        assertEquals(mapOf(7L to 6), SeasonWatchCodec.arrivals(came, now + 8 * hour))
        assertFalse(SeasonWatchCodec.watching(came, 7, 6))
        assertTrue(SeasonWatchCodec.due(came, now + 20 * hour).isEmpty())
    }

    @Test fun arrivalsLeaveWhenOpenedOrAfterTwoWeeks() {
        val came = SeasonWatchCodec.checked(SeasonWatchCodec.toggle(emptyList(), 7, 6, "Show", now), 7, setOf(6), now)
        assertTrue(SeasonWatchCodec.arrivals(came, now + SeasonWatchCodec.FOUND_FOR_MS).isEmpty())
        assertTrue(SeasonWatchCodec.acknowledge(came, 7, now + hour).isEmpty())
        assertEquals(1, SeasonWatchCodec.acknowledge(came, 8, now + hour).size)
    }

    @Test fun anArrivedSeasonLeadsNuIDittBiblioteketEvenWhenTheShowWasSeen() {
        fun card(id: Long) = DiscoveryCard(id, 1, "1:$id", MetadataType.TV, "Show $id", null, 2020, null, null, emptySet(), null)
        val collector = DiscoveryAccumulator(emptyList(), emptySet(), seen = setOf(7L), arrivals = mapOf(7L to 6), now = now)
        collector.add(card(5)); collector.add(card(7))
        val row = collector.rows().single { it.kind == DiscoveryKind.WISHED }
        assertEquals(listOf(7L), row.cards.map { it.id })
        assertEquals(6, row.cards.single().arrivedSeason)
    }
}
