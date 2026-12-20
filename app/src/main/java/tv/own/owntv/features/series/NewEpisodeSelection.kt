package tv.own.owntv.features.series

/**
 * Vision 6, "Serier som följer dig": which watched show got episodes after the last one seen.
 *
 * What the database can tell (Core is fixed): episodes carry season/episode numbers and, when the
 * provider or TMDB gave one, an air date ([EpisodeRef.airDateMs], a calendar day at UTC midnight);
 * they carry no "added at". Episode lists are also only as fresh as the last time the show was opened.
 * So "new" is only claimed when an episode after the last one seen *aired after* the show was last
 * watched. A show whose later episodes have no air date, or aired before the last watch (the viewer
 * simply stopped), is left out: it cannot be told apart from an old gap.
 */
internal data class EpisodeRef(val id: Long, val season: Int, val episode: Int, val airDateMs: Long? = null)

/** [episode] is the next unseen one after the last seen; [newCount] counts the ones that aired since. */
internal data class NewEpisodePick(val seriesId: Long, val episode: EpisodeRef, val newCount: Int)

internal object NewEpisodeSelection {
    /** At most this many shows from the history are looked at — a handful of small indexed reads each. */
    const val MAX_SERIES = 12

    private val order = compareBy<EpisodeRef> { it.season }.thenBy { it.episode }

    /**
     * The pick for one show, or null when no episode after the last one seen aired after [lastWatchedAt]
     * (or nothing was seen, or there is no watch time). Specials (season 0) are left out: they sort
     * apart from the seasons and say nothing about the show having moved on.
     */
    fun pick(seriesId: Long, episodes: List<EpisodeRef>, seen: Set<Long>, lastWatchedAt: Long?, now: Long): NewEpisodePick? {
        if (lastWatchedAt == null) return null
        val regular = episodes.filter { it.season > 0 }
        val latest = regular.filter { it.id in seen }.maxWithOrNull(order) ?: return null
        val after = regular.filter { it.id !in seen && order.compare(it, latest) > 0 }.sortedWith(order)
        val newCount = after.count { ep -> ep.airDateMs?.let { it > lastWatchedAt && it <= now } == true }
        if (newCount == 0) return null
        return NewEpisodePick(seriesId, after.first(), newCount)
    }

    /** True when a Continue / Next episode card already points into this show: it is not offered twice. */
    fun inContinuation(episodeIds: Collection<Long>, continuationEpisodeIds: Set<Long>): Boolean =
        episodeIds.any { it in continuationEpisodeIds }
}
