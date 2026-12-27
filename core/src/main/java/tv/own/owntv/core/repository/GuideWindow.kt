package tv.own.owntv.core.repository

/**
 * The guide sync's window and its retention rule, in one pure place so both can be tested (D11 del 3).
 *
 * [EpgRepository] used to compute the window and the per-channel past cutoff inline in three places
 * (feed sync, portal crawl, cache top-up) and the prune in a fourth. They must agree: a row the sync
 * accepts but the prune deletes is re-inserted on every sync, and a row the prune keeps but the sync
 * refuses is never refreshed. Everything here is derived from `now`, the user's "Guide days to keep"
 * and the set of guide ids that can replay their past.
 *
 * The catch-up set has three meanings, and they are the part that is expensive to get wrong:
 * - `null`: could not be worked out. Nothing is pruned on a guess; the whole archive window is kept.
 * - empty: no channel can replay anything, so every channel keeps only the recent past.
 * - non-empty: those ids keep the whole archive window, every other id only the recent past.
 */
internal class GuideWindow(
    val now: Long,
    guideDays: Int,
    private val catchupIds: Set<String>?,
) {
    /** Oldest stop time any channel may keep: the archive window. */
    val from: Long = now - ARCHIVE_MS

    /** Start times at or after this are beyond the horizon the user asked for. */
    val to: Long = now + aheadMs(guideDays)

    /** Stop time a channel that cannot replay its past is pruned below. */
    val recentFrom: Long = now - RECENT_PAST_MS

    /** Earliest stop time kept for [key]; a sync accepts rows that stop after it. */
    fun pastCutoff(key: String): Long = when {
        catchupIds == null -> from
        key in catchupIds -> from
        else -> recentFrom
    }

    /** Whether a sync stores a programme of [key] (an already normalized guide id). */
    fun accepts(key: String, startMs: Long, stopMs: Long): Boolean = stopMs > pastCutoff(key) && startMs < to

    /** What the prune after a sync does with finished programmes. */
    val prune: Prune
        get() = when {
            catchupIds == null -> Prune.KeepArchive
            catchupIds.isEmpty() -> Prune.RecentOnly
            else -> Prune.RecentExcept(catchupIds)
        }

    sealed interface Prune {
        /** Catch-up set unknown: delete only past the archive window and the horizon. */
        data object KeepArchive : Prune

        /** No catch-up anywhere: every channel keeps only the recent past. */
        data object RecentOnly : Prune

        /** These ids keep the archive window; every other id keeps only the recent past. */
        data class RecentExcept(val catchupIds: Set<String>) : Prune
    }

    companion object {
        /**
         * Keep up to ~7 days of just-aired programmes so the Guide can browse a long catch-up archive
         * (still bounded, and ultimately limited by how much past data the EPG feed actually provides —
         * many xmltv.php feeds only return 1–2 days of past programmes, so storage rarely reaches 7 days).
         */
        const val ARCHIVE_MS = 7L * 24 * 60 * 60 * 1000

        /**
         * How much finished guide a channel that cannot replay it keeps.
         *
         * It exists for the player overlay's "Before" slot and for a programme that has only just
         * ended, so it needs to cover a long film and nothing more. Everything past this is history
         * no user of that channel has any way to watch.
         */
        const val RECENT_PAST_MS = 6L * 60 * 60 * 1000

        private const val DAY_MS = 24L * 60 * 60 * 1000

        /** How far forward the guide is stored, from the user's "Guide days to keep". */
        fun aheadMs(guideDays: Int): Long = guideDays.toLong() * DAY_MS
    }
}
