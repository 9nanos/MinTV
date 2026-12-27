package tv.own.owntv.features.live

import tv.own.owntv.player.PlaybackFailure

/**
 * Osynlig reservström (vision 2027, idé 3). When a live channel's stream fails, MinTV tunes one of the
 * same channel's other versions ([tv.own.owntv.core.live.ChannelVersions]: same guide channel or same
 * cleaned name, never another country, hidden and locked channels already left out) and says so in a
 * small label, instead of leaving an error on screen.
 *
 * Safe by design:
 * - Only failures that belong to the stream itself switch. A lost connection (the network, not the
 *   stream) and decoder trouble (the device) never do: another stream would fail the same way. The
 *   exception is a lost connection while the box is online ([switchesWhenOnline], B30).
 * - At most [MAX_HOPS] switches per channel the user chose. A pick of any other channel starts over.
 * - It remembers which version held for a channel this session and tries that one first next time.
 * - Prototype: on by default only in the QA build ([enabledByDefault]).
 */
internal object ReserveStream {
    const val MAX_HOPS = 2
    /** The error must stand this long: the engine's own fallback (Exo → mpv) clears it sooner. */
    const val SETTLE_MS = 2_000L
    /** A reserve that plays this long without failing is remembered as the one that holds. */
    const val HELD_MS = 60_000L
    const val LABEL_MS = 4_000L

    fun enabledByDefault(flavor: String): Boolean = flavor == QA_FLAVOR

    fun switches(failure: PlaybackFailure?): Boolean = when (failure) {
        PlaybackFailure.Channel, PlaybackFailure.StreamLink, PlaybackFailure.NotStreaming -> true
        else -> false
    }

    /**
     * B30: a lost connection switches too, but only while the box itself is online ([online]). The engine
     * has then spent its whole reconnect ladder (~2 minutes) on this stream while the home network worked,
     * so the stream is what failed, and another version is worth more than waiting for this one.
     */
    fun switchesWhenOnline(failure: PlaybackFailure?, online: Boolean): Boolean =
        switches(failure) || (online && failure == PlaybackFailure.LostConnection)

    /** One run of switches, from the channel the user chose. */
    data class Session(val originId: Long, val tried: Set<Long>, val hops: Int = 0) {
        /** True while [playingId] is the origin or one of this session's own switches. */
        fun owns(playingId: Long): Boolean = playingId == originId || playingId in tried
    }

    fun start(originId: Long) = Session(originId, setOf(originId))

    /**
     * The version to switch to, or null when there is none left or the session is spent. [versions] are
     * channel ids in the order the "Sources" list shows them; [held] is the one that held last time.
     *
     * When every other version has been tried and a reserve ([playingId]) fails too, the channel the user
     * chose gets one more go: its trouble may have passed while the reserves were tried, and it is the
     * channel they asked for. That return is a hop like any other, so the session still ends.
     */
    fun next(session: Session, versions: List<Long>, held: Long?, playingId: Long = session.originId): Long? {
        if (session.hops >= MAX_HOPS) return null
        val order = listOfNotNull(held?.takeIf { it in versions }) + versions
        return order.firstOrNull { it !in session.tried }
            ?: session.originId.takeIf { playingId != it && it in versions }
    }

    /** F3c: freezes of one tune before the reserve is tried; the first is left to the engine's own reconnect. */
    const val FREEZES_BEFORE_SWITCH = 2

    fun switchesOnFreeze(hits: Int): Boolean = hits == FREEZES_BEFORE_SWITCH

    /**
     * B33: when the stream arrived well below the bitrate it needs ([starved]), no buffer helps: it drains as
     * fast as it fills. A lighter version of the channel does, so those versions go first, the nearest step
     * down first (4K → FHD → HD → SD), each step keeping the steadiest-first order it came in. Quality comes
     * from the channel's name ([SwedishChannels.recognize]); a channel whose quality the name does not tell,
     * or a stall that is not starvation, keeps [ordered] as it is.
     */
    fun <T> lighterFirst(ordered: List<T>, playingName: String, starved: Boolean, name: (T) -> String): List<T> {
        if (!starved) return ordered
        val playingWeight = weight(playingName) ?: return ordered
        val lighter = ordered.filter { v -> weight(name(v))?.let { it < playingWeight } == true }
            .sortedByDescending { weight(name(it)) }
        return lighter + ordered.filterNot { it in lighter }
    }

