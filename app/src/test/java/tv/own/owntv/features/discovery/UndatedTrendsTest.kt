package tv.own.owntv.features.discovery

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.TrendingCandidate

class UndatedTrendsTest {
    private fun candidate(id: Int, name: String, original: String? = null, type: MetadataType = MetadataType.MOVIE) =
        TrendingCandidate(id, type, name, original, 2025, null, null, null, 8.0, 100.0, id)
    private fun card(name: String, year: Int? = null, tmdb: Int? = null, type: MetadataType = MetadataType.MOVIE, added: Long? = NOW - 1000) =
        DiscoveryCard(1, 1, "1:1", type, name, null, year, added, null, emptySet(), tmdb)
    private val feed = listOf(candidate(7, "Pizza Night"), candidate(8, "Snöstormen", original = "The Snowstorm"))
    private val first = UndatedTrends.firstWords(feed)
    private companion object { const val NOW = 1_800_000_000_000L; const val SINCE = NOW - UndatedTrends.RECENT_MS }

    @Test fun anOldOrUndatedAdditionIsNot() {
        assertFalse(UndatedTrends.wanted(card("Pizza Night", added = SINCE - 1), feed, first, SINCE))
        assertFalse(UndatedTrends.wanted(card("Pizza Night", added = null), feed, first, SINCE))
        assertTrue(UndatedTrends.wanted(card("Pizza Night", added = (NOW - 1000) / 1000), feed, first, SINCE))
    }

    @Test fun anUndatedNameThatIsATrendingTitleIsLookedUp() {
        assertTrue(UndatedTrends.wanted(card("Pizza Night"), feed, first, SINCE))
        assertTrue(UndatedTrends.wanted(card("SE| Pizza Night [Multi-Subs]"), feed, first, SINCE))
        assertTrue(UndatedTrends.wanted(card("The Snowstorm"), feed, first, SINCE))
    }

    @Test fun datedMatchedOtherTypeAndSimilarNamesAreNot() {
        assertFalse(UndatedTrends.wanted(card("Pizza Night", year = 2024), feed, first, SINCE))
        assertFalse(UndatedTrends.wanted(card("Pizza Night [2019]"), feed, first, SINCE))
        assertFalse(UndatedTrends.wanted(card("Pizza Night", tmdb = 7), feed, first, SINCE))
        assertFalse(UndatedTrends.wanted(card("Pizza Night", type = MetadataType.TV), feed, first, SINCE))
        assertFalse(UndatedTrends.wanted(card("Pizza Nights"), feed, first, SINCE))
        assertFalse(UndatedTrends.wanted(card("Burger Night"), feed, first, SINCE))
        assertFalse(UndatedTrends.wanted(card("Pizza Night"), emptyList(), emptySet(), SINCE))
    }
}
