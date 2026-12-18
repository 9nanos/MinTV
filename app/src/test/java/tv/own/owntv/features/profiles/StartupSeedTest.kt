package tv.own.owntv.features.profiles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StartupSeedTest {
    private var now = 1_000L
    private val seed = StartupSeed<Long>(maxAgeMs = 5_000L, clock = { now })

    @Test fun emptySeedGivesNothing() = assertNull(seed.take())

    @Test fun freshValueIsHandedOutOnce() {
        seed.offer(7L)
        now += 300
        assertEquals(7L, seed.take())
        assertNull(seed.take())
    }

    @Test fun staleValueIsDropped() {
        seed.offer(7L)
        now += 5_001
        assertNull(seed.take())
        now += 1
        assertNull(seed.take())
    }

    @Test fun laterOfferReplacesEarlier() {
        seed.offer(1L)
        now += 4_000
        seed.offer(2L)
        now += 4_000
        assertEquals(2L, seed.take())
    }
}
