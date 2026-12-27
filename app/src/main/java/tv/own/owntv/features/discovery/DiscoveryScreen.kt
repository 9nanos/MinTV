package tv.own.owntv.features.discovery

import androidx.compose.ui.draw.alpha
import tv.own.owntv.core.coroutines.loggingReadFailures
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.focus.focusRestorer
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.model.MediaType
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.repository.ActiveProfileSources
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.home.HomeButton
import tv.own.owntv.features.home.HomeContinuationRow
import tv.own.owntv.features.home.MinTvMuted
import tv.own.owntv.features.home.MinTvNavy
import tv.own.owntv.features.home.TvText
import tv.own.owntv.features.home.requestSafely
import tv.own.owntv.features.home.updateLabel
import tv.own.owntv.ui.stage.StagePoster
import tv.own.owntv.features.shell.components.VodPosterArt
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.StatePanel
import tv.own.owntv.ui.theme.mpx

/** Visibility-scoped adapter, no always-on collector or network refresh on focus. */
@Composable
internal fun rememberDiscovery(type: MetadataType, visible: Boolean = true, enabled: Boolean = true, expectedProfile: Long? = null): DiscoveryShelf {
    val repository: DiscoveryRepository = koinInject()
    val settings: SettingsRepository = koinInject()
    val sourceDao: SourceDao = koinInject()
    val db: OwnTVDatabase = koinInject()
    val customize: CustomizationStore = koinInject()
    val context by remember { activeProfileSources(settings, sourceDao).loggingReadFailures(DISCOVERY_TAG) }
        .collectAsStateWithLifecycle(ActiveProfileSources(-1, emptyList()))
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val active = enabled && lifecycle == Lifecycle.State.RESUMED
    val metadataMode by settings.metadataMode.collectAsStateWithLifecycle(tv.own.owntv.core.metadata.MetadataMode.PROVIDER_PLUS_TMDB)
    // observeVisible: locking or opening a category with the PIN rebuilds the shelves.
    val custom by remember(context.profileId, type) { customize.observeVisible(context.profileId,
        if (type == MetadataType.MOVIE) MediaType.MOVIE else MediaType.SERIES).loggingReadFailures(DISCOVERY_TAG) }
        .collectAsStateWithLifecycle(SectionCustomizations())
    // Not keyed on [custom]: a lock or a hide takes its content out at once (below) and the rest stays put
    // until the rebuilt shelves arrive, so the rows never flash empty under the focus.
    var shelf by remember(context, type, metadataMode) { mutableStateOf(DiscoveryShelf()) }
    LaunchedEffect(custom, context) {
        if (context.profileId < 0 || shelf.rows.isEmpty()) return@LaunchedEffect
        val media = if (type == MetadataType.MOVIE) MediaType.MOVIE else MediaType.SERIES
        val ids = if (type == MetadataType.MOVIE) context.movieSourceIds else context.seriesSourceIds
        val hiddenIds = try {
            withContext(Dispatchers.IO) {
                val kids = db.profileDao().getById(context.profileId)?.isKids ?: false
                if (custom.hiddenCategories.isEmpty() && !kids) emptySet()
                else tv.own.owntv.core.content.AdultCategoryClassifier.hiddenCategoryIds(
                    db.categoryDao().observe(ids, media).first(), custom.hiddenCategories, kids)
            }
        } catch (cancelled: CancellationException) { throw cancelled } catch (_: Exception) { return@LaunchedEffect }
        shelf = ShelfHide.without(shelf, hiddenIds, custom.hiddenItems.keys)
    }
    val refreshes = remember(context, type, metadataMode) { MutableStateFlow(false) }
    LaunchedEffect(context, type, active, metadataMode, custom) {
        if (!active) return@LaunchedEffect
        val ids = if (type == MetadataType.MOVIE) context.movieSourceIds else context.seriesSourceIds
        if (ids.isEmpty()) return@LaunchedEffect
        try {
            discoveryShelves(discoveryInvalidations(
                db.invalidationTracker.createFlow(if (type == MetadataType.MOVIE) "movies" else "series", "favorites", "categories").map { Unit },
                db.invalidationTracker.createFlow("metadata_match", "metadata_cache", "watch_history", "playback_progress").map { Unit }),
                repository.candidateRevision, refreshes) {
                repository.shelf(context.profileId, ids, type)
            }.collect { shelf = it }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { shelf = shelf.copy(failed = true) }
    }
    LaunchedEffect(context, type, active, visible, metadataMode) {
        if (!active || !visible) return@LaunchedEffect
        val ids = if (type == MetadataType.MOVIE) context.movieSourceIds else context.seriesSourceIds
        if (ids.isEmpty()) return@LaunchedEffect
        try {
            refreshes.value = !repository.refresh()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { refreshes.value = true }
    }
    // C13b: a watched season the provider added since shows up in "Nu i ditt bibliotek". The checker reads
    // through the episode cache and is bounded; its write to the series row rebuilds the shelf.
    val seasonWatches: tv.own.owntv.features.series.SeasonWatchChecker = koinInject()
    LaunchedEffect(context.profileId, type, active, visible) {
        if (!active || !visible || type != MetadataType.TV || context.seriesSourceIds.isEmpty()) return@LaunchedEffect
        try { seasonWatches.check(context.profileId) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { }
    }
    val wishMarks by repository.wishMarks.collectAsStateWithLifecycle()
    val marked = remember(shelf, wishMarks) { ShelfWishMarks.apply(shelf, wishMarks) }
    return if (expectedProfile != null && context.profileId != expectedProfile) DiscoveryShelf() else marked
}

@Composable
internal fun DiscoveryScreen(type: MetadataType, continuation: List<LauncherContinuationItem>,
    onContinue: (LauncherContinuationItem) -> Unit, onSelect: (DiscoveryCard) -> Unit, onLibrary: () -> Unit,
    restoreFocus: Boolean, onRestored: () -> Unit, onEntryHook: (((() -> Boolean)?) -> Unit)?, modifier: Modifier,
    onFolder: (ProviderFolder) -> Unit = { onLibrary() }, onPlay: (DiscoveryCard) -> Unit = onSelect,
    onRemoveContinue: ((LauncherContinuationItem) -> Unit)? = null) {
    val shelf = rememberDiscovery(type)
    val selection: DiscoveryRepository = koinInject()
    val scope = tv.own.owntv.core.coroutines.rememberScreenScope("DiscoveryScreen")
    val profileSettings: SettingsRepository = koinInject()
    val profileId by profileSettings.activeProfileId.collectAsStateWithLifecycle(-1L)
    val list = rememberLazyListState()
    val header = remember { FocusRequester() }
    var selectedKey by rememberSaveable(profileId, type) { mutableStateOf<String?>(null) }
    val targets = remember(profileId, type) { mutableMapOf<String, FocusRequester>() }
    var variants by remember(profileId, type) { mutableStateOf<Pair<DiscoveryRow, DiscoveryCard>?>(null) }
    var playVariant by remember(profileId, type) { mutableStateOf(false) }
    val heroKey = shelf.hero?.card?.stableKey?.let { "hero:$it" }
    // Vision 6: shows from the tab's own history with episodes after the last one seen (Serier only).
    val newEpisodes = tv.own.owntv.features.series.rememberNewEpisodes(type == MetadataType.TV, profileId,
        shelf.rows.firstOrNull { it.kind == DiscoveryKind.HISTORY }?.cards.orEmpty(), continuation)
    val newEpisodesHadContent = tv.own.owntv.features.series.rememberNewEpisodesHadContent(type == MetadataType.TV, profileId)
    val entry by rememberUpdatedState({ selectedKey?.let { targets[it]?.requestSafely() } == true ||
        heroKey?.let { targets[it]?.requestSafely() } == true || header.requestSafely() })
    // A Continue row emptied by "Remove": focus moves on to the next row (the first shelf row), else up.
    fun afterContinueEmptied() {
        val row = shelf.rows.firstOrNull()
        val below = row?.cards?.firstOrNull()?.let { targets["${row.key}:${it.stableKey}"] }
        if (below?.requestSafely() != true && heroKey?.let { targets[it]?.requestSafely() } != true) header.requestSafely()
    }
    DisposableEffect(onEntryHook) { onEntryHook?.invoke { entry() }; onDispose { onEntryHook?.invoke(null) } }
    LaunchedEffect(restoreFocus) { if (restoreFocus) { withFrameNanos { }; entry(); onRestored() } }
    DisposableEffect(shelf.rows, heroKey, newEpisodes) {
        val keys = shelf.rows.flatMap { row -> row.cards.map { "${row.key}:${it.stableKey}" } + "${row.key}:all" }.toSet() + listOfNotNull(heroKey, heroKey?.let { "$it:info" }) +
            newEpisodes.orEmpty().map { "${tv.own.owntv.features.series.NEW_EPISODES_KEY}:${it.first.stableKey}" }
        targets.keys.retainAll(keys)
        onDispose { }
    }
    Column(modifier.fillMaxSize().padding(top = 120.mpx, start = 48.mpx, end = 40.mpx, bottom = 20.mpx), verticalArrangement = Arrangement.spacedBy(14.mpx)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.mpx)) {
            TvText(stringResource(if (type == MetadataType.MOVIE) R.string.common_nav_movies else R.string.common_nav_series), Modifier.weight(1f), size = 36, bold = true)
            HomeButton(stringResource(if (type == MetadataType.MOVIE) R.string.mintv_all_movies else R.string.mintv_all_series), onLibrary, Modifier.focusRequester(header).testTag("discovery-all-library"))
        }
        // One plain line when film data is missing; no explanation of folders or data sources.
        if (shelf.failed || shelf.bounded) TvText(stringResource(R.string.mintv_discovery_fallback), color = MinTvMuted, size = 20, lines = 1)
        LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(24.mpx), contentPadding = PaddingValues(bottom = 32.mpx)) {
            shelf.hero?.let { hero -> item(key = "featured") {
                val key = "hero:${hero.card.stableKey}"
                val first = remember(targets, key) { targets.getOrPut(key) { FocusRequester() } }
                val info = remember(targets, key) { targets.getOrPut("$key:info") { FocusRequester() } }
                val resume = DiscoveryHeroSelection.continuation(hero.card, continuation)
                val label = stringResource(if (resume != null) R.string.mintv_featured_continue
                    else if (type == MetadataType.MOVIE) R.string.mintv_featured_play else R.string.mintv_featured_episodes)
                DiscoveryFeaturedHero(hero, label, {
                    scope.launch {
                        if (selection.available(hero.card, profileId)) {
                            if (resume != null) onContinue(resume)
                            else if (hero.card.variants.isNotEmpty() && type == MetadataType.MOVIE) {
                                playVariant = true; variants = DiscoveryRow(DiscoveryKind.RECENT, listOf(hero.card)) to hero.card
                            } else if (type == MetadataType.MOVIE) onPlay(hero.card) else onSelect(hero.card)
                        }
                    }
                }, { scope.launch { if (selection.available(hero.card, profileId)) onSelect(hero.card) } },
                    primaryModifier = Modifier.focusRequester(first).onFocusChanged { if (it.isFocused) selectedKey = key },
                    informationModifier = Modifier.focusRequester(info).onFocusChanged { if (it.isFocused) selectedKey = "$key:info" })
            } }
            if (continuation.isNotEmpty()) item(key = "continue") { HomeContinuationRow(continuation.filter { type != MetadataType.TV || it.watchNextType != tv.own.owntv.core.launcher.LauncherWatchNextType.NEXT }, Modifier, onRemove = onRemoveContinue, onEmptied = { afterContinueEmptied() }, onPlay = onContinue) }
            val next = continuation.filter { type == MetadataType.TV && it.watchNextType == tv.own.owntv.core.launcher.LauncherWatchNextType.NEXT }
            if (next.isNotEmpty()) item(key = "next-episode") { HomeContinuationRow(next, Modifier, stringResource(R.string.mintv_next_episode_row), onRemoveContinue, { afterContinueEmptied() }, onContinue) }
            // Vision 6: after Continue watching / Next episode; while it reads, a placeholder in final size only if the
            // profile's row had content last time (no jump when it turns out empty); hidden when empty.
            if (newEpisodes == null) {
                if (tv.own.owntv.features.series.NewEpisodesPlaceholderRule.show(newEpisodesHadContent, loading = true))
                    item(key = "new-episodes-loading") { tv.own.owntv.features.series.NewEpisodesPlaceholder() }
            } else if (newEpisodes.isNotEmpty()) item(key = "new-episodes") {
                tv.own.owntv.features.series.NewEpisodesRow(newEpisodes, { card ->
                    scope.launch { if (selection.available(card, profileId)) onSelect(card) }
                }, { key -> selectedKey = key }, targets)
            }
            if (shelf.rows.isEmpty()) item(key = "empty") {
                // The shared empty panel (E1b): a title, then why the rows are missing.
                StatePanel(stringResource(R.string.state_discovery_empty_title), body = stringResource(R.string.mintv_discovery_empty))
            }
            items(shelf.rows, key = { it.key }) { row ->
                DiscoveryPosterRow(row, type, shelf.rankedAt, { card ->
                    if (card.external) scope.launch { selection.toggleWish(card, profileId) }
                    else if (card.variants.isNotEmpty()) { playVariant = false; variants = row to card }
                    else scope.launch { if (selection.available(card, profileId)) onSelect(card) }
                }, { key -> selectedKey = key }, targets, onFolder = { folder ->
                    scope.launch { if (selection.folderAvailable(folder, profileId, type)) onFolder(folder) }
                })
            }
            item(key = "tmdb-credit") {
                Column(verticalArrangement = Arrangement.spacedBy(8.mpx)) {
                    Image(painterResource(R.drawable.ic_tmdb_logo), stringResource(R.string.mintv_tmdb_source), Modifier.width(100.mpx).height(18.mpx))
                    TvText(stringResource(R.string.mintv_tmdb_disclaimer), color = MinTvMuted, size = 15, lines = 2)
                    TvText(stringResource(R.string.mintv_local_recommendation_explanation), color = MinTvMuted, size = 16, lines = 2)
                }
            }
        }
    }
    variants?.let { (row, card) -> ProviderVariantPicker(card, onSelect = { variant -> scope.launch {
        if (selection.available(variant, profileId)) { variants = null; if (playVariant) onPlay(variant) else onSelect(variant) }
    } }, onAll = { row.folder?.let { folder -> scope.launch {
        if (selection.folderAvailable(folder, profileId, type)) { variants = null; onFolder(folder) }
    } } }, onDismiss = { variants = null }) }
}

