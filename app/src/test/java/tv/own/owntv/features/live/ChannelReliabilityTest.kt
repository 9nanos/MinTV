package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.features.live.ReliabilityEvent.FAIL
import tv.own.owntv.features.live.ReliabilityEvent.HELD
import tv.own.owntv.features.live.ReliabilityEvent.STALL

class ChannelReliabilityTest {
    private val day = 24L * 60 * 60 * 1000
    private val t0 = 100 * day

    private fun marks(vararg e: Pair<Long, ReliabilityEvent>) = e.map { ReliabilityMark(it.first, it.second) }

    @Test
    fun failureWeighsTwiceAStallAndHeldIsCapped() {
        val m = marks(t0 to HELD, t0 + day to HELD, t0 + 2 * day to HELD, t0 + 3 * day to HELD, t0 + 4 * day to STALL)
        assertEquals(3 - 1, ChannelReliability.score(m, t0 + 5 * day))
        assertEquals(-2, ChannelReliability.score(marks(t0 to FAIL), t0 + 1))
        assertEquals(0, ChannelReliability.score(emptyList(), t0))
    }

    @Test
    fun oldMarksAreForgotten() {
        val m = marks(t0 to FAIL, t0 + 1 to FAIL)
        assertEquals(-4, ChannelReliability.score(m, t0 + 13 * day))
        assertEquals(0, ChannelReliability.score(m, t0 + 15 * day))
        assertEquals(listOf(ReliabilityMark(t0 + 15 * day, HELD)), ChannelReliability.record(m, t0 + 15 * day, HELD))
    }

    @Test
    fun heldIsWrittenOncePerGapAndHistoryIsBounded() {
        val once = ChannelReliability.record(emptyList(), t0, HELD)
        assertEquals(once, ChannelReliability.record(once, t0 + 60_000, HELD))
        assertEquals(2, ChannelReliability.record(once, t0 + ChannelReliability.HELD_GAP_MS, HELD).size)
        var m = emptyList<ReliabilityMark>()
        repeat(30) { m = ChannelReliability.record(m, t0 + it, STALL) }
        assertEquals(ChannelReliability.MAX_EVENTS, m.size)
        assertEquals(t0 + 29, m.last().atMs)
    }

    @Test
    fun verdictOnlyWhenClear() {
        assertEquals(ChannelReliability.Verdict.HOLDS, ChannelReliability.verdict(marks(t0 to HELD, t0 + day to HELD), t0 + day))
        assertNull(ChannelReliability.verdict(marks(t0 to HELD), t0))
        assertNull(ChannelReliability.verdict(marks(t0 to HELD, t0 + 1 to HELD, t0 + 2 to STALL), t0 + 3))
        assertNull(ChannelReliability.verdict(marks(t0 to FAIL), t0))
        assertEquals(ChannelReliability.Verdict.TROUBLED, ChannelReliability.verdict(marks(t0 to FAIL, t0 + 1 to STALL), t0 + 2))
    }

    @Test
    fun orderIsSteadiestFirstAndStableOnTies() {
        val scores = mapOf("a" to 0, "b" to -3, "c" to 0, "d" to 2)
        assertEquals(listOf("d", "a", "c", "b"), ChannelReliability.order(listOf("a", "b", "c", "d")) { scores.getValue(it) })
    }

    @Test
    fun encodeRoundTripsAndSkipsJunk() {
        val m = marks(t0 to HELD, t0 + 5 to FAIL, t0 + 9 to STALL)
        assertEquals(m, ChannelReliability.decode(ChannelReliability.encode(m)))
        assertEquals(marks(7L to FAIL), ChannelReliability.decode("x1,f7,h,,sabc"))
        assertEquals(emptyList<ReliabilityMark>(), ChannelReliability.decode(null))
    }

    @Test
    fun overflowForgetsTheLongestUnheard() {
        val seen = (0 until ChannelReliability.MAX_CHANNELS + 2).associate { "k$it" to it.toLong() }
        assertEquals(listOf("k0", "k1"), ChannelReliability.overflow(seen))
        assertEquals(emptyList<String>(), ChannelReliability.overflow(mapOf("a" to 1L)))
    }
}
