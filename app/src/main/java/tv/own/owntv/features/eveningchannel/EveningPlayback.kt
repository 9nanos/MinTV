package tv.own.owntv.features.eveningchannel

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tv.own.owntv.core.settings.PlayerDpadUpDownAction
import tv.own.owntv.core.settings.PlayerRemoteOptions
import tv.own.owntv.player.zapDirection

/**
 * Kvällens kanal, prototype part 3 (QA only): the player knows a film came from an evening channel.
 *
 * A session is the channel (its films and seed, so the tablå can be recomputed) plus the slot being
 * played. It is armed by the channel tile just before the film is started and adopted by the movie
 * player when that same film starts within [EveningRules.ARM_WINDOW_MS]. Every other movie start
 * clears it, as does "Watch from the start" in the player (from then on it is ordinary watching).
 */
internal data class EveningSession(
    val kind: EveningChannelKind,
    val films: List<EveningFilm>,
    val slot: EveningSlot,
    val decade: Int = 0,
    /** The channels next to this one, in the tab's order, for zapping with CH+/CH− in the player (part 4). */
    val lineup: List<EveningChannel> = emptyList(),
) {
    val key: String get() = kind.keyFor(decade)
    val seed: Long get() = kind.seedFor(decade)

    companion object {
        fun of(channel: EveningChannel, slot: EveningSlot, lineup: List<EveningChannel>) =
            EveningSession(channel.kind, channel.films, slot, channel.decade, lineup)
    }
}

/** Where a zap lands: the new channel's session and how far into its film to start. */
internal data class EveningZap(val session: EveningSession, val positionMs: Long)

/**
 * The process-wide holder. Not in Koin: nothing creates or reads it unless `BuildConfig.EVENING_CHANNELS`
 * is on, and it holds no Android state.
 */
internal object EveningPlayback {
    @Volatile private var pending: EveningSession? = null
    @Volatile private var armedAtMs: Long = 0L
    private val _active = MutableStateFlow<EveningSession?>(null)
    private val _lastPlayedKey = MutableStateFlow<String?>(null)

    /** The key of the channel whose film played last (zapped-to included), so the tab can focus it on return. */
    val lastPlayedKey: StateFlow<String?> = _lastPlayedKey.asStateFlow()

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
        if (session != null) _lastPlayedKey.value = session.key
        return session
    }

    /** What a zap starts from: a session armed moments ago (a zap still starting its film), else the active one. */
    fun latest(nowMs: Long): EveningSession? =
        pending?.takeIf { nowMs - armedAtMs in 0..EveningRules.ARM_WINDOW_MS } ?: _active.value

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
        EveningSchedule.at(session.films, session.seed, session.slot.endMs)?.let { session.copy(slot = it.current) }

    /** Whether CH+/CH− can zap from [session]: another channel to go to. */
    fun canZap(session: EveningSession): Boolean = EveningChannels.neighbour(session.lineup, session.key, 1) != null

    /**
     * CH+/CH− while [session] plays: the next (+1) or previous (-1) channel of its lineup, tuned in at
     * [atMs] like a tile press (its film on now, at the computed position), with the same lineup.
     */
    fun zap(session: EveningSession, delta: Int, atMs: Long): EveningZap? {
        val target = EveningChannels.neighbour(session.lineup, session.key, delta) ?: return null
        val on = EveningSchedule.at(target.films, target.seed, atMs) ?: return null
        return EveningZap(EveningSession.of(target, on.current, session.lineup), on.positionMs)
    }

    /**
     * Part 8: D-pad Up/Down in the film player while [sessionActive] (an evening session with another
     * channel to go to) and the controls are hidden zap like CH+/CH− do on live TV: Up the next channel
     * (+1), Down the previous (-1), through [zapDirection] so "Swap channel up/down" applies, and only when
     * the "D-pad up/down" player-button setting is "Change channel". Null leaves the key to the player
     * as before: the controls are showing, no session, another key, or another setting.
     */
    fun zapForKey(keyCode: Int, hudVisible: Boolean, sessionActive: Boolean, options: PlayerRemoteOptions): Int? {
        if (hudVisible || !sessionActive || options.dpadUpDown != PlayerDpadUpDownAction.ZAP) return null
        return when (keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_UP -> zapDirection(up = true, options)
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> zapDirection(up = false, options)
            else -> null
        }
    }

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
