package tv.own.owntv.player

/**
 * Has playback that claims to be playing stopped moving? Fed once a tick with the clock, the position
 * and whether the user has it playing; answers true once the position has stood still for [stallMs]
 * while playing. A pause, or any movement of the position (a timestamp reset counts), restarts the count.
 *
 * Buffering does not restart it: a stream that "buffers" at one position for [stallMs] has stalled
 * too (this is what the catch-up watch has always done).
 *
 * Pure so that the rule is tested on its own ([StallClockTest]) and can guard more than catch-up later
 * (B23b: films and series after their start).
 */
internal class StallClock(private val stallMs: Long, startPositionMs: Long) {
    private var lastPositionMs = startPositionMs
    private var stillSinceMs: Long? = null

    /** How long the position has stood still while playing, as of the last [tick]. */
    var stillForMs: Long = 0L
        private set

    /** Returns true when the position has stood still for at least [stallMs] while playing. */
    fun tick(nowMs: Long, positionMs: Long, playing: Boolean): Boolean {
        if (positionMs != lastPositionMs || !playing) {
            lastPositionMs = positionMs
            stillSinceMs = null
            stillForMs = 0L
            return false
        }
        val since = stillSinceMs ?: nowMs.also { stillSinceMs = it }
        stillForMs = nowMs - since
        return stillForMs >= stallMs
    }
}
