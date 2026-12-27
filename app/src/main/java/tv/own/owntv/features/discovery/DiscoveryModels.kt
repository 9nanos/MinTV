package tv.own.owntv.features.discovery

import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.TrendingCandidate
import tv.own.owntv.core.metadata.TrendingFeedPage
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.features.metadata.ConservativeTitles

internal data class DiscoveryCard(val id: Long, val sourceId: Long, val stableKey: String, val type: MetadataType,
    val name: String, val poster: String?, val year: Int?, val addedAt: Long?, val rating: Double?,
    val genres: Set<String>, val tmdbId: Int?, val completed: Boolean = false,
    val categoryId: Long? = null, val providerOrder: Int = 0, val variants: List<DiscoveryCard> = emptyList(),
    val folderKey: String? = null, val external: Boolean = false, val wished: Boolean = false, val lost: Boolean = false,
    /** The poster's one context mark ("Ny", "Nytt avsnitt", "3 nya"); null for none. */
    val badge: PosterBadge? = null,
    /** A watched season that the provider has added since (C13b): the card says so. */
    val arrivedSeason: Int? = null,
    /** F10: when and where the show is on TV next ("21:00 på SVT1"), for the "I tablån i kväll" row. */
    val airing: SeriesAiring? = null,
    /** A wide still for a hero that follows focus: TMDB's backdrop when metadata is on, else the provider's. */
    val backdrop: String? = null,
    /** TMDB's original language (ISO 639-1, "sv") when the work's details are cached; null when unknown. */
    val language: String? = null)
/** One airing of a show the profile follows: start and end on the user's clock, and the channel's display name. */
internal data class SeriesAiring(val startMs: Long, val stopMs: Long, val channel: String)
internal enum class DiscoveryKind { FAVORITES, HISTORY, PROVIDER, TOP, TRENDING, RECENT, RATED, RECOMMENDED, GENRE, WISHED, MISSING, NEW_SINCE, ON_AIR, THEME, MINE, COLLECTION }
internal data class DiscoveryRow(val kind: DiscoveryKind, val cards: List<DiscoveryCard>, val genre: String? = null,
    val folder: ProviderFolder? = null, val theme: ShelfTheme? = null,
    /** A film series row's own heading ("James Bond") and TMDB collection id. */
    val label: String? = null, val collectionId: Int? = null,
    /** "Mina filmer/serier" only: the full list its "Show all" opens, when a list it was made from was cut off. */
    val showAllAs: DiscoveryKind? = null) {
    val key: String get() = folder?.let { "provider:${it.stableKey}" } ?: theme?.let { "theme:$it" }
        ?: collectionId?.let { "collection:$it" } ?: "$kind:$genre"
}
internal data class DiscoveryShelf(val rows: List<DiscoveryRow> = emptyList(), val rankedAt: Long? = null,
    val failed: Boolean = false, val bounded: Boolean = false, val hero: DiscoveryHero? = null)

/** Pure local resolver. A time/rating/popularity/name resemblance alone is never identity. */
internal object DiscoverySelection {
    fun candidate(card: DiscoveryCard, candidates: List<TrendingCandidate>): TrendingCandidate? {
        if (candidates.isEmpty()) return null
        if (card.tmdbId != null) return candidates.singleOrNull { it.type == card.type && it.tmdbId == card.tmdbId }
        if (!ConservativeTitles.safeForAutoMatch(card.name)) return null
        val name = TitleNormalizer.normalize(card.name)
        val year = card.year ?: name.year ?: return null // Remakes/undated titles require a verified ID.
        return candidates.filter { it.type == card.type && it.year == year &&
            listOfNotNull(it.localizedTitle, it.originalTitle).any { title -> name.query.equals(title, ignoreCase = true) }
        }.distinctBy { it.tmdbId }.singleOrNull()
    }
    fun ranking(cards: List<DiscoveryCard>, candidates: List<TrendingCandidate>): List<DiscoveryCard> =
        cards.mapNotNull { card -> candidate(card, candidates)?.let { it to card } }
            .sortedWith(compareBy<Pair<TrendingCandidate, DiscoveryCard>> { it.first.trendingRank }.thenBy { it.second.sourceId }.thenBy { it.second.id })
            .distinctBy { it.first.tmdbId }.take(20).map { it.second }
    fun recommend(card: DiscoveryCard, genres: Set<String>): Int =
        if (card.completed) 0 else card.genres.count { it in genres }
}

