package tv.own.owntv.features.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

/** D10: Bevaka-listan sparas lokalt och läses tillbaka försiktigt; trasig data ger en tom eller rensad lista. */
class WishlistCodecTest {
    private fun wish(id: Int, type: MetadataType = MetadataType.MOVIE, found: Long? = null) =
        WishItem(type, id, "Titel $id", "Original $id", 2024, "/p$id.jpg", 1_000L + id, found)

    @Test fun `items survive a round trip`() {
        val items = listOf(wish(1), wish(2, MetadataType.TV, found = 5_000L), WishItem(MetadataType.MOVIE, 3, "Utan extra", null, null, null, 7L))
        assertEquals(items, WishlistCodec.decode(WishlistCodec.encode(items)))
    }

    @Test fun `broken or oversized data is an empty list`() {
        for (raw in listOf(null, "", "   ", "{", "{}", "null", "[1,", "[" + "\"x\",".repeat(60_000) + "\"x\"]")) {
            assertTrue(raw?.take(20), WishlistCodec.decode(raw).isEmpty())
        }
    }

    @Test fun `bad rows are dropped and the good ones kept`() {
        val raw = """[
            {"type":"MOVIE","id":1,"title":"Bra"},
            {"type":"EPISODE","id":2,"title":"Fel typ"},
            {"type":"MOVIE","id":0,"title":"Inget id"},
            {"type":"MOVIE","id":3,"title":"  "},
            "inte ett objekt",
            {"type":"MOVIE","id":1,"title":"Dubblett"},
            {"type":"TV","id":4,"title":"Serie","original":null,"poster":null,"year":1700}
        ]"""
        val items = WishlistCodec.decode(raw)
        assertEquals(listOf(1, 4), items.map { it.tmdbId })
        assertEquals("Bra", items[0].title)
        val tv = items[1]
        assertNull(tv.originalTitle); assertNull(tv.posterPath); assertNull(tv.year)
    }

    @Test fun `a poster path that is not a plain TMDB path is dropped`() {
        for (poster in listOf("../secret", "/a/../b.jpg", "https://example.invalid/x.jpg", "/a b.jpg", "")) {
            val raw = """[{"type":"MOVIE","id":1,"title":"T","poster":"$poster"}]"""
            assertNull(poster, WishlistCodec.decode(raw).single().posterPath)
        }
        assertEquals("/abc_1.jpg", WishlistCodec.decode("""[{"type":"MOVIE","id":1,"title":"T","poster":"/abc_1.jpg"}]""").single().posterPath)
    }

    @Test fun `the list is capped, toggled newest first and marks a found title once`() {
        val many = (1..150).map { wish(it) }
        assertEquals(WishlistCodec.MAX, WishlistCodec.decode(WishlistCodec.encode(many)).size)
        val list = WishlistCodec.toggle(listOf(wish(1)), wish(2))
        assertEquals(listOf(2, 1), list.map { it.tmdbId })
        assertEquals(listOf(1), WishlistCodec.toggle(list, wish(2)).map { it.tmdbId })
        val found = WishlistCodec.markFound(list, setOf(2), now = 10L)
        assertEquals(10L, found[0].foundAt); assertNull(found[1].foundAt)
        assertEquals(10L, WishlistCodec.markFound(found, setOf(2), now = 20L)[0].foundAt)
    }
}
