package tv.own.owntv.features.home

import tv.own.owntv.core.coroutines.loggingReadFailures
import tv.own.owntv.core.coroutines.launchCatching
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import tv.own.owntv.ui.theme.mpx
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.discovery.*
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.movies.MoviesScreen
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.series.SeriesScreen

internal enum class NativeVodMode { LANDING, LIBRARY, MOVIE_DETAILS, SERIES_DETAILS }

/** Where a row's "Show all" leads: the existing grid, pinned to that one list (no category rail). */
internal fun vodShowAllKey(row: DiscoveryRow): tv.own.owntv.core.live.LiveKey? = when {
    row.folder != null -> tv.own.owntv.core.live.LiveKey.Folder(row.folder.id)
    row.kind == DiscoveryKind.FAVORITES -> tv.own.owntv.core.live.LiveKey.Favorites
    row.kind == DiscoveryKind.HISTORY -> tv.own.owntv.core.live.LiveKey.History
    row.kind == DiscoveryKind.MINE && row.showAllAs == DiscoveryKind.FAVORITES -> tv.own.owntv.core.live.LiveKey.Favorites
    row.kind == DiscoveryKind.MINE && row.showAllAs == DiscoveryKind.HISTORY -> tv.own.owntv.core.live.LiveKey.History
    else -> null
}

/**
 * One Film or Serier tab (Min TV 0.21). Presentation router only: existing VMs/details, access checks and the
 * player remain authoritative. The landing reads the cached discovery shelf for this one type.
 */