/** Fixed-size collector: never retain an entire catalog in Compose merely to sort it. */
internal class DiscoveryAccumulator(private val candidates: List<TrendingCandidate>, private val seedGenres: Set<String>,
    private val wishes: List<WishItem> = emptyList(), private val showMissing: Boolean = false,
    private val now: Long = System.currentTimeMillis(), private val seen: Set<Long> = emptySet(),
    private val since: Long? = null, lens: CopyLens = CopyLens.NONE, private val arrivals: Map<Long, Int> = emptyMap()) {
    private val newSince = mutableListOf<DiscoveryCard>()
    // C12 Veckan i din katalog: new episodes of a series you follow lead, then the newest arrivals.
    private val newOrder = compareByDescending<DiscoveryCard> { it.badge is PosterBadge.NewEpisodes }
        .thenByDescending { it.addedAt?.let(VisitWindow::millis) ?: 0L }
    private val ranked = mutableMapOf<Int, Pair<TrendingCandidate, DiscoveryCard>>()
    private val owned = HashSet<Int>()
    private val wishCandidates = wishes.mapIndexed { index, wish -> wish.asCandidate(index + 1) }
    private val wishedFound = linkedMapOf<Int, DiscoveryCard>()
    private val arrived = linkedMapOf<Long, DiscoveryCard>()
    /** Which copy of an owned title a row shows: the profile's best copy (C14), then the oldest source. */
    private val versionOrder = lens.order(compareBy<DiscoveryCard> { it.sourceId }.thenBy { it.id })
    private val recentOrder = compareByDescending<DiscoveryCard> { it.addedAt }
    private val ratingOrder = compareByDescending<DiscoveryCard> { it.rating }
    private val recommendationOrder = compareByDescending<DiscoveryCard> { DiscoverySelection.recommend(it, seedGenres) }
        .thenByDescending { it.rating ?: 0.0 }
    private val genreOrder = compareByDescending<DiscoveryCard> { it.addedAt ?: 0L }
    private val recent = mutableListOf<DiscoveryCard>()
    private val rated = mutableListOf<DiscoveryCard>()
    private val recommended = mutableListOf<DiscoveryCard>()
    private val genres = linkedMapOf<String, MutableList<DiscoveryCard>>()
    private var work = ""
    /** Each kept card's work key, so a row's dozen cards are not washed again for every card scanned. */
    private val works = HashMap<String, String>()
    /**
     * One card per work: a provider that lists one film in a 4K folder and a subtitled folder shows it once,
     * with the profile's best copy in front and the others (at most three) behind a long press.
     */
    private fun keep(rows: MutableList<DiscoveryCard>, card: DiscoveryCard, compare: Comparator<DiscoveryCard>) {
        val same = rows.indexOfFirst { (works[it.stableKey] ?: DiscoveryWorks.key(it)) == work }
        if (same >= 0) {
            val previous = rows[same]
            val copies = (listOf(previous.copy(variants = emptyList())) + previous.variants + card)
                .distinctBy { it.stableKey }.sortedWith(versionOrder).take(4)
            works[card.stableKey] = work
            rows[same] = copies.first().copy(variants = copies.drop(1)); rows.sortWith(compare)
            return
        }
        if (rows.size == 12 && compare.compare(card, rows.last()) >= 0) return
        works[card.stableKey] = work
        rows += card; rows.sortWith(compare); if (rows.size > 12) rows.removeAt(rows.lastIndex)
    }
    fun add(card: DiscoveryCard) {
        work = DiscoveryWorks.key(card)
        arrivals[card.id]?.let { season -> arrived[card.id] = card.copy(arrivedSeason = season) }
        if (wishCandidates.isNotEmpty()) DiscoverySelection.candidate(card, wishCandidates)?.let { wish ->
            owned += wish.tmdbId
            val previous = wishedFound[wish.tmdbId]
            if (previous == null || versionOrder.compare(card, previous) < 0) wishedFound[wish.tmdbId] = card.copy(wished = true)
        }
        DiscoverySelection.candidate(card, candidates)?.let { candidate ->
            owned += candidate.tmdbId
            val previous = ranked[candidate.tmdbId]
            if (previous != null) {
                if (versionOrder.compare(card, previous.second) < 0) ranked[candidate.tmdbId] = candidate to card
            } else if (ranked.size < 20) ranked[candidate.tmdbId] = candidate to card
            else {
                // Keep the 20 best-ranked titles the library owns, not the first 20 the scan happens to meet.
                val worst = ranked.maxByOrNull { it.value.first.trendingRank } ?: return@let
                if (candidate.trendingRank < worst.value.first.trendingRank) {
                    ranked.remove(worst.key); ranked[candidate.tmdbId] = candidate to card
                }
            }
        }
        if (card.addedAt != null && card.addedAt > 0) keep(recent, card, recentOrder)
        if (since != null && card.addedAt != null && card.addedAt > 0 && VisitWindow.millis(card.addedAt) > since &&
            VisitWindow.millis(card.addedAt) <= now + 24 * 60 * 60_000L && !card.completed) keep(newSince, card, newOrder)
        // C12: a followed series that gained episodes this week is new to you even if you opened MinTV since.
        else if (card.badge is PosterBadge.NewEpisodes && card.addedAt != null && card.addedAt > 0 &&
            VisitWindow.millis(card.addedAt).let { it <= now + 24 * 60 * 60_000L && now - it <= PosterBadges.NEW_FOR_MS }) keep(newSince, card, newOrder)
        if (card.rating != null && card.rating in 7.0..10.0) keep(rated, card, ratingOrder)
        if (DiscoverySelection.recommend(card, seedGenres) > 0) keep(recommended, card, recommendationOrder)
        for (genre in card.genres.sorted().take(6)) {
            if (genre !in genres && genres.size >= 6) continue
            keep(genres.getOrPut(genre) { mutableListOf() }, card, genreOrder)
        }
    }
    /** Wished titles that are missing first, then what trends but the provider lacks. Kids profiles never see it. */
    fun missing(): List<DiscoveryCard> {
        if (!showMissing) return emptyList()
        val wishedIds = wishes.map { it.tmdbId }.toSet()
        val wanted = wishCandidates.filter { it.tmdbId !in owned }
        // Only a title the profile can read: TMDB falls back to the original ("오징어 게임") when it has no Swedish
        // title; a trending title with no Latin-script name is left out (beta 8: Korean, Japanese, Chinese).
        val trending = candidates.sortedBy { it.trendingRank }.filter { it.tmdbId !in owned && it.tmdbId !in wishedIds }
            .mapNotNull { c -> MissingTitles.readable(c) }
        val lostIds = wishes.filter { it.lostAt != null }.map { it.tmdbId }.toSet()
        return (wanted + trending).take(12).map { external(it, it.tmdbId in wishedIds).copy(lost = it.tmdbId in lostIds) }
    }
    private fun external(candidate: TrendingCandidate, wished: Boolean) = DiscoveryCard(-candidate.tmdbId.toLong(), -1,
        "tmdb:${candidate.type}:${candidate.tmdbId}", candidate.type, candidate.localizedTitle,
        candidate.posterPath?.let { "https://image.tmdb.org/t/p/w342$it" }, candidate.year, null, null, emptySet(),
        candidate.tmdbId, external = true, wished = wished,
        backdrop = candidate.backdropPath?.let { "https://image.tmdb.org/t/p/w780$it" })
    /** Wishes the provider has now, so the repository can stamp when each was first found. */
    fun foundWishes(): Set<Int> = wishedFound.keys.toSet()
    fun rows(): List<DiscoveryRow> = buildList {
        // "Nu i ditt bibliotek" never goes stale: a title leaves once seen, or 14 days after it first appeared.
        val fresh = wishes.filter { it.foundAt == null || now - it.foundAt in 0 until WishlistCodec.FOUND_FOR_MS }
            .mapNotNull { wishedFound[it.tmdbId] }.filter { !it.completed && it.id !in seen }
        // A watched season that arrived leads: the show was seen before, that is why it was watched.
        val came = arrivals.keys.mapNotNull { arrived[it] }
        val wishedRow = (came + fresh.filterNot { card -> came.any { it.id == card.id } }).take(12)
        if (wishedRow.isNotEmpty()) add(DiscoveryRow(DiscoveryKind.WISHED, wishedRow))
        missing().takeIf { it.isNotEmpty() }?.let { add(DiscoveryRow(DiscoveryKind.MISSING, it)) }
        val ranking = ranked.values.sortedWith(compareBy<Pair<TrendingCandidate, DiscoveryCard>> { it.first.trendingRank }
            .thenBy { it.second.sourceId }.thenBy { it.second.id }).map { it.second }
        if (ranking.isNotEmpty()) add(DiscoveryRow(DiscoveryKind.TOP, ranking.take(10)))
        if (ranking.size > 10) add(DiscoveryRow(DiscoveryKind.TRENDING, ranking.drop(10).take(12)))
        // "Nytt sedan sist" replaces the generic recent row when there is something new since the last visit.
        if (newSince.isNotEmpty()) add(DiscoveryRow(DiscoveryKind.NEW_SINCE, newSince.toList()))
        else if (recent.isNotEmpty()) add(DiscoveryRow(DiscoveryKind.RECENT, recent.toList()))
        if (rated.isNotEmpty()) add(DiscoveryRow(DiscoveryKind.RATED, rated.toList()))
        if (recommended.isNotEmpty()) add(DiscoveryRow(DiscoveryKind.RECOMMENDED, recommended.toList()))
        // A genre comes only from TMDB data the catalog has cached: with little cached, a genre row held one or
        // two films (beta 6: "Action" showed one Bond film twice). A thin shelf is no shelf, as for the themes.
        genres.forEach { (genre, cards) -> if (cards.size >= ThemeShelves.MIN) add(DiscoveryRow(DiscoveryKind.GENRE, cards.toList(), genre)) }
    }
}

