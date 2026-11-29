package tv.own.owntv.features.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import java.text.NumberFormat
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalDensity
import androidx.core.content.edit
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.ui.theme.mpx

/** Kept outside the Home lazy list: navigation and scroll survive entering match details. */
@Composable
internal fun MinSportCompanion(visible: Boolean, active: Boolean, liveVm: LiveViewModel, profileId: Long?,
    favorites: List<ChannelEntity>, onPlay: (ChannelEntity, List<ChannelEntity>) -> Unit, contentStart: Dp,
    onSources: () -> Unit,
    reservedTop: Dp = 144.mpx,
    homeCardModifier: Modifier = Modifier,
    compact: Boolean = false,
    homeHero: Boolean = false,
    freezeHomeHero: Boolean = false,
    onHomeMatchday: (Boolean) -> Unit = {},
    onSettings: () -> Unit = {},
    dashboard: (@Composable (NativeSportSnapshot, NativeSportActions, FocusRequester, ((() -> Boolean)?) -> Unit) -> Unit)? = null,
    onMatchcenterEntry: ((() -> Boolean)?) -> Unit,
    onPlaybackReturnEntry: (((() -> Boolean)?) -> Unit)? = null,
    homeContent: @Composable (card: @Composable () -> Unit, matchcenterOpen: Boolean) -> Unit) {
    val repository = koinInject<ShlRepository>()
    val sports = koinInject<SportsRepository>()
    val teamStore = koinInject<SportsPreferences>()
    val swedishChannels = koinInject<tv.own.owntv.features.live.SwedishChannelStore>()
    val teamRevision by teamStore.changes.collectAsStateWithLifecycle()
    var selection by remember(profileId) { mutableStateOf<SportPreferences?>(null) }
    var teamsOpen by rememberSaveable(profileId) { mutableStateOf(false) }
    LaunchedEffect(profileId, teamRevision) {
        try { selection = profileId?.let { teamStore.read(it) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { selection = SportPreferences(); SportsDiagnostics.failure(error, HockeyStage.CACHE) }
    }
    val selectedTeams = selection ?: SportPreferences()
    val requiredCompetitions = SportsCatalog.required(selectedTeams)
    var competitionId by rememberSaveable(profileId) { mutableStateOf(SportsCatalog.shl.id) }
    val selectedCompetition = requiredCompetitions.firstOrNull { it.id == competitionId } ?: requiredCompetitions.firstOrNull() ?: SportsCatalog.shl
    val broadcasts = koinInject<TvmatchenBroadcastSource>()
    val publicBroadcasts = koinInject<PublicHockeySource>()
    val overrides = koinInject<ShlChannelOverrides>()
    val libraryContext by liveVm.homeLibraryContext.collectAsStateWithLifecycle()
    val libraryCount by liveVm.homeChannelCount.collectAsStateWithLifecycle()
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val (enabled, broadcastEnabled) = rememberCompanionFlags(repository.preferences)
    var screen by rememberSaveable(profileId) { mutableStateOf(false) }
    var homeShortcut by rememberSaveable(profileId) { mutableStateOf(false) }
    var section by rememberSaveable(profileId) { mutableStateOf(MatchcenterSection.FARJESTAD) }
    // Keep the old enum value readable for saved-state compatibility, never render/fetch its table.
    LaunchedEffect(section) { if (section == MatchcenterSection.TABLE) section = MatchcenterSection.FARJESTAD }
    var selectedId by rememberSaveable(profileId) { mutableStateOf<String?>(null) }
    var picker by rememberSaveable(profileId) { mutableStateOf(false) }
    var searchOpen by rememberSaveable(profileId) { mutableStateOf(false) }
    var browsing by rememberSaveable(profileId) { mutableStateOf(false) }
    var categoryId by rememberSaveable(profileId) { mutableStateOf<Long?>(null) }
    var categoryPage by rememberSaveable(profileId) { mutableIntStateOf(0) }
    var categories by remember(profileId) { mutableStateOf<List<LiveViewModel.HomeSportsCategory>?>(null) }
    var categoryLoadedKey by remember(profileId) { mutableStateOf<Pair<Long, Int>?>(null) }
    var categoriesFailed by remember(profileId) { mutableStateOf(false) }
    var categoryPageFailed by remember(profileId) { mutableStateOf(false) }
    var pickerSelectedId by rememberSaveable(profileId) { mutableStateOf<Long?>(null) }
    val pickerList = key(profileId) { rememberLazyListState() }
    var categoryRows by remember(profileId) { mutableStateOf<LiveViewModel.HomeChannelCandidates?>(null) }
    var upcoming by rememberSaveable(profileId) { mutableStateOf(false) }
    var page by rememberSaveable(profileId) { mutableIntStateOf(0) }
    var data by remember(profileId) { mutableStateOf<Map<String, SportSnapshot>>(emptyMap()) }
    var localMatches by remember(profileId) { mutableStateOf<List<EpgHockeyMatch>>(emptyList()) }
    var localContext by remember(profileId) { mutableStateOf<Pair<Long, List<Long>>?>(null) }
    var localCheckedAt by remember(profileId) { mutableLongStateOf(0L) }
    var localChannels by remember(profileId) { mutableStateOf<Map<Long, ChannelEntity>>(emptyMap()) }
    var localLoading by remember(profileId) { mutableStateOf(false) }
    var localFailed by remember(profileId) { mutableStateOf(false) }
    val loadStates = remember(profileId) { mutableStateMapOf<String, SportsLoadState>() }
    var retryRevision by remember(profileId) { mutableIntStateOf(0) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var query by rememberSaveable(profileId) { mutableStateOf("") }
    var channels by remember(profileId) { mutableStateOf<List<ChannelEntity>>(emptyList()) }
    var confirmed by remember(profileId) { mutableStateOf<List<ChannelEntity>>(emptyList()) }
    var matchedAt by remember(profileId) { mutableLongStateOf(0L) }
    var matchedGame by remember(profileId) { mutableStateOf<SportFixture?>(null) }
    var matching by remember(profileId) { mutableStateOf(false) }
    var matchFailed by remember(profileId) { mutableStateOf(false) }
    var broadcast by remember(profileId) { mutableStateOf<BroadcastAssignment?>(null) }
    var publicAssignments by remember(profileId) { mutableStateOf<Map<String, BroadcastAssignment>>(emptyMap()) }
    val knownBroadcasts = remember { mutableStateMapOf<String, BroadcastAssignment>() }
    val resolvedCards = remember(profileId) { mutableStateMapOf<String, Pair<Long, List<ChannelEntity>>>() }
    val directCards = remember(profileId) { mutableStateMapOf<String, ChannelEntity>() }
    var hasChannels by remember(profileId) { mutableStateOf<Boolean?>(null) }
    var chosenChannel by remember(profileId) { mutableStateOf<ChannelEntity?>(null) }
    var manualChoice by remember(profileId) { mutableStateOf<FixtureChannelChoice?>(null) }
    var matchedBroadcast by remember(profileId) { mutableStateOf<BroadcastAssignment?>(null) }
    var choiceVersion by remember(profileId) { mutableIntStateOf(0) }
    var candidatesComplete by remember(profileId) { mutableStateOf(false) }
    var guideChoices by remember(profileId) { mutableStateOf(tv.own.owntv.features.live.SwedishChoices()) }
    LaunchedEffect(enabled, broadcastEnabled) {
        if (!enabled || !broadcastEnabled) { broadcast = null; knownBroadcasts.clear(); resolvedCards.clear(); directCards.clear() }
    }
    val entryFocus = remember { FocusRequester() }
    var dashboardEntry by remember(profileId) { mutableStateOf<(() -> Boolean)?>(null) }
    val currentDashboardEntry by rememberUpdatedState(dashboardEntry)
    var dashboardChannels by remember(profileId, libraryContext) { mutableStateOf<List<ChannelEntity>>(emptyList()) }
    var dashboardChannelsLoaded by remember(profileId, libraryContext) { mutableStateOf(false) }
    LaunchedEffect(dashboard != null, active, profileId, libraryContext, libraryCount, guideChoices) {
        if (dashboard == null || !active || profileId == null || libraryContext.first != profileId) return@LaunchedEffect
        try {
            val choices = swedishChannels.choices(profileId)
            val rows = liveVm.homeSportsChannels("", favorites, profileId)
            if (liveVm.homeLibraryContext.value == libraryContext) dashboardChannels = logicalHockeyChannels(rows, choices).take(48)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { dashboardChannels = emptyList() }
        finally { dashboardChannelsLoaded = true }
    }
    // The same bounded, stored-only Now/Next owner as Home (max 16 keys, no provider HTTP).
    val sportGuideKeys = remember(dashboardChannels) { dashboardChannels.map { it.homeEpgKey() } }
    val sportGuide = rememberHomeDashboardGuide(liveVm, profileId, dashboard != null && active && visible, sportGuideKeys)
    // v0.23: where My teams play, from the stored guide only (no match API): refreshed every 5 min while shown.
    val epgDao = koinInject<tv.own.owntv.core.database.dao.EpgDao>()
    val watchData = koinInject<tv.own.owntv.core.sports.WatchData>()
    val teamOnChannels = remember(epgDao, watchData) {
        TeamOnChannels({ q, from, to -> epgDao.searchTitlesAscii(q, from, to, 200) }, watchData::channelsForGuideKeys)
    }
    var teamBroadcasts by remember(profileId) { mutableStateOf<List<TeamBroadcast>>(emptyList()) }
    var guideTeamNames by remember(profileId) { mutableStateOf<List<String>?>(null) }
    // Teams followed in Min TV and in the upstream Sports settings (OwnTV's team picker) alike.
    val upstreamConfig by koinInject<tv.own.owntv.core.settings.SettingsRepository>().activeSportsConfig
        .collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.sports.SportsConfig())
    LaunchedEffect(profileId, selectedTeams.teamIds, upstreamConfig.teams, dashboard != null && active && visible) {
        if (dashboard == null || !active || !visible) return@LaunchedEffect
        val swedish = selectedTeams.teamIds.mapNotNull(SportsCatalog::team).filter { it.sport == Sport.ICE_HOCKEY }.map(GuideTeam::swedish)
        val upstream = upstreamConfig.teams.map { followed ->
            SportsCatalog.team(followed.id)?.takeIf { it.sport == Sport.ICE_HOCKEY }?.let(GuideTeam::swedish)
                ?: GuideTeam(followed.key, followed.name, listOf(followed.abbreviation).filter { it.length >= 3 }, swedishHockey = false)
        }
        val teams = (swedish + upstream).distinctBy { it.id }
        while (true) {
            teamBroadcasts = try { teamOnChannels.read(teams) } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { teamBroadcasts }
            guideTeamNames = teams.map { it.name }
            delay(TeamOnChannels.REFRESH_MS)
        }
    }
    val tabFocus = remember { FocusRequester() }
    val detailFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val pickerFocus = remember { FocusRequester() }
    val backFocus = remember { FocusRequester() }
    val currentEntryScreen by rememberUpdatedState(screen)
    val currentActive by rememberUpdatedState(active)
    val currentProfile by rememberUpdatedState(profileId)
    val currentEntryFocus by rememberUpdatedState(if (picker) { if (searchOpen && pickerSelectedId == null) searchFocus else pickerFocus } else if (selectedId != null) detailFocus else tabFocus)
    var initialScheduleRead by remember(profileId) { mutableStateOf(false) }
    var restoreTarget by remember(profileId) { mutableStateOf<FocusRequester?>(null) }
    val currentPicker by rememberUpdatedState(picker)
    val enterMatchcenter: () -> Boolean = remember(tabFocus, profileId) { {
        if (currentEntryScreen && currentPicker) { restoreTarget = currentEntryFocus; true }
        else if (currentEntryScreen) currentEntryFocus.requestSafely() || backFocus.requestSafely()
        else currentDashboardEntry?.invoke() ?: false
    } }
    DisposableEffect(tabFocus, profileId) {
        onMatchcenterEntry(enterMatchcenter)
        onDispose { onMatchcenterEntry(null) }
    }
    // A pending player return must wait for both owners. A fixed frame retry can expire
    // while Room/catalogue hydration is still running on a populated profile.
    val returnReady = initialScheduleRead && (dashboard == null || dashboardChannelsLoaded)
    DisposableEffect(tabFocus, profileId, returnReady) {
        onPlaybackReturnEntry?.invoke(enterMatchcenter.takeIf { returnReady })
        onDispose { onPlaybackReturnEntry?.invoke(null) }
    }

    val gameFocus = remember(profileId) { mutableMapOf<String, FocusRequester>() }
    val matchList = rememberLazyListState()
    val today = stockholmDay(now)
    val currentData = data.filterKeys { id -> requiredCompetitions.any { it.id == id } }
    val currentSnapshotData by rememberUpdatedState(currentData)
    val externalGames = remember(currentData) { currentData.values.flatMap { it.fixtures }.sortedBy { it.faceoff } }
    val unexpiredMatches = remember(localMatches, now, localContext, libraryContext, localCheckedAt) { freshHockeyGuide(localMatches.takeIf { localContext == libraryContext }.orEmpty(), localCheckedAt, now) }
    val allGames = remember(externalGames, unexpiredMatches) { (externalGames + unexpiredMatches.map { it.fixture }).distinctBy { it.id }.sortedBy { it.faceoff } }
    val currentAllGames by rememberUpdatedState(allGames)
    LaunchedEffect(profileId) { SportsDiagnostics.record(SportsDiagnostics.Event.PROFILE_CHANGED) }
    LaunchedEffect(screen) { SportsDiagnostics.record(if (screen) SportsDiagnostics.Event.MATCHCENTER else SportsDiagnostics.Event.HOME) }
    DisposableEffect(profileId, allGames) {
        gameFocus.keys.retainAll(allGames.mapTo(HashSet()) { it.id })
        onDispose { }
    }
    val todaysGames = allGames.filter { it.on(today) }.sortedWith(compareBy<SportFixture> { !it.follows(selectedTeams) }.thenBy { it.faceoff })
    val available = active && (dashboard != null || visible && selectedTeams.prominent || screen) && selection != null && selectedTeams.teamIds.isNotEmpty()
    val scheduleAvailable = available && sportsScheduleVisible(visible, screen, section, selectedId != null, teamsOpen)
    val selected = selectedId?.let { id -> allGames.firstOrNull { it.id == id } }
    val fetchedAt = currentData[selectedCompetition.id]?.fetchedAt
    val selectedLoad = loadStates[selectedCompetition.id] ?: SportsLoadState()
    val homeCompetition = homeSportsCompetition(requiredCompetitions, selectedCompetition)
    val homeIssue = requiredCompetitions.firstNotNullOfOrNull { loadStates[it.id]?.issue }
    val homeLoading = requiredCompetitions.any { loadStates[it.id]?.loading == true }
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var keyboardWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(searchOpen, imeVisible) {
        if (searchOpen && keyboardWasVisible && !imeVisible) { restoreTarget = pickerFocus }
        keyboardWasVisible = searchOpen && imeVisible
    }
    LaunchedEffect(profileId, libraryContext, libraryCount, favorites) { resolvedCards.clear(); directCards.clear() }

    val clockActive = available
    LaunchedEffect(clockActive) {
        if (clockActive) while (true) { now = System.currentTimeMillis(); delay(30_000) }
    }
    // The guide reads only stored EPG. It remains useful when every external source is disabled,
    // blocked or unavailable; a bounded refresh only runs while this content is in the foreground.
    val localGuideVisible = available && !teamsOpen && (!screen || section in listOf(MatchcenterSection.FARJESTAD, MatchcenterSection.MATCHES) || selectedId != null)
    LaunchedEffect(localGuideVisible, profileId, libraryContext, libraryCount, favorites, selectedTeams, externalGames) {
        if (!localGuideVisible || profileId == null) { localLoading = false; return@LaunchedEffect }
        localMatches = emptyList(); localChannels = emptyMap(); localCheckedAt = 0L; localContext = null
        while (true) {
            localLoading = true; localFailed = false
            try {
                val at = System.currentTimeMillis()
                val known = externalGames.filter { game -> sportsSnapshotFresh(currentSnapshotData[game.competition.id], loadStates[game.competition.id], at) }
                val loaded = withContext(Dispatchers.IO) { withTimeout(8_000) {
                    val choices = swedishChannels.choices(profileId)
                    val pool = liveVm.homeMatchCandidates("", favorites, profileId, listOf("TV12"))
                    val eligible = hockeyGuideChannels(pool.channels, choices)
                    val scanTeams = selectedTeams.copy(teamIds = (selectedTeams.teamIds + known.flatMap { listOf(it.homeTeam.id, it.awayTeam.id) }).distinct())
                    val windows = hockeyEpgLookahead(known, at)
                    val collector = HockeyEpgCollector(scanTeams, at, known)
                    var readTruncated = false
                    for (channel in eligible.take(64)) {
                        kotlinx.coroutines.currentCoroutineContext().ensureActive()
                        if (BroadcastResolver.streamingBrand(channel.name)) continue
                        val rows = hockeyEpgWithLookahead(liveVm.homeHockeyProgrammes(channel, at, profileId), windows) { from, to ->
                            liveVm.homeStoredProgrammes(channel, from, to, profileId)
                        }
                        readTruncated = readTruncated || rows.truncated
                        for (programme in rows.rows) collector.add(channel.id, programme)
                    }
                    Triple(collector.result(pool.truncated || eligible.size > 64 || windows.size > 12 || readTruncated), eligible.take(64).associateBy { it.id }, choices)
                } }
                if (currentProfile == profileId && liveVm.homeLibraryContext.value == libraryContext) {
                    localChannels = loaded.second; localMatches = loaded.first; localCheckedAt = System.currentTimeMillis()
                    localContext = libraryContext; guideChoices = loaded.third; now = localCheckedAt
                }
            } catch (timeout: TimeoutCancellationException) {
                kotlinx.coroutines.currentCoroutineContext().ensureActive()
                localFailed = true; SportsDiagnostics.failure(timeout, HockeyStage.CACHE)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { localFailed = true; SportsDiagnostics.failure(error, HockeyStage.CACHE) }
            finally { localLoading = false }
            delay(2 * 60_000L)
        }
    }
    val requestedCompetitions = if (scheduleAvailable && enabled)
        sportsRequestCompetitions(selectedTeams, active, visible, screen || dashboard != null, enabled, if (dashboard != null && !screen) null else selectedCompetition) else emptyList()
    LaunchedEffect(profileId, available, requiredCompetitions, requestedCompetitions, retryRevision) {
        data = data.filterKeys { id -> requiredCompetitions.any { it.id == id } }
        val competitions = requestedCompetitions
        initialScheduleRead = false
        if (!available) { initialScheduleRead = selection != null; return@LaunchedEffect }
        // Hydrate every relevant league before any network wait. A slow first league must not
        // conceal another league's verified cache for up to the request deadline.
        try {
            for (competition in requiredCompetitions.filter { it.scheduleAvailable }) {
                sports.cached(competition)?.let { cached ->
                    data = data + (competition.id to cached)
                    loadStates[competition.id] = SportsLoadState(cached = true)
                }
            }
        } finally { initialScheduleRead = true }
        if (!enabled) requiredCompetitions.filter { it.scheduleAvailable }.forEach {
            repository.notScheduled(it, false, System.currentTimeMillis())
        }
        // One visible refresh; repository TTL/retry gates survive Home/Matchcenter changes.
        // No automatic retry loop or work after the screen leaves the foreground.
        for (competition in competitions) {
            val started = System.currentTimeMillis()
            fetchSports(started, HockeyStage.SCHEDULE, { data[competition.id] != null }, {
                sports.refresh(competition, started)
            }, { value -> data = data + (competition.id to value); repository.published(competition, value.fixtures.size, System.currentTimeMillis()); value.fetchedAt < started },
                { loadStates[competition.id] = it }, onIssue = { repository.failed(competition, it) })
        }
    }

    val freshCompetitions = currentData.filter { (id, value) -> sportsSnapshotFresh(value, loadStates[id], now) }.keys
    var savedHomeFixture by remember(profileId) { mutableStateOf<SportFixture?>(null) }
    val automaticFixture = nextPersonalHockeyFixture(allGames, selectedTeams, unexpiredMatches, now)
    SideEffect { if (homeHero && active && !freezeHomeHero) savedHomeFixture = automaticFixture }
    LaunchedEffect(active) { if (!active) savedHomeFixture = null }
    val gameToMatch = if (teamsOpen || !broadcastContentVisible(visible, screen, section, selected != null, upcoming)) null
        else if (selectedId != null) selected
        else if (homeHero && freezeHomeHero) frozenHomeFixture(savedHomeFixture, allGames) else automaticFixture
    val scheduleFresh = gameToMatch?.competition?.id in freshCompetitions
    LaunchedEffect(available, enabled, broadcastEnabled, gameToMatch, scheduleFresh) {
        broadcast = null
        if (available && enabled && broadcastEnabled && scheduleFresh && gameToMatch != null) {
            val fixture = gameToMatch.broadcastFixture()
            while (true) {
                broadcast = BroadcastResolver.usable(fixture, broadcasts.assignment(fixture), Instant.ofEpochMilli(System.currentTimeMillis()))
                broadcast?.let { value ->
                    knownBroadcasts[fixtureKey(fixture)] = value
                    while (knownBroadcasts.size > 16) knownBroadcasts.remove(knownBroadcasts.minBy { it.value.checkedAt }.key)
                }
                if (broadcasts.blocked) { knownBroadcasts.clear(); resolvedCards.clear(); directCards.clear() }
                delay(ExperimentalBroadcastReader.interval)
            }
        }
    }
    LaunchedEffect(available, enabled, externalGames, freshCompetitions, profileId) {
        publicAssignments = emptyMap()
        if (!available || !enabled || dashboard == null) return@LaunchedEffect
        while (true) {
            val at = System.currentTimeMillis()
            val known = externalGames.filter { sportsSnapshotFresh(currentData[it.competition.id], loadStates[it.competition.id], at) }
            publicAssignments = publicBroadcasts.assignments(known, at, true)
            delay(publicTvTtl)
        }
    }
    fun assignmentFor(game: SportFixture, at: Long): BroadcastAssignment? = if (!enabled) null else
        mergedHockeyAssignment(game.broadcastFixture(), publicAssignments[fixtureKey(game.broadcastFixture())],
            knownBroadcasts[fixtureKey(game.broadcastFixture())].takeIf { broadcastEnabled }, Instant.ofEpochMilli(at))
    val validBroadcast = gameToMatch?.let { assignmentFor(it, now) }

    LaunchedEffect(active, profileId, libraryContext, libraryCount) {
        if (active && profileId != null) hasChannels = liveVm.homeHasChannels(profileId)
    }
    LaunchedEffect(active, screen, picker, selectedId, query, profileId, libraryContext, libraryCount, favorites) {
        if (!active || !screen || !picker || selectedId != null || profileId == null) return@LaunchedEffect
        matching = true; matchFailed = false; channels = emptyList()
        try {
            if (query.isNotBlank()) delay(300)
            hasChannels = liveVm.homeHasChannels(profileId)
            channels = liveVm.homeMatchCandidates(query, favorites, profileId, emptyList()).channels
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { matchFailed = true; SportsDiagnostics.failure(error, HockeyStage.CACHE) }
        finally { matching = false }
    }
    LaunchedEffect(available, profileId, gameToMatch, query, favorites, scheduleFresh, validBroadcast, libraryContext, libraryCount, choiceVersion, localMatches) {
        channels = emptyList(); confirmed = emptyList(); matchedGame = null; matchedAt = 0L; matchFailed = false
        chosenChannel = null; manualChoice = null; matchedBroadcast = null; candidatesComplete = false
        if (!available || gameToMatch == null || profileId == null) { matching = false; return@LaunchedEffect }
        val game = gameToMatch
        matching = true
        try {
            delay(300)
            hasChannels = liveVm.homeHasChannels(profileId)
            val manual = overrides.read(profileId, game.broadcastFixture(), now)
            chosenChannel = manual?.let { value -> liveVm.homeChannel(value.channelId, profileId)?.takeIf {
                value.usable(profileId, game.broadcastFixture(), now, it.id, it.sourceId, it.name)
            } }
            manualChoice = manual.takeIf { chosenChannel != null }
            val choices = swedishChannels.choices(profileId)
            guideChoices = choices
            val rawPool = liveVm.homeMatchCandidates("", favorites, profileId, validBroadcast?.channels.orEmpty().map { it.name })
            val pool = rawPool.copy(channels = hockeyGuideChannels(rawPool.channels, choices))
            val local = localHockeyEvidence(unexpiredMatches, game)
            val rawDiscovered = liveVm.homeBroadcastCandidates(if (local == null) validBroadcast?.channels.orEmpty() else emptyList(), profileId)
            val discovered = rawDiscovered.copy(channels = hockeyGuideChannels(rawDiscovered.channels, choices))
            val suggestions = if (query.isBlank()) pool else liveVm.homeMatchCandidates(query, emptyList(), profileId, emptyList()).let {
                it.copy(channels = hockeyGuideChannels(it.channels, choices))
            }
            val localSupport = local?.channelIds.orEmpty().mapNotNull { liveVm.homeChannel(it, profileId) }
            val found = if (local != null) localSupport else if (validBroadcast != null) discovered.channels else pool.channels
            val matches = if (local != null || validBroadcast != null || scheduleFresh) withContext(Dispatchers.IO) {
                matchHockeyChannels(found, game, selectedTeams,
                    externalGames.filter { it.competition == game.competition && scheduleFresh },
                    validBroadcast, System.currentTimeMillis(), local) { channel ->
                    liveVm.homeStoredProgrammes(channel, game.faceoff - 60 * 60_000, game.faceoff + 3 * 60 * 60_000, profileId)
                }
            } else emptyList()
            channels = suggestions.channels.filter { !BroadcastResolver.eventPlaceholder(it.name) || it in matches }
            confirmed = hockeyGuideChannels(matches.distinctBy { it.id }, choices); matchedGame = game; matchedAt = System.currentTimeMillis(); now = matchedAt
            matchedBroadcast = validBroadcast
            candidatesComplete = if (local != null) !local.truncated else if (validBroadcast != null) !discovered.truncated else !pool.truncated
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) { matchFailed = true; SportsDiagnostics.failure(error, HockeyStage.CACHE) }
        finally { matching = false }
    }
    LaunchedEffect(screen) {
        // Saved match IDs can exist before cached fixtures load. Back is always attached.
        if (screen && restoreTarget == null) {
            withFrameNanos { }; backFocus.requestSafely()
        }
    }
    fun close() {
        screen = false; homeShortcut = false; selectedId = null; picker = false; searchOpen = false; query = ""
        if (dashboard == null) restoreTarget = entryFocus else {
            restoreTarget = null
            scope.launch { repeat(2) { withFrameNanos { } }; currentDashboardEntry?.invoke() }
        }
    }
    fun back() {
        keyboard?.hide()
        if (browsing) {
            if (categoryId != null) { categoryId = null; categoryPage = 0 }
            else if (homeShortcut && selectedId == null) { browsing = false; close(); return } // straight back to the Sport card
            else browsing = false
            pickerSelectedId = null
            restoreTarget = pickerFocus
            return
        }
        if (homeShortcut && !picker && !searchOpen) { close(); return }
        val previous = MatchcenterNavigation(section, selectedId, picker, searchOpen).back()
        if (previous == null) close() else {
            val old = selectedId
            selectedId = previous.gameId; picker = previous.channelPicker; searchOpen = previous.searchOpen; query = ""
            restoreTarget = if (previous.channelPicker) pickerFocus else if (previous.gameId != null) detailFocus else gameFocus[old] ?: tabFocus
        }
    }
    fun choose(game: SportFixture) { homeShortcut = false; selectedId = game.id; picker = false; searchOpen = false; browsing = false; query = ""; restoreTarget = detailFocus }
    fun open() { homeShortcut = false; screen = true; restoreTarget = tabFocus }
    var playbackValidationJob by remember(profileId) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun play(channel: ChannelEntity, list: List<ChannelEntity>, expected: SportFixture? = gameToMatch) {
        // Shell saves this destination during fullscreen; Back returns to the match/picker.
        // An unavailable/external-player handoff also keeps the user's selection intact.
        val profile = profileId ?: return
        if (!active) return
        val game = expected
        playbackValidationJob?.cancel()
        playbackValidationJob = scope.launch {
            val actual = liveVm.homeChannel(channel.id, profile) ?: return@launch
            if (tv.own.owntv.core.customize.CustomizeKeys.channel(actual) != tv.own.owntv.core.customize.CustomizeKeys.channel(channel)) return@launch
            val manualForGame = game?.let { target -> overrides.read(profile, target.broadcastFixture(), System.currentTimeMillis())
                ?.usable(profile, target.broadcastFixture(), System.currentTimeMillis(), actual.id, actual.sourceId, actual.name) } == true
            if (game != null && !manualForGame && hockeyGuideChannels(listOf(actual), swedishChannels.choices(profile)).isEmpty()) return@launch
            if (game != null && !manualForGame) {
                try {
                    val at = System.currentTimeMillis()
                    val known = externalGames.filter { sportsSnapshotFresh(currentData[it.competition.id], loadStates[it.competition.id], at) }
                    val assignment = if (game in known) assignmentFor(game, at) else null
                    val valid = withContext(Dispatchers.IO) {
                        matchHockeyChannels(listOf(actual), game, selectedTeams, known,
                            assignment.takeIf { localHockeyEvidence(unexpiredMatches, game) == null }, at) {
                            liveVm.homeStoredProgrammes(it, game.faceoff - 60 * 60_000L, game.faceoff + 3 * 60 * 60_000L, profile)
                        }.isNotEmpty()
                    }
                    if (!valid) {
                        if (!currentActive || currentProfile != profile) return@launch
                        val key = fixtureKey(game.broadcastFixture())
                        resolvedCards.remove(key); directCards.remove(key)
                        if (matchedGame == game) {
                            confirmed = confirmed.filterNot { it.id == channel.id }; candidatesComplete = false
                        }
                        localMatches = localMatches.map { if (it.fixture == game) it.copy(channelIds = it.channelIds - channel.id,
                            channelStarts = it.channelStarts - channel.id, channelStops = it.channelStops - channel.id) else it }
                            .filter { it.channelIds.isNotEmpty() }
                        return@launch
                    }
                } catch (timeout: TimeoutCancellationException) {
                    kotlinx.coroutines.currentCoroutineContext().ensureActive(); localFailed = true
                    SportsDiagnostics.failure(timeout, HockeyStage.CACHE); return@launch
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (error: Exception) { localFailed = true; SportsDiagnostics.failure(error, HockeyStage.CACHE); return@launch }
            }
            val stillAccessible = liveVm.homeChannel(actual.id, profile) != null
            if (stillAccessible && currentActive && currentProfile == profile &&
                hockeyFixtureStillCurrent(game, currentAllGames)) onPlay(actual, list)
        }
    }
    val localEvidence = localHockeyEvidence(unexpiredMatches, gameToMatch)
    val reliableChannels = confirmed.takeIf { matchedGame == gameToMatch && matchedBroadcast == validBroadcast &&
        (scheduleFresh || localEvidence != null) && matchedAt > 0 && now >= matchedAt && now - matchedAt <= 2 * 60_000L && !matching }.orEmpty().filter { channel ->
        localEvidence == null || (localEvidence.channelStops[channel.id] ?: 0) > now
    }
    val manualChannel = chosenChannel.takeIf { matchedGame == gameToMatch && !matching && now < (manualChoice?.expiresAt ?: 0L) }
    val directChannel = manualChannel ?: preferredHockeyChannel(reliableChannels, guideChoices).takeIf {
        candidatesComplete && (localEvidence != null || validBroadcast?.evidence != BroadcastEvidence.PROBABLE_EXTERNAL)
    }
    /** Fixture-free: selection plays the linear channel and never saves a per-match override. */
    fun browseAllSportChannels() {
        selectedId = null; homeShortcut = true
        screen = true; picker = true; browsing = true; categoryId = null; categoryPage = 0
        searchOpen = false; query = ""; pickerSelectedId = null; restoreTarget = pickerFocus
    }
    fun browseChannels() {
        if (gameToMatch != null) selectedId = gameToMatch.id else selectedId = null
        screen = true; picker = true; browsing = false; searchOpen = false; query = ""; pickerSelectedId = null; restoreTarget = pickerFocus
    }
    LaunchedEffect(matchedGame, matching, directChannel, reliableChannels, validBroadcast, manualChoice) {
        val game = matchedGame ?: return@LaunchedEffect
        if (!matching && game == gameToMatch) {
            val key = fixtureKey(game.broadcastFixture())
            val expiry = if (directChannel == manualChannel && manualChannel != null) manualChoice?.expiresAt ?: 0L
                else validBroadcast?.expiresAt?.toEpochMilli() ?: Long.MAX_VALUE
            resolvedCards[key] = minOf(System.currentTimeMillis() + 2 * 60_000L, expiry) to reliableChannels
            if (directChannel == null) directCards.remove(key) else directCards[key] = directChannel
            while (resolvedCards.size > 16) {
                val old = resolvedCards.minBy { it.value.first }.key
                resolvedCards.remove(old); directCards.remove(old)
            }
        }
    }
    val categoryReady = categoryId?.let { categoryLoadedKey == (it to categoryPage) } ?: (categories != null)
    val pickerRows = (if (browsing && categoryId != null) categoryRows?.channels.orEmpty().takeIf { categoryReady }.orEmpty()
        else listOfNotNull(manualChannel) + reliableChannels + channels.takeIf { reliableChannels.isEmpty() || searchOpen }.orEmpty())
        .distinctBy { it.id }.let { rows -> if (browsing) sortHockeyChannels(rows) else rows }.take(48)
    // Keep category discovery out of page changes; the page reader still rechecks authorization.
    LaunchedEffect(active, screen, picker, browsing, profileId, libraryContext, libraryCount) {
        categories = null; categoriesFailed = false
        if (active && screen && picker && browsing && profileId != null) {
            try { categories = liveVm.homeSportsCategories(profileId) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                categories = emptyList(); categoriesFailed = true; SportsDiagnostics.failure(error, HockeyStage.CACHE)
            }
        }
    }
    LaunchedEffect(active, screen, picker, browsing, categoryId, categoryPage, profileId, libraryContext, libraryCount) {
        categoryRows = null; categoryLoadedKey = null; categoryPageFailed = false
        val category = categoryId
        if (active && screen && picker && browsing && category != null && profileId != null) {
            try { categoryRows = liveVm.homeCategoryChannels(category, categoryPage, profileId) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                categoryRows = LiveViewModel.HomeChannelCandidates(emptyList(), false)
                categoryPageFailed = true
                SportsDiagnostics.failure(error, HockeyStage.CACHE)
            }
            categoryLoadedKey = category to categoryPage
        }
    }
    val focusedPickerId = pickerSelectedId?.takeIf { id -> pickerRows.any { it.id == id } } ?: pickerRows.firstOrNull()?.id
    val pickerFailed = matchFailed || browsing && (if (categoryId == null) categoriesFailed else categoryPageFailed)
    LaunchedEffect(restoreTarget, active, screen, selectedId, picker, hasChannels, browsing, categoryReady, matching, searchOpen) {
        val target = restoreTarget ?: return@LaunchedEffect
        if (picker && screen && target in listOf(pickerFocus, searchFocus)) {
            if (!active || hasChannels == null || browsing && !categoryReady || !browsing && matching && target == pickerFocus)
                return@LaunchedEffect // Keep the pending request until the intended rows exist.
            val row = if (target == searchFocus || browsing && categoryId == null) 0 else {
                val headers = (if (searchOpen) 1 else 0) + (if (matching) 1 else 0) +
                    (if (pickerFailed) 1 else 0) + (if (reliableChannels.isNotEmpty() && !browsing) 1 else 0)
                headers + pickerRows.indexOfFirst { it.id == focusedPickerId }.coerceAtLeast(0)
            }
            focusPickerItem(pickerList, row, target, backFocus)
        } else {
            withFrameNanos { }; withFrameNanos { }
            if (!target.requestSafely()) backFocus.requestSafely()
        }
        restoreTarget = null
    }
    fun pick(channel: ChannelEntity) {
        pickerSelectedId = channel.id
        // No fixture selected: a plain channel pick plays linear TV. Defaulting to gameToMatch here
        // silently validated (and could refuse) an unrelated channel against the next hockey match.
        val game = selected ?: run { play(channel, pickerRows, null); return }
        val profile = profileId ?: return
        overrides.save(FixtureChannelChoice(profile, fixtureKey(game.broadcastFixture()), channel.id,
            channel.sourceId, channel.name, game.faceoff + 4 * 60 * 60_000L), System.currentTimeMillis())
        choiceVersion++; play(channel, pickerRows)
    }

    val matchday = homeMatchdayEligible(gameToMatch, selectedTeams, now, scheduleFresh || localEvidence != null)
    SideEffect { onHomeMatchday(matchday) }
    Box(Modifier.fillMaxSize()) {
        homeContent({
            if (dashboard != null) {
                val freshGames = allGames.filter { it.competition.id in freshCompetitions || localHockeyEvidence(unexpiredMatches, it) != null }
                val cards = freshGames.associate { game ->
                    val key = fixtureKey(game.broadcastFixture())
                    val cached = resolvedCards[key]?.takeIf { it.first > now }
                    val assignment = assignmentFor(game, now)
                    game.id to hockeyCardBroadcast(game, localHockeyEvidence(unexpiredMatches, game), localChannels,
                        assignment, cached?.second.orEmpty(), cached != null, guideChoices, now)
                }
                val labels = cards.mapNotNull { (id, card) -> card.label?.let { id to stringResource(if (card.probable) R.string.mintv_probable_channel else R.string.mintv_confirmed_channel, it) } }.toMap()
                val playable = cards.mapNotNull { (id, card) -> card.playable?.let { id to it } }.toMap()
                val onAir = onAirHockeyFixtures(unexpiredMatches, now)
                val todayRows = freshGames.filter { it.on(today) }.sortedWith(compareBy<SportFixture> { !it.follows(selectedTeams) }.thenBy { it !in onAir }.thenBy { it.faceoff })
                val hero = nextPersonalHockeyFixture(freshGames, selectedTeams, unexpiredMatches, now)
                val verified = cards[hero?.id]?.playable
                dashboard(NativeSportSnapshot(profileId, now, selectedTeams, hero, todayRows,
                    freshGames.filter { !it.on(today) && it.faceoff >= now && it.status == MatchStatus.SCHEDULED }.sortedBy { it.faceoff },
                    dashboardChannels, labels, verified, homeLoading, enabled, homeIssue, playable,
                    publicAssignments.values.any { BroadcastResolver.usable(it.fixture, it, Instant.ofEpochMilli(now)) != null },
                    channelsLoading = !dashboardChannelsLoaded, broadcastAvailability = cards.mapValues { it.value.availability },
                    channelGuide = sportGuide.rows, guideAt = sportGuide.at, teamBroadcasts = teamBroadcasts, guideTeamNames = guideTeamNames),
                    NativeSportActions(details = { game -> screen = true; choose(game) },
                        channel = { channel -> play(channel, dashboardChannels, null) }, browse = ::browseChannels,
                        watch = { verified?.let { play(it, listOf(it), hero) } }, settings = onSettings,
                        teams = { if (profileId != null) teamsOpen = true else onSettings() },
                        fixtureWatch = { game, channel -> play(channel, listOf(channel), game) },
                        chooseChannel = { game -> screen = true; choose(game); picker = true; pickerSelectedId = null; restoreTarget = pickerFocus },
                        allChannels = ::browseAllSportChannels), entryFocus, { dashboardEntry = it })
            } else {
            val shown = manualChannel ?: reliableChannels.firstOrNull()
            val verifiedDirect = verifiedSportHeroChannel(directChannel, manualChannel, reliableChannels, candidatesComplete)
            val openCard = {
                if (verifiedDirect != null) play(verifiedDirect, reliableChannels.ifEmpty { listOf(verifiedDirect) })
                else if (reliableChannels.isNotEmpty()) browseChannels()
                else if (selectedTeams.teamIds.isEmpty()) onSettings() else open()
            }
            if (compact) HockeyQuickCard(gameToMatch?.takeIf { scheduleFresh || localEvidence != null }, now, shown?.name ?: validBroadcast?.channels?.filter { it.linear }?.joinToString { it.name }?.takeIf { it.isNotBlank() },
                verifiedDirect != null || reliableChannels.isNotEmpty(),
                selectedTeams.teamIds.mapNotNull { SportsCatalog.team(it)?.name }.joinToString(stringResource(R.string.mintv_team_separator)),
                openCard, homeCardModifier.focusRequester(entryFocus),
                currentData.values.minOfOrNull { it.fetchedAt },
                manual = manualChannel != null, epgTime = localEvidence?.timeFromEpg == true,
                onDetails = { if (selectedTeams.teamIds.isEmpty()) onSettings() else {
                    screen = true
                    gameToMatch?.let { choose(it); homeShortcut = true } ?: open()
                } }, hero = homeHero,
                onChooseChannel = gameToMatch?.let { game -> { screen = true; choose(game); homeShortcut = true; picker = true; pickerSelectedId = null; restoreTarget = pickerFocus } },
                probable = manualChannel == null && localEvidence == null && validBroadcast?.evidence == BroadcastEvidence.PROBABLE_EXTERNAL)
            else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.mpx), verticalAlignment = Alignment.CenterVertically) {
            HomeSportsCard(selectedTeams.teamIds.isNotEmpty(), {
                if (directChannel != null) play(directChannel, reliableChannels.ifEmpty { listOf(directChannel) })
                else if (reliableChannels.isNotEmpty()) browseChannels()
                else if (selectedTeams.teamIds.isEmpty()) onSettings() else open()
            }, Modifier.weight(1f).then(homeCardModifier).focusRequester(entryFocus), watch = directChannel != null || reliableChannels.isNotEmpty()) {
                if (selectedTeams.prominent) {
                    val shown = manualChannel ?: reliableChannels.firstOrNull()
                    HockeyHomeSummary(gameToMatch, now, shown?.name, when {
                        manualChannel != null -> HockeyChannelEvidence.MANUAL
                        shown == null -> HockeyChannelEvidence.UNKNOWN
                        localEvidence != null -> HockeyChannelEvidence.SPECIFIC_EPG
                        validBroadcast != null -> HockeyChannelEvidence.BROADCAST_SCHEDULE
                        else -> HockeyChannelEvidence.SPECIFIC_EPG
                    }, localEvidence?.timeFromEpg == true, localLoading && localMatches.isEmpty(), localFailed,
                        currentData.values.minOfOrNull { it.fetchedAt })
                }
            }
            HomeButton(stringResource(R.string.mintv_hockey_other_channels), ::browseChannels, Modifier.width(250.mpx))
            }
            }
            }
        }, screen)
        if (teamsOpen && profileId != null) SportsTeamPicker(profileId) {
            teamsOpen = false
            if (dashboard == null) restoreTarget = entryFocus else {
                val owner = profileId
                scope.launch {
                    repeat(2) { withFrameNanos { } }
                    if (currentActive && currentProfile == owner) currentDashboardEntry?.invoke()
                }
            }
        }
        if (screen) {
            BackHandler(onBack = ::back)
            Column(Modifier.fillMaxSize().then(if (picker) Modifier.testTag("sport-manual-picker") else if (selectedId != null) Modifier.testTag("sport-match-details") else Modifier)
                .background(Brush.verticalGradient(listOf(Color(0xFF14202C), MinTvNavy)))
                .padding(start = contentStart, end = 48.mpx, top = reservedTop, bottom = 32.mpx)
                .focusGroup(), verticalArrangement = Arrangement.spacedBy(18.mpx)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column {
                        TvText(stringResource(if (section == MatchcenterSection.SETTINGS) R.string.mintv_companion_settings else R.string.mintv_my_hockey), size = 36, bold = true, lines = 1)
                        TvText(selectedTeams.teamIds.mapNotNull { SportsCatalog.team(it)?.name }.joinToString(stringResource(R.string.mintv_team_separator))
                            .ifBlank { stringResource(R.string.mintv_my_teams) }, color = MinTvMuted, size = 20, lines = 1)
                    }
                    val timestamp = fetchedAt
                    val showingCache = selectedLoad.cached || selectedLoad.issue != null
                    TvText(if (timestamp != null) stringResource(if (showingCache) R.string.mintv_cached_updated else R.string.mintv_updated, updateLabel(timestamp, now))
                        else sportsStatusText(selectedCompetition, enabled, selectedLoad),
                        modifier = Modifier.widthIn(max = 440.mpx), size = 18, color = MinTvMuted, lines = 2)
                    HomeButton(stringResource(R.string.mintv_back), ::back, Modifier.focusRequester(backFocus))
                }
                if (selectedId == null && !picker) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.mpx)) {
                        requiredCompetitions.forEach { competition ->
                            HomeButton(if (competition == SportsCatalog.football) stringResource(R.string.mintv_swedish_football) else competition.name,
                                { competitionId = competition.id; page = 0 })
                        }
                    }
                    MatchcenterTabs(section, tabFocus) { section = it; page = 0 }
                    if (section == MatchcenterSection.FARJESTAD || section == MatchcenterSection.MATCHES) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.mpx), verticalAlignment = Alignment.CenterVertically) {
                            HomeButton(stringResource(R.string.mintv_hockey_other_channels), ::browseChannels)
                            gameToMatch?.let { game ->
                                TvText(pairLabel(game), Modifier.weight(1f), size = 23, bold = true)
                                if (directChannel != null) HomeButton(stringResource(R.string.mintv_watch_match), {
                                    play(directChannel, reliableChannels.ifEmpty { listOf(directChannel) })
                                })
                            }
                        }
                    }
                    if (section == MatchcenterSection.FARJESTAD) {
                        val membership = SportsCatalog.inCompetition(selectedCompetition).map { it.id }.toSet()
                        val followed = selectedTeams.teamIds.filter { it in membership }.mapNotNull { SportsCatalog.team(it) }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.mpx)) {
                            items(followed, key = { it.id }) { team ->
                                Box(Modifier.width(340.mpx)) {
                                    FocusPanel(highlighted = true) {
                                        SportsTeamLabel(team.name)

                                    }
                                }
                            }
                        }
                    }
                    when (section) {
                        MatchcenterSection.SETTINGS -> {
                            LaunchedEffect(Unit) { section = MatchcenterSection.FARJESTAD; onSettings() }
                        }
                        else -> {
                            val future = allGames.filter { it.competition == selectedCompetition }.filter { it.faceoff >= now }.filter { section != MatchcenterSection.FARJESTAD || it.follows(selectedTeams) }
                            val todayList = todaysGames.filter { it.competition == selectedCompetition }.filter { section != MatchcenterSection.FARJESTAD || it.follows(selectedTeams) }
                            val useFuture = upcoming || todayList.isEmpty()
                            val lastPage = (future.size - 1).coerceAtLeast(0) / 14
                            val currentPage = page.coerceIn(0, lastPage)
                            val games = if (section == MatchcenterSection.FARJESTAD) personalHockeyFeed(
                                allGames.filter { it.competition == selectedCompetition }, selectedTeams, unexpiredMatches, now)
                                else if (useFuture) future.drop(currentPage * 14).take(14) else todayList
                            if (games.isEmpty()) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.mpx)) {
                                TvText(stringResource(if (localLoading) R.string.mintv_hockey_epg_loading else R.string.mintv_hockey_channel_unknown), size = 26, lines = 3)
                                if (localFailed) TvText(stringResource(R.string.mintv_hockey_epg_failed), color = MinTvMuted, lines = 2)
                                HomeButton(stringResource(R.string.mintv_hockey_channels), ::browseChannels)
                                if (enabled && selectedLoad.issue != null) TvText(stringResource(R.string.mintv_sports_fetch_failed), color = MinTvMuted, lines = 2)
                            } else LazyColumn(state = matchList, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.mpx)) {
                                if (selectedLoad.loading || selectedLoad.issue != null) item {
                                    SportsStatusPanel(selectedCompetition, enabled, selectedLoad, now, fetchedAt, { retryRevision++ }, Modifier.fillMaxWidth())
                                }
                                item { Row(horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
                                    if (todayList.isNotEmpty()) HomeButton(stringResource(if (useFuture) R.string.mintv_shl_today else R.string.mintv_shl_upcoming), { upcoming = !useFuture; page = 0 })
                                    else TvText(stringResource(R.string.mintv_shl_upcoming), size = 22, color = MinTvMuted)
                                    if (useFuture && currentPage > 0) HomeButton(stringResource(R.string.mintv_shl_previous_page), { page = currentPage - 1 })
                                    if (useFuture && currentPage < lastPage) HomeButton(stringResource(R.string.mintv_shl_next_page), { page = currentPage + 1 })
                                } }
                                items(games, key = { it.id }) { game ->
                                    val focus = remember(profileId, game.id) { gameFocus.getOrPut(game.id) { FocusRequester() } }
                                    val key = fixtureKey(game.broadcastFixture())
                                    val assignment = assignmentFor(game, now)
                                    val cached = resolvedCards[key]?.takeIf { now < it.first && game.competition.id in freshCompetitions }
                                    val epg = localHockeyEvidence(unexpiredMatches, game)
                                    val epgChannels = epg?.channelIds.orEmpty().filter { (epg?.channelStops?.get(it) ?: 0) > now }.mapNotNull { localChannels[it] }
                                    val direct = if (game == gameToMatch) directChannel else directCards[key].takeIf { cached != null } ?: preferredHockeyChannel(epgChannels, guideChoices).takeIf { epg?.truncated == false }
                                    MatchScorecard(game, now, selectedTeams.hideScores, game.follows(selectedTeams), direct?.name ?: epgChannels.firstOrNull()?.name ?: assignment?.channels?.filter { it.linear }?.joinToString { it.name }, { choose(game) },
                                        direct?.let { channel -> { play(channel, epgChannels.ifEmpty { cached?.second.orEmpty().ifEmpty { listOf(channel) } }, game) } }, Modifier.fillMaxWidth().focusRequester(focus))
                                }
                            }
                        }
                    }
                } else if (picker) {
                    TvText(if (selected != null) pairLabel(selected) else stringResource(R.string.mintv_hockey_channels), size = 30, bold = true)
                    LazyColumn(state = pickerList, verticalArrangement = Arrangement.spacedBy(14.mpx)) {
                        if (hasChannels == false) {
                            item { TvText(stringResource(R.string.mintv_no_channels), size = 27, lines = 3) }
                            item { HomeButton(stringResource(R.string.mintv_add_source), onSources, Modifier.focusRequester(pickerFocus)) }
                        } else if (hasChannels == true) {
                        if (searchOpen) item { CompanionInput(query, Modifier.focusRequester(searchFocus)) { query = it.take(80); pickerSelectedId = null } }
                        if (matching || browsing && !categoryReady) item { TvText(stringResource(R.string.mintv_companion_loading)) }
                        if (pickerFailed) item { TvText(stringResource(R.string.mintv_companion_unavailable)) }
                        if (browsing && categoryId == null) {
                            items(categories.orEmpty(), key = { it.id }) { category -> HomeButton(category.name, {
                                categoryId = category.id; categoryPage = 0; pickerSelectedId = null; restoreTarget = pickerFocus
                            }, Modifier.fillMaxWidth().then(if (category == categories?.firstOrNull()) Modifier.focusRequester(pickerFocus) else Modifier)) }
                            if (categories?.isEmpty() == true) item { TvText(stringResource(R.string.mintv_no_channel_matches)) }
                        } else {
                        if (reliableChannels.isNotEmpty() && !browsing) item { TvText(stringResource(R.string.mintv_confirmed_channels), color = MinTvTeal, bold = true) }
                        items(pickerRows, key = { it.id }) { channel ->
                            ChannelCard(channel.name, channel.displayLogoUrl,
                                stringResource(if (channel in reliableChannels) R.string.mintv_confirmed_source else R.string.mintv_unconfirmed_source,
                                    NumberFormat.getIntegerInstance().format(channel.sourceId)), { pick(channel) },
                                Modifier.fillMaxWidth().then(if (channel.id == focusedPickerId) Modifier.focusRequester(pickerFocus) else Modifier),
                                selected = channel == manualChannel)
                        }
                        if (pickerRows.isEmpty() && !matching) item { TvText(stringResource(R.string.mintv_no_channel_matches), color = MinTvMuted) }
                        if (browsing) item { Row(horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
                            if (categoryPage > 0) HomeButton(stringResource(R.string.mintv_shl_previous_page), { categoryPage--; pickerSelectedId = null; restoreTarget = pickerFocus })
                            if (categoryRows?.truncated == true) HomeButton(stringResource(R.string.mintv_shl_next_page), { categoryPage++; pickerSelectedId = null; restoreTarget = pickerFocus })
                            HomeButton(stringResource(R.string.mintv_browse_categories), { categoryId = null; categoryPage = 0; pickerSelectedId = null; restoreTarget = pickerFocus },
                                if (pickerRows.isEmpty()) Modifier.focusRequester(pickerFocus) else Modifier)
                        } }
                        }
                        if (!browsing) item { HomeButton(stringResource(R.string.mintv_browse_channels), {
                            browsing = true; categoryId = null; categoryPage = 0; searchOpen = false; query = ""; pickerSelectedId = null; restoreTarget = pickerFocus
                        }, if (pickerRows.isEmpty()) Modifier.focusRequester(pickerFocus) else Modifier) }
                        item { HomeButton(stringResource(if (searchOpen) R.string.mintv_close_search else R.string.mintv_channel_search), {
                            if (searchOpen) back() else { browsing = false; searchOpen = true; pickerSelectedId = null; restoreTarget = searchFocus }
                        }, if (browsing && categoryId == null && categories.orEmpty().isEmpty()) Modifier.focusRequester(pickerFocus) else Modifier) }
                        item { TvText(stringResource(R.string.mintv_shl_manual), size = 20, color = MinTvMuted) }
                        } else item { TvText(stringResource(R.string.mintv_companion_loading)) }
                    }
                } else if (selected == null) TvText(stringResource(R.string.mintv_companion_unavailable))
                else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(22.mpx)) {
                        item { TvText(pairLabel(selected), size = 38, bold = true); TvText(fixtureWhen(selected, now), size = 26, color = MinTvMuted) }
                        selected.result?.takeUnless { selectedTeams.hideScores }?.let { result -> item { TvText(stringResource(R.string.mintv_result_snapshot, result), size = 27, color = MinTvMuted) } }
                        validBroadcast?.takeIf { localEvidence == null }?.let { assignment -> item { TvText(stringResource(if (assignment.evidence == BroadcastEvidence.PROBABLE_EXTERNAL) R.string.mintv_probable_channel else R.string.mintv_confirmed_channel, assignment.channels.filter { it.linear }.joinToString { it.name }), size = 30, color = MinTvTeal, bold = true)
                            TvText(stringResource(R.string.mintv_broadcast_evidence_source, assignment.source), size = 18, color = MinTvMuted)
                            TvText(stringResource(R.string.mintv_updated, updateLabel(assignment.checkedAt.toEpochMilli(), now)), size = 18, color = MinTvMuted) } }
                        if (manualChannel != null) item { TvText(stringResource(R.string.mintv_v0111_manual_channel, manualChannel.name), size = 25) }
                        if (localEvidence != null) item {
                            TvText(stringResource(R.string.mintv_hockey_epg_evidence), color = MinTvTeal, size = 21)
                            if (localCheckedAt > 0) TvText(stringResource(R.string.mintv_broadcast_epg_checked, updateLabel(localCheckedAt, now)), size = 18, color = MinTvMuted)
                            if (localEvidence.timeFromEpg) TvText(stringResource(R.string.mintv_hockey_epg_time), color = MinTvMuted, size = 18)
                        }
                        item {
                            HomeButton(stringResource(if (hasChannels == false) R.string.mintv_add_source else if (directChannel != null) R.string.mintv_watch_match else R.string.mintv_shl_choose), {
                                if (hasChannels == false) onSources()
                                else if (directChannel != null) play(directChannel, reliableChannels.ifEmpty { listOf(directChannel) })
                                else { picker = true; searchOpen = false; restoreTarget = pickerFocus }
                            }, Modifier.focusRequester(detailFocus))
                        }
                        if (hasChannels == false) item { TvText(stringResource(R.string.mintv_no_channels), color = MinTvMuted, lines = 3) }
                        if (validBroadcast != null && reliableChannels.isEmpty() && !matching) item { TvText(stringResource(R.string.mintv_channel_missing), color = MinTvMuted) }
                        if (validBroadcast == null && manualChannel == null && !matching && reliableChannels.isEmpty() && hasChannels == true) item {
                            TvText(stringResource(R.string.mintv_v0111_no_epg_match), color = MinTvMuted, lines = 3)
                            TvText(stringResource(if (!broadcastEnabled) R.string.mintv_v0111_broadcast_disabled else R.string.mintv_broadcast_unavailable), color = MinTvMuted, lines = 3)
                        }
                        if (directChannel != null) item { HomeButton(stringResource(R.string.mintv_change_channel), { picker = true; searchOpen = false; restoreTarget = pickerFocus }) }
                        if (manualChannel != null) item { HomeButton(stringResource(R.string.mintv_forget_channel), {
                            profileId?.let { overrides.clear(it, selected.broadcastFixture()) }; choiceVersion++
                        }) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MatchScorecard(game: SportFixture, now: Long, hideScores: Boolean, favorite: Boolean, broadcaster: String?, onClick: () -> Unit, onWatch: (() -> Unit)?, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(16.mpx), verticalAlignment = Alignment.CenterVertically) {
    TvCard(onClick, Modifier.weight(1f), selected = favorite) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TvText(game.competition.name, size = 18, color = MinTvMuted, lines = 1)
            TvText(fixtureWhen(game, now), size = 20, color = MinTvMuted, lines = 1)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.mpx), verticalAlignment = Alignment.CenterVertically) {
            SportsTeamLabel(game.home, Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TvText(game.result?.takeUnless { hideScores } ?: stockholmTime(game.faceoff), size = 32, bold = true, lines = 1)
                if (game.result != null && !hideScores) TvText(stringResource(R.string.mintv_saved_result), size = 16, color = MinTvMuted, lines = 1)
            }
            SportsTeamLabel(game.away, Modifier.weight(1f))
        }
        TvText(broadcaster?.takeIf(String::isNotBlank) ?: stringResource(R.string.mintv_shl_choose), size = 19, color = MinTvTeal, lines = 1)
    }
    onWatch?.let { HomeButton(stringResource(R.string.mintv_watch_match), it, primary = true) }
    }
}

