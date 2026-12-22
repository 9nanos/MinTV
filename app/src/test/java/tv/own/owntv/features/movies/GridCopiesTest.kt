package tv.own.owntv.features.movies

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GridCopiesTest {
    @Test fun aFilmShowsOnceAndTheSameCopyStaysShown() {
        val copies = GridCopies()
        assertTrue(copies.keep(1, "examplefilm", 2001))
        assertFalse(copies.keep(2, "examplefilm", 2001))
        // The page with copy 1 is dropped and loaded again: it is still the shown one.
        assertTrue(copies.keep(1, "examplefilm", 2001))
        assertFalse(copies.keep(2, "examplefilm", 2001))
    }

    @Test fun withoutASignatureOrAYearNothingIsFolded() {
        val copies = GridCopies()
        assertTrue(copies.keep(1, "remake", null))
        assertTrue(copies.keep(2, "remake", null))
        assertTrue(copies.keep(3, "", 2001))
        assertTrue(copies.keep(4, "", 2001))
        // A remake in another year is another film.
        assertTrue(copies.keep(5, "remake", 1960))
        assertTrue(copies.keep(6, "remake", 2010))
    }

    @Test fun theMemoryIsBounded() {
        val copies = GridCopies(max = 2)
        assertTrue(copies.keep(1, "a", 2000)); assertTrue(copies.keep(2, "b", 2000)); assertTrue(copies.keep(3, "c", 2000))
        assertTrue(copies.keep(4, "c", 2000)) // past the bound: shown rather than wrongly hidden
    }

    /** The grid runs on a Chromecast: a whole 100 000-film catalog must fold in well under a frame per page. */
    @Test fun foldingIsCheapPerItem() {
        val copies = GridCopies()
        val names = Array(100_000) { "film${it / 3}" } // every film three times
        repeat(3) { for (i in names.indices) copies.keep(i.toLong(), names[i], 2000) } // warm-up
        val fresh = GridCopies()
        val start = System.nanoTime()
        var kept = 0
        for (i in names.indices) if (fresh.keep(i.toLong(), names[i], 2000)) kept++
        val perItemNs = (System.nanoTime() - start) / names.size
        assertEquals(33_334, kept)
        println("GridCopies: ${perItemNs} ns per item")
        assertTrue("$perItemNs ns per item", perItemNs < 5_000)
    }
}
