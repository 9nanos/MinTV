package tv.own.owntv.features.movies

/**
 * "1 h 52 min · slutar 22:47" on the film page (research idea 5): how much is left to watch, counted from
 * where the profile stopped, so the page can say when the film would end if started now.
 */
internal object FilmEnds {
    /** Past this share a film counts as seen ([playback_progress] ≥ 90 %): it starts over, from the top. */
    const val SEEN_SHARE = 0.9

    /**
     * Seconds left to watch: the whole film, or what remains after a resume point that is neither at the
     * start nor past [SEEN_SHARE]. [durationSecs] is the catalog's; the stored progress duration stands in
     * when the catalog has none. Null when no length is known.
     */
    fun remainingSecs(durationSecs: Int?, positionMs: Long?, progressDurationMs: Long?): Long? {
        val totalMs = durationSecs?.takeIf { it > 0 }?.let { it * 1000L }
            ?: progressDurationMs?.takeIf { it > 0 } ?: return null
        val at = positionMs?.takeIf { it > 0 && progressDurationMs != null && progressDurationMs > 0 &&
            it < progressDurationMs * SEEN_SHARE } ?: 0L
        val left = (totalMs - at).coerceAtLeast(0L)
        return if (left < 60_000L) null else left / 1000L
    }

    /** When a film with [remainingSecs] left ends if started at [nowMs], on the whole minute. */
    fun endsAtMs(nowMs: Long, remainingSecs: Long): Long {
        val end = nowMs + remainingSecs * 1000L
        return end - end % 60_000L + if (end % 60_000L >= 30_000L) 60_000L else 0L
    }
}
