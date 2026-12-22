package tv.own.owntv.player

/**
 * "Nästa avsnitt utan väntan": while the end credits roll, the next queue item's playable URL is
 * minted in advance, so the automatic advance (or "Play now" on the countdown card) loads at once
 * instead of first waiting for the portal.
 *
 * Only the ADDRESS is prepared — a short portal request (Stalker `create_link`), never the stream.
 * Opening the next stream early would hold a second connection while the current one still plays,
 * and providers cap concurrent connections (often at one); it would also put a second demuxer and
 * its buffers on a 2 GB device. A held string costs nothing.
 *
 * Items with a stable URL (M3U/Xtream) have nothing to mint; for those only the host name is
 * looked up early, which reaches DNS and never the provider.
 */
internal object NextUpPrep {
    /** How long before the end the address is fetched: inside the countdown card's 30 s window,
     *  early enough that a slow portal still answers before the advance at duration − 8 s. */
    const val AHEAD_MS = 40_000L

    /** A prepared address older than this is not trusted. A `create_link` URL lives for hours, but
     *  a token minted long ago (the viewer paused on the credits) is cheaper to mint again than to
     *  fail on; the reconnect provider would re-resolve anyway, only slower. */
    const val MAX_AGE_MS = 5 * 60_000L

    /** Whether the next item should be prepared now. */
    fun due(
        isLive: Boolean,
        autoPlayNext: Boolean,
        cancelled: Boolean,
        stopsAtItemEnd: Boolean,
        hasNext: Boolean,
        durationMs: Long,
        positionMs: Long,
    ): Boolean {
        if (isLive || !autoPlayNext || cancelled || stopsAtItemEnd || !hasNext) return false
        if (durationMs <= 0L || positionMs <= 0L) return false
        // A very short item would be "due" from its first second: preparing is harmless, but a clip
        // shorter than the window gains nothing from it either.
        if (durationMs <= AHEAD_MS) return false
        return durationMs - positionMs in 0L..AHEAD_MS
    }

    /** The prepared address for [item], if it was prepared for that very item and is still fresh. */
    fun <T : Any> take(prepared: Prepared<T>?, item: T, nowMs: Long): String? {
        if (prepared == null || prepared.item !== item) return null
        if (nowMs - prepared.atMs !in 0L..MAX_AGE_MS) return null
        return prepared.url
    }

    /** The host of a stable URL, for an early DNS lookup; null when there is none worth looking up. */
    fun hostOf(url: String): String? =
        runCatching { java.net.URI(url).host }.getOrNull()?.takeIf { it.isNotBlank() }

    data class Prepared<T : Any>(val item: T, val url: String, val atMs: Long)
}
