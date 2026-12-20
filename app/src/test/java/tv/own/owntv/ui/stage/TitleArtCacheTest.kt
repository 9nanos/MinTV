package tv.own.owntv.ui.stage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleArtCacheTest {

    @Test
    fun aLogoCostsItsArgbBytes() {
        // 500 × 200 × 4 bytes = 400 000 bytes, rounded up to KiB.
        assertEquals(391, argbKib(500, 200))
    }

    @Test
    fun aTinyLogoStillCounts() {
        assertEquals(1, argbKib(1, 1))
        assertEquals(1, argbKib(0, 0))
    }

    @Test
    fun theCacheHoldsOnlyAFewDozenLogos() {
        // A typical 500 × 200 title logo: the cap keeps about 20 of them, not every title browsed.
        val logos = TITLE_ART_CACHE_KIB / argbKib(500, 200)
        assertTrue("$logos logos", logos in 10..40)
    }
}