    private fun weight(name: String): Int? = when (SwedishChannels.recognize(name)?.quality) {
        ChannelQuality.UHD -> 4
        ChannelQuality.FHD -> 3
        ChannelQuality.HD -> 2
        ChannelQuality.SD -> 1
        ChannelQuality.UNKNOWN, null -> null
    }

    fun advance(session: Session, to: Long) = session.copy(tried = session.tried + to, hops = session.hops + 1)

    /** A switch [step] decided on: the session after it, and the version to tune. */
    data class Step(val session: Session, val target: Long)

    /**
     * One switch away from [playingId], as [ReserveStreamSwitcher] does it: the running session when it
     * owns the channel playing (else a new one from it), the next untried version of [versions] (ids in the
     * order to try, [held] first), and the session advanced past it. Null when nothing is left to try.
     */
    fun step(current: Session?, playingId: Long, versions: List<Long>, held: (originId: Long) -> Long?): Step? {
        val run = ongoing(current, playingId) ?: start(playingId)
        val target = next(run, versions, held(run.originId), playingId) ?: return null
        return Step(advance(run, target), target)
    }

    /** The session still running for [playingId], or null when the user picked a channel it did not switch to. */
    fun ongoing(current: Session?, playingId: Long?): Session? =
        current?.takeIf { playingId != null && it.owns(playingId) }

    /** The reserve to remember for next time once [playingId] has played [HELD_MS] without error, if it is one. */
    fun heldReserve(current: Session?, playingId: Long?, failed: Boolean): Long? =
        playingId?.takeIf { current != null && !failed && it != current.originId }

    private const val QA_FLAVOR = "qa"
}

/** Which version held for a channel, this process only: no stored state, nothing to go stale. */
internal class ReserveMemory {
    private val held = object : LinkedHashMap<Long, Long>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, Long>?) = size > MAX
    }

    @Synchronized fun held(originId: Long): Long? = held[originId]
    @Synchronized fun remember(originId: Long, versionId: Long) { held[originId] = versionId }

    private companion object { const val MAX = 64 }
}

/**
 * F3b: a stream that keeps buffering is as broken as one that fails, and buffering is the complaint that
 * makes people change apps. Switch after one long stall ([LONG_STALL_MS]) or after [REPEATS] stalls of at
 * least [SHORT_STALL_MS] within [WINDOW_MS]. The first seconds after a tune are the stream opening, not a
 * stall, so they never count as a repeat. Pure: the clock is passed in.
 */
internal class StallWatch(private val tunedAt: Long) {
    private val stalls = ArrayDeque<Long>()

    /** A stall that ended at [end] after starting at [start]. True when the stream should be swapped. */
    fun ended(start: Long, end: Long): Boolean {
        if (end - start < SHORT_STALL_MS || start - tunedAt < OPENING_MS) return false
        stalls.addLast(end)
        while (stalls.isNotEmpty() && end - stalls.first() > WINDOW_MS) stalls.removeFirst()
        return stalls.size >= REPEATS
    }

    /** How long a stall that started at [start] may run before it alone means a swap. */
    fun longStallMs(start: Long): Long = if (start - tunedAt < OPENING_MS) OPENING_STALL_MS else LONG_STALL_MS

    companion object {
        const val SHORT_STALL_MS = 2_000L
        const val LONG_STALL_MS = 15_000L
        /** The stream opening: slower channels take a while; only a much longer wait counts then. */
        const val OPENING_MS = 10_000L
        const val OPENING_STALL_MS = 25_000L
        const val WINDOW_MS = 90_000L
        const val REPEATS = 3
    }
}

/**
 * Runs one block at a time and drops a call that arrives while one is running, instead of queueing it:
 * the second reason to switch away from a stream is already being acted on (B29c).
 */
internal class OneAtATime {
    private val busy = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Runs [block] unless another call is still running; returns false when it was dropped. */
    suspend fun run(block: suspend () -> Unit): Boolean {
        if (!busy.compareAndSet(false, true)) return false
        try { block() } finally { busy.set(false) }
        return true
    }
}