@Composable
internal fun ProviderVariantPicker(card: DiscoveryCard, onSelect: (DiscoveryCard) -> Unit,
    onAll: () -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        LaunchedEffect(card.stableKey) { withFrameNanos { }; first.requestSafely() }
        Column(Modifier.width(700.mpx).background(MinTvNavy, RoundedCornerShape(14.mpx)).padding(28.mpx),
            verticalArrangement = Arrangement.spacedBy(16.mpx)) {
            TvText(stringResource(R.string.mintv_vod_choose_variant), size = 26, bold = true)
            (listOf(card.copy(variants = emptyList())) + card.variants).forEachIndexed { index, variant ->
                HomeButton(variant.name, { onSelect(variant) }, if (index == 0) Modifier.focusRequester(first) else Modifier)
            }
            HomeButton(stringResource(R.string.mintv_folder_all_entries), onAll)
            HomeButton(stringResource(R.string.mintv_close), onDismiss)
        }
    }
}

@Composable
internal fun DiscoveryPosterRow(row: DiscoveryRow, type: MetadataType, rankedAt: Long?, onSelect: (DiscoveryCard) -> Unit,
    onFocused: (String) -> Unit = {}, targets: MutableMap<String, FocusRequester>? = null, first: Modifier = Modifier,
    onFolder: (ProviderFolder) -> Unit = {}) {
    Column(verticalArrangement = Arrangement.spacedBy(10.mpx)) {
        TvText(discoveryRowTitle(row, type), size = 26, bold = true)
        row.folder?.let { folder ->
            TvText(stringResource(R.string.mintv_provider_folder_source, folder.sourceName), color = MinTvMuted, size = 17)
        }
        if (row.kind in listOf(DiscoveryKind.TOP, DiscoveryKind.TRENDING) && rankedAt != null)
            TvText(stringResource(R.string.mintv_tmdb_rank_date, updateLabel(rankedAt, System.currentTimeMillis())), color = MinTvMuted, size = 17)
        LazyRow(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(20.mpx), contentPadding = PaddingValues(8.mpx)) {
            itemsIndexed(row.cards, key = { _, card -> card.stableKey }) { index, card ->
                val key = "${row.key}:${card.stableKey}"
                val focus = remember(targets, key) { targets?.getOrPut(key) { FocusRequester() } }
                StagePoster(title = tv.own.owntv.features.metadata.VodTitles.display(card.name), rating = card.rating?.takeIf { it > 0 }?.let { tv.own.owntv.features.shell.components.vodRating(it) },
                    // A film of the series the provider lacks says so instead of its year: it is never read as playable.
                    line = if (card.lost) stringResource(R.string.mintv_wish_lost)
                    else if (card.external && row.kind == DiscoveryKind.COLLECTION) stringResource(R.string.mintv_details_series_missing)
                    else listOfNotNull(card.year?.toString(),
                        if (card.variants.isNotEmpty()) pluralStringResource(R.plurals.mintv_vod_variants, card.variants.size + 1, card.variants.size + 1) else null).joinToString(stringResource(R.string.mintv_team_separator)),
                    width = 176.mpx, height = 264.mpx, onClick = { onSelect(card) },
                    modifier = Modifier.then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
                        .then(if (index == 0) first else Modifier).onFocusChanged { if (it.isFocused) onFocused(key) }) {
                    // A film of the series the provider lacks: the poster is dimmed (not its text), seen from across the room.
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().then(if (card.external && row.kind == DiscoveryKind.COLLECTION)
                        Modifier.alpha(FilmSeriesShelf.MISSING_POSTER_ALPHA) else Modifier)) { VodPosterArt(card.poster, if (type == MetadataType.MOVIE) OwnTVIcon.MOVIES else OwnTVIcon.SERIES, tv.own.owntv.features.metadata.VodTitles.display(card.name)) }
                    card.badge?.let { PosterBadgeChip(it) }
                }
            }
            row.folder?.let { folder -> item(key = "all") {
                val key = "${row.key}:all"
                val focus = remember(targets, key) { targets?.getOrPut(key) { FocusRequester() } }
                HomeButton(stringResource(R.string.mintv_folder_all_entries), { onFolder(folder) },
                    Modifier.then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
                        .onFocusChanged { if (it.isFocused) onFocused(key) })
            } }
        }
    }
}

