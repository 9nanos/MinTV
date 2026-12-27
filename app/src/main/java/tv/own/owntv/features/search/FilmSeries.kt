package tv.own.owntv.features.search

import android.content.Context
import tv.own.owntv.R
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.metadata.CollectionPart
import tv.own.owntv.core.metadata.CollectionRef
import tv.own.owntv.core.metadata.MetadataProvider
import tv.own.owntv.core.metadata.MetadataSearchResult
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.MovieCollection
import tv.own.owntv.core.metadata.PersonRef
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.repository.ActiveProfileSources
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.features.shell.components.MediaSeriesPart
import tv.own.owntv.features.shell.components.MediaSeriesUi
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.catalog.readCatalog
import tv.own.owntv.features.metadata.VodTitles

/** A film series found for a search: its name and the films the catalog has, in release order. */
internal data class FoundSeries(val name: String, val movies: List<MovieEntity>, val missing: Int)

/**
 * Filmserier: "bond" finds every Bond film the catalog holds, also "Tomorrow Never Dies", which never
 * says Bond. TMDB's collections name the films of a series; the catalog's own copies are matched to them
 * strictly: a verified TMDB id, or the same washed title (or original title) AND the same year. A title
 * without a year in the catalog only joins by a verified id. Matching too little beats matching wrong.
 */
internal object FilmSeriesMatch {
    private val marks = Regex("\\p{M}+")
    private val split = Regex("[^\\p{L}\\p{N}]+")
    private val filler = setOf("collection", "samling", "samlingen", "filmerna", "films", "movies", "the", "film")

    fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase(Locale.ROOT)
            .split(split).filter { it.isNotEmpty() }.joinToString(" ")

    /** Every word of [query] (filler aside) starts a word of the collection's name: "bond" → "James Bond Collection". */
    fun queryNames(query: String, collection: String): Boolean {
        val words = fold(query).split(' ').filter { it.isNotEmpty() && it !in filler }
        if (words.isEmpty() || words.sumOf { it.length } < 3) return false
        val name = fold(collection).split(' ')
        return words.all { w -> name.any { it.startsWith(w) } }
    }

    private val tail = Regex("(?i)[\\s-]*(collection|samlingen|samling|filmsamling|kollektion|filmerna)$")

    /** "James Bond Collection" / "James Bond-samlingen" → "James Bond"; the name as-is if nothing is left. */
    fun shortName(name: String): String = name.trim().replace(tail, "").trim().ifEmpty { name.trim() }

    /** A search that can be a person's whole name: two to four words, folded; null otherwise. */
    fun personQuery(text: String): String? = fold(text).takeIf { it.split(' ').size in 2..4 && it.length >= 5 }

    /**
     * The details page's series grid: every part, the open film marked, and each other film the provider
     * has (and does not hide) carrying the copy that OK opens. Parts the provider lacks open nothing.
     */
    /**
     * The copies this profile may see: not hidden one by one, and not in a hidden, locked or (for a
     * children's profile) adult category. A copy in such a category is neither shown nor opened, so to
     * the series it is the same as one the provider lacks.
     */
    fun allowed(movies: Collection<MovieEntity>, hiddenItems: Set<String>, forbiddenCategories: Set<Long>): Set<Long> =
        movies.filter { CustomizeKeys.movie(it) !in hiddenItems && (it.categoryId == null || it.categoryId !in forbiddenCategories) }
            .mapTo(HashSet()) { it.id }

    /** [parts] released in [years] and, when [onlyTmdbIds] is given, among those films (a person's). */
    fun narrow(parts: List<CollectionPart>, years: IntRange?, onlyTmdbIds: Set<Int>?): List<CollectionPart> =
        parts.filter { p -> (years == null || p.year?.let { it in years } == true) && (onlyTmdbIds == null || p.tmdbId in onlyTmdbIds) }

    fun detailsParts(matched: List<Pair<CollectionPart, List<Long>>>, openTmdbId: Int, openable: Set<Long>, seen: Set<Long>,
        own: (List<Long>) -> String? = { null }, thisYear: Int = Int.MAX_VALUE, poster: (String?) -> String?): List<MediaSeriesPart> =
        // A film not out yet ("Untitled …", no year or a later one) is not "missing": it is left out until released.
        matched.filter { (part, ids) -> ids.isNotEmpty() || (part.year?.let { it <= thisYear } == true) }.map { (part, ids) ->
        val current = part.tmdbId == openTmdbId
        MediaSeriesPart(part.title, part.year, poster(part.posterPath) ?: own(ids), ids.isNotEmpty(), ids.any { it in seen }, current,
            if (current) null else ids.firstOrNull { it in openable })
    }

