package tv.own.owntv.features.discovery

import java.util.Locale
import tv.own.owntv.core.metadata.CollectionPart
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.MovieCollection
import tv.own.owntv.features.search.FilmSeriesMatch

/**
 * Filmserier på Film-fliken: a film the profile watched or saved that belongs to a TMDB collection gives
 * that series its own row ("James Bond"), every film of it the catalog holds in release order, the seen
 * ones marked. Only collections already cached are read here; the shelf never waits on the network.
 */
internal object FilmSeriesShelf {
    const val MAX_ROWS = 2

    /** What the catalog scan keeps: the parts' TMDB ids, and their titles by year for rows without one. */
    class Wanted(collections: List<MovieCollection>) {
        private val ids: Set<Int> = collections.flatMapTo(HashSet()) { c -> c.parts.map { it.tmdbId } }
        private val titlesByYear: Map<Int, List<String>> = collections.flatMap { it.parts }.filter { it.year != null }
            .groupBy({ it.year!! }) { p -> listOfNotNull(p.title, p.originalTitle) }
            .mapValues { e -> e.value.flatten().map { it.lowercase(Locale.ROOT) }.filter { it.length >= 2 }.distinct() }

        val isEmpty: Boolean get() = ids.isEmpty()

        /** Cheap first: a set lookup, or a substring test for the few rows of a part's year; the matcher decides. */
        fun keeps(card: DiscoveryCard): Boolean {
            if (card.tmdbId != null && card.tmdbId in ids) return true
            val titles = card.year?.let { titlesByYear[it] } ?: return false
            val name = card.name.lowercase(Locale.ROOT)
            return titles.any { name.contains(it) }
        }
    }

    /** At most this many films the provider lacks follow the playable ones in a series row. */
    const val MAX_MISSING = 6

    /** The missing films' posters are dimmed to this (design thread), as "Saknas hos dig" on the film page. */
    const val MISSING_POSTER_ALPHA = 0.55f

    /**
     * One row per collection, in the order the collections are given (the profile's most recent first): each
     * part once in release order, with the copy the catalog lists first. A row needs two films here and one not yet seen.
     *
     * With [showMissing] (never in a children's profile), the released films of the series the provider lacks
     * follow AFTER the playable ones, as external cards: they read "Saknas hos dig" and OK watches them (a watched one
     * carries "Bevakas", [wished]), so
     * nothing in the row looks playable that is not. [thisYear] keeps out films not yet released.
     */
    fun rows(collections: List<MovieCollection>, cards: List<DiscoveryCard>, showMissing: Boolean = false, thisYear: Int = Int.MAX_VALUE,
             wished: Set<Int> = emptySet()): List<DiscoveryRow> {
        if (cards.isEmpty()) return emptyList()
        val byId = cards.groupBy { it.id }
        val matchRows = cards.distinctBy { it.id }.map { FilmSeriesMatch.Row(it.id, it.name, it.year, it.tmdbId) }
        return collections.distinctBy { it.id }.asSequence().mapNotNull { collection ->
            val matched = FilmSeriesMatch.match(collection.parts, matchRows, collection.name)
            val shown = matched.filter { it.second.isNotEmpty() }.map { (_, ids) ->
                val copies = ids.flatMap { byId[it].orEmpty() }
                copies.first().copy(completed = copies.any { it.completed })
            }
            if (shown.size < 2 || shown.all { it.completed }) return@mapNotNull null
            val missing = if (!showMissing) emptyList() else matched
                .filter { (part, ids) -> ids.isEmpty() && part.year != null && part.year!! <= thisYear }
                .take(MAX_MISSING).map { (part, _) -> missingCard(part, part.tmdbId in wished) }
            // The whole series in release order, the seen films marked where they belong (beta 8: a seen GoldenEye
            // had moved to the far end of the row and looked missing). "James Bond A View To A Kill" reads as the
            // film's own name in its series row.
            val series = FilmSeriesMatch.shortName(collection.name)
            DiscoveryRow(DiscoveryKind.COLLECTION, shown.map { it.copy(name = withoutSeries(it.name, series)) } + missing,
                label = series, collectionId = collection.id)
        }.take(MAX_ROWS).toList()
    }

    /**
     * [name] without the series' name in front: "James Bond A View To A Kill [1985]" → "A View To A Kill". Only a
     * whole-word prefix with a title left after it; "Bond 25" for a series "Bond" stays as it is if nothing remains.
     */
    fun withoutSeries(name: String, series: String): String {
        val shown = tv.own.owntv.features.metadata.VodTitles.display(name)
        if (series.length < 3) return shown
        val head = Regex("^" + Regex.escape(series) + "(?:\\s*[:\\-–]\\s*|\\s+)", RegexOption.IGNORE_CASE)
        val rest = shown.replaceFirst(head, "").trim()
        return if (rest.length >= 2 && rest != shown) rest else shown
    }

    /** The same shape as the "Saknas hos dig" row's cards: negative id, no source, OK watches it. */
    private fun missingCard(part: CollectionPart, wished: Boolean) = DiscoveryCard(-part.tmdbId.toLong(), -1,
        "tmdb:" + MetadataType.MOVIE + ":" + part.tmdbId, MetadataType.MOVIE, part.title,
        part.posterPath?.let { "https://image.tmdb.org/t/p/w342$it" }, part.year, null, null, emptySet(),
        part.tmdbId, external = true, wished = wished)
}
