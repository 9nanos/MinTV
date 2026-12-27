package tv.own.owntv.features.discovery

import tv.own.owntv.features.catalog.readCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.metadata.MetadataProvider
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.trending.TrendingScheduleStore

/** Shared existing candidate cache and Room metadata/catalog index. No history leaves the device. */
internal class DiscoveryRepository(private val db: OwnTVDatabase, private val settings: SettingsRepository,
    private val customize: CustomizationStore, private val provider: MetadataProvider, private val schedule: TrendingScheduleStore,
    private val wishlist: WishlistStore, private val visits: VisitStore, private val shadows: FavoriteShadowStore,
    private val seasonWatches: tv.own.owntv.features.series.SeasonWatchStore,
    private val onAir: tv.own.owntv.features.series.SeriesOnAirReader? = null,
    private val filmSeries: tv.own.owntv.features.search.FilmSeriesReader? = null,
    private val undated: UndatedTrends? = null,
    private val syncs: tv.own.owntv.core.sync.SyncActivityTracker? = null,
    private val genreFill: GenreFill? = null,
    private val studioFill: StudioFill? = null) {
    private val mutex = Mutex()
    private var retryAt = 0L
    private val revision = MutableStateFlow(0L)
    val candidateRevision = revision.asStateFlow()
    // OK on a card the provider lacks: its "Bevakas" mark at once, by stable key. The shelf rebuild that the
    // revision starts scans the whole catalog and took seconds on the TV, so OK seemed to do nothing (beta 6).
    private val _wishMarks = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val wishMarks = _wishMarks.asStateFlow()
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) { mutex.withLock {
        if (!settings.metadataConfig().enabled) return@withLock true
        val now = System.currentTimeMillis()
        val stored = schedule.candidates()
        if (stored != null && now - stored.fetchedAt in 0 until 24 * 60 * 60_000L &&
            TrendingDepth.deepEnough(stored.moviePagesLoaded, stored.movieTotalPages) &&
            TrendingDepth.deepEnough(stored.seriesPagesLoaded, stored.seriesTotalPages)) return@withLock true
        if (now < retryAt) return@withLock false
        try {
            withTimeout(25_000) {
                val movies = provider.trendingPage(MetadataType.MOVIE, 1)
                val series = provider.trendingPage(MetadataType.TV, 1)
                if (movies == null || series == null) { retryAt = now + 15 * 60_000; return@withTimeout false }
                // Levande hyllor: three TMDB pages per type (60 titles) so a normal IPTV catalog actually owns
                // enough of what trends. Later pages are best effort; page 1 alone is still a valid result.
                val moviePages = listOf(movies) + TrendingDepth.extraPages(movies.totalPages).mapNotNull { provider.trendingPage(MetadataType.MOVIE, it) }
                val seriesPages = listOf(series) + TrendingDepth.extraPages(series.totalPages).mapNotNull { provider.trendingPage(MetadataType.TV, it) }
                schedule.storeCandidates(TrendingScheduleStore.Candidates(settings.metadataConfig().resolvedLanguage, now,
                    TrendingDepth.merge(moviePages), TrendingDepth.merge(seriesPages), movies.totalPages, series.totalPages,
                    moviePages.maxOf { it.page }, seriesPages.maxOf { it.page }))
                revision.value += 1
                true
            }
        } catch (timeout: kotlinx.coroutines.TimeoutCancellationException) {
            currentCoroutineContext().ensureActive(); retryAt = now + 15 * 60_000; false
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { retryAt = now + 15 * 60_000; false }
    } }
    suspend fun shelf(profile: Long, sources: List<Long>, type: MetadataType): DiscoveryShelf = withContext(Dispatchers.IO) {
        if (profile < 0 || sources.isEmpty()) return@withContext DiscoveryShelf()
        val access = activeProfileSources(settings, db.sourceDao()).first()
        if (access.profileId != profile) return@withContext DiscoveryShelf()
        val allowed = if (type == MetadataType.MOVIE) access.movieSourceIds else access.seriesSourceIds
        val scopedSources = sources.filter { it in allowed }
        if (scopedSources.isEmpty()) return@withContext DiscoveryShelf()
        require(type in listOf(MetadataType.MOVIE, MetadataType.TV))
        val media = if (type == MetadataType.MOVIE) MediaType.MOVIE else MediaType.SERIES
        val table = if (type == MetadataType.MOVIE) "movies" else "series"
        val metadataType = if (type == MetadataType.MOVIE) "movie" else "tv"
        val owner = db.profileDao().getById(profile) ?: return@withContext DiscoveryShelf()
        // observeVisible: a locked category (PIN, not opened this session) counts as hidden here too.
        val cust = customize.observeVisible(profile, media).first()
        val cats = db.categoryDao().observe(scopedSources, media).first()
        val forbidden = tv.own.owntv.core.content.AdultCategoryClassifier.hiddenCategoryIds(cats, cust.hiddenCategories, owner.isKids)
        val config = settings.metadataConfig()
        val metadataEnabled = config.enabled
        val stored = schedule.candidates().takeIf { metadataEnabled }
        val candidates = (if (type == MetadataType.MOVIE) stored?.movies else stored?.series).orEmpty().take(TrendingDepth.CANDIDATES)
        val lang = config.resolvedLanguage
        val matchTail = if (owner.isKids) ":kids" else ""
        val cachePrefix = if (lang.isBlank()) "$metadataType:" else "$metadataType:$lang:"
        val marks = scopedSources.joinToString(",") { "?" }
        // Primary-key metadata lookup per catalog row; source/id keyset pages and no network enrichment.
        val join = " LEFT JOIN metadata_match m ON m.localKey = ('$metadataType:' || c.sourceId || ':' || COALESCE(c.remoteId,c.name) || '$matchTail') AND m.type = ? AND m.confidence >= 0.92 LEFT JOIN metadata_cache mc ON mc.key = (? || m.tmdbId)"
        val seedGenres = linkedSetOf<String>()
        if (metadataEnabled) db.readCatalog(
            "SELECT mc.genresJson FROM $table c$join WHERE c.sourceId IN ($marks) AND (EXISTS (SELECT 1 FROM watch_history h WHERE h.profileId=? AND h.mediaType=? AND h.itemId=c.id) OR EXISTS (SELECT 1 FROM favorites f WHERE f.profileId=? AND f.mediaType=? AND f.itemId=c.id)) ORDER BY c.id DESC LIMIT 24",
            (listOf<Any>(metadataType, cachePrefix) + scopedSources + listOf<Any>(profile, media.name, profile, media.name)).toTypedArray()) { cursor ->
            while (cursor.moveToNext()) seedGenres += genres(if (cursor.isNull(0)) null else cursor.getString(0))
        }
        val sourceNames = scopedSources.associateWith { db.sourceDao().getById(it)?.name.orEmpty() }
        // Core 1.0.72: hand-moved categories keep the position they were put at (categoryPositions).
        val explicitOrder = cust.categoryPositions
        val folders = cats.filter { it.id !in forbidden }.sortedWith(
            compareBy<tv.own.owntv.core.database.entity.CategoryEntity> { explicitOrder[CustomizeKeys.category(it)] ?: Int.MAX_VALUE }
                .thenBy { ProviderFolderOrder.priority(it.name, type) }.thenBy { scopedSources.indexOf(it.sourceId) }.thenBy { it.sortOrder }.thenBy { it.id })
            .mapIndexed { index, cat -> cat.id to ProviderFolder(cat.id, cat.sourceId, CustomizeKeys.category(cat),
                cust.categoryNames[CustomizeKeys.category(cat)] ?: cat.name, sourceNames[cat.sourceId].orEmpty(), index,
                pinned = CustomizeKeys.category(cat) in explicitOrder) }.toMap()
        // C14 Profilens lins: the copy in this profile's languages leads its title's variants.
        val lens = tv.own.owntv.core.coroutines.runCatchingCancellable { CopyLens.of(settings.preferredAudioLang.first(), settings.preferredSubLang.first()) }
            .getOrDefault(CopyLens.NONE)
        val folderCollector = ProviderFolderCollector(folders, lens)
        // Min TV 0.21: the profile's own Favourites and Recently watched as the first rows of the Film/Serier
        // tabs. Ids only here (both tables are small and indexed); the cards come from the same scan below, so
        // hidden items, locked and adult categories are filtered exactly like every other row.
        val favoriteRank = HashMap<Long, Int>()
        db.readCatalog("SELECT itemId FROM favorites WHERE profileId=? AND mediaType=? ORDER BY addedAt DESC LIMIT 20",
            arrayOf<Any>(profile, media.name)) { cursor -> while (cursor.moveToNext()) favoriteRank[cursor.getLong(0)] = favoriteRank.size }
        val historyRank = HashMap<Long, Int>()
        // When each was last watched: a followed series whose stamp moved after that has new episodes (F1).
        val lastWatched = HashMap<Long, Long>()
        db.readCatalog("SELECT itemId,watchedAt FROM watch_history WHERE profileId=? AND mediaType=? ORDER BY watchedAt DESC LIMIT 20",
            arrayOf<Any>(profile, media.name)) { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                if (id !in historyRank) { historyRank[id] = historyRank.size; lastWatched[id] = cursor.getLong(1) }
            }
        }
        // Episodes cached for those series that aired after the last watch, for "3 nya". At most 20 small
        // indexed counts; a series not opened since stays at "Nytt avsnitt".
        val newEpisodes = HashMap<Long, Int>()
        if (type == MetadataType.TV) for ((id, watched) in lastWatched) {
            db.readCatalog("SELECT COUNT(*) FROM episodes WHERE seriesId=? AND airDateMs>? AND airDateMs<=?",
                arrayOf<Any>(id, watched, System.currentTimeMillis())) { cursor -> if (cursor.moveToNext()) newEpisodes[id] = cursor.getInt(0) }
        }
        // Filmserier: the TMDB collections of the films this profile watched or saved, as far as cached.
        val seriesSeeds = ArrayList<Int>()
        val seedIds = (historyRank.keys.sortedBy { historyRank.getValue(it) } + favoriteRank.keys.sortedBy { favoriteRank.getValue(it) }).distinct()
        if (type == MetadataType.MOVIE && metadataEnabled && filmSeries != null && seedIds.isNotEmpty()) {
            val tmdbOf = HashMap<Long, Int>()
            db.readCatalog("SELECT c.id,m.tmdbId FROM $table c$join WHERE c.id IN (${seedIds.joinToString(",") { "?" }}) AND m.tmdbId IS NOT NULL",
                (listOf<Any>(metadataType, cachePrefix) + seedIds).toTypedArray()) { cursor ->
                while (cursor.moveToNext()) tmdbOf[cursor.getLong(0)] = cursor.getInt(1)
            }
            seedIds.mapNotNullTo(seriesSeeds) { tmdbOf[it] }
        }
        // Without TMDB (off, refused, or no match yet): a watched or saved film that is a part of a series written
        // into the app ("James Bond Octopussy") still gives that series its row, by title and year.
        val known = ArrayList<tv.own.owntv.core.metadata.MovieCollection>()
        if (type == MetadataType.MOVIE && seedIds.isNotEmpty()) {
            val untyped = seedIds.take(40)
            db.readCatalog("SELECT id,name,COALESCE(year,parsedYear) FROM $table WHERE id IN (${untyped.joinToString(",") { "?" }})",
                untyped.toTypedArray<Any>()) { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1)
                    val row = tv.own.owntv.features.search.FilmSeriesMatch.Row(cursor.getLong(0), name,
                        if (cursor.isNull(2)) tv.own.owntv.features.metadata.VodTitles.year(name) else cursor.getInt(2), null)
                    tv.own.owntv.features.search.FilmSeriesMatch.partOf(row, tv.own.owntv.features.search.KnownFilmSeries.all)?.let { known += it.first }
                }
            }
        }
        val seriesCollections = (seriesSeeds.distinct().mapNotNull { filmSeries?.cachedFor(it) } + known).distinctBy { it.id }
        val seriesWanted = FilmSeriesShelf.Wanted(seriesCollections)
        val seriesCards = ArrayList<DiscoveryCard>()
        val badgeNow = System.currentTimeMillis()
        val favoriteCards = ArrayList<DiscoveryCard>(); val historyCards = ArrayList<DiscoveryCard>()
        val wishes = if (metadataEnabled && !owner.isKids) wishlist.read(profile).filter { it.type == type } else emptyList()
        val since = visits.visit(profile, type, System.currentTimeMillis()).since
        val undatedWanted = mutableListOf<DiscoveryCard>()
        val genreWanted = if (genreFill != null && metadataEnabled) GenreFill.Wanted() else null
        val undatedSince = System.currentTimeMillis() - UndatedTrends.RECENT_MS
        // Wished titles are looked up like trending ones: a copy without a year (or a wish without one) is
        // caught by its TMDB id, never by its name alone.
        val lookupWishes = wishes.map { it.asCandidate(0) }
        val lookupTitles = candidates + lookupWishes
        val undatedWishes = lookupWishes.filter { it.year == null }
        val undatedFirst = if (undated != null && metadataEnabled) UndatedTrends.firstWords(lookupTitles) else emptySet()
        val collector = DiscoveryAccumulator(candidates, seedGenres.take(8).toSet(), wishes, showMissing = metadataEnabled && !owner.isKids,
            seen = historyRank.keys, since = since, lens = lens,
            arrivals = if (type == MetadataType.TV && !owner.isKids)
                tv.own.owntv.features.series.SeasonWatchCodec.arrivals(seasonWatches.read(profile), System.currentTimeMillis()) else emptyMap())
        val themes = ThemeShelves(kids = owner.isKids)
        var last = 0L; var scanned = 0; var ended = false
        val presentWorks = HashSet<Int>()
        while (scanned < 100_000) {
            currentCoroutineContext().ensureActive()
            var count = 0
            db.readCatalog(
                "SELECT c.id,c.sourceId,c.remoteId,c.name,c.posterUrl,c.year,c.addedAt,c.rating,c.categoryId,m.tmdbId,mc.genresJson,EXISTS (SELECT 1 FROM playback_progress p WHERE p.profileId=? AND p.mediaType=? AND p.itemId=c.id AND p.durationMs>0 AND p.positionMs >= p.durationMs * 0.9),mc.posterPath,c.sortOrder,c.backdropUrl,mc.backdropPath,mc.title,mc.originalLanguage FROM $table c$join WHERE c.sourceId IN ($marks) AND c.id > ? ORDER BY c.id LIMIT 400",
                (listOf<Any>(profile, media.name, metadataType, cachePrefix) + scopedSources + last).toTypedArray()) { cursor ->
                while (cursor.moveToNext()) {
                    last = cursor.getLong(0); scanned++; count++
                    val name = cursor.getString(3)
                    val key = "${cursor.getLong(1)}:${if (cursor.isNull(2)) name else cursor.getString(2)}"
                    if (!cursor.isNull(9)) presentWorks += cursor.getInt(9) // hidden rows still exist at the provider
                    if (key in cust.hiddenItems || !cursor.isNull(8) && cursor.getLong(8) in forbidden) continue
                    // A provider's "▬▬ MOVIE: English ▬▬" divider is no film: it never fills a shelf.
                    if (tv.own.owntv.features.metadata.VodTitles.isDivider(name)) continue
                    val providerPoster = if (cursor.isNull(4)) null else cursor.getString(4).takeIf { it.isNotBlank() }
                    val cachedPoster = if (!metadataEnabled || cursor.isNull(12)) null else cursor.getString(12)
                        .takeIf { it.length <= 1024 && it.matches(posterPathPattern) && !it.contains("..") }
                        ?.let { "https://image.tmdb.org/t/p/w342$it" }
                    val poster = if (config.mode.tmdbWins) cachedPoster ?: providerPoster else providerPoster ?: cachedPoster
                    val providerBackdrop = if (cursor.isNull(14)) null else cursor.getString(14).trim()
                        .takeIf { it.length <= 1024 && (it.startsWith("https://") || it.startsWith("http://")) }
                    val cachedBackdrop = if (!metadataEnabled || cursor.isNull(15)) null else cursor.getString(15)
                        .takeIf { it.length <= 1024 && it.matches(posterPathPattern) && !it.contains("..") }
                        ?.let { "https://image.tmdb.org/t/p/w780$it" }
                    // Å, ä and ö the provider dropped come back from the verified TMDB title (accents only).
                    val shownName = cust.itemNames[key] ?: if (!metadataEnabled || cursor.isNull(16)) name
                        else tv.own.owntv.features.metadata.VodTitles.withAccents(name, cursor.getString(16))
                    val card = DiscoveryCard(last, cursor.getLong(1), key, type, shownName,
                        poster, if (cursor.isNull(5)) tv.own.owntv.features.metadata.VodTitles.year(name) else cursor.getInt(5),
                        if (cursor.isNull(6)) null else cursor.getLong(6), if (cursor.isNull(7)) null else cursor.getDouble(7),
                        if (metadataEnabled) genres(if (cursor.isNull(10)) null else cursor.getString(10)) else emptySet(), if (cursor.isNull(9)) null else cursor.getInt(9), cursor.getInt(11) == 1,
                        if (cursor.isNull(8)) null else cursor.getLong(8), cursor.getInt(13)).let { c ->
                        c.copy(badge = PosterBadges.of(type, c.addedAt, c.completed, since, badgeNow, lastWatched[c.id], newEpisodes[c.id] ?: 0),
                            backdrop = cachedBackdrop ?: providerBackdrop,
                            language = if (!metadataEnabled || cursor.isNull(17)) null else cursor.getString(17).takeIf { it.length in 2..3 })
                    }
                    if (!seriesWanted.isEmpty && seriesWanted.keeps(card)) seriesCards += card
                    collector.add(card)
                    genreWanted?.add(card)
                    if (undated != null && undatedWanted.size < 24 && UndatedTrends.wanted(card, lookupTitles, undatedFirst, undatedSince, undatedWishes)) undatedWanted += card
                    themes.add(card, folders[card.categoryId]?.name)
                    if (card.id in favoriteRank) favoriteCards += card
                    if (card.id in historyRank) historyCards += card
                    val folder = folders[card.categoryId]
                    if (folder != null && cust.movedFromOrigin[key] != folder.stableKey) folderCollector.add(card)
                }
            }
            if (count < 400) { ended = true; break }
        }
        // C11 del 2: only after a complete scan of a non-empty catalog, never for kids profiles.
        if (metadataEnabled && !owner.isKids && ended && scanned > 0) {
            val now = System.currentTimeMillis()
            // C11 del 3: the titles started and not finished are followed too, so they never vanish silently.
            val followed = (favoriteCards + historyCards.filterNot { it.completed }).distinctBy { it.id }
            val favoriteWorks = followed.mapNotNull { it.copy(external = true).toWish(now) }
            val syncing = syncs?.active?.value?.keys?.any { it in scopedSources } == true
            val syncedAt = scopedSources.minOf { db.sourceDao().getById(it)?.lastSyncAt ?: 0L }
            val lost = shadows.reconcile(profile, type, favoriteWorks, presentWorks, now, syncing, syncedAt)
            if (lost.isNotEmpty()) { wishlist.addAll(profile, lost); revision.value += 1 }
        }
        if (wishes.isNotEmpty()) wishlist.markFound(profile, type, collector.foundWishes(), System.currentTimeMillis())
        val personal = buildList {
            if (favoriteCards.isNotEmpty()) add(DiscoveryRow(DiscoveryKind.FAVORITES, favoriteCards.sortedBy { favoriteRank.getValue(it.id) }))
            if (historyCards.isNotEmpty()) add(DiscoveryRow(DiscoveryKind.HISTORY, historyCards.sortedBy { historyRank.getValue(it.id) }))
        }
        // F10 del 3 (QA): the shows this profile follows that are on a channel it has, now or within 12 hours.
        val airing = if (type == MetadataType.TV && onAir != null && tv.own.owntv.features.series.seriesOnAirEnabled()) {
            val followed = (favoriteCards + historyCards).distinctBy { it.id }
            val found = onAir.tonight(followed.map { it.id to it.name }).toMap()
            followed.mapNotNull { card ->
                found[card.id]?.let { hit ->
                    card.copy(airing = SeriesAiring(hit.programme.startMs, hit.programme.stopMs,
                        tv.own.owntv.core.live.ProviderTags.parse(hit.channel.name).name))
                }
            }.sortedBy { it.airing?.startMs }
        } else emptyList()
        val onAirRow = if (airing.isEmpty()) emptyList() else listOf(DiscoveryRow(DiscoveryKind.ON_AIR, airing))
        val seriesRows = FilmSeriesShelf.rows(seriesCollections, seriesCards, showMissing = metadataEnabled && !owner.isKids,
            wished = wishes.mapTo(HashSet()) { it.tmdbId },
            thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR))
        // Films not yet looked up: learn their collections in the background and redraw once one is new.
        if (seriesSeeds.isNotEmpty()) filmSeries?.learn(seriesSeeds.take(12)) { revision.value += 1 }
        // Undated films named exactly like a trending title: match them through TMDB so Trendar can pair them.
        if (undatedWanted.isNotEmpty()) undated?.verify(undatedWanted, type) { revision.value += 1 }
        // Genre rows: the newest additions without TMDB data are looked up calmly, so their genres fill in.
        genreWanted?.cards()?.takeIf { it.isNotEmpty() }?.let { genreFill?.fill(it, type) { revision.value += 1 } }
        // A folder named for a studio ("Movie: Disney") shows that studio's films; the rest are looked up calmly.
        val folderRows = folderCollector.rows().map { row ->
            val studio = row.folder?.let { StudioShelves.studioOf(it.name) }
            if (studio == null || studioFill == null || !metadataEnabled || type != MetadataType.MOVIE) row
            else {
                studioFill.fill(row.cards, studio) { revision.value += 1 }
                StudioShelves.arrange(row, studio) { studioFill.verdict(studio, it) }
            }
        }.filter { it.cards.isNotEmpty() }
        val rows = ShelfVariety.vary(LivingShelf.arrange(onAirRow + personal + seriesRows + folderRows + collector.rows() + themes.rows(), System.currentTimeMillis()))
        val featured = (rows.filter { it.kind == DiscoveryKind.TOP } + rows.filter { it.kind != DiscoveryKind.FAVORITES && it.kind != DiscoveryKind.HISTORY && it.kind != DiscoveryKind.MISSING && it.kind != DiscoveryKind.ON_AIR && it.kind != DiscoveryKind.COLLECTION }).flatMap { it.cards }
            .filterNot { it.external }
            .distinctBy { it.stableKey }.take(6)
        var hero: DiscoveryHero? = null
        for (card in featured) {
            if (!available(card, profile)) continue
            val candidate = DiscoverySelection.candidate(card, candidates)
            val id = card.tmdbId ?: candidate?.tmdbId
            var overview: String? = null; var backdrop: String? = null; var cachedRating: Double? = null
            if (metadataEnabled && id != null && id > 0) db.readCatalog(
                "SELECT overview,backdropPath,rating FROM metadata_cache WHERE key=? AND tmdbId=? AND type=? LIMIT 1",
                arrayOf<Any>("$cachePrefix$id", id, metadataType)) { cursor ->
                if (cursor.moveToNext()) {
                    overview = if (cursor.isNull(0)) null else cursor.getString(0)
                    backdrop = if (cursor.isNull(1)) null else cursor.getString(1)
                    cachedRating = if (cursor.isNull(2)) null else cursor.getDouble(2)
                }
            }
            val tmdbRating = DiscoveryHeroSelection.rating(cachedRating ?: candidate?.rating)
            val providerRating = DiscoveryHeroSelection.rating(card.rating)
            val useTmdb = tmdbRating != null && (config.mode.tmdbWins || providerRating == null)
            val resolved = DiscoveryHero(card, DiscoveryHeroSelection.backdrop(backdrop ?: candidate?.backdropPath),
                DiscoveryHeroSelection.synopsis(overview ?: candidate?.overview?.takeIf { stored?.language == lang }),
                if (useTmdb) tmdbRating else providerRating, useTmdb)
            if (hero == null || resolved.backdrop != null) hero = resolved
            if (resolved.backdrop != null) break
        }
        DiscoveryShelf(rows, stored?.fetchedAt, bounded = !ended, hero = hero)
    }
    /** Bevaka / sluta bevaka a title the provider lacks. Returns the new state, or null when it does not apply. */
    suspend fun toggleWish(card: DiscoveryCard, profile: Long): Boolean? = withContext(Dispatchers.IO) {
        if (settings.activeProfileIdNow() != profile) return@withContext null
        if (db.profileDao().getById(profile)?.isKids != false) return@withContext null
        val wish = card.toWish(System.currentTimeMillis()) ?: return@withContext null
        wishlist.toggle(profile, wish).also { now ->
            _wishMarks.update { it + (card.stableKey to now) }
            revision.value += 1
        }
    }
    suspend fun available(card: DiscoveryCard, profile: Long): Boolean = withContext(Dispatchers.IO) {
        if (card.external) return@withContext false
        val access = activeProfileSources(settings, db.sourceDao()).first()
        if (access.profileId != profile) return@withContext false
        val movie = card.type == MetadataType.MOVIE
        val media = if (movie) MediaType.MOVIE else MediaType.SERIES
        val allowed = if (movie) access.movieSourceIds else access.seriesSourceIds
        if (card.sourceId !in allowed) return@withContext false
        val entity = if (movie) db.movieDao().getById(card.id) else null
        val series = if (movie) null else db.seriesDao().getSeriesById(card.id)
        val source = entity?.sourceId ?: series?.sourceId ?: return@withContext false
        val key = entity?.let(CustomizeKeys::movie) ?: series?.let(CustomizeKeys::series)
        val category = entity?.categoryId ?: series?.categoryId
        if (source != card.sourceId || key != card.stableKey || card.categoryId != null && category != card.categoryId) return@withContext false
        if (!tv.own.owntv.core.content.AdultCategoryClassifier.allows(profile, category, db.profileDao(), db.categoryDao())) return@withContext false
        // observeVisible: a locked category (PIN, not opened this session) counts as hidden here too.
        val cust = customize.observeVisible(profile, media).first()
        if (key in cust.hiddenItems) return@withContext false
        if (card.folderKey != null) {
            val actualFolder = category?.let { db.categoryDao().getById(it) } ?: return@withContext false
            if (CustomizeKeys.category(actualFolder) != card.folderKey || cust.movedFromOrigin[key] == card.folderKey) return@withContext false
        }
        category?.let { db.categoryDao().getById(it) }?.let { if (CustomizeKeys.category(it) in cust.hiddenCategories) return@withContext false }
        settings.activeProfileIdNow() == profile
    }
    suspend fun folderAvailable(folder: ProviderFolder, profile: Long, type: MetadataType): Boolean = withContext(Dispatchers.IO) {
        val access = activeProfileSources(settings, db.sourceDao()).first()
        val media = if (type == MetadataType.MOVIE) MediaType.MOVIE else MediaType.SERIES
        val allowed = if (type == MetadataType.MOVIE) access.movieSourceIds else access.seriesSourceIds
        if (access.profileId != profile || folder.sourceId !in allowed) return@withContext false
        val actual = db.categoryDao().getById(folder.id) ?: return@withContext false
        actual.sourceId == folder.sourceId && actual.mediaType == media && CustomizeKeys.category(actual) == folder.stableKey &&
            folder.stableKey !in customize.observeVisible(profile, media).first().hiddenCategories &&
            tv.own.owntv.core.content.AdultCategoryClassifier.allows(profile, actual.id, db.profileDao(), db.categoryDao()) &&
            settings.activeProfileIdNow() == profile
    }
    private fun genres(raw: String?): Set<String> = runCatching {
        if (raw == null || raw.length > 4096) return emptySet()
        val rows = JSONArray(raw); (0 until minOf(rows.length(), 8)).map { rows.getString(it).take(80) }.toSet()
    }.getOrDefault(emptySet())
    private companion object {
        val posterPathPattern = Regex("/[A-Za-z0-9_./-]+")
    }
}
