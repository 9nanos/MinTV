package tv.own.owntv.features.series

/**
 * Seriehälsa (C13): which seasons and episodes the provider lacks compared with TMDB.
 *
 * Deliberately conservative. A wrong "missing" line on a show that is complete is worse than no line,
 * so the comparison gives up whenever the provider's numbering does not fit TMDB's (absolute episode
 * numbers, merged seasons, a season TMDB does not list): any provider episode inside the checked seasons
 * that TMDB does not know makes the whole result empty. Specials (season 0) are never judged, and an
 * episode only counts as missing once it aired at least [GRACE_DAYS] days ago, because providers add new
 * episodes a few days late.
 */
object SeriesHealth {
    const val GRACE_DAYS = 14L
    /** TMDB rejects a bundle of more than 20 appended seasons. */
    const val MAX_SEASONS = 20
    /** How many seasons past the provider's newest to look for, to find a season the provider never added. */
    private const val LOOK_AHEAD = 2

    data class TmdbEpisode(val season: Int, val episode: Int, val airDate: String?)

    /** One season with gaps: [wholeSeason] when the provider has none of its aired episodes. */
    data class SeasonGap(val season: Int, val missing: List<IntRange>, val wholeSeason: Boolean)

    /** The seasons worth asking TMDB about for a provider whose seasons are [local]. Empty = nothing to check. */
    fun seasonsToCheck(local: Collection<Int>): List<Int> {
        val newest = local.filter { it > 0 }.maxOrNull() ?: return emptyList()
        val last = newest + LOOK_AHEAD
        val first = maxOf(1, last - MAX_SEASONS + 1)
        return (first..last).toList()
    }

    /**
     * @param local the provider's (season, episode) pairs.
     * @param tmdb every episode TMDB returned for [checked].
     * @param today ISO date (yyyy-MM-dd) of the device.
     */
    fun gaps(local: Collection<Pair<Int, Int>>, tmdb: List<TmdbEpisode>, checked: Collection<Int>, today: String): List<SeasonGap> {
        if (local.isEmpty() || tmdb.isEmpty()) return emptyList()
        val checkedSet = checked.toSet()
        val known = tmdb.mapTo(HashSet()) { it.season to it.episode }
        val have = local.filterTo(HashSet()) { (season, _) -> season > 0 && season in checkedSet }
        if (have.isEmpty()) return emptyList()
        // Numbering that does not fit TMDB: say nothing rather than something wrong.
        if (have.any { it !in known }) return emptyList()
        val cutoff = minusDays(today, GRACE_DAYS) ?: return emptyList()
        val aired = tmdb.filter { it.season > 0 && it.season in checkedSet && it.airDate != null && it.airDate <= cutoff }
        val haveSeasons = have.mapTo(HashSet()) { it.first }
        return aired.groupBy { it.season }.toSortedMap().mapNotNull { (season, eps) ->
            val missing = eps.map { it.episode }.filter { (season to it) !in have }.sorted()
            if (missing.isEmpty()) null
            else SeasonGap(season, ranges(missing), wholeSeason = season !in haveSeasons)
        }
    }

    /** 1,2,3,5 → 1..3, 5..5. */
    fun ranges(sorted: List<Int>): List<IntRange> {
        val out = mutableListOf<IntRange>()
        var start = sorted.firstOrNull() ?: return out
        var prev = start
        for (n in sorted.drop(1)) {
            if (n == prev + 1) { prev = n; continue }
            out += start..prev
            start = n; prev = n
        }
        out += start..prev
        return out
    }

    /** Whole missing seasons next to each other read as one range: 1, 2, 3 → 1..3. */
    fun wholeSeasonRanges(gaps: List<SeasonGap>): List<IntRange> =
        ranges(gaps.filter { it.wholeSeason }.map { it.season }.sorted())

    private fun minusDays(iso: String, days: Long): String? = runCatching {
        java.time.LocalDate.parse(iso).minusDays(days).toString()
    }.getOrNull()
}
