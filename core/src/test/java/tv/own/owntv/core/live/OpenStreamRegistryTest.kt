package tv.own.owntv.core.live

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Recordings claim and release on worker threads while Multiview does it on the main thread. A lost
 * update left a ghost claim that refused tiles and recordings until the app restarted.
 */
class OpenStreamRegistryTest {

    private fun onThreads(threads: Int, each: Int, work: (Int) -> Unit) {
        val pool = Executors.newFixedThreadPool(threads)
        val start = CountDownLatch(1)
        repeat(threads) { t -> pool.execute { start.await(); repeat(each) { work(t) } } }
        start.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))
    }

    @Test
    fun `claims and releases from many threads leave nothing behind`() {
        val registry = OpenStreamRegistry()

        onThreads(threads = 8, each = 2_000) { t ->
            val claim = registry.claim(sourceId = t.toLong(), purpose = StreamPurpose.WATCHING)
            registry.release(claim)
        }

        assertEquals(emptyList<OpenStreamRegistry.Claim>(), registry.claims.value)
    }

    @Test
    fun `no claim is lost when many are taken at once`() {
        val registry = OpenStreamRegistry()

        onThreads(threads = 8, each = 1_000) { registry.claim(sourceId = 1, purpose = StreamPurpose.RECORDING) }

        assertEquals(8_000, registry.openOn(1).recording)
    }

    @Test
    fun `releasing twice is harmless`() {
        val registry = OpenStreamRegistry()
        val kept = registry.claim(1, StreamPurpose.WATCHING)
        val gone = registry.claim(1, StreamPurpose.RECORDING)

        registry.release(gone)
        registry.release(gone)

        assertEquals(listOf(kept), registry.claims.value)
    }
}
