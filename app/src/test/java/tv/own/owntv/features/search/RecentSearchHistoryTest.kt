package tv.own.owntv.features.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecentSearchHistoryTest {

    @Test
    fun `blank and too short terms are ignored`() {
        val history = listOf("news")
        assertEquals(history, RecentSearchHistory.add(history, ""))
        assertEquals(history, RecentSearchHistory.add(history, "   "))
        assertEquals(history, RecentSearchHistory.add(history, null))
        assertEquals(history, RecentSearchHistory.add(history, " a "))
        assertNull(RecentSearchHistory.normalize("\t\n"))
    }

    @Test
    fun `terms are trimmed and inner whitespace collapsed`() {
        assertEquals("sky sports", RecentSearchHistory.normalize("  sky   sports \n"))
        assertEquals(listOf("sky sports"), RecentSearchHistory.add(emptyList(), "  sky   sports "))
    }

    @Test
    fun `newest term comes first`() {
        val h = RecentSearchHistory.add(RecentSearchHistory.add(emptyList(), "first"), "second")
        assertEquals(listOf("second", "first"), h)
    }

    @Test
    fun `a repeat moves to the top ignoring case`() {
        val h = RecentSearchHistory.add(listOf("news", "film", "sport"), "FILM")
        assertEquals(listOf("FILM", "news", "sport"), h)
    }

    @Test
    fun `history is capped at max keeping the newest`() {
        var h = emptyList<String>()
        (1..12).forEach { h = RecentSearchHistory.add(h, "term$it") }
        assertEquals(RecentSearchHistory.MAX, h.size)
        assertEquals("term12", h.first())
        assertEquals("term5", h.last())
    }

    @Test
    fun `trim cleans a stored list`() {
        val stored = listOf(" news ", "", "News", "x", "film", "film  ", "a b")
        assertEquals(listOf("news", "film", "a b"), RecentSearchHistory.trim(stored))
        assertEquals(listOf("news"), RecentSearchHistory.trim(stored, max = 1))
        assertEquals(emptyList<String>(), RecentSearchHistory.trim(stored, max = 0))
    }

    @Test
    fun `popular channels put recently watched first, then favourites, each once`() {
        val popular = popularOf(listOf(3, 1), listOf(1, 2, 4, 5), limit = 4) { it }
        assertEquals(listOf(3, 1, 2, 4), popular)
        assertEquals(emptyList<Int>(), popularOf(emptyList<Int>(), emptyList(), limit = 5) { it })
    }
}