/** Which TMDB title a "Saknas hos dig" card shows: Swedish (TMDB's localized title) or English/original in Latin script. */
internal object MissingTitles {
    fun latin(title: String?): Boolean {
        if (title.isNullOrBlank()) return false
        val letters = title.filter { it.isLetter() }
        return letters.isNotEmpty() && letters.all { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.LATIN }
    }

    /** [candidate] with a readable title, or null when neither its localized nor its original title is in Latin script. */
    fun readable(candidate: TrendingCandidate): TrendingCandidate? = when {
        latin(candidate.localizedTitle) -> candidate
        latin(candidate.originalTitle) -> candidate.copy(localizedTitle = candidate.originalTitle!!)
        else -> null
    }
}

/** How deep MinTV reads the external TMDB trending feed. Shared cache with Core, which stores at most two pages. */
internal object TrendingDepth {
    const val PAGES = 3
    const val CANDIDATES = PAGES * 20
    fun extraPages(totalPages: Int): List<Int> = (2..minOf(PAGES, totalPages)).toList()
    fun deepEnough(loaded: Int, total: Int): Boolean = loaded >= minOf(PAGES, maxOf(total, 1))
    fun merge(pages: List<TrendingFeedPage>): List<TrendingCandidate> = TrendingFeedPage.merge(pages, CANDIDATES)
}

