package tv.own.owntv.features.eveningchannel

/**
 * Kvällens kanal (vision 2027 §5, prototype, QA only): a linear channel computed from the VOD
 * library. No Android, no clock, no I/O: the same films, seed and time always give the same answer.
 *
 * The films are put in a stable order (sorted by id, then a seeded Fisher–Yates shuffle) and the
 * resulting loop is laid end to end from a fixed anchor per channel ([anchorMs], from the Unix epoch). Any moment
 * therefore maps to one film and one position in it, whatever time the user tunes in.
 */
internal data class EveningFilm(
    val id: Long,
    val title: String,
    val durationSecs: Int?,
    val categoryId: Long? = null,
    /** "Ikväll för dig" only (part 9): the category the pick chose it for, as shown ("Skräck"); null when it came from the newest additions. */
    val reason: String? = null,
)

/** One film's place in the tablå: [startMs] inclusive, [endMs] exclusive, both epoch ms. */
internal data class EveningSlot(val film: EveningFilm, val startMs: Long, val endMs: Long) {
    val durationMs: Long get() = endMs - startMs
}

/** What is on at [atMs]: the current slot, how far into it, and the one after. */
internal data class EveningNow(val atMs: Long, val current: EveningSlot, val next: EveningSlot) {
    val positionMs: Long get() = atMs - current.startMs
    val remainingMs: Long get() = current.endMs - atMs
}

internal object EveningSchedule {
    /** Films with no (or no usable) length in the metadata count as 100 minutes. */
    const val DEFAULT_DURATION_SECS = 100 * 60
    /** Fixed base anchor: the tablå never depends on when the app started. */
    const val ANCHOR_MS = 0L

    /**
     * Each channel's own anchor, a fixed offset from [ANCHOR_MS] given by its seed. With one shared anchor,
     * channels whose films all lack a length (100 minutes each) changed film at the same moment, so every
     * channel said "36 min kvar" at once (beta 8). Still the same answer for the same films and seed.
     */
    fun anchorMs(seed: Long, cycleMs: Long): Long = ANCHOR_MS + Math.floorMod(seed, cycleMs)

    fun durationMs(film: EveningFilm): Long =
        (film.durationSecs?.takeIf { it > 0 } ?: DEFAULT_DURATION_SECS) * 1000L

    /** The loop order for [seed]: independent of the input order, duplicates (same id) dropped. */
    fun order(films: List<EveningFilm>, seed: Long): List<EveningFilm> {
        val list = films.distinctBy { it.id }.sortedBy { it.id }.toMutableList()
        var state = seed xor 0x5DEECE66DL
        for (i in list.lastIndex downTo 1) {
            state = splitMix(state)
            val j = java.lang.Long.remainderUnsigned(state, (i + 1).toLong()).toInt()
            val t = list[i]; list[i] = list[j]; list[j] = t
        }
        return list
    }

    /** The current and next film at [atMs], or null when the channel has no films. */
    fun at(films: List<EveningFilm>, seed: Long, atMs: Long): EveningNow? {
        val loop = order(films, seed)
        if (loop.isEmpty()) return null
        val cycleMs = loop.sumOf { durationMs(it) }
        val sinceAnchor = atMs - anchorMs(seed, cycleMs)
        val cycleStart = atMs - Math.floorMod(sinceAnchor, cycleMs)
        var start = cycleStart
        for ((index, film) in loop.withIndex()) {
            val end = start + durationMs(film)
            if (atMs < end) {
                val current = EveningSlot(film, start, end)
                val following = loop[(index + 1) % loop.size]
                return EveningNow(atMs, current, EveningSlot(following, end, end + durationMs(following)))
            }
            start = end
        }
        throw IllegalStateException()
    }

    /** At most this many slots for one window: a library of one-minute "films" must not flood the guide. */
    const val MAX_WINDOW_SLOTS = 2_000

    /**
     * The tablå over [fromMs, toMs) (part 5, the guide): every slot that overlaps the window, in time
     * order. The first may have started before [fromMs] and the last may end after [toMs]; both keep
     * their real start and end. Empty for a channel with no films or an empty window. The loop order is
     * computed once, so a week-long window costs one pass over its slots.
     */
    fun between(films: List<EveningFilm>, seed: Long, fromMs: Long, toMs: Long, limit: Int = MAX_WINDOW_SLOTS): List<EveningSlot> {
        if (toMs <= fromMs || limit <= 0) return emptyList()
        val loop = order(films, seed)
        if (loop.isEmpty()) return emptyList()
        val cycleMs = loop.sumOf { durationMs(it) }
        var start = fromMs - Math.floorMod(fromMs - anchorMs(seed, cycleMs), cycleMs)
        var index = 0
        val out = ArrayList<EveningSlot>()
        while (start < toMs && out.size < limit) {
            val film = loop[index]
            val end = start + durationMs(film)
            if (end > fromMs) out += EveningSlot(film, start, end)
            start = end
            index = (index + 1) % loop.size
        }
        return out
    }

    /** A stable 64-bit seed from a channel key (String.hashCode is specified, so stable across runs). */
    fun seedOf(key: String): Long = splitMix(key.hashCode().toLong())

    private fun splitMix(x: Long): Long {
        var z = x + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
}
