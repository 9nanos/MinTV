package tv.own.owntv.player

/**
 * B23b: a film or an episode whose clock stops while it claims to be playing (not paused by the viewer)
 * used to sit on a frozen picture for good once [FilmWatchdog] had seen it start: nothing watched it
 * after that, and no error ever came. This watches the rest of the item with [StallClock] and answers
 * what to do on each tick.
 *
 * A stall reopens the item from where it stood, silently, on the same "Reconnect attempts" budget a
 * film that drops mid-stream uses ([FilmNetwork.nextReconnect]): one reopen by default, earned back by a
 * minute of playback since the last one. Once the budget is spent the watch ends and the picture is left
 * as it is (the viewer still has Back and the HUD), rather than reopening for the rest of the evening.
 *
 * Pure: the clock, the position and the budget are passed in, so the rule is tested on its own
 * ([FilmStallWatchTest]).
 */
internal class FilmStallWatch(startPositionMs: Long, private val stallMs: Long = STALL_MS) {
    private val clock = StallClock(stallMs, startPositionMs)

    sealed interface Step {
        data object Wait : Step
        /** Reopen at [positionMs]; [used] is the budget used after this reopen. */
        data class Reopen(val positionMs: Long, val used: Int) : Step
        /** Stalled with the budget spent: stop watching. */
        data object GiveUp : Step
    }

    /** How long the position has stood still while playing, as of the last [tick]. */
    val stillForMs: Long get() = clock.stillForMs

    /**
     * [receivingData]: bytes arrived from the network in the last moments. An engine that can tell
     * (ExoPlayer) passes it, and a film that is only buffering while data still comes in is then not
     * frozen: it is refilling, and reopening it would throw that refill away. mpv cannot tell and passes
     * false.
     */
    fun tick(nowMs: Long, positionMs: Long, playing: Boolean, used: Int, lastReopenAtPosMs: Long, budget: Int, receivingData: Boolean = false): Step {
        if (!clock.tick(nowMs, positionMs, playing && !receivingData)) return Step.Wait
        val next = FilmNetwork.nextReconnect(used, lastReopenAtPosMs, positionMs, budget) ?: return Step.GiveUp
        return Step.Reopen(positionMs, next)
    }

    companion object {
        /**
         * Longer than the archive's 10 s: a film's buffer is deep, and mpv keeps `pause=no` through a cache
         * refill, so a slow line refilling a 4K film must not count as frozen. 20 s with the clock still is
         * past any refill measured on the TV.
         */
        const val STALL_MS = 20_000L
    }
}