    /**
     * Series names a provider may have put before a title: its first two words, then its first word,
     * each only with words left after it ("A B C" → "A B", "A"). Nothing for a one- or two-letter word.
     */
    fun seriesGuesses(title: String): List<String> {
        val words = fold(title).split(' ').filter { it.isNotEmpty() }
        return listOf(2, 1).filter { n -> words.size > n && words.take(n).sumOf { it.length } >= 3 }
            .map { n -> words.take(n).joinToString(" ") }
    }

    /** The one collection part [row] is, among [collections] (by [match]'s rule, series name included); null for none or several. */
    fun partOf(row: Row, collections: List<MovieCollection>): Pair<MovieCollection, CollectionPart>? =
        collections.distinctBy { it.id }.flatMap { c ->
            match(c.parts, listOf(row), c.name).filter { it.second.isNotEmpty() }.map { c to it.first }
        }.singleOrNull()

    /** A catalog row as the matcher sees it. */
    data class Row(val id: Long, val name: String, val year: Int?, val tmdbId: Int?)

    /**
     * Each part with the catalog rows that are it, parts in release order; one row joins one part at most.
     * With [seriesName] a provider's "James Bond Octopussy [1983]" is Octopussy too: the series' short name
     * before the part's own title, the same year. Nothing else may stand before it.
     */
    fun match(parts: List<CollectionPart>, rows: List<Row>, seriesName: String? = null): List<Pair<CollectionPart, List<Long>>> {
        val used = HashSet<Long>()
        val series = seriesName?.let { fold(shortName(it)) }?.takeIf { it.length >= 3 }
        val partIds = parts.mapTo(HashSet()) { it.tmdbId }
        return parts.map { part ->
            val own = listOfNotNull(part.title, part.originalTitle).map(::fold).filter { it.isNotEmpty() }
            val titles = (own + (if (series == null) emptyList() else own.map { "$series $it" })).toSet()
            val prefixed = if (series == null) emptySet() else own.mapTo(HashSet()) { "$series $it" }
            val ids = rows.filter { row ->
                // A cached id that names no film of the series (a wrong match) does not hide a copy whose exact
                // title and year say it is this part (beta 8: GoldenEye was missing from the Bond row).
                row.id !in used && (row.tmdbId == part.tmdbId || ((row.tmdbId == null || row.tmdbId !in partIds) && row.year != null && part.year != null &&
                    row.year == part.year && fold(VodTitles.display(row.name)) in titles) ||
                    // "James Bond Octopussy" with no year at all: the series' name and the film's whole title say it.
                    (row.tmdbId == null && row.year == null && fold(VodTitles.display(row.name)) in prefixed))
            }.map { it.id }
            used += ids
            part to ids
        }
    }
}

