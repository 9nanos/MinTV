package tv.own.owntv.features.discovery

import java.util.Locale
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
            card.tmdbId?.let { return it in ids }
            val titles = card.year?.let { titlesByYear[it] } ?: return false
            val name = card.name.lowercase(Locale.ROOT)
            return titles.any { name.contains(it) }
        }
    }

    /**
     * One row per collection, in the order the collections are given (the profile's most recent first): each
     * part once, with the copy the catalog lists first. A row needs two films here and one not yet seen.
     */
    fun rows(collections: List<MovieCollection>, cards: List<DiscoveryCard>): List<DiscoveryRow> {
        if (cards.isEmpty()) return emptyList()
        val byId = cards.groupBy { it.id }
        val matchRows = cards.distinctBy { it.id }.map { FilmSeriesMatch.Row(it.id, it.name, it.year, it.tmdbId) }
        return collections.distinctBy { it.id }.asSequence().mapNotNull { collection ->
            val parts = FilmSeriesMatch.match(collection.parts, matchRows).filter { it.second.isNotEmpty() }
            val shown = parts.map { (_, ids) ->
                val copies = ids.flatMap { byId[it].orEmpty() }
                copies.first().copy(completed = copies.any { it.completed })
            }
            if (shown.size < 2 || shown.all { it.completed }) null
            else DiscoveryRow(DiscoveryKind.COLLECTION, shown, label = FilmSeriesMatch.shortName(collection.name), collectionId = collection.id)
        }.take(MAX_ROWS).toList()
    }
}
