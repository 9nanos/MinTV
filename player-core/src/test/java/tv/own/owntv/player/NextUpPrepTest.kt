package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NextUpPrepTest {
    private val hour = 60 * 60_000L

    private fun due(
        positionMs: Long,
        durationMs: Long = hour,
        isLive: Boolean = false,
        autoPlayNext: Boolean = true,
        cancelled: Boolean = false,
        stopsAtItemEnd: Boolean = false,
        hasNext: Boolean = true,
    ) = NextUpPrep.due(isLive, autoPlayNext, cancelled, stopsAtItemEnd, hasNext, durationMs, positionMs)

    @Test fun preparesOnlyDuringTheCredits() {
        assertFalse(due(positionMs = hour / 2))
        assertFalse(due(positionMs = hour - NextUpPrep.AHEAD_MS - 1))
        assertTrue(due(positionMs = hour - NextUpPrep.AHEAD_MS))
        assertTrue(due(positionMs = hour - 8_000L))
    }

    @Test fun nothingIsPreparedWhenNothingWillFollow() {
        val credits = hour - 20_000L
        assertFalse(due(credits, isLive = true))
        assertFalse(due(credits, autoPlayNext = false))
        assertFalse(due(credits, cancelled = true))
        assertFalse(due(credits, stopsAtItemEnd = true))
        assertFalse(due(credits, hasNext = false))
        assertFalse(due(credits, durationMs = 0L))
        assertFalse(due(positionMs = 0L))
        assertFalse(due(positionMs = 10_000L, durationMs = 30_000L))
    }

    @Test fun aPreparedAddressIsUsedOnlyForItsOwnItemWhileFresh() {
        val next = Any()
        val other = Any()
        val prepared = NextUpPrep.Prepared(next, "http://portal.example/play/ep2?token=a", atMs = 1_000L)
        assertEquals(prepared.url, NextUpPrep.take(prepared, next, nowMs = 31_000L))
        assertNull(NextUpPrep.take(prepared, other, nowMs = 31_000L))
        assertNull(NextUpPrep.take(prepared, next, nowMs = 1_000L + NextUpPrep.MAX_AGE_MS + 1))
        assertNull(NextUpPrep.take(prepared, next, nowMs = 0L))
        assertNull(NextUpPrep.take(null, next, nowMs = 31_000L))
    }

    @Test fun hostOfAStableUrl() {
        assertEquals("tv.example", NextUpPrep.hostOf("http://tv.example:8080/series/u/p/123.mkv"))
        assertEquals("cdn.example", NextUpPrep.hostOf("https://user:pw@cdn.example/a.m3u8"))
        assertEquals("[2001:db8::1]", NextUpPrep.hostOf("http://[2001:db8::1]:80/x.ts"))
        assertNull(NextUpPrep.hostOf("/local/file.mkv"))
        assertNull(NextUpPrep.hostOf("http:///x"))
    }
}
