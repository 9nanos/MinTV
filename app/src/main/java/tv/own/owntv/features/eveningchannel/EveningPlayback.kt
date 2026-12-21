package tv.own.owntv.features.eveningchannel

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Kvällens kanal, prototype part 3 (QA only): the player knows a film came from an evening channel.
 *
 * A session is the channel (its films and seed, so the tablå can be recomputed) plus the slot being
 * played. It is armed by the channel tile just before the film is started and adopted by the movie
 * player when that same film starts within [EveningRules.ARM_WINDOW_MS]. Every other movie start
 * clears it, as does "Watch from the start" in the player (from then on it is ordinary watching).
 */
internal data class EveningSession(val kind: EveningChannelKind, val films: List<EveningFilm>, val slot: EveningSlot)

/**
 * The process-wide holder. Not in Koin: nothing creates or reads it unless `BuildConfig.EVENING_CHANNELS`
 * is on, and it holds no Android state.
 */
internal object EveningPlayback {
    @Volatile private var pending: EveningSession? = null
    @Volatile private var armedAtMs: Long = 0L
    private val _active = MutableStateFlow<EveningSession?>(null)

    /** The session of the film playing now, if it was started from an evening channel. */
    val active: StateFlow<EveningSession?> = _active.asStateFlow()

    /** The channel tile is about to start [session]'s film. [nowMs] is a monotonic clock. */
    fun arm(session: EveningSession, nowMs: Long) {
        pending = session
        armedAtMs = nowMs
    }

    /** A movie is starting: it becomes the session if it is the armed film, otherwise there is none. */
    fun onMovieStart(movieId: Long, nowMs: Long): EveningSession? {
        val session = EveningRules.sessionAfterStart(pending, armedAtMs, movieId, nowMs)
        pending = null
        _active.value = session
        return session
    }

    fun end() {
        pending = null
        _active.value = null
    }
}

/** The session's rules, kept free of Android and of the player so they can be unit tested. */
internal object EveningRules {
    /** An armed session is adopted only by a movie start this soon after the tile press. */
    const val ARM_WINDOW_MS = 30_000L
    /** How often the player checks for the film's end while a session is on. */
    const val CHECK_MS = 2_000L
    /** Checks in a row with the position standing still at the end before the next film starts. */
    const val END_CHECKS = 2
    /** Checks in a row with the player on something else before the session is given up (about 30 s). */
    const val OFF_CHECKS = 15
    /** Same end tolerance as the player's own "reached the end": at most 8 s, at most a quarter of the item. */
    private const val END_TOLERANCE_MS = 8_000L
    /** Paused this close to the end counts as the end (ExoPlayer stops "playing" when the file ends). */
    private const val AT_END_MS = 1_500L

    fun sessionAfterStart(pending: EveningSession?, armedAtMs: Long, movieId: Long, nowMs: Long): EveningSession? =
        pending?.takeIf { it.slot.film.id == movieId && nowMs - armedAtMs in 0..ARM_WINDOW_MS }

    /** The film after the session's in the same tablå, starting where the current slot ends. */
    fun following(session: EveningSession): EveningSession? =
        EveningSchedule.at(session.films, session.kind.seed, session.slot.endMs)?.let { session.copy(slot = it.current) }

    /**
     * Whether a position and resume history may be written for [movieId]. Not while that film plays as
     * part of an evening channel: the channel's mid-film starting points are not where the user stopped,
     * and they would otherwise fill Continue Watching.
     */
    fun savesProgress(session: EveningSession?, movieId: Long): Boolean = session?.slot?.film?.id != movieId

    /**
     * One end check: the film is within the end tolerance and its position has not moved since the last
     * check. Paused by the user counts only right at the end; a stall while buffering never counts.
     */
    fun atEnd(durationMs: Long, previousPositionMs: Long, positionMs: Long, playing: Boolean, buffering: Boolean): Boolean {
        if (durationMs <= 0 || buffering || positionMs != previousPositionMs) return false
        if (positionMs < durationMs - minOf(END_TOLERANCE_MS, durationMs / 4)) return false
        return playing || positionMs >= durationMs - AT_END_MS
    }

    /** Time left of the film: from the player when it knows the length, else from the tablå's slot. */
    fun remainingMs(session: EveningSession, playerDurationMs: Long, positionMs: Long): Long {
        val length = if (playerDurationMs > 0) playerDurationMs else session.slot.durationMs
        return (length - positionMs).coerceAtLeast(0L)
    }

    /** What the player's info card shows: this film with [remainingMs] left, then the next in the tablå. */
    fun osdNow(session: EveningSession, remainingMs: Long): EveningNow? {
        val next = following(session) ?: return null
        return EveningNow(session.slot.endMs - remainingMs, session.slot, next.slot)
    }
}
