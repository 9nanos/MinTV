package tv.own.owntv.features.home

import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.database.entity.EpisodeEntity

/**
 * What the Continue chip should offer for the most recently watched title. Pure, so the rule is tested
 * without Room: a finished movie or a finished series finale disappears, a finished episode hands over
 * to the next one (across seasons, in [EpisodeOrder] order), and anything only partly seen stays.
 * Uses the same ≥95 % completion rule as Core's LauncherRecommendationPlanner, so the top-bar chip and
 * the Home rows agree; the mark-as-watched sentinel (1ms/1ms) counts as finished as well.
 */
internal sealed interface ContinuePick {
    data object Hidden : ContinuePick
    data class Resume(val positionMs: Long) : ContinuePick
    data class NextEpisode(val episodeId: Long) : ContinuePick
}

internal object ContinueSelection {
    const val COMPLETE_FRACTION = 0.95f

    fun isCompleted(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0 && positionMs >= (durationMs * COMPLETE_FRACTION).toLong()

    fun movie(positionMs: Long, durationMs: Long): ContinuePick =
        if (isCompleted(positionMs, durationMs)) ContinuePick.Hidden else ContinuePick.Resume(positionMs.coerceAtLeast(0L))

    /**
     * [episodes] is the series' full list in any order; it is only consulted for a finished episode, so
     * callers may pass a lazy loader and skip the read entirely in the common case.
     */
    fun episode(episodeId: Long, positionMs: Long, durationMs: Long, episodes: () -> List<EpisodeEntity>): ContinuePick {
        if (!isCompleted(positionMs, durationMs)) return ContinuePick.Resume(positionMs.coerceAtLeast(0L))
        val ordered = episodes().sortedWith(EpisodeOrder.episodes)
        val index = ordered.indexOfFirst { it.id == episodeId }
        val next = if (index >= 0) ordered.getOrNull(index + 1) else null
        return next?.let { ContinuePick.NextEpisode(it.id) } ?: ContinuePick.Hidden
    }
}