/** A card from outside the catalog becomes a wish with exactly what TMDB said about it. */
internal fun DiscoveryCard.toWish(now: Long): WishItem? = tmdbId?.takeIf { external && it > 0 }?.let {
    WishItem(type, it, name, null, year, poster?.substringAfter("/t/p/w342", "")?.takeIf { path -> path.startsWith("/") }, now)
}

/**
 * Which cards are the same work. A verified TMDB id with a year decides; without one, the washed title
 * ("Dune [Multi-Subs] [2021]" and "4K| Dune" are both "dune") and the same year. A card without a year is
 * only ever itself: "Dune" from 1984 and from 2021 never merge on a name alone.
 */
internal object DiscoveryWorks {
    fun key(card: DiscoveryCard): String {
        // A verified TMDB id is one work whatever the copy's name or year says: "James Bond Octopussy
        // [Multi-Subs]" without a year and "Octopussy [1983]" are the same film (beta 6: two cards in a row).
        card.tmdbId?.takeIf { it > 0 }?.let { return "${card.type}:$it" }
        val year = card.year ?: return card.stableKey
        val title = tv.own.owntv.features.metadata.VodTitles.display(card.name).lowercase(java.util.Locale.ROOT)
        return "${card.type}:$title:$year"
    }
}

/** The "Bevakas" marks set by OK since the shelf was built, on the cards the provider lacks. */
internal object ShelfWishMarks {
    fun apply(shelf: DiscoveryShelf, marks: Map<String, Boolean>): DiscoveryShelf {
        if (marks.isEmpty()) return shelf
        fun DiscoveryCard.marked(): DiscoveryCard = marks[stableKey]?.takeIf { external && it != wished }?.let { copy(wished = it) } ?: this
        return shelf.copy(rows = shelf.rows.map { row -> row.copy(cards = row.cards.map { it.marked() }) })
    }
}
