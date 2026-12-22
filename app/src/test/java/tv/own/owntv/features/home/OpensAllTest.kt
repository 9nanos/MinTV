package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.features.discovery.DiscoveryCard
import tv.own.owntv.features.discovery.DiscoveryKind
import tv.own.owntv.features.discovery.DiscoveryRow

class OpensAllTest {
    private fun cards(n: Int) = List(n) {
        DiscoveryCard(it.toLong(), 1, "k$it", MetadataType.MOVIE, "Film $it", null, null, null, null, emptySet(), null)
    }

    @Test fun shortFavouritesHaveNoShowAll() = assertFalse(DiscoveryRow(DiscoveryKind.FAVORITES, cards(1)).opensAll())

    @Test fun fullFavouritesOpenAll() = assertTrue(DiscoveryRow(DiscoveryKind.FAVORITES, cards(PERSONAL_ROW_LIMIT)).opensAll())

    @Test fun shortHistoryHasNoShowAll() = assertFalse(DiscoveryRow(DiscoveryKind.HISTORY, cards(3)).opensAll())

    @Test fun myRowOpensAllOnlyWhenAListWasCutOff() {
        assertFalse(DiscoveryRow(DiscoveryKind.MINE, cards(30)).opensAll())
        assertTrue(DiscoveryRow(DiscoveryKind.MINE, cards(3), showAllAs = DiscoveryKind.FAVORITES).opensAll())
        assertEquals(tv.own.owntv.core.live.LiveKey.Favorites, vodShowAllKey(DiscoveryRow(DiscoveryKind.MINE, cards(3), showAllAs = DiscoveryKind.FAVORITES)))
    }

    @Test fun previewsNeverOpenAll() = assertFalse(DiscoveryRow(DiscoveryKind.RECENT, cards(30)).opensAll())
}
