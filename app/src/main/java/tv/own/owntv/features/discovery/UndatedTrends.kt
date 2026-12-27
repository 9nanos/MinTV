package tv.own.owntv.features.discovery

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.metadata.TrendingCandidate
import tv.own.owntv.features.metadata.ConservativeTitles
import tv.own.owntv.features.metadata.resolveSafeMovie
import tv.own.owntv.features.metadata.resolveSafeSeries

/**
 * Trendar and Topp for titles the provider lists without a year. [DiscoverySelection] never pairs an
 * undated name with a trending title by name alone (a remake shares it), so such a film stayed out of
 * the rows until someone happened to open it. This looks up the few whose name is exactly a trending
 * title, through the same TMDB match a details page makes; once it is cached the shelf pairs the two by
 * TMDB id. At most [PER_RUN] per run, each row once per app session, one run at a time, in the app scope.
 */
internal class UndatedTrends(
    private val db: OwnTVDatabase,
    private val metadata: MetadataRepository,
    private val scope: CoroutineScope,
) {
    private val running = AtomicBoolean(false)
    private val tried = ConcurrentHashMap.newKeySet<Long>()

    /** Looks [cards] up; [onMatched] runs when at least one got a TMDB match, so the shelf can redraw. */
    fun verify(cards: List<DiscoveryCard>, type: MetadataType, onMatched: () -> Unit) {
        val todo = cards.filter { it.id !in tried }.distinctBy { it.id }.take(PER_RUN)
        if (todo.isEmpty() || !running.compareAndSet(false, true)) return
        tried += todo.map { it.id }
        scope.launch(Dispatchers.IO) {
            var matched = false
            try {
                for (card in todo) {
                    val found = runCatching {
                        if (type == MetadataType.MOVIE) db.movieDao().getById(card.id)?.let { metadata.resolveSafeMovie(it) }
                        else db.seriesDao().getSeriesById(card.id)?.let { metadata.resolveSafeSeries(it) }
                    }.getOrNull()
                    if (found != null) matched = true
                }
            } finally {
                running.set(false)
            }
            if (matched) onMatched()
        }
    }

    companion object {
        const val PER_RUN = 8

        /** How far back a provider's addition can be and still be today's trending title: two years. */
        const val RECENT_MS = 2L * 365 * 24 * 60 * 60 * 1000

        /** The trending titles' first words, so [wanted] can skip a catalog row without parsing its name. */
        fun firstWords(candidates: List<TrendingCandidate>): Set<String> =
            candidates.flatMap { listOfNotNull(it.localizedTitle, it.originalTitle) }
                .mapNotNull { words(it).firstOrNull() }.toSet()

        /**
         * True for a card worth looking up: no TMDB match yet, no year in the catalog or the name, a name
         * safe to search by, and exactly the title (local or original) of a trending title of its type.
         * [first] is [firstWords] of [candidates]: a 100k scan only parses names that share one. Only rows
         * the provider added since [addedSince]: what trends now is new, and an old undated copy is more
         * likely the original a remake is named after. [undatedWishes] are wished titles TMDB gives no year
         * yet: a name match never pairs them (it needs the year), so a copy named like one is looked up even
         * when it has a year, and its TMDB id decides.
         */
        fun wanted(card: DiscoveryCard, candidates: List<TrendingCandidate>, first: Set<String>, addedSince: Long,
            undatedWishes: List<TrendingCandidate> = emptyList()): Boolean {
            if (card.tmdbId != null || card.external || first.isEmpty()) return false
            if (card.year != null && undatedWishes.isEmpty()) return false
            if (VisitWindow.millis(card.addedAt ?: return false) < addedSince) return false
            if (words(card.name).none { it in first }) return false
            if (!ConservativeTitles.safeForAutoMatch(card.name)) return false
            val name = TitleNormalizer.normalize(card.name)
            if (name.query.isBlank()) return false
            val pool = if (card.year != null || name.year != null) undatedWishes else candidates
            return pool.any { c ->
                c.type == card.type && listOfNotNull(c.localizedTitle, c.originalTitle).any { it.equals(name.query, ignoreCase = true) }
            }
        }

        private fun words(text: String): List<String> =
            text.lowercase().split(' ', '|', ':', '-', '.', '[', ']', '(', ')').filter { it.isNotEmpty() }
    }
}
