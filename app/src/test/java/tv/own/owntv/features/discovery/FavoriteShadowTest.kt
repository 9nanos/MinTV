package tv.own.owntv.features.discovery

import org.junit.Assert.*
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

class FavoriteShadowTest {
    private val hour = 60 * 60_000L
    private fun w(id: Int) = WishItem(MetadataType.MOVIE, id, "Film $id", null, 2020, "/p$id.jpg", 1L)

    @Test fun aFavoriteThatStaysMissingForAnHourBecomesALostWish() {
        val first = FavoriteShadow.reconcile(emptyList(), listOf(w(1), w(2)), setOf(1, 2), 0)
        assertEquals(listOf(1, 2), first.shadow.map { it.item.tmdbId })
        // Film 2 vanishes from favorites and from the whole catalog.
        val noticed = FavoriteShadow.reconcile(first.shadow, listOf(w(1)), setOf(1), 10 * 60_000)
        assertTrue(noticed.lost.isEmpty())
        assertEquals(10 * 60_000L, noticed.shadow.single { it.item.tmdbId == 2 }.missingSince)
        val confirmed = FavoriteShadow.reconcile(noticed.shadow, listOf(w(1)), setOf(1), 2 * hour)
        assertEquals(listOf(2), confirmed.lost.map { it.tmdbId })
        assertEquals(2 * hour, confirmed.lost.single().lostAt)
        assertEquals(listOf(1), confirmed.shadow.map { it.item.tmdbId })
    }
    @Test fun unfavoritingSomethingStillInTheCatalogIsForgottenNotLost() {
        val r = FavoriteShadow.reconcile(listOf(ShadowEntry(w(1)), ShadowEntry(w(2))), listOf(w(1)), setOf(1, 2), 5 * hour)
        assertTrue(r.lost.isEmpty())
        assertEquals(listOf(1), r.shadow.map { it.item.tmdbId })
    }
    @Test fun comingBackBeforeTheHourClearsTheMark() {
        val r = FavoriteShadow.reconcile(listOf(ShadowEntry(w(1), missingSince = 0)), listOf(w(1)), setOf(1), 30 * 60_000)
        assertNull(r.shadow.single().missingSince)
    }
    @Test fun aHalfWrittenCatalogDuringSyncChangesNothing() {
        val shadow = (1..8).map { ShadowEntry(w(it), missingSince = 0) }
        val r = FavoriteShadow.reconcile(shadow, emptyList(), emptySet(), 5 * hour)
        assertTrue(r.lost.isEmpty())
        assertEquals(shadow, r.shadow)
    }
    @Test fun shadowRoundTripsAndLostSurvivesTheWishCodec() {
        val entries = listOf(ShadowEntry(w(1)), ShadowEntry(w(2), missingSince = 7))
        assertEquals(entries, FavoriteShadow.decode(FavoriteShadow.encode(entries)))
        val lost = w(3).copy(lostAt = 9)
        assertEquals(lost, WishlistCodec.decode(WishlistCodec.encode(listOf(lost))).single())
        val acc = DiscoveryAccumulator(emptyList(), emptySet(), listOf(lost), showMissing = true)
        assertTrue(acc.rows().single { it.kind == DiscoveryKind.MISSING }.cards.single().lost)
    }
}
