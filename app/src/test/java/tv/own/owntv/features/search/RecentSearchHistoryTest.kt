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

    @Test
    fun `clear hides the whole list at once`() {
        val stored = listOf("News", "film")
        val hidden = RecentSearchHistory.hideAll(RecentSearchHistory.shown(stored, emptySet()))
        assertEquals(emptyList<String>(), RecentSearchHistory.shown(stored, hidden))
        // Case and whitespace in storage do not bring a hidden term back.
        assertEquals(emptyList<String>(), RecentSearchHistory.shown(listOf(" news ", "FILM"), hidden))
    }

    @Test
    fun `hidden terms are forgotten once storage is empty`() {
        val hidden = RecentSearchHistory.hideAll(listOf("news", "film"))
        assertEquals(hidden, RecentSearchHistory.settle(listOf("news", "film"), hidden))
        assertEquals(emptySet<String>(), RecentSearchHistory.settle(emptyList(), hidden))
        // After the clear is written a new search of an old term shows again.
        val after = RecentSearchHistory.settle(emptyList(), hidden)
        assertEquals(listOf("news"), RecentSearchHistory.shown(listOf("news"), after))
    }

    @Test
    fun `a term searched after a clear shows even before storage reports empty`() {
        val hidden = RecentSearchHistory.hideAll(listOf("news", "film"))
        val stored = listOf("sport")
        val settled = RecentSearchHistory.settle(stored, hidden)
        assertEquals(emptySet<String>(), settled)
        assertEquals(listOf("sport"), RecentSearchHistory.shown(stored, settled))
        assertEquals(listOf("sport"), RecentSearchHistory.shown(listOf("sport", "news"), hidden))
    }

    @Test
    fun `search opens on the field, never the lists`() {
        assertEquals(SearchOpenFocus.Field, SearchOpenFocus.on(focusOnOpen = true, lastFocusKey = null, showingResults = false))
        // A row key left over without its results (empty launcher) does not pull focus into a list.
        assertEquals(SearchOpenFocus.Field, SearchOpenFocus.on(focusOnOpen = true, lastFocusKey = "c12", showingResults = false))
        assertEquals(SearchOpenFocus.Row("c12"), SearchOpenFocus.on(focusOnOpen = true, lastFocusKey = "c12", showingResults = true))
        assertEquals(SearchOpenFocus.Stay, SearchOpenFocus.on(focusOnOpen = false, lastFocusKey = "c12", showingResults = true))
    }
}