@Composable
internal fun NativeVodHost(profile: Long?, section: MainSection, active: Boolean, movieVm: MovieViewModel,
    seriesVm: SeriesViewModel, onSection: (MainSection) -> Unit, onFullscreen: (MainSection) -> Unit,
    onChildFocused: () -> Unit, onHeader: () -> Unit, onEntry: ((() -> Boolean)?) -> Unit,
    onSearch: () -> Unit, modifier: Modifier = Modifier,
    onGoToChannel: ((tv.own.owntv.core.database.entity.ChannelEntity) -> Unit)? = null) {
    val settings: SettingsRepository = koinInject()
    val db: OwnTVDatabase = koinInject()
    val custom: CustomizationStore = koinInject()
    val repository: DiscoveryRepository = koinInject()
    val type = if (section == MainSection.SERIES) MetadataType.TV else MetadataType.MOVIE
    val access by remember { activeProfileSources(settings, db.sourceDao()) }.collectAsStateWithLifecycle(initialValue = null)
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    var mode by rememberSaveable(profile, type) { mutableStateOf(NativeVodMode.LANDING) }
    var libraryKey by remember(profile, type) { mutableStateOf<tv.own.owntv.core.live.LiveKey?>(null) }
    var returnAfterPlayer by rememberSaveable(profile, type) { mutableStateOf(false) }
    val first = remember(profile, type) { FocusRequester() }
    var landingEntry by remember(profile, type) { mutableStateOf<(() -> Boolean)?>(null) }
    var childEntry by remember(profile, type) { mutableStateOf<(() -> Boolean)?>(null) }
    var restore by remember(profile, type) { mutableStateOf(false) }
    val currentMode by rememberUpdatedState(mode)
    val enterLanding by rememberUpdatedState(landingEntry)
    val enterChild by rememberUpdatedState(childEntry)
    val report by rememberUpdatedState(onEntry)
    DisposableEffect(profile, type) {
        report { (if (currentMode == NativeVodMode.LANDING) enterLanding else enterChild)?.invoke() ?: false }
        onDispose { report(null) }
    }
    val foreground = active && lifecycle == Lifecycle.State.RESUMED && profile != null && access?.profileId == profile
    val shelf = rememberDiscovery(type, mode == NativeVodMode.LANDING, foreground && mode == NativeVodMode.LANDING, profile ?: -1L)
    val visibility by remember(profile, type) { custom.observe(profile ?: -1, if (type == MetadataType.MOVIE) MediaType.MOVIE else MediaType.SERIES).loggingReadFailures("NativeVodHost") }
        .collectAsStateWithLifecycle(initialValue = null)
    // Clear immediately on ownership/visibility changes, before the bounded progress reread finishes.
    var resumes by remember(profile, type, access, visibility) { mutableStateOf<List<SmartResume>>(emptyList()) }
    val scope = tv.own.owntv.core.coroutines.rememberScreenScope("NativeVodHost")
    var variants by remember(profile, type) { mutableStateOf<DiscoveryCard?>(null) }
    // F13: rows the viewer hid (per profile, films and series apart), and the row a held OK asks about.
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val hiddenStore = remember { tv.own.owntv.features.discovery.HiddenRowsStore(appContext) }
    var hiddenKeys by remember(profile, type) { mutableStateOf<List<String>>(emptyList()) }
    var hideAsk by remember(profile, type) { mutableStateOf<DiscoveryRow?>(null) }
    LaunchedEffect(profile, type) {
        val owner = profile ?: return@LaunchedEffect
        hiddenKeys = try { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { hiddenStore.read(owner, type == MetadataType.MOVIE) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { emptyList() }
    }
    fun saveHidden(keys: List<String>) {
        hiddenKeys = keys
        val owner = profile ?: return
        val movies = type == MetadataType.MOVIE
        scope.launchCatching(HIDDEN_ROWS_TAG) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { hiddenStore.write(owner, movies, keys) } }
    }
    val requestedMovie by movieVm.detailsRequest.collectAsStateWithLifecycle()
    val openedSeries by seriesVm.openedSeries.collectAsStateWithLifecycle()
    LaunchedEffect(requestedMovie, openedSeries?.id, type) {
        if (type == MetadataType.MOVIE && requestedMovie?.let { it.second == profile } == true && mode == NativeVodMode.LANDING) mode = NativeVodMode.MOVIE_DETAILS
        else if (type == MetadataType.TV && openedSeries != null && mode == NativeVodMode.LANDING) mode = NativeVodMode.SERIES_DETAILS
    }
    LaunchedEffect(active) {
        if (!active && mode != NativeVodMode.LANDING && mode != NativeVodMode.LIBRARY) returnAfterPlayer = true
        if (active && returnAfterPlayer) {
            returnAfterPlayer = false; seriesVm.closeSeries(); mode = NativeVodMode.LANDING; restore = true
        }
    }
    LaunchedEffect(profile, type, access, visibility, foreground, mode) {
        if (!foreground || access?.profileId != profile || visibility == null) return@LaunchedEffect
        val kind = if (type == MetadataType.MOVIE) SmartResumeKind.MOVIE else SmartResumeKind.EPISODE
        try { resumes = readSmartResumes(db, settings, custom, profile).filter { it.kind == kind }.take(6) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { resumes = emptyList() }
    }
    LaunchedEffect(restore, mode, shelf) {
        if (restore && mode == NativeVodMode.LANDING) { repeat(2) { withFrameNanos { } }; if (enterLanding?.invoke() == true) restore = false }
    }
    fun landing() { mode = NativeVodMode.LANDING; libraryKey = null; variants = null; restore = true }
    fun showAll(row: DiscoveryRow) {
        val key = vodShowAllKey(row) ?: return
        val owner = profile ?: return
        scope.launch {
            if (row.folder != null && !repository.folderAvailable(row.folder, owner, type)) return@launch
            if (settings.activeProfileId.first() != owner) return@launch
            libraryKey = key; variants = null; mode = NativeVodMode.LIBRARY
        }
    }
    /** Hold OK on a started episode: its series page, where tonight's airing and Remind me live. */
    fun resumeDetails(item: SmartResume) {
        val series = item.seriesId ?: return
        val owner = profile ?: return
        // A failed read leaves the user on the landing (logged), never closes the app (B28).
        scope.launchCatching(RESUME_DETAILS_TAG) {
            if (settings.activeProfileId.first() != owner) return@launchCatching
            val show = db.seriesDao().getSeriesById(series) ?: return@launchCatching
            seriesVm.openSeries(show); mode = NativeVodMode.SERIES_DETAILS
        }
    }

    fun title(card: DiscoveryCard) {
        if (card.external) { profile?.let { owner -> scope.launch { repository.toggleWish(card, owner) } }; return }
        if (card.variants.isNotEmpty()) { variants = card; return }
        val owner = profile ?: return
        scope.launch {
            if (!repository.available(card, owner) || settings.activeProfileId.first() != owner) return@launch
            if (card.type == MetadataType.MOVIE) {
                movieVm.requestDetails(card); mode = NativeVodMode.MOVIE_DETAILS
            } else {
                val show = db.seriesDao().getSeriesById(card.id) ?: return@launch
                if (CustomizeKeys.series(show) != card.stableKey || !repository.available(card, owner) || settings.activeProfileId.first() != owner) return@launch
                seriesVm.openSeries(show); mode = NativeVodMode.SERIES_DETAILS
            }
        }
    }
    fun resume(item: SmartResume) {
        val owner = profile ?: return
        scope.launch {
            val actual = readSmartResumes(db, settings, custom, owner, exact = item).firstOrNull { it.key == item.key } ?: return@launch
            if (settings.activeProfileId.first() != owner) return@launch
            if (actual.kind == SmartResumeKind.MOVIE) {
                if (movieVm.playByIdAsync(actual.itemId, actual.position) && !movieVm.externalPlayerOn.value) onFullscreen(MainSection.MOVIES)
            } else if (seriesVm.playFromHomeAsync(actual.seriesId ?: return@launch, actual.itemId, actual.position) && !seriesVm.externalPlayerOn.value) onFullscreen(MainSection.SERIES)
        }
    }
    BackHandler(mode != NativeVodMode.LANDING) { landing() }
    Box(modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onChildFocused() }) {
        val tidied = remember(shelf.rows, resumes) { PersonalRows.tidy(shelf.rows, resumes.mapTo(HashSet()) { it.seriesId ?: it.itemId }) }
        val hiddenSet = remember(hiddenKeys) { hiddenKeys.toHashSet() }
        val shown = remember(tidied, hiddenSet) { tv.own.owntv.features.discovery.HiddenRows.visible(tidied, hiddenSet) }
        NativeVodLanding(NativeVodSnapshot(profile, type,
            shown, resumes, loading = foreground && shelf.rankedAt == null && shelf.rows.isEmpty() && !shelf.failed),
            first, { landingEntry = it }, onHeader, onSearch, ::showAll, ::title, ::resume, onResumeDetails = ::resumeDetails,
            onHoldRow = { hideAsk = it }, hiddenRows = tv.own.owntv.features.discovery.HiddenRows.hiddenCount(tidied, hiddenSet),
            onShowHidden = { saveHidden(emptyList()); restore = true })
        if (mode != NativeVodMode.LANDING) Box(Modifier.fillMaxSize().background(MinTvNavy)) {
            val locked = libraryKey.takeIf { mode == NativeVodMode.LIBRARY }
            if (type == MetadataType.MOVIE) MoviesScreen({ onFullscreen(MainSection.MOVIES) }, onChildFocused, lockedKey = locked,
                onEntryHook = { childEntry = it }, onDetailsClosed = { if (mode == NativeVodMode.MOVIE_DETAILS) landing() })
            // F10: the series page's "21:00 on SVT2" needs the way to the channel, or it is never shown.
            else SeriesScreen({ onFullscreen(MainSection.SERIES) }, onChildFocused, lockedKey = locked,
                onEntryHook = { childEntry = it }, onSeriesClosed = { if (mode == NativeVodMode.SERIES_DETAILS) landing() },
                onGoToChannel = onGoToChannel)
        }
        hideAsk?.let { row ->
            HideRowPopup(tv.own.owntv.features.discovery.discoveryRowTitle(row, type),
                onHide = { saveHidden(tv.own.owntv.features.discovery.HiddenRows.hide(hiddenKeys, row.key)); hideAsk = null; restore = true },
                onDismiss = { hideAsk = null; restore = true })
        }
        variants?.let { card -> ProviderVariantPicker(card,
            onSelect = { variants = null; title(it.copy(variants = emptyList())) },
            onAll = { shelf.rows.firstOrNull { row -> row.cards.any { it.stableKey == card.stableKey } && row.folder != null }?.let(::showAll) ?: run { variants = null } },
            onDismiss = { variants = null; restore = true }) }
    }
}

/** Log tag for the series read behind "hold OK on a continue card". */
private const val RESUME_DETAILS_TAG = "NativeVodResumeDetails"
private const val HIDDEN_ROWS_TAG = "NativeVodHiddenRows"

/** F13: hold OK on a poster: hide its row. Back closes without hiding. */
@androidx.compose.runtime.Composable
private fun HideRowPopup(rowTitle: String, onHide: () -> Unit, onDismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    tv.own.owntv.ui.stage.StagePopup(onDismiss = onDismiss, title = rowTitle, width = 720.mpx) {
        tv.own.owntv.ui.stage.StagePopupOption(
            androidx.compose.ui.res.stringResource(tv.own.owntv.R.string.mintv_row_hide), onHide,
            Modifier.focusRequester(focus),
            subtitle = androidx.compose.ui.res.stringResource(tv.own.owntv.R.string.mintv_row_hide_hint),
        )
    }
    LaunchedEffect(Unit) { repeat(3) { withFrameNanos { }; if (runCatching { focus.requestFocus() }.isSuccess) return@LaunchedEffect } }
}