/** A Topp row is called "Topp 10" only with this many titles. */
internal const val TOP_SIZE = 10

/** The heading of a discovery row: the provider folder or genre name, else what the row is. */
@Composable
internal fun discoveryRowTitle(row: DiscoveryRow, type: MetadataType): String = row.folder?.let { ProviderFolderOrder.shown(it.name) } ?: row.label ?: row.genre ?: stringResource(when (row.kind) {
    DiscoveryKind.FAVORITES -> R.string.mintv_v021_favorites_row
    DiscoveryKind.HISTORY -> R.string.mintv_v021_history_row
    DiscoveryKind.PROVIDER -> R.string.mintv_provider_folder
    // "Topp 10" only when there are ten (beta 8 showed six under that heading).
    DiscoveryKind.TOP -> if (row.cards.size >= TOP_SIZE) { if (type == MetadataType.MOVIE) R.string.mintv_top_available_movies else R.string.mintv_top_available_series }
        else if (type == MetadataType.MOVIE) R.string.mintv_popular_available_movies else R.string.mintv_popular_available_series
    DiscoveryKind.TRENDING -> R.string.mintv_trending_available
    DiscoveryKind.RECENT -> R.string.mintv_recently_added_library
    DiscoveryKind.RATED -> R.string.mintv_high_rated_provider
    DiscoveryKind.RECOMMENDED -> R.string.mintv_recommended_genres
    DiscoveryKind.GENRE -> R.string.mintv_genre_collection
    DiscoveryKind.WISHED -> R.string.mintv_wish_found_row
    DiscoveryKind.MISSING -> R.string.mintv_wish_missing_row
    DiscoveryKind.NEW_SINCE -> R.string.mintv_new_since_row
    DiscoveryKind.ON_AIR -> R.string.mintv_onair_row
    DiscoveryKind.COLLECTION -> R.string.mintv_film_series_row
    DiscoveryKind.MINE -> if (type == MetadataType.MOVIE) R.string.mintv_mine_movies_row else R.string.mintv_mine_series_row
    DiscoveryKind.THEME -> when (row.theme) {
        ShelfTheme.SWEDISH -> R.string.mintv_theme_swedish
        ShelfTheme.SWEDISH_KIDS -> R.string.mintv_theme_swedish_kids
        ShelfTheme.CHRISTMAS -> R.string.mintv_theme_christmas
        ShelfTheme.DOCUMENTARY -> R.string.mintv_theme_documentary
        ShelfTheme.NEW, null -> R.string.mintv_theme_new
    }
})

/** Log tag for the shelf's own database reads (B28). */
private const val DISCOVERY_TAG = "DiscoveryScreen"
