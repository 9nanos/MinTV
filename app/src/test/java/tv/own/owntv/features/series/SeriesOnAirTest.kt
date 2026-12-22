package tv.own.owntv.features.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesOnAirTest {
    private data class P(val title: String, val start: Long, val stop: Long)

    private fun next(name: String, items: List<P>, now: Long) =
        SeriesOnAir.next(name, items, { it.title }, { it.start }, { it.stop }, now)

    @Test
    fun queryDropsProviderTagsAndYear() {
        assertEquals("Vänner", SeriesOnAir.queryOf("SE| Vänner (1994)"))
        assertEquals("Bonusfamiljen", SeriesOnAir.queryOf("Bonusfamiljen [4K]"))
        assertNull(SeriesOnAir.queryOf("SE| X"))
    }

    @Test
    fun sameTitleOrTitleWithEpisodeNameMatches() {
        assertTrue(SeriesOnAir.matches("SE| Vänner (1994)", "Vänner"))
        assertTrue(SeriesOnAir.matches("Vänner", "VÄNNER: Den med flytten"))
        assertTrue(SeriesOnAir.matches("Bron", "Bron - Avsnitt 3"))
        assertTrue(SeriesOnAir.matches("Grey's Anatomy", "Greys Anatomy"))
    }

    @Test
    fun aLongerTitleNeverMatches() {
        assertFalse(SeriesOnAir.matches("Vänner", "Vänner och fiender"))
        assertFalse(SeriesOnAir.matches("Bron", "Bronsåldern"))
        assertFalse(SeriesOnAir.matches("Lost", "Lost in Space"))
    }

    @Test
    fun onNowBeatsLaterAndEndedIsSkipped() {
        val items = listOf(P("Bron", 500, 600), P("Bron", 50, 90), P("Bron", 80, 150), P("Bron", 300, 400))
        assertEquals(P("Bron", 80, 150), next("Bron", items, now = 100))
        assertEquals(P("Bron", 300, 400), next("Bron", items, now = 200))
        assertNull(next("Bron", items, now = 700))
        assertNull(next("Vänner", items, now = 100))
    }
}
