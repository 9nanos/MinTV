package tv.own.owntv.features.discovery

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataSearchResult
import tv.own.owntv.core.metadata.MetadataType

/** Bevaka a title that is not out yet, typed a little wrong. */
class WishLookupTest {
    private fun film(id: Int, title: String, original: String? = null, popularity: Double = 1.0) =
        MetadataSearchResult(id, MetadataType.MOVIE, title, original, 2026, null, "/p$id.jpg", popularity)

    /** A fake TMDB: finds titles whose words start with the searched one, never a misspelt word. */
    private class FakeTmdb(val titles: List<MetadataSearchResult>) {
        val asked = mutableListOf<String>()
        fun search(term: String): List<MetadataSearchResult> {
            asked += term
            val wanted = term.lowercase().split(' ')
            return titles.filter { t -> wanted.all { w -> t.title.lowercase().split(' ', ':').any { it.startsWith(w) } } }
        }
    }

    private val catalog = listOf(film(1, "The Odyssey", popularity = 50.0), film(2, "Odd Thomas"), film(3, "Dune: Part Three", popularity = 80.0))

    @Test fun aCorrectTitleIsOneSearch() = runBlocking {
        val tmdb = FakeTmdb(catalog)
        assertEquals(listOf(1), WishLookup.find("the odyssey") { tmdb.search(it) }.map { it.tmdbId })
        assertEquals(1, tmdb.asked.size)
    }

    @Test fun aMisspeltTitleStillFindsTheFilmMeant() = runBlocking {
        val tmdb = FakeTmdb(catalog)
        assertEquals(listOf(1), WishLookup.find("the odysey") { tmdb.search(it) }.map { it.tmdbId })
        assertEquals(listOf(3), WishLookup.find("dune part thre") { FakeTmdb(catalog).search(it) }.map { it.tmdbId })
    }

    @Test fun aWrongGuessIsNotOfferedAndTheSearchesStayFew() = runBlocking {
        val tmdb = FakeTmdb(catalog)
        // "odd" matches Odd Thomas by its start, but the titles are not alike: nothing rather than the wrong film.
        assertTrue(WishLookup.find("oddysey xyz") { tmdb.search(it) }.none { it.tmdbId == 2 })
        assertTrue(tmdb.asked.size <= 1 + WishLookup.MAX_FALLBACKS)
    }

    @Test fun theOriginalTitleCountsToo() {
        val translated = film(9, "Οδύσσεια", original = "The Odyssey")
        assertTrue(WishLookup.likeness("the odysey", translated) >= WishLookup.CLOSE_ENOUGH)
    }
}
