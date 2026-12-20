package tv.own.owntv.features.home

import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.database.entity.EpisodeEntity

/**
 * What the Continue chip should offer for the most recently watched title. Pure, so the rule is tested
 * without Room: a finished movie or a finished series finale disappears, a finished episode hands over
 * to the next one (across seasons, in [EpisodeOrder] order), and anything only partly seen stays.
 * "Finished" follows [WatchNextRules] (under ~3 minutes left, or ≥95 %); Home's rows are narrowed with the
 * same rules, so the top-bar chip and the rows agree. The mark-as-watched sentinel (1ms/1ms) counts as
 * finished as well. Something not yet "started" by [WatchNextRules] (2 min, or 3 % of a movie) is not in
 * the rows either, so the chip offers it from the start (Play) instead of as a resume point.
 */
internal sealed interface ContinuePick {
    data object Hidden : ContinuePick
    data class Resume(val positionMs: Long) : ContinuePick
    data class NextEpisode(val episodeId: Long) : ContinuePick
}

internal object ContinueSelection {
    fun isCompleted(positionMs: Long, durationMs: Long): Boolean = WatchNextRules.isFinished(positionMs, durationMs)

    fun movie(positionMs: Long, durationMs: Long): ContinuePick =
        if (isCompleted(positionMs, durationMs)) ContinuePick.Hidden else ContinuePick.Resume(resumeAt(positionMs, durationMs, movie = true))

    /** The resume point, or 0 (play from the start) when the title has not really been started yet. */
    private fun resumeAt(positionMs: Long, durationMs: Long, movie: Boolean): Long =
        if (WatchNextRules.isStarted(positionMs, durationMs, movie)) positionMs else 0L

    /**
     * [episodes] is the series' full list in any order; it is only consulted for a finished episode, so
     * callers may pass a lazy loader and skip the read entirely in the common case.
     */
    fun episode(episodeId: Long, positionMs: Long, durationMs: Long, episodes: () -> List<EpisodeEntity>): ContinuePick {
        if (!isCompleted(positionMs, durationMs)) return ContinuePick.Resume(resumeAt(positionMs, durationMs, movie = false))
        val ordered = episodes().sortedWith(EpisodeOrder.episodes)
        val index = ordered.indexOfFirst { it.id == episodeId }
        val next = if (index >= 0) ordered.getOrNull(index + 1) else null
        return next?.let { ContinuePick.NextEpisode(it.id) } ?: ContinuePick.Hidden
    }
}
