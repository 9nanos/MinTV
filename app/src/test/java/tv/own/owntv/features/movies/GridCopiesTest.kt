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

    @Test fun theCopyCountLeavesOutCategoriesTheProfileCannotSee() {
        val (open, openArgs) = GridCopies.countQuery(listOf(1L, 2L), emptySet())
        assertFalse(open.contains("categoryId"))
        assertEquals(listOf<Any>(GridCopies.SIGNATURE_JOIN, 1L, 2L, GridCopies.NO_SIGNATURE), openArgs.toList())
        // A locked (PIN) category 30 and a hidden 40: their copies are out of the count, as they are out of the total.
        val (locked, lockedArgs) = GridCopies.countQuery(listOf(1L), setOf(30L, 40L))
        assertTrue(locked.endsWith("categoryId NOT IN (?,?))"))
        assertEquals(listOf<Any>(GridCopies.SIGNATURE_JOIN, 1L, GridCopies.NO_SIGNATURE, 30L, 40L), lockedArgs.toList())
        assertEquals(lockedArgs.size, locked.count { it == '?' })
    }

    @Test fun theSeriesGridCountsItsOwnTable() {
        val (sql, args) = GridCopies.countQuery(listOf(1L), setOf(30L), GridCopies.SERIES)
        assertTrue(sql.contains("FROM series WHERE"))
        assertEquals(args.size, sql.count { it == '?' })
        assertTrue(GridCopies.countQuery(listOf(1L), emptySet()).first.contains("FROM movies WHERE"))
        assertTrue(runCatching { GridCopies.countQuery(listOf(1L), emptySet(), "channels") }.isFailure)
    }
}
