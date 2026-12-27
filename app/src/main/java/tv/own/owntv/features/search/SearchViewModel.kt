@file:OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)

package tv.own.owntv.features.search

import android.util.Log
import tv.own.owntv.core.coroutines.loggingFailures
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.SectionCustomizations
import kotlinx.coroutines.flow.Flow
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.ui.stage.PlaylistMark
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.content.SearchIntent
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.core.content.SearchReader
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.core.repository.ActiveProfileSources
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository

/**
 * Cross-section search over a profile's channels, movies and series.
 *
 * The searching itself is core's [SearchReader]: the FTS expression, the hidden items and
 * categories, the kids filter and the Customize renames are the same rules on a phone as on a
 * television, so they are not written twice. What stays here is the screen's own behaviour —
 * debouncing and the recents list. A result is never played here: OK goes to it.
 *
 * Every list on the page (typed results, programmes, the curated intents and the popular channels,
 * spoken queries included) also passes [SearchCategoryFilter] with the profile's [hiddenCategories], so
 * a category hidden or locked on the tabs never surfaces here either (C14).
 */
class SearchViewModel internal constructor(
    private val profileDao: ProfileDao,
    private val sourceDao: SourceDao,
    private val categoryDao: CategoryDao,
    private val settings: SettingsRepository,
    private val searchReader: SearchReader,
    private val metadata: MetadataRepository,
    private val metadataProvider: tv.own.owntv.core.metadata.MetadataProvider,
    private val wishlist: tv.own.owntv.features.discovery.WishlistStore,
    private val customize: CustomizationStore,
    private val askReader: AskReader,
    private val filmSeries: FilmSeriesReader,
) : ViewModel() {
    /** Logs a failure left uncaught in a launch instead of taking the app down (B17). */
    private val scope = viewModelScope.loggingFailures("SearchViewModel")


    // Observe the active profile's sources reactively so adding/removing a playlist refreshes Search
    // immediately (was read once at startup, so a new playlist showed nothing until app restart).
    // Per-section Off flags split the id sets so an Off section never surfaces in results.
    private val ctx: StateFlow<ActiveProfileSources> = activeProfileSources(settings, sourceDao)
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, ActiveProfileSources(-1L, emptyList()))

    /**
     * The category ids this profile may not see, per section — one set, rebuilt only when the profile,
     * its playlists, categories, Customize hides, locks or kids flag change. Null until first read, and
     * every list waits for it, so nothing hidden flashes up before the filter is ready.
     */
    private val hiddenCategories: StateFlow<HiddenSearchCategories?> = ctx
        .flatMapLatest { c ->
            if (c.profileId < 0) flowOf(HiddenSearchCategories.NONE)
            else combine(
                profileDao.observeById(c.profileId).map { it?.isKids == true }.distinctUntilChanged(),
                sectionOf(c.profileId, c.liveSourceIds, MediaType.LIVE),
                sectionOf(c.profileId, c.movieSourceIds, MediaType.MOVIE),
                sectionOf(c.profileId, c.seriesSourceIds, MediaType.SERIES),
            ) { kids, live, movie, series ->
                HiddenSearchCategories.of(kids, live.first, live.second, movie.first, movie.second, series.first, series.second)
            }
        }
        .distinctUntilChanged()
        .flowOn(Dispatchers.IO)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    /** One section's categories (from the profile's playlists) with its visible customizations. */
    private fun sectionOf(profileId: Long, sourceIds: List<Long>, type: MediaType): Flow<Pair<List<CategoryEntity>, SectionCustomizations>> =
        combine(
            if (sourceIds.isEmpty()) flowOf(emptyList()) else categoryDao.observe(sourceIds, type),
            customize.observeVisible(profileId, type),
        ) { cats, cust -> cats to cust }

    /** [results] with the profile's hidden and locked categories taken out, on IO; empty until the set is known. */
    /** Leaves out hidden and locked categories (C14); a failed read stays failed (B24). */
    private fun keptOutcome(outcome: Flow<SearchOutcome>) =
        combine(outcome, hiddenCategories.filterNotNull()) { o, hidden -> o.copy(results = SearchCategoryFilter.apply(o.results, hidden)) }
            .flowOn(Dispatchers.IO)

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    /** Bumped by "Try again" on the error panel: the same query or intent is read again (B24). */
    private val retryTick = MutableStateFlow(0)

    fun retrySearch() { retryTick.update { it + 1 } }

    /** The typed query's results, or that reading them failed (then the error panel shows). */
    val searchOutcome: StateFlow<SearchOutcome> = _query
        .map { it.trim() }
        .debounce(300)
        .distinctUntilChanged()
        .combine(retryTick) { q, _ -> q }
        .flatMapLatest { q ->
            if (q.length < 2) flowOf(SearchOutcome())
            // The catalog's own hits show at once; a film series or person found at TMDB is added when the
            // answer comes, so a slow network never holds the list back.
            else keptOutcome(kotlinx.coroutines.flow.flow {
                _series.value = null
                _corrected.value = null
                var local: SearchResults? = null
                emit(searchOutcome(::logReadFailure) { localSearch(q).also { local = it }.let { lensed(it) } })
                var base = local ?: return@flow
                val pid = currentProfileId() ?: return@flow
                // Sök som tål stavfel: one word that found (almost) nothing is searched again as the word one key
                // away that the catalog's names hold ("bnod" → "bond"); the title says what was searched.
                var asked = q
                if (base.movies.size + base.series.size < TYPO_BELOW) typoFix(q)?.let { fix ->
                    val fixed = try { localSearch(fix) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
                    if (fixed != null && fixed.movies.size + fixed.series.size > base.movies.size + base.series.size) {
                        _corrected.value = fix; base = fixed; asked = fix
                        emit(searchOutcome(::logReadFailure) { lensed(fixed) })
                    }
                }
                val enriched = withSeries(base, pid, asked)
                if (enriched !== base) emit(searchOutcome(::logReadFailure) { lensed(enriched) })
            })
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), SearchOutcome())

    // C15 Bevaka från sökningen: only when the catalog has no film or series for a typed query, one TMDB
    // search per settled query, never for kids profiles or with metadata off. Nothing is sent but the query.
    private val wishRevision = MutableStateFlow(0)
    // The TMDB answers for the query, fetched once per settled search. OK on a suggestion only re-marks
    // them (below): it used to fetch them all again, so on a slow or failing metadata service the button
    // stayed unchanged for as long as the call took, or vanished when it failed (beta 6: "OK gör ingenting").
    private val wishCandidates = searchOutcome
        .mapLatest { o ->
            val q = _query.value.trim()
            val r = o.results
            // A failed read is not "nothing found": the error panel shows instead of wish suggestions.
            if (q.length < 3 || o.failed || r.movies.isNotEmpty() || r.series.isNotEmpty()) return@mapLatest emptyList()
            val pid = currentProfileId() ?: return@mapLatest emptyList()
            if (!settings.metadataConfig().enabled || profileDao.getById(pid)?.isKids != false) return@mapLatest emptyList()
            tv.own.owntv.core.coroutines.runCatchingCancellable {
                // A title typed a little wrong still finds what was meant (WishLookup).
                val movies = tv.own.owntv.features.discovery.WishLookup.find(q) { metadataProvider.searchMovie(it).orEmpty() }
                val series = tv.own.owntv.features.discovery.WishLookup.find(q) { metadataProvider.searchTv(it).orEmpty() }
                tv.own.owntv.features.discovery.WishSuggestions.pick(movies, series, emptyList(), System.currentTimeMillis())
            }.getOrDefault(emptyList())
        }
    internal val wishSuggestions: StateFlow<List<tv.own.owntv.features.discovery.WishSuggestion>> = combine(wishCandidates, wishRevision) { c, _ -> c }
        .mapLatest { candidates ->
            if (candidates.isEmpty()) return@mapLatest candidates
            val pid = currentProfileId() ?: return@mapLatest candidates
            tv.own.owntv.features.discovery.WishSuggestions.marked(candidates, wishlist.read(pid))
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    internal fun toggleWish(suggestion: tv.own.owntv.features.discovery.WishSuggestion) {
        scope.launch {
            val pid = currentProfileId() ?: return@launch
            if (profileDao.getById(pid)?.isKids != false) return@launch
            wishlist.toggle(pid, suggestion.item)
            wishRevision.update { it + 1 }
        }
    }

    fun setQuery(q: String) {
        if (q.trim() != _query.value.trim()) lastFocusKey = null
        _query.value = q
        if (q.isNotBlank()) _intent.value = null // typing overrides an active launcher intent
    }

    // --- Empty-state launcher (recent search terms + Continue / Unwatched / Channels) ---

    /** Terms a Clear hides at once, so the list empties on OK and not when DataStore has written. */
    private val hiddenRecent = MutableStateFlow<Set<String>>(emptySet())

    /** Persisted recent search terms (most-recent first, per profile), cleaned and capped by [RecentSearchHistory].
     *  Read only while Search is on screen (WhileSubscribed), never at app start. */
    val recentSearches: StateFlow<List<String>> = combine(
        settings.recentSearches.onEach { stored -> hiddenRecent.update { RecentSearchHistory.settle(stored, it) } },
        hiddenRecent,
    ) { stored, hidden -> RecentSearchHistory.shown(stored, hidden) }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Channels for the empty page: recently watched, then favourites, from the profile's playlists and
     *  never from a hidden, locked or (kids) adult category. Loaded only while Search is on screen. */
    val popularChannels: StateFlow<List<ChannelEntity>> = ctx
        .flatMapLatest { c ->
            if (c.profileId < 0) flowOf(emptyList())
            else hiddenCategories.filterNotNull().mapLatest { hidden ->
                searchRead("popular", emptyList()) {
                    // Read past the cap so hidden rows dropped here still leave POPULAR_CHANNELS to show.
                    suspend fun visible(i: SearchIntent) = SearchCategoryFilter.apply(
                        searchReader.curated(c.profileId, c, i, POPULAR_CHANNELS + POPULAR_SLACK), hidden,
                    ).channels.map { it.channel }
                    popularOf(visible(SearchIntent.CONTINUE), visible(SearchIntent.CHANNELS), POPULAR_CHANNELS) { it.id }
                }
            }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Empties the active profile's recents (core removes that profile's key). */
    fun clearRecentSearches() {
        hiddenRecent.value = RecentSearchHistory.hideAll(recentSearches.value)
        scope.launch { settings.clearRecentSearches() }
    }

    /** Save the current query into recents — called when the user actually opens a result. */
    fun rememberCurrentQuery() {
        val term = RecentSearchHistory.normalize(_query.value) ?: return
        scope.launch { settings.addRecentSearch(term) }
    }

    private val _intent = MutableStateFlow<SearchIntent?>(null)
    val intent: StateFlow<SearchIntent?> = _intent.asStateFlow()

    /** Selecting an intent clears any typed query so the curated list shows; null returns to the launcher. */
    fun setIntent(i: SearchIntent?) {
        _intent.value = i
        if (i != null) _query.value = ""
    }

    /** Curated results for the active empty-state intent (bounded; reuses favourites/history queries). */
    val curatedOutcome: StateFlow<SearchOutcome> = combine(_intent, ctx, retryTick) { i, c, _ -> i to c }
        .flatMapLatest { (i, c) ->
            if (i == null) flowOf(SearchOutcome())
            else keptOutcome(flowOf(searchOutcome(::logReadFailure) { searchReader.curated(c.profileId, c, i) }))
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), SearchOutcome())

    private fun logReadFailure(e: Exception) {
        Log.w("SearchViewModel", "Search could not read the library", e)
    }

    /**
     * Fråga MinTV: a wish such as "svensk komedi från 90-talet" also searches by genre, year, language,
     * rating, length and cast. Two or more wishes lead the list; a single one follows the title hits.
     */
    private val _asked = MutableStateFlow<AskedIds?>(null)
    /** F7b: which results answer a wish of two or more parts, so Search can head them "Fråga MinTV". */
    internal val asked: StateFlow<AskedIds?> = _asked.asStateFlow()

    /**
     * F7d: how the wish was read, as buttons above the answers. OK on one turns that part off (and on
     * again), and the answers are read again without it. A new query starts with every part on.
     */
    private val _wish = MutableStateFlow<AskQuery?>(null)
    internal val wish: StateFlow<AskQuery?> = _wish.asStateFlow()
    private val _wishOff = MutableStateFlow<Set<AskPart>>(emptySet())
    internal val wishOff: StateFlow<Set<AskPart>> = _wishOff.asStateFlow()
    @Volatile private var wishFor: String? = null
    internal fun toggleWishPart(part: AskPart) {
        _wishOff.update { if (part in it) it - part else it + part }
        retrySearch()
    }

    private suspend fun withAsked(found: SearchResults, pid: Long, q: String): SearchResults {
        _asked.value = null
        if (q != wishFor) { wishFor = q; _wishOff.value = emptySet() }
        val parsed = AskMinTv.parse(q)
        // Buttons only for a real wish: two parts or more, so "komedi" alone stays a plain search.
        _wish.value = parsed?.takeIf { it.parts().size >= 2 }
        val ask = parsed?.without(_wishOff.value)?.takeIf { it.signals >= 1 } ?: return found
        val answer = try { askReader.ask(pid, ctx.value, ask) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { return found }
        val lead = parsed.signals >= 2
        if (lead && (answer.movies.isNotEmpty() || answer.series.isNotEmpty())) {
            _asked.value = AskedIds(answer.movies.mapTo(HashSet()) { it.id }, answer.series.mapTo(HashSet()) { it.id })
        }
        return found.copy(
            movies = (if (lead) answer.movies + found.movies else found.movies + answer.movies).distinctBy { it.id },
            series = (if (lead) answer.series + found.series else found.series + answer.series).distinctBy { it.id },
        )
    }

    /** The word searched instead of the typed one (Sök som tål stavfel); null when the typed one was used. */
    private val _corrected = MutableStateFlow<String?>(null)
    internal val corrected: StateFlow<String?> = _corrected.asStateFlow()

    private suspend fun typoFix(q: String): String? {
        val word = Typos.candidate(q) ?: return null
        val names = try { filmSeries.spelledLike(ctx.value, Typos.patterns(word)) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { return null }
        return Typos.correction(word, names)
    }

    /** Filmserier: the film series a search names ("bond"), shown first under the series' own name. */
    private val _series = MutableStateFlow<SeriesHits?>(null)
    internal val series: StateFlow<SeriesHits?> = _series.asStateFlow()

    private suspend fun withSeries(found: SearchResults, pid: Long, q: String): SearchResults {
        val hit = try { filmSeries.find(pid, ctx.value, q) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { null } ?: return withOtherTitles(found, pid, q)
        _series.value = SeriesHits(FilmSeriesMatch.shortName(hit.name), hit.movies.map { it.id }, hit.missing)
        return found.copy(movies = (hit.movies + found.movies).distinctBy { it.id })
    }

    /**
     * "Snöstormen" also finds the provider's broken spellings: "Sn?stormen", "SnÃ¶stormen" and
     * "Snstormen" (the search index already finds "Snostormen"). Only for a query with å, ä, ö or
     * another accented letter: the word is searched split at those letters and without them, and a hit
     * is kept only when its name is the query with nothing but those letters lost.
     */
    private suspend fun withBrokenSpellings(found: SearchResults, pid: Long, q: String): SearchResults {
        val query = q.trim()
        if (query.none { it.code in 0xC0..0x24F && it.isLetter() }) return found
        val variants = listOf(
            String(query.map { if (it.code in 0xC0..0x24F && it.isLetter()) ' ' else it }.toCharArray()),
            query.filterNot { it.code in 0xC0..0x24F && it.isLetter() },
        ).map { it.trim() }.filter { it.length >= 2 }.distinct()
        var movies = found.movies
        var series = found.series
        for (variant in variants) {
            val extra = try { searchReader.search(pid, ctx.value, variant) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { continue }
            movies = movies + extra.movies.filter { tv.own.owntv.features.metadata.VodTitles.brokenSpellingOf(it.name, query, prefix = true) }
            series = series + extra.series.filter { tv.own.owntv.features.metadata.VodTitles.brokenSpellingOf(it.name, query, prefix = true) }
        }
        return found.copy(movies = movies.distinctBy { it.id }, series = series.distinctBy { it.id })
    }

    /** Samma film, annan titel: when the catalog's own names find little, the film's other titles are tried. */
    private suspend fun withOtherTitles(found: SearchResults, pid: Long, q: String): SearchResults {
        if (found.movies.size >= OTHER_TITLES_BELOW) return found
        val others = try { filmSeries.otherTitles(pid, ctx.value, q) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { emptyList() }
        return if (others.isEmpty()) found else found.copy(movies = (found.movies + others).distinctBy { it.id })
    }

    /** The catalog's own hits (and Fråga MinTV's), before any TMDB lookup. */
    private suspend fun localSearch(q: String): SearchResults {
        val pid = currentProfileId() ?: return SearchResults()
        return withAsked(withBrokenSpellings(searchReader.search(pid, ctx.value, q), pid, q), pid, q)
    }

    private suspend fun lensed(results: SearchResults): SearchResults {
        // C14b Profilens lins: each title's copy in the profile's languages comes first.
        val lens = tv.own.owntv.core.coroutines.runCatchingCancellable {
            tv.own.owntv.features.discovery.CopyLens.of(settings.preferredAudioLang.first(), settings.preferredSubLang.first())
        }.getOrDefault(tv.own.owntv.features.discovery.CopyLens.NONE)
        // F2 En film, en bricka: the best copy of each work is its row; the others are counted on it.
        val movies = SearchCopies.fold(lens.groupCopies(results.movies, { it.titleSignature.ifBlank { "#" + it.id } }, { it.name }),
            { it.id }, { it.titleSignature }, { it.parsedYear ?: it.year })
        val series = SearchCopies.fold(lens.groupCopies(results.series, { it.titleSignature.ifBlank { "#" + it.id } }, { it.name }),
            { it.id }, { it.titleSignature }, { it.parsedYear ?: it.year })
        _copies.value = Copies(movies.others, series.others)
        return results.copy(movies = movies.shown, series = series.shown)
    }

    /** Other copies of a shown film or series, by the shown row's id: counted on the row, held OK lists them. */
    data class Copies(
        val movies: Map<Long, List<MovieEntity>> = emptyMap(),
        val series: Map<Long, List<SeriesEntity>> = emptyMap(),
    )
    private val _copies = MutableStateFlow(Copies())
    val copies: StateFlow<Copies> = _copies.asStateFlow()

    // --- Stage page ---

    /** The filter buttons switched on; none = everything. Kept across new search text; Back clears it. */
    private val _kinds = MutableStateFlow<Set<SearchKind>>(emptySet())
    val kinds: StateFlow<Set<SearchKind>> = _kinds.asStateFlow()
    fun toggleKind(k: SearchKind) { _kinds.value = if (k in _kinds.value) _kinds.value - k else _kinds.value + k }
    fun showOnly(k: SearchKind) { _kinds.value = setOf(k) }
    fun clearKinds() { _kinds.value = emptySet() }

    /** The row a "Go to" left from ("c12", "m34", "s56"), so Back to Search lands on it again. */
    var lastFocusKey: String? = null

    /** Which playlist a row comes from, as on the browse screens; empty with one playlist. */
    val playlistMarks: StateFlow<Map<Long, PlaylistMark>> = ctx
        .map { aps -> if (aps.sources.size < 2) emptyMap() else aps.sources.withIndex().associate { (i, s) -> s.id to PlaylistMark.of(s.name, i) } }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Category names for the movie and series rows ("2005 · ★ 6.2 · Disney+ Movies"). */
    val categoryNames: StateFlow<Map<Long, String>> = combine(searchOutcome, curatedOutcome) { found, picked ->
        val a = found.results
        val b = picked.results
        (a.movies.mapNotNull { it.categoryId } + a.series.mapNotNull { it.categoryId } +
            b.movies.mapNotNull { it.categoryId } + b.series.mapNotNull { it.categoryId }).toSet()
    }
        .distinctUntilChanged()
        // A failed read leaves the names out (the rows still show) instead of ending the flow (B24).
        .mapLatest { ids ->
            try {
                ids.mapNotNull { id -> categoryDao.getById(id)?.let { id to it.name } }.toMap()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logReadFailure(e)
                emptyMap()
            }
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val metadataMode: StateFlow<tv.own.owntv.core.metadata.MetadataMode> = settings.metadataMode
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), tv.own.owntv.core.metadata.MetadataMode.PROVIDER_PLUS_TMDB)

    /** The focused movie or series, for the poster panel's TMDB details (backdrop, genres, cast). */
    private val _focusedVod = MutableStateFlow<Any?>(null)
    fun focusVod(item: Any?) { _focusedVod.value = item }

    /** The focused title's key ("m34" / "s56") and its TMDB details, after the same focus debounce the
     *  browse screens use, so passing over rows looks nothing up. */
    val focusedMeta: StateFlow<Pair<String, MetadataCacheEntity?>?> = _focusedVod
        .transformLatest { item ->
            val key = when (item) { is MovieEntity -> "m${item.id}"; is SeriesEntity -> "s${item.id}"; else -> null }
            if (key == null) { emit(null); return@transformLatest }
            delay(MetadataRepository.FOCUS_DEBOUNCE_MS)
            val cache = runCatching {
                when (item) { is MovieEntity -> metadata.resolveMovie(item); is SeriesEntity -> metadata.resolveSeries(item); else -> null }
            }.getOrNull()
            emit(key to cache)
        }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), null)

    private companion object {
        const val POPULAR_CHANNELS = 5
        /** Extra rows read for the popular row, so a few hidden ones do not leave it short. */
        const val POPULAR_SLACK = 15
        /** Fewer film hits than this from the catalog's own names, and the films' other titles are tried. */
        private const val TYPO_BELOW = 2
        const val OTHER_TITLES_BELOW = 3
    }

    private suspend fun currentProfileId(): Long? {
        val preferred = settings.activeProfileId.first()
        return if (preferred >= 0) profileDao.resolveExistingProfileId(preferred) else null
    }
}
