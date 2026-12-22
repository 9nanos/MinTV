package tv.own.owntv.core.sync

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.recording.RecordingActivityTracker

/**
 * The "updating…" pills read these trackers. Syncs run in parallel, so a lost removal, or a late
 * progress report after the end, left a pill on screen until the app restarted.
 */
class ActivityTrackerRaceTest {

    @Test
    fun `a progress report after the end does not bring the sync back`() {
        val tracker = EpgActivityTracker()
        tracker.started(7, "Playlist")
        tracker.finished(7)

        tracker.progress(7, channels = 10, programmes = 200)

        assertTrue(tracker.active.value.isEmpty())
    }

    @Test
    fun `parallel syncs that start and finish leave nothing running`() {
        val tracker = EpgActivityTracker()
        val pool = Executors.newFixedThreadPool(8)
        val go = CountDownLatch(1)
        repeat(8) { t ->
            pool.execute {
                go.await()
                repeat(2_000) {
                    val id = t * 10_000L + it
                    tracker.started(id, "p")
                    tracker.progress(id, channels = 1, programmes = 1)
                    tracker.finished(id)
                }
            }
        }
        go.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))

        assertEquals(emptyMap<Long, EpgActivityTracker.ActiveEpgSync>(), tracker.active.value)
    }

    @Test
    fun `recordings that end on other threads all leave the pill`() {
        val tracker = RecordingActivityTracker()
        val pool = Executors.newFixedThreadPool(8)
        val go = CountDownLatch(1)
        repeat(8) { t ->
            pool.execute { go.await(); repeat(2_000) { tracker.finished(t * 10_000L + it) } }
        }
        go.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS))

        assertTrue(tracker.active.value.isEmpty())
    }
}
