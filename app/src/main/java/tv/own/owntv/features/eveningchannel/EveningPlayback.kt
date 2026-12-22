package tv.own.owntv.features.eveningchannel

/**
 * C17: a film started from an evening channel is watched like a channel, joined somewhere in the
 * middle, so its position must not land in Continue Watching (or the launcher's Watch Next) as if
 * the user had stopped there. The channel marks the film just before it asks the movie player to
 * start it; the player takes the mark when it starts a film and then saves no resume position.
 *
 * A mark is for one start only: any start takes it (a different film clears it), and an old mark
 * whose start never came (the film was missing, the press was cancelled) expires after [TTL_MS],
 * so a later normal start of the same film still saves its position.
 */
internal class PendingChannelPlay {
    private data class Mark(val movieId: Long, val atMs: Long)

    @Volatile private var mark: Mark? = null

    fun mark(movieId: Long, nowMs: Long = System.currentTimeMillis()) {
        mark = Mark(movieId, nowMs)
    }

    /** Whether the start of [movieId] now comes from a channel. Always clears the mark. */
    @Synchronized
    fun take(movieId: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        val m = mark ?: return false
        mark = null
        return m.movieId == movieId && nowMs - m.atMs in 0..TTL_MS
    }

    companion object {
        const val TTL_MS = 10_000L
    }
}

/** The one the evening channels and the movie player share, for as long as the app runs. */
internal val EveningPlayback = PendingChannelPlay()
