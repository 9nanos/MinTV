package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeliveryWindowTest {
    /** [bps] bits per second, fed in 250 ms reads from [fromMs] to [toMs]. */
    private fun DeliveryWindow.feed(fromMs: Long, toMs: Long, bps: Long) {
        var t = fromMs
        while (t < toMs) { add(bps / 8 / 4, t); t += 250L }
    }

    @Test fun steadyStreamReadsItsOwnRate() {
        val w = DeliveryWindow()
        w.feed(0L, 60_000L, 8_000_000L)
        assertEquals(8_000_000L, w.bitsPerSecond(60_000L, 16_000L))
        assertEquals(8_000_000L, w.bitsPerSecond(60_000L, 56_000L, 16_000L))
    }

    @Test fun aSlowdownShowsInTheRecentSpanOnly() {
        val w = DeliveryWindow()
        w.feed(0L, 40_000L, 8_000_000L)
        w.feed(40_000L, 60_000L, 2_000_000L)
        assertEquals(2_000_000L, w.bitsPerSecond(60_000L, 16_000L))
        assertEquals(8_000_000L, w.bitsPerSecond(60_000L, 40_000L, 20_000L))
    }

    @Test fun nothingArrivingReadsZero() {
        val w = DeliveryWindow()
        w.feed(0L, 30_000L, 8_000_000L)
        assertEquals(0L, w.bitsPerSecond(50_000L, 16_000L))
    }

    @Test fun bucketsFromAnEarlierLapAreNotCounted() {
        val w = DeliveryWindow()
        w.feed(0L, 10_000L, 8_000_000L)
        // 64 s later the same slots come round again, empty.
        assertEquals(0L, w.bitsPerSecond(84_000L, 10_000L))
    }

    @Test fun clearForgetsTheLastChannel() {
        val w = DeliveryWindow()
        w.feed(0L, 30_000L, 8_000_000L)
        w.clear()
        assertEquals(0L, w.bitsPerSecond(30_000L, 16_000L))
    }

    @Test fun aSpanLongerThanTheWindowHasNoAnswer() {
        assertNull(DeliveryWindow().bitsPerSecond(200_000L, 120_000L))
    }
}
