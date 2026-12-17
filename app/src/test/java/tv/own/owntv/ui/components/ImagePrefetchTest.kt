package tv.own.owntv.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImagePrefetchTest {
    @Test fun downwardSkipsComposePrefetchRowThenTakesAhead() {
        // 6 columns, rows 0..2 visible (0..17): skip row 3 (18..23), warm rows 4..5.
        assertEquals(24..35, prefetchWindow(0..17, null, count = 1000, ahead = 12, skip = 6))
    }

    @Test fun downwardStopsAtTheEnd() {
        assertEquals(24..29, prefetchWindow(0..17, null, count = 30, ahead = 12, skip = 6))
        assertTrue(prefetchWindow(0..17, null, count = 20, ahead = 12, skip = 6).isEmpty())
    }

    @Test fun upwardWarmsAboveWhenTravellingUp() {
        assertEquals(30..41, prefetchWindow(48..65, previous = 54..71, count = 1000, ahead = 12, skip = 6))
        assertEquals(0..5, prefetchWindow(12..29, previous = 18..35, count = 1000, ahead = 12, skip = 6))
        assertTrue(prefetchWindow(0..17, previous = 6..23, count = 1000, ahead = 12, skip = 6).isEmpty())
    }

    @Test fun sameOrLaterFirstIndexCountsAsDownward() {
        assertEquals(24..35, prefetchWindow(0..17, previous = 0..11, count = 1000, ahead = 12, skip = 6))
    }

    @Test fun nothingWithoutItemsOrBudget() {
        assertTrue(prefetchWindow(IntRange.EMPTY, null, 100, 12, 6).isEmpty())
        assertTrue(prefetchWindow(0..5, null, 0, 12, 6).isEmpty())
        assertTrue(prefetchWindow(0..5, null, 100, 0, 6).isEmpty())
    }

    @Test fun recentUrlsSendsEachOnceAndForgetsTheOldest() {
        val r = RecentUrls(2)
        assertTrue(r.add("a"))
        assertFalse(r.add("a"))
        assertTrue(r.add("b"))
        assertTrue(r.add("c")) // evicts a
        assertTrue(r.add("a"))
        assertFalse(r.add("c"))
    }
}
