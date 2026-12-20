package tv.own.owntv.features.home

import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.launcher.LauncherContinuationKind
import tv.own.owntv.core.launcher.LauncherWatchNextType

/**
 * Google's Watch Next rules for "Continue watching", as the app applies them. Pure, so the boundaries are
 * unit-tested without Room or Compose.
 *
 * - **Started** after more than 2 minutes; a movie also counts once more than 3 % is seen, whichever comes
 *   first. Unknown length (duration ≤ 0) only has the 2-minute rule.
 * - **Finished** when less than about 3 minutes are left. Short content would otherwise be "finished" the
 *   moment it starts, so the time-left rule only applies past the halfway point; the old ≥95 % rule still
 *   counts too, which also keeps the mark-as-watched sentinel (1 ms of 1 ms) finished; for content over an
 *   hour that means 95 % comes first (Core drops those cards, and the app can only narrow Core's rows). Unknown length is
 *   never finished. Credits markers are not known to the app, so they play no part.
 *
 * Core's planner (locked) still uses 10 s / ≥95 %. Everything that is finished by its rule is finished by
 * this one and everything started by this one is started by its, so [reconcile] can only narrow Core's
 * rows: drop what has not really started, and hand a card that is finished here (but not in Core) over to
 * the next episode — exactly what the top-bar Continue chip does.
 */
internal object WatchNextRules {
    const val START_AFTER_MS = 120_000L
    const val MOVIE_START_PERCENT = 3L
    const val FINISHED_REMAINING_MS = 180_000L
    const val FINISHED_FRACTION = 0.95f

    fun isStarted(positionMs: Long, durationMs: Long, movie: Boolean): Boolean =
        positionMs > START_AFTER_MS ||
            (movie && durationMs > 0 && positionMs > durationMs * MOVIE_START_PERCENT / 100)

    fun isFinished(positionMs: Long, durationMs: Long): Boolean {
        if (durationMs <= 0) return false
        if (positionMs >= (durationMs * FINISHED_FRACTION).toLong()) return true
        return durationMs - positionMs < FINISHED_REMAINING_MS && positionMs * 2 > durationMs
    }

    /** What Home does with one of Core's continue cards. */
    enum class RowDecision { KEEP, DROP, NEXT_EPISODE }

    fun decide(kind: LauncherContinuationKind, type: LauncherWatchNextType, positionMs: Long, durationMs: Long): RowDecision = when {
        // Core's own hand-over cards (≥95 % there) and live channels are already right.
        type == LauncherWatchNextType.NEXT || kind == LauncherContinuationKind.LIVE -> RowDecision.KEEP
        isFinished(positionMs, durationMs) ->
            if (kind == LauncherContinuationKind.EPISODE) RowDecision.NEXT_EPISODE else RowDecision.DROP
        !isStarted(positionMs, durationMs, movie = kind == LauncherContinuationKind.MOVIE) -> RowDecision.DROP
        else -> RowDecision.KEEP
    }

    /**
     * Narrows Core's continue rows to these rules, keeping its order (latest engagement first, one card
     * per show). [nextEpisode] is asked only for an episode card that is finished here but still a resume
     * card in Core; it returns the hand-over card for the next episode, or null after the finale. The
     * common case (nothing to change) returns [items] itself without allocating.
     */
    suspend fun reconcile(
        items: List<LauncherContinuationItem>,
        nextEpisode: suspend (LauncherContinuationItem) -> LauncherContinuationItem?,
    ): List<LauncherContinuationItem> {
        fun of(item: LauncherContinuationItem) = decide(item.kind, item.watchNextType, item.positionMs, item.durationMs)
        if (items.all { of(it) == RowDecision.KEEP }) return items
        return items.mapNotNull { item ->
            when (of(item)) {
                RowDecision.KEEP -> item
                RowDecision.DROP -> null
                RowDecision.NEXT_EPISODE -> nextEpisode(item)
            }
        }
    }
}
