package tv.own.owntv.features.discovery

import org.junit.Assert.*
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.TrendingCandidate

class WishlistTest {
    private fun wish(id: Int, title: String, year: Int? = 2026) = WishItem(MetadataType.MOVIE, id, title, null, year, "/p$id.jpg", 1L)
    private fun candidate(id: Int, title: String, rank: Int) =
        TrendingCandidate(id, MetadataType.MOVIE, title, null, 2026, null, "/c$id.jpg", null, 7.5, 10.0, rank)
    private fun card(id: Long, name: String, tmdb: Int? = null, year: Int? = 2026) =
        DiscoveryCard(id, 1, "1:$id", MetadataType.MOVIE, name, null, year, null, null, emptySet(), tmdb)

    @Test fun codecRoundTripsAndRejectsUnsafeRows() {
        val items = listOf(wish(1, "Dune: Part Three"), wish(2, "Odyssey", null))
        assertEquals(items, WishlistCodec.decode(WishlistCodec.encode(items)))
        assertEquals(emptyList<WishItem>(), WishlistCodec.decode("not json"))
        val unsafe = """[{"type":"MOVIE","id":3,"title":"X","poster":"/../../etc"},{"type":"PERSON","id":4,"title":"Y"},{"type":"TV","id":0,"title":"Z"}]"""
        assertEquals(listOf(3), WishlistCodec.decode(unsafe).map { it.tmdbId })
        assertNull(WishlistCodec.decode(unsafe).single().posterPath)
    }
    @Test fun togglingAddsNewestFirstAndRemovesOnSecondPress() {
        val once = WishlistCodec.toggle(listOf(wish(1, "A")), wish(2, "B"))
        assertEquals(listOf(2, 1), once.map { it.tmdbId })
        assertEquals(listOf(1), WishlistCodec.toggle(once, wish(2, "B")).map { it.tmdbId })
    }
    @Test fun wishedTitleMovesToFoundRowTheMomentTheProviderHasIt() {
        val acc = DiscoveryAccumulator(listOf(candidate(10, "Trend A", 1), candidate(11, "Trend B", 2)), emptySet(),
            listOf(wish(1, "Dune: Part Three"), wish(2, "Odyssey")), showMissing = true)
        acc.add(card(100, "Dune: Part Three", tmdb = 1))
        acc.add(card(101, "Trend A", tmdb = 10))
        val rows = acc.rows().associateBy { it.kind }
        assertEquals(listOf(100L), rows.getValue(DiscoveryKind.WISHED).cards.map { it.id })
        assertTrue(rows.getValue(DiscoveryKind.WISHED).cards.single().wished)
        val missing = rows.getValue(DiscoveryKind.MISSING).cards
        assertEquals(listOf("tmdb:MOVIE:2", "tmdb:MOVIE:11"), missing.map { it.stableKey })
        assertEquals(listOf(true, false), missing.map { it.wished })
        assertTrue(missing.all { it.external && it.id < 0 })
        assertEquals("/c11.jpg", missing[1].toWish(5L)!!.posterPath)
    }
    @Test fun nameOnlyMatchNeedsTheSameYearAndKidsNeverSeeMissingTitles() {
        val acc = DiscoveryAccumulator(emptyList(), emptySet(), listOf(wish(1, "Odyssey", 2026)), showMissing = false)
        acc.add(card(1, "Odyssey", year = 1997))
        assertTrue(acc.rows().none { it.kind == DiscoveryKind.WISHED || it.kind == DiscoveryKind.MISSING })
        acc.add(card(2, "Odyssey", year = 2026))
        assertEquals(listOf(2L), acc.rows().single { it.kind == DiscoveryKind.WISHED }.cards.map { it.id })
    }
    @Test fun foundWishesLeadTheShelfAndMissingSitsAfterTrending() {
        fun row(kind: DiscoveryKind) = DiscoveryRow(kind, listOf(card(1, "x")))
        val arranged = LivingShelf.arrange(listOf(row(DiscoveryKind.HISTORY), row(DiscoveryKind.MISSING), row(DiscoveryKind.TRENDING),
            row(DiscoveryKind.WISHED), row(DiscoveryKind.TOP)), 0L)
        assertEquals(listOf(DiscoveryKind.WISHED, DiscoveryKind.HISTORY, DiscoveryKind.TOP, DiscoveryKind.TRENDING, DiscoveryKind.MISSING),
            arranged.map { it.kind })
    }
    @Test fun nowInLibraryLetsGoAfterFourteenDaysOrOnceSeen() {
        val day = 24 * 60 * 60_000L; val now = 100 * day
        val wishes = listOf(wish(1, "Old find").copy(foundAt = now - 15 * day), wish(2, "Fresh find").copy(foundAt = now - day),
            wish(3, "Seen"), wish(4, "New find"))
        val acc = DiscoveryAccumulator(emptyList(), emptySet(), wishes, now = now, seen = setOf(30L))
        acc.add(card(10, "Old find", tmdb = 1)); acc.add(card(20, "Fresh find", tmdb = 2))
        acc.add(card(30, "Seen", tmdb = 3)); acc.add(card(40, "New find", tmdb = 4))
        assertEquals(listOf(20L, 40L), acc.rows().single { it.kind == DiscoveryKind.WISHED }.cards.map { it.id })
        assertEquals(setOf(1, 2, 3, 4), acc.foundWishes())
        val stamped = WishlistCodec.markFound(wishes, acc.foundWishes(), now)
        assertEquals(listOf(now - 15 * day, now - day, now, now), stamped.map { it.foundAt })
        assertEquals(stamped, WishlistCodec.decode(WishlistCodec.encode(stamped)))
    }
    @Test fun searchOffersTwoFilmsAndTwoSeriesInTmdbOrderAndMarksWatched() {
        fun r(id: Int, type: MetadataType, title: String = "T$id") =
            tv.own.owntv.core.metadata.MetadataSearchResult(id, type, title, null, 2026, null, "/p.jpg", 1.0)
        val movies = listOf(r(1, MetadataType.MOVIE), r(1, MetadataType.MOVIE), r(2, MetadataType.MOVIE), r(3, MetadataType.MOVIE), r(0, MetadataType.MOVIE))
        val series = listOf(r(10, MetadataType.TV, " "), r(11, MetadataType.TV), r(12, MetadataType.TV), r(13, MetadataType.TV))
        val picked = WishSuggestions.pick(movies, series, listOf(wish(2, "T2")), 5L)
        assertEquals(listOf(1, 2, 11, 12), picked.map { it.item.tmdbId })
        assertEquals(listOf(false, true, false, false), picked.map { it.wished })
        assertEquals(MetadataType.TV, picked[2].item.type)
    }
    @Test fun aMissingTitleCarriesItsBackdropForTheHero() {
        val withBackdrop = TrendingCandidate(12, MetadataType.MOVIE, "Trend C", null, 2026, null, "/c12.jpg", "/b12.jpg", 7.5, 10.0, 1)
        val acc = DiscoveryAccumulator(listOf(withBackdrop, candidate(13, "Trend D", 2)), emptySet(), showMissing = true)
        val missing = acc.rows().single { it.kind == DiscoveryKind.MISSING }.cards
        assertEquals(listOf("https://image.tmdb.org/t/p/w780/b12.jpg", null), missing.map { it.backdrop })
    }
}