internal class FilmSeriesReader(
    private val context: Context,
    private val db: OwnTVDatabase,
    private val settings: SettingsRepository,
    private val provider: MetadataProvider,
    private val customize: CustomizationStore,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val learning = AtomicBoolean(false)
    private val prefs = context.getSharedPreferences("mintv_film_series", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val titleSearches = object : LinkedHashMap<String, Pair<Long, List<MetadataSearchResult>>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<MetadataSearchResult>>>) = size > 32
    }
    private val peopleSearches = object : LinkedHashMap<String, Pair<Long, List<PersonRef>>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<PersonRef>>>) = size > 32
    }
    private val searches = object : LinkedHashMap<String, Pair<Long, List<CollectionRef>>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<CollectionRef>>>) = size > 64
    }

    suspend fun find(profileId: Long, sources: ActiveProfileSources, query: String): FoundSeries? = withContext(Dispatchers.IO) {
        if (profileId < 0 || sources.profileId != profileId || sources.movieSourceIds.isEmpty()) return@withContext null
        val online = settings.metadataConfig().enabled
        // Fråga MinTV: "Bond med Daniel Craig", "filmer med Tom Hanks från 90-talet". The person and the
        // time narrow the series; what is left names it. A plain "bond" or "tom hanks" reads as before.
        val ask = AskMinTv.parse(query)
        val years = ask?.yearFrom?.let { from -> from..(ask.yearTo ?: from) }
        val subject = AskMinTv.subject(query)
        val named = if (online) AskMinTv.personCandidate(query)?.let { personWork(it) } else null
        val q = FilmSeriesMatch.fold(subject)
        if (q.length >= 3 && !q.all { it.isDigit() || it == ' ' }) {
            val refs = if (online) collections(q)?.filter { FilmSeriesMatch.queryNames(q, it.name) }?.take(2).orEmpty() else emptyList()
            val fetched = refs.mapNotNull { collection(it.id) }
            // TMDB unreachable, refused or off: the series written into the app still answer "bond".
            val candidates = fetched + KnownFilmSeries.named(q).filter { k -> fetched.none { it.id == k.id } }
            for (collection in candidates) {
                if (collection.parts.size < 2) continue
                val parts = FilmSeriesMatch.narrow(collection.parts, years, named?.second?.mapTo(HashSet()) { it.tmdbId })
                val found = held(profileId, sources, parts, minimum = if (parts.size < collection.parts.size) 1 else 2, seriesName = collection.name) ?: continue
                val name = named?.let { context.getString(R.string.mintv_series_with_person, FilmSeriesMatch.shortName(collection.name), it.first.name) }
                    ?: collection.name
                return@withContext FoundSeries(name, found.first, found.second)
            }
        }
        if (!online) return@withContext null
        if (q.isNotEmpty() && named == null && years == null) return@withContext person(profileId, sources, query)
        val work = named ?: return@withContext null
        val parts = FilmSeriesMatch.narrow(work.second, years, null)
        held(profileId, sources, parts, minimum = if (years != null) 1 else 2)?.let { FoundSeries(work.first.name, it.first, 0) }
    }

    /** The catalog's films among [parts] this profile may see, in [parts]' order, and how many [parts] it
     *  lacks; null below [minimum] films. */
    private suspend fun held(profileId: Long, sources: ActiveProfileSources, parts: List<CollectionPart>, minimum: Int,
        seriesName: String? = null): Pair<List<MovieEntity>, Int>? {
        if (parts.isEmpty()) return null
        val matched = FilmSeriesMatch.match(parts, rows(sources.movieSourceIds, parts), seriesName)
        val ids = matched.flatMap { it.second }
        if (matched.count { it.second.isNotEmpty() } < minimum) return null
        val byId = db.movieDao().getByIds(ids).associateBy { it.id }
        val allowed = visible(profileId, sources.movieSourceIds, byId.values)
        val movies = ids.mapNotNull { byId[it] }.filter { it.id in allowed }
        val thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        // Missing = released and not held: a film still to come is not counted.
        return if (movies.size < minimum) null
            else movies to matched.count { (part, ids) -> ids.isEmpty() && part.year?.let { it <= thisYear } == true }
    }

    /**
     * Personer: "tom hanks" or "filmer med Tom Hanks" finds the films the catalog has with them, acted or
     * directed, best known first. Only a person whose whole name is the query (accents aside) counts, and
     * the name needs two words, so "bond" never turns into somebody called Bond.
     */
    private suspend fun person(profileId: Long, sources: ActiveProfileSources, name: String): FoundSeries? {
        val work = personWork(AskMinTv.personCandidate(name) ?: name) ?: return null
        return held(profileId, sources, work.second, minimum = 2)?.let { FoundSeries(work.first.name, it.first, 0) }
    }

    /** The person [name] names exactly (TMDB), and their films, best known first. */
    private suspend fun personWork(name: String): Pair<PersonRef, List<CollectionPart>>? {
        val wanted = FilmSeriesMatch.personQuery(name) ?: return null
        val ref = people(wanted)?.firstOrNull { FilmSeriesMatch.fold(it.name) == wanted } ?: return null
        val films = personFilms(ref.id)?.parts?.take(PERSON_FILMS)?.takeIf { it.isNotEmpty() } ?: return null
        return ref to films
    }

    /**
     * Samma film, annan titel: "sagan om ringen" finds the provider's "The Lord of the Rings", and the other
     * way round. TMDB's search knows a film's title in the metadata language and its original title; a hit
     * counts only when every word of the search starts a word of one of them, and the catalog copy must be
     * the same film by the strict matcher (verified id, or title and year). At most six films are tried.
     */
    suspend fun otherTitles(profileId: Long, sources: ActiveProfileSources, query: String): List<MovieEntity> = withContext(Dispatchers.IO) {
        if (profileId < 0 || sources.profileId != profileId || sources.movieSourceIds.isEmpty()) return@withContext emptyList()
        val q = FilmSeriesMatch.fold(query)
        if (q.length < 4 || q.all { it.isDigit() || it == ' ' }) return@withContext emptyList()
        if (!settings.metadataConfig().enabled) return@withContext emptyList()
        val films = titles(q)?.filter { r -> FilmSeriesMatch.queryNames(q, r.title) || r.originalTitle?.let { FilmSeriesMatch.queryNames(q, it) } == true }
            ?.take(TITLE_HITS)?.map { CollectionPart(it.tmdbId, it.title, it.originalTitle, it.year, null) }
        if (films.isNullOrEmpty()) return@withContext emptyList()
        val ids = FilmSeriesMatch.match(films, rows(sources.movieSourceIds, films)).flatMap { it.second }
        if (ids.isEmpty()) return@withContext emptyList()
        val byId = db.movieDao().getByIds(ids).associateBy { it.id }
        val allowed = visible(profileId, sources.movieSourceIds, byId.values)
        ids.mapNotNull { byId[it] }.filter { it.id in allowed }
    }

    private suspend fun titles(q: String): List<MetadataSearchResult>? = lock.withLock {
        titleSearches[q]?.takeIf { now() - it.first < SEARCH_TTL_MS }?.let { return@withLock it.second }
        val found = provider.searchMovie(q, null, false) ?: return@withLock null
        titleSearches[q] = now() to found
        found
    }

    private suspend fun people(q: String): List<PersonRef>? = lock.withLock {
        peopleSearches[q]?.takeIf { now() - it.first < SEARCH_TTL_MS }?.let { return@withLock it.second }
        val found = provider.searchPerson(q) ?: return@withLock null
        peopleSearches[q] = now() to found
        found
    }

    /** A person's films, cached like a collection (key p<id>): the film list is a collection of their own. */
    private suspend fun personFilms(id: Int): MovieCollection? = lock.withLock {
        val key = "p$id"
        prefs.getString(key, null)?.let(::decode)?.takeIf { now() - it.first < COLLECTION_TTL_MS }?.let { return@withLock it.second }
        val fetched = provider.personFilms(id) ?: return@withLock null
        val asCollection = MovieCollection(id, "", null, null, fetched.films.take(PERSON_FILMS))
        prefs.edit().putString(key, encode(now(), asCollection)).apply()
        prune("p", MAX_PEOPLE)
        asCollection
    }

    /**
     * The cached collection film [tmdbId] belongs to, without the network: the shelf reads only this. A
     * stale entry still counts; [learn] refreshes it.
     */
    fun cachedFor(tmdbId: Int): MovieCollection? {
        val id = membership(tmdbId)?.second?.takeIf { it > 0 } ?: return null
        return prefs.getString("c$id", null)?.let(::decode)?.second
    }

    /** Whether [tmdbId]'s membership is known and fresh (and its collection, when it has one, still cached). */
    fun knows(tmdbId: Int): Boolean {
        val (at, id) = membership(tmdbId) ?: return false
        return now() - at < COLLECTION_TTL_MS && (id <= 0 || prefs.contains("c$id"))
    }

    /**
     * Looks up which collection each film belongs to, at most [LEARN_PER_RUN] metered calls, one run at a
     * time, in the app scope. [onLearned] runs when a new collection was cached, so the shelf can redraw.
     */
    fun learn(tmdbIds: List<Int>, onLearned: () -> Unit) {
        val todo = tmdbIds.filter { it > 0 && !knows(it) }.distinct().take(LEARN_PER_RUN)
        if (todo.isEmpty() || !learning.compareAndSet(false, true)) return
        scope.launch(Dispatchers.IO) {
            var learned = false
            try {
                for (tmdbId in todo) {
                    val details = provider.movieDetails(tmdbId) ?: break // a failure or an empty budget: try later
                    val id = details.collection?.id ?: 0
                    prefs.edit().putString("m$tmdbId", "${now()}:$id").apply()
                    if (id > 0 && collection(id) != null) learned = true
                }
                pruneMemberships()
            } finally {
                learning.set(false)
            }
            if (learned) onLearned()
        }
    }

    /**
     * The series a film with no TMDB match is part of, from the collections already cached (a search for
     * "bond" caches the James Bond one): a provider's "James Bond Octopussy [1983]" that TMDB's search
     * cannot name is still the collection's Octopussy by title and year. When no cached collection holds
     * it, the name's first words are asked as a collection ([FilmSeriesMatch.seriesGuesses], at most two
     * metered searches, a dated film only); null when that finds none either.
     */
    suspend fun forCatalogFilm(movie: MovieEntity): MediaSeriesUi? = withContext(Dispatchers.IO) {
        val row = FilmSeriesMatch.Row(movie.id, movie.name, movie.year ?: movie.parsedYear ?: VodTitles.year(movie.name), null)
        val cached = prefs.all.keys.filter { it.startsWith("c") }.mapNotNull { k -> prefs.getString(k, null)?.let(::decode)?.second }
        val collections = cached + KnownFilmSeries.all.filter { k -> cached.none { it.id == k.id } }
        val part = FilmSeriesMatch.partOf(row, collections)
            ?: (if (settings.metadataConfig().enabled) guessed(row) else null) ?: return@withContext null
        remember(part.first)
        prefs.edit().putString("m${part.second.tmdbId}", "${now()}:${part.first.id}").apply()
        forFilm(part.second.tmdbId)
    }

    /** [forCatalogFilm]'s lookup when nothing cached holds [row]: its first words as a TMDB collection. */
    private suspend fun guessed(row: FilmSeriesMatch.Row): Pair<MovieCollection, CollectionPart>? {
        if (row.year == null) return null
        for (guess in FilmSeriesMatch.seriesGuesses(VodTitles.display(row.name))) {
            val q = FilmSeriesMatch.fold(guess)
            val refs = collections(q)?.filter { FilmSeriesMatch.queryNames(q, it.name) }?.take(2) ?: return null
            for (ref in refs) {
                val collection = collection(ref.id) ?: continue
                FilmSeriesMatch.partOf(row, listOf(collection))?.let { return it }
            }
        }
        return null
    }

    /**
     * The series film [tmdbId] is part of, for its details page: every film of it, which ones the provider
     * has and which this profile finished. One metered lookup the first time a film is opened, then cached.
     */
    suspend fun forFilm(tmdbId: Int): MediaSeriesUi? = withContext(Dispatchers.IO) {
        if (tmdbId <= 0) return@withContext null
        if (!knows(tmdbId)) {
            val details = if (settings.metadataConfig().enabled) provider.movieDetails(tmdbId) else null
            if (details != null) {
                val id = details.collection?.id ?: 0
                prefs.edit().putString("m$tmdbId", "${now()}:$id").apply()
                if (id > 0) collection(id)
            } else {
                // No answer from TMDB: a film of a series written into the app still gets its series.
                val known = KnownFilmSeries.containing(tmdbId) ?: return@withContext null
                remember(known)
                prefs.edit().putString("m$tmdbId", "${now()}:${known.id}").apply()
            }
        }
        val collection = cachedFor(tmdbId)?.takeIf { it.parts.size >= 2 } ?: return@withContext null
        val sources = activeProfileSources(settings, db.sourceDao()).first()
        val found = if (sources.movieSourceIds.isEmpty()) collection.parts.map { it to emptyList<Long>() }
            else FilmSeriesMatch.match(collection.parts, rows(sources.movieSourceIds, collection.parts), collection.name)
        val byId = db.movieDao().getByIds(found.flatMap { it.second }).associateBy { it.id }
        // A copy in a hidden/locked/adult category is dropped entirely: not "have", not openable.
        val openable = visible(sources.profileId, sources.movieSourceIds, byId.values)
        val matched = found.map { (part, ids) -> part to ids.filter { it in openable } }
        val seen = finished(sources.profileId, matched.flatMap { it.second })
        // A built-in series has no TMDB posters: a film the provider has shows the provider's own.
        MediaSeriesUi(FilmSeriesMatch.shortName(collection.name),
            FilmSeriesMatch.detailsParts(matched, tmdbId, openable, seen, own = { ids -> ids.firstNotNullOfOrNull { byId[it]?.posterUrl } },
                thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)) {
                MetadataImages.poster(it, "w342")
            })
    }

    /**
     * Mer som den här: the films TMDB recommends for film [tmdbId] that the provider has, strictly matched,
     * in TMDB's order, at most [SIMILAR_SHOWN]. One metered call per film, cached 30 days (key r<id>).
     */
    suspend fun similar(tmdbId: Int): List<MediaSeriesPart> = withContext(Dispatchers.IO) {
        if (tmdbId <= 0 || !settings.metadataConfig().enabled) return@withContext emptyList()
        val films = recommended(tmdbId)?.parts?.filter { it.tmdbId != tmdbId }.orEmpty()
        if (films.isEmpty()) return@withContext emptyList()
        val sources = activeProfileSources(settings, db.sourceDao()).first()
        if (sources.movieSourceIds.isEmpty()) return@withContext emptyList()
        val matched = FilmSeriesMatch.match(films, rows(sources.movieSourceIds, films)).filter { it.second.isNotEmpty() }
        val byId = db.movieDao().getByIds(matched.flatMap { it.second }).associateBy { it.id }
        val allowed = visible(sources.profileId, sources.movieSourceIds, byId.values)
        val seen = finished(sources.profileId, allowed.toList())
        matched.mapNotNull { (part, ids) ->
            val visible = ids.mapNotNull { byId[it] }.filter { it.id in allowed }
            if (visible.isEmpty()) null
            else MediaSeriesPart(part.title, part.year, MetadataImages.poster(part.posterPath, "w342"), true,
                visible.any { it.id in seen }, false)
        }.take(SIMILAR_SHOWN)
    }

    private suspend fun recommended(tmdbId: Int): MovieCollection? = lock.withLock {
        val key = "r$tmdbId"
        prefs.getString(key, null)?.let(::decode)?.takeIf { now() - it.first < COLLECTION_TTL_MS }?.let { return@withLock it.second }
        val found = provider.recommendations(MetadataType.MOVIE, tmdbId) ?: return@withLock null
        val asCollection = MovieCollection(tmdbId, "", null, null,
            found.take(SIMILAR_ASKED).map { CollectionPart(it.tmdbId, it.title, it.originalTitle, it.year, it.posterPath) })
        prefs.edit().putString(key, encode(now(), asCollection)).apply()
        prune("r", MAX_COLLECTIONS)
        asCollection
    }

    /** [FilmSeriesMatch.allowed] for [profileId]: its hidden items, hidden and locked categories, and
     *  for a children's profile the adult ones — the same rule as the shelves and Search. */
    private suspend fun visible(profileId: Long, sourceIds: List<Long>, movies: Collection<MovieEntity>): Set<Long> {
        if (movies.isEmpty()) return emptySet()
        val cust = customize.observeVisible(profileId, MediaType.MOVIE).first()
        val isKids = db.profileDao().getById(profileId)?.isKids ?: false
        val forbidden = if (cust.hiddenCategories.isEmpty() && !isKids) emptySet()
            else tv.own.owntv.core.content.AdultCategoryClassifier.hiddenCategoryIds(
                db.categoryDao().observe(sourceIds, MediaType.MOVIE).first(), cust.hiddenCategories, isKids)
        return FilmSeriesMatch.allowed(movies, cust.hiddenItems.keys, forbidden)
    }

    private suspend fun finished(profileId: Long, ids: List<Long>): Set<Long> {
        if (profileId < 0 || ids.isEmpty()) return emptySet()
        val args = mutableListOf<Any>(profileId, MediaType.MOVIE.name)
        args.addAll(ids)
        val sql = "SELECT itemId FROM playback_progress WHERE profileId=? AND mediaType=? AND itemId IN (${ids.joinToString(",") { "?" }})" +
            " AND durationMs>0 AND positionMs >= durationMs * 0.9"
        return db.readCatalog(sql, args.toTypedArray()) { cursor -> buildSet { while (cursor.moveToNext()) add(cursor.getLong(0)) } }
    }

    /** Caches a built-in [collection] as stale (time 0) unless TMDB's own is cached: TMDB's replaces it when it answers. */
    private fun remember(collection: MovieCollection) {
        if (!prefs.contains("c${collection.id}")) prefs.edit().putString("c${collection.id}", encode(0L, collection)).apply()
    }

    private fun membership(tmdbId: Int): Pair<Long, Int>? {
        val raw = prefs.getString("m$tmdbId", null) ?: return null
        val at = raw.substringBefore(':').toLongOrNull() ?: return null
        val id = raw.substringAfter(':').toIntOrNull() ?: return null
        return at to id
    }

    private fun pruneMemberships() {
        val all = prefs.all.filterKeys { it.startsWith("m") }
        if (all.size <= MAX_MEMBERSHIPS) return
        val oldest = all.entries.sortedBy { (it.value as? String)?.substringBefore(':')?.toLongOrNull() ?: 0L }
        prefs.edit().apply { oldest.take(all.size - MAX_MEMBERSHIPS).forEach { remove(it.key) } }.apply()
    }

    private suspend fun collections(q: String): List<CollectionRef>? = lock.withLock {
        searches[q]?.takeIf { now() - it.first < SEARCH_TTL_MS }?.let { return@withLock it.second }
        val found = provider.searchCollection(q) ?: return@withLock null
        searches[q] = now() to found
        found
    }

    private suspend fun collection(id: Int): MovieCollection? = lock.withLock {
        val key = "c$id"
        prefs.getString(key, null)?.let(::decode)?.takeIf { now() - it.first < COLLECTION_TTL_MS }?.let { return@withLock it.second }
        val fetched = provider.collection(id) ?: return@withLock null
        prefs.edit().putString(key, encode(now(), fetched)).apply()
        prune()
        fetched
    }

    /** Catalog rows that could be a part: a verified id, or a name that holds a part's title. One bounded query. */
    private suspend fun rows(sourceIds: List<Long>, parts: List<CollectionPart>): List<FilmSeriesMatch.Row> {
        val titles = parts.flatMap { listOfNotNull(it.title, it.originalTitle) }.map { it.lowercase(Locale.ROOT) }.distinct().take(80)
        val args = mutableListOf<Any>(MOVIE_KEY_PREFIX, MOVIE_TYPE)
        args.addAll(sourceIds)
        val idMarks = parts.joinToString(",") { "?" }
        parts.forEach { args += it.tmdbId }
        titles.forEach { args += "%$it%" }
        val sql = "SELECT c.id,c.name,COALESCE(c.year,c.parsedYear),m.tmdbId FROM movies c" +
            " LEFT JOIN metadata_match m ON m.localKey = (? || c.sourceId || ':' || COALESCE(c.remoteId,c.name)) AND m.type = ? AND m.confidence >= 0.92" +
            " WHERE c.sourceId IN (${sourceIds.joinToString(",") { "?" }}) AND (m.tmdbId IN ($idMarks)" +
            titles.joinToString("") { " OR c.nameKey LIKE ?" } + ") LIMIT $SCAN_LIMIT"
        return db.readCatalog(sql, args.toTypedArray()) { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1)
                    add(FilmSeriesMatch.Row(cursor.getLong(0), name,
                        if (cursor.isNull(2)) VodTitles.year(name) else cursor.getInt(2), if (cursor.isNull(3)) null else cursor.getInt(3)))
                }
            }
        }
    }

    /**
     * Sök som tål stavfel: names of films and series that hold one of [patterns] ([Typos.patterns]), at most
     * [TYPO_SCAN] per kind. Only candidates: the search itself then runs on the corrected word, with every
     * rule a search has (hidden and adult categories).
     */
    suspend fun spelledLike(sources: ActiveProfileSources, patterns: List<String>): List<String> = withContext(Dispatchers.IO) {
        if (patterns.isEmpty()) return@withContext emptyList()
        val names = ArrayList<String>()
        for ((table, ids) in listOf(MOVIE_TABLE to sources.movieSourceIds, SERIES_TABLE to sources.seriesSourceIds)) {
            if (ids.isEmpty()) continue
            val args = ArrayList<Any>(ids)
            patterns.forEach { args += "%$it%" }
            val sql = "SELECT name FROM $table WHERE sourceId IN (${ids.joinToString(",") { "?" }}) AND (" +
                patterns.joinToString(" OR ") { "nameKey LIKE ?" } + ") LIMIT $TYPO_SCAN"
            db.readCatalog(sql, args.toTypedArray()) { cursor -> while (cursor.moveToNext()) names += cursor.getString(0) }
        }
        names
    }

    /**
     * F2 En film, en bricka: [movie]'s copies at its provider that the profile may play (the same title
     * signature AND year, as the grid's GridCopies), the profile's best copy first. Nothing below two, and
     * nothing for a film without signature or year (a remake can share the name). One indexed read.
     */
    suspend fun copies(movie: MovieEntity): List<MovieEntity> = withContext(Dispatchers.IO) {
        val year = movie.parsedYear ?: movie.year
        if (movie.titleSignature.isBlank() || year == null) return@withContext emptyList()
        val ids = db.movieDao().trendingExact(movie.sourceId, listOf(movie.titleSignature))
            .filter { (it.parsedYear ?: it.year) == year }.map { it.id }.take(MAX_COPIES)
        if (ids.size < 2) return@withContext emptyList()
        val all = ids.mapNotNull { if (it == movie.id) movie else db.movieDao().getById(it) }
        val pid = settings.activeProfileIdNow()
        val ok = visible(pid, listOf(movie.sourceId), all)
        val lens = tv.own.owntv.features.discovery.CopyLens.of(settings.preferredAudioLang.first(), settings.preferredSubLang.first())
        all.filter { it.id in ok || it.id == movie.id }.sortedByDescending { lens.score(it.name) }.takeIf { it.size >= 2 }.orEmpty()
    }

    private fun prune(prefix: String = "c", max: Int = MAX_COLLECTIONS) {
        val all = prefs.all.keys.filter { it.startsWith(prefix) }
        if (all.size <= max) return
        val oldest = all.mapNotNull { k -> prefs.getString(k, null)?.let(::decode)?.let { k to it.first } }.sortedBy { it.second }
        prefs.edit().apply { oldest.take(all.size - max).forEach { remove(it.first) } }.apply()
    }

    private fun encode(at: Long, c: MovieCollection): String = JSONObject()
        .put("at", at).put("id", c.id).put("name", c.name).put("poster", c.posterPath).put("backdrop", c.backdropPath)
        .put("parts", JSONArray(c.parts.map { p ->
            JSONObject().put("id", p.tmdbId).put("title", p.title).put("original", p.originalTitle).put("year", p.year).put("poster", p.posterPath)
        })).toString()

    private fun decode(raw: String): Pair<Long, MovieCollection>? = runCatching {
        val o = JSONObject(raw)
        val parts = o.getJSONArray("parts")
        o.getLong("at") to MovieCollection(o.getInt("id"), o.getString("name"), o.optString("poster").takeIf { it.isNotEmpty() && it != "null" },
            o.optString("backdrop").takeIf { it.isNotEmpty() && it != "null" },
            (0 until parts.length()).map { i ->
                val p = parts.getJSONObject(i)
                CollectionPart(p.getInt("id"), p.getString("title"), p.optString("original").takeIf { it.isNotEmpty() && it != "null" },
                    if (p.isNull("year")) null else p.optInt("year"), p.optString("poster").takeIf { it.isNotEmpty() && it != "null" })
            })
    }.getOrNull()

    private companion object {
        const val SEARCH_TTL_MS = 7L * 24 * 60 * 60_000
        const val COLLECTION_TTL_MS = 30L * 24 * 60 * 60_000
        const val MAX_COLLECTIONS = 60
        const val MAX_MEMBERSHIPS = 400
        const val LEARN_PER_RUN = 4
        const val MAX_PEOPLE = 30
        const val TITLE_HITS = 6
        const val SIMILAR_ASKED = 40
        const val SIMILAR_SHOWN = 12
        const val PERSON_FILMS = 120
        const val SCAN_LIMIT = 200
        const val TYPO_SCAN = 60
        /** A film's copies read for its version picker: a provider with more is not listing versions. */
        const val MAX_COPIES = 8
        const val MOVIE_TABLE = "movies"
        const val SERIES_TABLE = "series"
        const val MOVIE_KEY_PREFIX = "movie:"
        const val MOVIE_TYPE = "movie"
    }
}