/** Text monograms from verified club names, never unverified official logos or image downloads. */
@Composable
private fun SportsTeamLabel(name: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.mpx), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.mpx).background(Color(0xFF0D1722), CircleShape), contentAlignment = Alignment.Center) {
            TvText(shortTeam(name).take(2).uppercase(java.util.Locale.ROOT), size = 19, color = MinTvTeal, bold = true, lines = 1)
        }
        TvText(shortTeam(name), Modifier.weight(1f), size = 27, bold = true, lines = 2)
    }
}

@Composable
internal fun CompanionInput(value: String, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    BasicTextField(value, onChange, singleLine = true, textStyle = tv.own.owntv.ui.theme.stageText(24, 500).copy(color = Color.White),
        modifier = modifier.fillMaxWidth().background(Color(0xFF1B2B36)).then(Modifier
            .onFocusChanged { focused = it.isFocused }.border(2.mpx, if (focused) MinTvTeal else MinTvMuted)).padding(20.mpx))
}

@Composable
internal fun pairLabel(game: SportFixture): String = stringResource(R.string.mintv_shl_pair, shortTeam(game.home), shortTeam(game.away))

@Composable
internal fun fixtureWhen(game: SportFixture, now: Long): String {
    val day = stockholmDay(game.faceoff)
    val date = when (day) {
        stockholmDay(now) -> stringResource(R.string.mintv_today)
        stockholmDay(now).plusDays(1) -> stringResource(R.string.mintv_tomorrow)
        else -> stockholmDate(game.faceoff)
    }
    return stringResource(R.string.mintv_fixture_time, date, stockholmTime(game.faceoff))
}

