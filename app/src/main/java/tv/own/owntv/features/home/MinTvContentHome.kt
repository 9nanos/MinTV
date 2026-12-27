package tv.own.owntv.features.home

import tv.own.owntv.core.coroutines.loggingReadFailures
import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.*
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.discovery.DiscoveryCard
import tv.own.owntv.features.live.*
import tv.own.owntv.features.live.source.*
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageText

/** Profile-owned snapshots with bounded guides and the existing opt-in sports/Twitch companions. No preview surface. */
@Composable
internal fun MinTvContentHome(
    vm: HomeViewModel, liveVm: LiveViewModel, activeProfileId: Long?, previewEnabled: Boolean,
    onPlayChannel: (ChannelEntity, List<ChannelEntity>) -> Unit, onPauseOrDispose: () -> Unit,
    onLiveTv: () -> Unit, onGuide: () -> Unit, onPlayMovie: (Long, Long) -> Unit,
    onOpenMovie: (DiscoveryCard) -> Unit, onPlayEpisode: (Long, Long, Long) -> Unit,
    onOpenSeries: (Long) -> Unit, onSources: () -> Unit, onManageSources: () -> Unit,
    onOpenSettings: (MinTvSettingsDestination) -> Unit,
    onChildFocused: () -> Unit, restoreFocus: Boolean, onRestored: () -> Unit,
    firstRowFocusRequester: FocusRequester, onEntryHook: ((() -> Boolean)?) -> Unit, onHeader: () -> Unit,
    contentStart: Dp, reservedTop: Dp = 144.mpx, statusWidth: Dp = 760.mpx, modifier: Modifier = Modifier,
) {
    @Suppress("RememberReturnType")
    remember { tv.own.owntv.core.util.Perf.stamp("home-composing"); Unit }
    val settings: SettingsRepository = koinInject()
    val db: OwnTVDatabase = koinInject()
    val store: SwedishChannelStore = koinInject()
    val custom: CustomizationStore = koinInject()
    val sourceAccess by remember(settings, db) {
        activeProfileSources(settings, db.sourceDao()).map {
            SmartSourceAccess(it.profileId, it.liveSourceIds, it.movieSourceIds, it.seriesSourceIds)
        }.distinctUntilChanged().loggingReadFailures(HOME_TAG)
    }.collectAsStateWithLifecycle(initialValue = null)
    val context by liveVm.homeLibraryContext.collectAsStateWithLifecycle()
    val metadata by liveVm.swedishRowContext.collectAsStateWithLifecycle()
    val movieVisibility by remember(activeProfileId) { custom.observe(activeProfileId ?: -1, MediaType.MOVIE).loggingReadFailures(HOME_TAG) }
        .collectAsStateWithLifecycle(initialValue = null)
    val seriesVisibility by remember(activeProfileId) { custom.observe(activeProfileId ?: -1, MediaType.SERIES).loggingReadFailures(HOME_TAG) }
        .collectAsStateWithLifecycle(initialValue = null)
    val profileSettings by remember(activeProfileId) { db.profileDao().observeById(activeProfileId ?: -1).loggingReadFailures(HOME_TAG) }
        .collectAsStateWithLifecycle(initialValue = null)
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val active = previewEnabled && lifecycle == Lifecycle.State.RESUMED
    var snapshot by remember(activeProfileId, context, metadata, movieVisibility, seriesVisibility, profileSettings, sourceAccess) { mutableStateOf<SmartHomeSnapshot?>(null) }
    var visible by remember(activeProfileId) { mutableStateOf<List<ChannelEntity>>(emptyList()) }
    val home by liveVm.nativeHomeFavorites.collectAsStateWithLifecycle()
    val favoriteIds = home.channels.takeIf { home.profileId == activeProfileId }.orEmpty().map { it.id }
    var homeInteracted by rememberSaveable(activeProfileId) { mutableStateOf(false) }
    var matchdayHero by rememberSaveable(activeProfileId) { mutableStateOf(false) }
    var homeEntry by remember(activeProfileId) { mutableStateOf<(() -> Boolean)?>(null) }
    var sportsEntry by remember(activeProfileId) { mutableStateOf<(() -> Boolean)?>(null) }
    var sportsOpen by remember(activeProfileId) { mutableStateOf(false) }
    val enterHome by rememberUpdatedState(homeEntry)
    val enterSports by rememberUpdatedState(sportsEntry)
    val isSportsOpen by rememberUpdatedState(sportsOpen)
    val reportHomeEntry by rememberUpdatedState(onEntryHook)
    DisposableEffect(firstRowFocusRequester, activeProfileId) {
        reportHomeEntry { (if (isSportsOpen) enterSports else enterHome)?.invoke() ?: false }
        onDispose { reportHomeEntry(null) }
    }
    LaunchedEffect(active) { if (active) homeInteracted = false }
    val scope = tv.own.owntv.core.coroutines.rememberScreenScope("MinTvContentHome")
    var appliedChoices by remember(activeProfileId) { mutableStateOf<tv.own.owntv.features.live.SwedishChoices?>(null) }
    var logicalBySource by remember(activeProfileId, context) { mutableStateOf<Map<String, String>>(emptyMap()) }
    DisposableEffect(vm, liveVm) {
        vm.setPreviewEnabled(false); vm.stopPreview(); liveVm.homePreview.setActive(false)
        onDispose { onPauseOrDispose(); liveVm.homePreview.setActive(false) }
    }
    // A failed local read is tried again a few times, later each time, instead of staying empty until a key changes.
    var readRetry by remember(activeProfileId) { mutableIntStateOf(0) }
    LaunchedEffect(activeProfileId, context, metadata, movieVisibility, seriesVisibility, profileSettings, sourceAccess, active, favoriteIds, readRetry) {
        if (!active) return@LaunchedEffect
        HomeStartupStamps.once(HomeStartupStamps.ACTIVE)
        val profile = activeProfileId ?: return@LaunchedEffect
        if (profileSettings == null || movieVisibility == null || seriesVisibility == null || sourceAccess?.profile != profile) return@LaunchedEffect
        HomeStartupStamps.once(HomeStartupStamps.INPUTS)
        val expected = metadata?.takeIf { it.profileId == profile && context.first == profile && it.sourceIds == context.second }
            ?: return@LaunchedEffect
        HomeStartupStamps.once(HomeStartupStamps.CONTEXT)
        try {
            val choices = store.choices(profile)
            HomeStartupStamps.once(HomeStartupStamps.CHOICES)
            // Roadmap A2h-c: the first picture may come from the last verified library on disk; the
            // verified read follows at once and replaces it only when a channel group differs.
            suspend fun show(allGroups: List<SwedishGroup>) {
                logicalBySource = allGroups.flatMap { g -> g.variants.map { it.stableKey to g.identity } }.toMap()
                // One card per channel on Home: regional and EPG variants (SVT1 Värmland) stay on the TV page.
                val groups = allGroups.filterNot { it.identity in choices.hidden }.distinctBy { homeChannelFamily(it.identity) }.take(48)
                val recent = db.channelDao().recentlyWatchedWithTimestampFiltered(profile, expected.sourceIds, 20).first()
                HomeStartupStamps.once(HomeStartupStamps.RECENT)
                val selectedIds = (groups + recent.mapNotNull { row -> allGroups.firstOrNull { g -> g.variants.any { it.id == row.channel.id } } })
                    .mapNotNull { it.preferred(choices.preferred[it.identity], choices.showUhd)?.id }
                val authorized = liveVm.homeChannels(selectedIds + recent.map { it.channel.id } + favoriteIds.take(16), profile)
                val channels = groups.mapNotNull { group ->
                    group.preferred(choices.preferred[group.identity], choices.showUhd)?.let { variant ->
                        authorized[variant.id]?.let { SmartChannel(group.identity, group.label, it) }
                    }
                }
                var watched: ChannelEntity? = null
                var watchedAt: Long? = null
                for (row in recent) {
                    val actual = authorized[row.channel.id] ?: continue
                    if (SwedishChannels.recognize(actual.name)?.identity in choices.hidden) continue
                    val group = allGroups.firstOrNull { g -> g.variants.any { it.id == actual.id } }
                    if (group != null && group.identity in choices.hidden) continue
                    val preference = group?.let { choices.preferred[it.identity] }
                    watched = if (preference == null) actual else group.preferred(preference, choices.showUhd)?.let { authorized[it.id] } ?: actual
                    watchedAt = row.watchedAt
                    break
                }
                HomeStartupStamps.once(HomeStartupStamps.CHANNELS)
                val resumes = readSmartResumes(db, settings, custom, profile)
                val access = sourceAccess ?: return
                val hasSources = access.live.isNotEmpty() || access.movies.isNotEmpty() || access.series.isNotEmpty()
                if (liveVm.swedishContextCurrent(expected)) {
                    appliedChoices = choices
                    snapshot = selectSmartHome(profile, hasSources, channels,
                    watched, watchedAt, resumes, System.currentTimeMillis()).copy(favorites = favoriteIds.take(16).mapNotNull { id ->
                        authorized[id]?.takeIf { channel ->
                            SwedishChannels.recognize(channel.name)?.identity !in choices.hidden
                        }?.let { smartHomeFavorite(it, logicalBySource) }
                    })
                    HomeStartupStamps.once(HomeStartupStamps.SNAPSHOT)
                }
            }
            val saved = if (snapshot == null) store.lastSavedLibrary(profile, expected.sourceIds, choices.copy(hidden = emptySet()))?.groups else null
            if (saved != null) { HomeStartupStamps.once(HomeStartupStamps.LIBRARY); show(saved) }
            val allGroups = store.library(profile, expected.sourceIds, choices.copy(hidden = emptySet())).groups
            HomeStartupStamps.once(HomeStartupStamps.LIBRARY)
            if (allGroups != saved) show(allGroups)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) {
            // A failed local read cannot invent a channel or progress. Existing TV remains reachable.
            if (liveVm.swedishContextCurrent(expected)) snapshot = smartHomeReadFailed(profile)
            homeReadRetryDelay(readRetry)?.let { wait -> kotlinx.coroutines.delay(wait); readRetry++ }
        }
    }
    val current = snapshot?.takeIf { it.profile == activeProfileId && context.first == activeProfileId }
    // TTFD: Home counts as fully drawn once its snapshot exists — real rows, or the legitimate empty
    // start (no sources), never the loading placeholder. Playback over Home (a deep link) skips the
    // snapshot, so that counts too; leaving Home releases the lock as well.
    val homeDrawn = current != null || !previewEnabled
    ReportDrawnWhen { homeDrawn }
    val keys = (listOfNotNull(current?.live) + visible + current?.favorites.orEmpty().map { it.channel }).map { it.homeEpgKey() }.distinct().take(SWEDISH_EPG_WINDOW)
    val guide = rememberHomeDashboardGuide(liveVm, activeProfileId, active, keys, current?.live)
    val profile = activeProfileId ?: -1L
    val savedChoices by remember(profile) { store.observeChoices(profile).loggingReadFailures("MinTvContentHome") }.collectAsStateWithLifecycle(initialValue = null)
    var restoreAfterPicker by remember(profile) { mutableStateOf(false) }
    fun logical(channel: ChannelEntity): String = current?.channels?.firstOrNull { it.channel.homeEpgKey() == channel.homeEpgKey() }?.key
        ?: logicalBySource[tv.own.owntv.core.customize.CustomizeKeys.channel(channel)].orEmpty()
    val sourceActions = rememberChannelSourceSelection(store, db, liveVm, profile, context.second,
        onPlay = { actual, identity -> onPlayChannel(actual, current?.channels.orEmpty().map { if (it.key == identity) actual else it.channel }) },
        onClosed = { restoreAfterPicker = true })
    // A saved source changes only the entity/EPG behind an existing logical key, not Home membership,
    // programme ordering, hero kind or focus. EPG refresh itself never rebuilds this snapshot.
    LaunchedEffect(savedChoices, profile, current != null) {
        try {
            val before = current ?: return@LaunchedEffect
            val choices = savedChoices ?: return@LaunchedEffect
            if (choices == appliedChoices) return@LaunchedEffect
            val groups = store.library(profile, context.second, choices).groups
            suspend fun selected(identity: String, exact: ChannelEntity): ChannelEntity {
                val group = groups.singleOrNull { it.identity == identity } ?: return exact
                val variant = ChannelSourceResolver.resolve(group, choices, exact = tv.own.owntv.core.customize.CustomizeKeys.channel(exact)).selected ?: return exact
                return liveVm.homeChannel(variant.id, profile) ?: exact
            }
            val rows = before.channels.map { it.copy(channel = selected(it.key, it.channel)) }
            val live = before.live?.let { old ->
                val group = groups.firstOrNull { g -> g.variants.any { it.stableKey == tv.own.owntv.core.customize.CustomizeKeys.channel(old) } }
                    ?: groups.firstOrNull { it.identity == logical(old) }
                if (group == null) old else selected(group.identity, old)
            }
            if (liveVm.homeLibraryContext.value == context && snapshot == before) {
                snapshot = before.copy(channels = rows, live = live)
                appliedChoices = choices
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { /* Retain the current snapshot; playback still revalidates availability. */ }
    }
    fun play(channel: ChannelEntity) = sourceActions.play(logical(channel), channel)
    fun resume(item: SmartResume) {
        val profile = activeProfileId ?: return
        scope.launch {
            val actual = readSmartResumes(db, settings, custom, profile, exact = item).firstOrNull { it.key == item.key } ?: return@launch
            if (settings.activeProfileId.first() != profile) return@launch
            when (actual.kind) {
                SmartResumeKind.MOVIE -> onPlayMovie(actual.itemId, actual.position)
                SmartResumeKind.EPISODE -> onPlayEpisode(actual.seriesId ?: return@launch, actual.itemId, actual.position)
            }
        }
    }
    // Twitch and the SVT Play/Telenor tiles can be hidden per profile under Settings › Customize Home.
    val homeSections = koinInject<HomeSections>()
    val sectionsRevision by homeSections.changes.collectAsStateWithLifecycle()
    val hiddenSections by produceState(emptySet<HomeSection>(), activeProfileId, sectionsRevision) {
        value = activeProfileId?.let { homeSections.hidden(it) }.orEmpty()
    }
    MinSportCompanion(previewEnabled, active, liveVm, activeProfileId,
        home.channels.takeIf { home.profileId == activeProfileId }.orEmpty(), onPlayChannel, contentStart, onSources,
        reservedTop = reservedTop, compact = true, homeHero = true, freezeHomeHero = homeInteracted,
        onHomeMatchday = { if (!homeInteracted) matchdayHero = it },
        onSettings = { onOpenSettings(MinTvSettingsDestination.SPORT) }, onMatchcenterEntry = { sportsEntry = it }) { hockey, details ->
    SideEffect { sportsOpen = details }
    SmartHomeContent(current, guide, activeProfileId, ::play, ::resume, onOpenSeries, onLiveTv, onGuide, onSources,
        firstRowFocusRequester, { homeEntry = it }, { homeInteracted = true; onChildFocused() }, restoreFocus, onRestored, contentStart, reservedTop, modifier,
        onVisibleChannels = { visible = it }, onHeader = onHeader,
        onSource = { channel, downTime -> sourceActions.open(logical(channel), downTime) },
        restoreSourceFocus = restoreAfterPicker, onSourceRestored = { restoreAfterPicker = false },
        matchday = if (matchdayHero) { focus -> Box(focus) { hockey() } } else null,
        companion = { TwitchCompanion(!details, active && !details, compact = true,
            onOpenSettings = { onOpenSettings(MinTvSettingsDestination.TWITCH) }) },
        showTwitch = HomeSection.TWITCH !in hiddenSections, showApps = HomeSection.APPS !in hiddenSections,
        onRemoveResume = { item ->
            // Gone from the row at once; Core's deletion runs off the main thread in the view model.
            snapshot = snapshot?.let { ContinueRemoval.without(it, item.key) }
            ContinueRemoval.target(item)?.let { vm.removeFromContinue(it) }
        },
        eveningSources = context.second, onPlayMovie = onPlayMovie)
    }
}

@Composable
internal fun HomeButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, logo: String? = null, primary: Boolean = false) {
    Button(
        onClick = onClick, modifier = modifier,
        shape = ButtonDefaults.shape(shape = RoundedCornerShape(10.mpx)),
        contentPadding = PaddingValues(horizontal = 22.mpx, vertical = 15.mpx),
        colors = ButtonDefaults.colors(containerColor = if (primary) MinTvActionSelected else MinTvPanel,
            contentColor = Color.White, focusedContainerColor = MinTvActionFocused, focusedContentColor = Color.White),
        border = ButtonDefaults.border(focusedBorder = Border(androidx.compose.foundation.BorderStroke(tvFocusWidth, tvFocusColor))),
        scale = ButtonDefaults.scale(focusedScale = TvFocusScale),
    ) {
        logo?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(48.mpx).padding(end = 10.mpx)) }
        Text(label, style = stageText(22, 600), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

internal fun homeSectionLabel(section: HomeSection) = when (section) {
    HomeSection.LIVE -> R.string.common_nav_live_tv
    HomeSection.FAVORITES -> R.string.mintv_swedish_channels
    HomeSection.CONTINUE -> R.string.search_continue
    HomeSection.SPORT -> R.string.mintv_my_hockey
    HomeSection.MOVIES -> R.string.common_nav_movies
    HomeSection.SERIES -> R.string.common_nav_series
    HomeSection.TWITCH -> R.string.mintv_home_label_twitch
    HomeSection.NOW -> R.string.mintv_v08_now
    HomeSection.APPS -> R.string.mintv_home_label_external_apps
}

/**
 * Startup timeline only: the first time Home's snapshot read gets past each of its waits, so the gap
 * between the first frame and fully-drawn can be split into "inputs still arriving" and "the read itself".
 * Once per process; a later profile switch or key change does not stamp again.
 */
private object HomeStartupStamps {
    const val ACTIVE = 0
    const val INPUTS = 1
    const val CONTEXT = 2
    const val CHANNELS = 3
    const val SNAPSHOT = 4
    const val CHOICES = 5
    const val LIBRARY = 6
    const val RECENT = 7
    private val labels = arrayOf("home-read-active", "home-read-inputs", "home-read-context", "home-read-channels", "home-snapshot",
        "home-read-choices", "home-read-library", "home-read-recent")
    private val done = java.util.concurrent.atomic.AtomicIntegerArray(labels.size)
    fun once(step: Int) { if (done.compareAndSet(step, 0, 1)) tv.own.owntv.core.util.Perf.stamp(labels[step]) }
}

/** Log tag for Home's own database reads (B28). */
private const val HOME_TAG = "MinTvContentHome"
