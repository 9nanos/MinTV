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
 *   stream) and decoder trouble (the device) never do: another stream would fail the same way.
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

    /** One run of switches, from the channel the user chose. */
    data class Session(val originId: Long, val tried: Set<Long>, val hops: Int = 0) {
        /** True while [playingId] is the origin or one of this session's own switches. */
        fun owns(playingId: Long): Boolean = playingId == originId || playingId in tried
    }

    fun start(originId: Long) = Session(originId, setOf(originId))

    /**
     * The version to switch to, or null when there is none left or the session is spent. [versions] are
     * channel ids in the order the "Sources" list shows them; [held] is the one that held last time.
     */
    fun next(session: Session, versions: List<Long>, held: Long?): Long? {
        if (session.hops >= MAX_HOPS) return null
        val order = listOfNotNull(held?.takeIf { it in versions }) + versions
        return order.firstOrNull { it !in session.tried }
    }

    fun advance(session: Session, to: Long) = session.copy(tried = session.tried + to, hops = session.hops + 1)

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