private data class SportsCardResolution(val channels: List<ChannelEntity>, val direct: ChannelEntity?, val expiresAt: Long)

/** Uses only the current profile's local channels/EPG and an already checked metadata assignment. */
private suspend fun resolveSportsCard(game: SportFixture, allGames: List<SportFixture>, now: Long,
    fresh: Boolean, assignment: BroadcastAssignment?, profileId: Long, liveVm: LiveViewModel,
    overrides: ShlChannelOverrides, favorites: List<ChannelEntity>): SportsCardResolution {
    val fixture = game.broadcastFixture()
    val manual = overrides.read(profileId, fixture, now)
    val chosen = manual?.let { choice -> liveVm.homeChannel(choice.channelId, profileId)?.takeIf {
        choice.usable(profileId, fixture, now, it.id, it.sourceId, it.name)
    } }
    val pool = if (assignment != null) liveVm.homeBroadcastCandidates(assignment.channels, profileId)
        else liveVm.homeMatchCandidates("", favorites, profileId, emptyList())
    val confirmed = if (assignment != null) pool.channels else if (!fresh) emptyList() else withContext(Dispatchers.IO) {
        pool.channels.filter { channel -> liveVm.homeStoredProgrammes(channel, game.faceoff - 60 * 60_000,
            game.faceoff + 3 * 60 * 60_000, profileId).any { epg ->
            ShlEpgMatcher.confirmed(game.hockeyGame(), epg.title, epg.description, epg.startMs, epg.stopMs,
                allGames.filter { it.competition == game.competition && kotlin.math.abs(it.faceoff - game.faceoff) < 3 * 60 * 60_000 }.map { it.hockeyGame() })
        } }
    }
    val direct = chosen ?: confirmed.singleOrNull().takeIf { !pool.truncated }
    val expiry = if (chosen != null) manual.expiresAt else assignment?.expiresAt?.toEpochMilli() ?: Long.MAX_VALUE
    return SportsCardResolution(confirmed, direct, minOf(now + 2 * 60_000L, expiry))
}
