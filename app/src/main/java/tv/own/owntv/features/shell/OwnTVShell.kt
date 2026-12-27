package tv.own.owntv.features.shell

import tv.own.owntv.core.coroutines.loggingReadFailures
import androidx.tv.material3.Text
import tv.own.owntv.ui.theme.OwnTVTheme
import androidx.compose.runtime.saveable.rememberSaveable

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import tv.own.owntv.core.epg.displayLogoUrl
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.launcher.LauncherIntegrationRepository
import tv.own.owntv.core.launcher.LauncherLaunch
import tv.own.owntv.features.update.UpdateDialog
import tv.own.owntv.features.categorylock.rememberDueReminder
import tv.own.owntv.features.downloads.DownloadsScreen
import tv.own.owntv.features.epg.EpgScreen
import tv.own.owntv.features.home.MinTvContentHome
import tv.own.owntv.features.home.HomeViewModel
import tv.own.owntv.features.live.LiveScreen
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MoviesScreen
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.search.SearchScreen
import tv.own.owntv.features.search.SearchViewModel
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.features.series.SeriesScreen
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.core.settings.RemoteShortcutBindings
import tv.own.owntv.player.MiniPlayer
import tv.own.owntv.player.MpvVideoSurface
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.player.PlayerHud
import tv.own.owntv.features.shell.components.AvatarPickerDialog
import tv.own.owntv.features.shell.components.ExitDialog
import tv.own.owntv.features.shell.components.IncompleteRestoreDialog
import tv.own.owntv.features.shell.components.SettingsScreen
import tv.own.owntv.features.shell.components.SolidAmbientBackdrop
import androidx.compose.ui.res.stringResource
import tv.own.owntv.player.alignment
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.stage.stageBackground
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.LocalRemoteShortcuts
import tv.own.owntv.ui.components.RemoteShortcutEnvironment
import tv.own.owntv.ui.theme.LocalGlass
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.core.live.LiveKey
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Internal focus levels: primary header, contextual tabs, and content (legacy names retained). */
private enum class ShellLayer { SIDEBAR, RAIL, CONTENT }

/** Player presentation: hidden, fullscreen, docked mini-player, or audio-only now-playing bar. */
internal enum class PlayerMode { NONE, FULLSCREEN, MINI, AUDIO }

/**
 * Native TV top navigation around the existing content owners and the single shared player layer.
 * Category sheets, settings stacks and player input retain their existing owners.
 */
@Composable
fun OwnTVShell(
    selectedSection: MainSection,
    visibleSections: Set<MainSection>,
    onSelectLegacySection: (MainSection) -> Unit,
    themeMode: ThemeMode,
    uiZoomPercent: Int,
    onSetZoom: (Int) -> Unit,
    fontCustomization: tv.own.owntv.core.theme.FontCustomization,
    onSetFontCustomization: (tv.own.owntv.core.theme.FontCustomization) -> Unit,
    avatarId: Int,
    onSetAvatar: (Int) -> Unit,
    modifier: Modifier = Modifier,
    // The active profile's own picture, and the two things that can be done to it. Blank = none.
    avatarPath: String = "",
    onSetCustomAvatar: (java.io.File) -> Unit = {},
    onClearCustomAvatar: () -> Unit = {},
    profileName: String,
    sourceSummary: String?,
    playlists: List<tv.own.owntv.core.database.entity.SourceEntity> = emptyList(),
    activePlaylistId: Long = -1L,
    onSelectPlaylist: (Long) -> Unit = {},
    weatherInfo: tv.own.owntv.core.weather.WeatherInfo? = null,
    weatherFahrenheit: Boolean = false,
    activeProfileId: Long?,
    pendingDeepLink: LauncherDeepLink?,
    onDeepLinkConsumed: () -> Unit,
    normalAppEntry: Int = 0,
    onPlaybackResumeAllowed: (Boolean) -> Unit = {},
    isOffline: Boolean = false,
    onExitApp: () -> Unit,
    onSwitchProfile: () -> Unit,
    // Called once the profile's start-up choice has been applied; the splash waits for it.
    onStartupSettled: () -> Unit = {},
) {
    var presentation by rememberSaveable(activeProfileId) { mutableStateOf<TopDestination?>(null) }
    var lastTv by rememberSaveable(activeProfileId) { mutableStateOf(MainSection.LIVE_TV) }
    var searchParent by rememberSaveable(activeProfileId) { mutableStateOf(TopDestination.TV) }
    val primary = presentation ?: if (selectedSection == MainSection.SEARCH) searchParent else topDestination(selectedSection)
    val onSelectSection: (MainSection) -> Unit = { section ->
        if (section == MainSection.SEARCH && selectedSection != MainSection.SEARCH) searchParent = primary
        if (section == MainSection.LIVE_TV || section == MainSection.EPG) lastTv = section
        presentation = null
        onSelectLegacySection(section)
    }
    val colors = OwnTVTheme.colors
    val noSourceLabel = stringResource(R.string.shell_no_source)
    val homeChannelUnavailable = stringResource(R.string.mintv_channel_unavailable)
    val subtitleLoadFailed = stringResource(R.string.content_subtitle_load_failed)

    val scope = tv.own.owntv.core.coroutines.rememberScreenScope("OwnTVShell")
    val sidebarFocus = remember(activeProfileId) { FocusRequester() }
    // When focus was last sent to the rail on purpose: ◀ / ▶ from the content, or the app itself
    // ([focusRail]). A rail visit that follows neither does not open the floating rail (#7.1).
    var railKeyAt by remember { mutableLongStateOf(0L) }
    val focusRail = {
        railKeyAt = android.os.SystemClock.uptimeMillis()
        runCatching { sidebarFocus.requestFocus() }
        Unit
    }
    val contentFocusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val homeFirstRowFocus = remember(activeProfileId) { FocusRequester() }
    val pageStateHolder = rememberSaveableStateHolder()
    var homeTuneJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var focusedLayer by remember { mutableStateOf(ShellLayer.SIDEBAR) }
    var showExit by remember { mutableStateOf(false) }
    var showAvatarPicker by remember { mutableStateOf(false) }
    var showAvatarChooser by remember { mutableStateOf(false) }
    var showPlaylistPicker by remember { mutableStateOf(false) }
    // Hold OK on the Continue chip: "Remove from Continue watching".
    var continueChipMenu by remember { mutableStateOf<tv.own.owntv.features.home.ContinueTarget?>(null) }
    val openContinueChipMenu: (tv.own.owntv.features.home.ContinueTarget) -> Unit = remember { { continueChipMenu = it } }
    // Held by the Activity-scoped ShellViewModel, so a recreation (a script-family language switch)
    // does not close a film that is playing.
    val shellVm = org.koin.androidx.compose.koinViewModel<ShellViewModel>()
    var playerMode by shellVm.playerMode
    // Deep-link: the Guide's "Add EPG" button switches to Settings and opens EPG Sources → add.
    var openEpgAdd by remember { mutableStateOf(false) }
    var openHomeSources by remember { mutableStateOf(false) }
    // Setup's "Add a TV guide" (P10B-W9) lands on the same page once the shell is up.
    LaunchedEffect(Unit) {
        if (PendingShellRequest.addEpg) {
            PendingShellRequest.addEpg = false
            openEpgAdd = true
            onSelectSection(MainSection.SETTINGS)
        }
    }
    // One-shot: set when leaving the player so the returning browse screen re-focuses the item you played.
    var restoreFocus by remember { mutableStateOf(false) }
    // ▼ into Profil arrived before its category menu existed: enter the menu once it does. Any key cancels.
    val settingsMenuPending = remember { booleanArrayOf(false) }
    var searchReturn by remember { mutableStateOf<MainSection?>(null) }
    var restoreTrendingSearchFocus by remember { mutableStateOf(false) }
    var trendingSearchActive by remember { mutableStateOf(false) }
    val player = koinInject<OwnTVPlayer>()
    val channelVersions = koinInject<tv.own.owntv.core.live.ChannelVersions>()
    val channelReliability = koinInject<tv.own.owntv.features.live.ChannelReliabilityStore>()
    // Docked mini-player size (% of screen width) + position, configurable in Settings and from the
    // mini-player's own controls. Read straight from settings so both entry points stay in sync.
    val settingsRepo = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val nativeMenuMode by settingsRepo.navMenuMode.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.settings.SettingsRepository.NavMenuMode.STATIC)
    val nativeHidden by settingsRepo.navMenuHidden.collectAsStateWithLifecycle(initialValue = emptySet())
    val nativeVisible = visibleSections - if (nativeMenuMode == tv.own.owntv.core.settings.SettingsRepository.NavMenuMode.STATIC)
        MainSection.entries.filter { it.name in nativeHidden }.toSet() else emptySet()
    val remoteShortcutsEnabled by settingsRepo.chNavEnabled.collectAsStateWithLifecycle(initialValue = true)
    val clockColors by settingsRepo.clockColors.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.settings.ClockColors())
    val statusDensity = LocalDensity.current
    var homeStatusHeight by remember(activeProfileId) { mutableStateOf(120.mpx) }
    var homeStatusWidth by remember { mutableStateOf(760.mpx) }
    val remoteShortcutBindings by settingsRepo.remoteShortcutBindings.collectAsStateWithLifecycle(
        initialValue = RemoteShortcutBindings.defaults,
    )
    val miniSizePct by settingsRepo.miniPlayerSizePct.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.player.MiniPlayerSize.DEFAULT)
    val miniPosName by settingsRepo.miniPlayerPosition.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.player.MiniPlayerPosition.DEFAULT.name)
    val ambientGlowEnabled by settingsRepo.ambientGlowEnabled.collectAsStateWithLifecycle(initialValue = false)
    val ambientGlowPulse by settingsRepo.ambientGlowPulse.collectAsStateWithLifecycle(initialValue = true)
    val shellAnimationLevel by settingsRepo.animationLevel.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.theme.AnimationLevel.FULL)
    val miniPos = tv.own.owntv.core.player.MiniPlayerPosition.fromName(miniPosName)
    // Reaching the mini player: the mini window floats above the content panel, so D-pad focus
    // search has no spatial path into it from most screens. These are the three deliberate ways in:
    // the rail's Now Playing item, long-press Back, and the media keys.
    val miniEntryFocus = remember { FocusRequester() }
    val audioEntryFocus = remember { FocusRequester() }
    // The browse UI is one focus group with a restorer, so handing focus back to it after the mini
    // player returns to the exact control the user left rather than to the top of the screen.
    val shellContentFocus = remember(activeProfileId) { FocusRequester() }
    // Where ▶ out of the Stage rail returns to: the content, exactly as it was left.
    val contentAreaFocus = remember(activeProfileId) { FocusRequester() }
    var sportEntry by remember(activeProfileId) { mutableStateOf<(() -> Boolean)?>(null) }
    // MainSection.SPORTS (Settings → My teams, the player's match button) shows the one Sport destination too.
    val sportPlaybackReturn = rememberSportPlaybackReturn(activeProfileId, selectedSection,
        presentation ?: TopDestination.SPORT.takeIf { selectedSection == MainSection.SPORTS })
    var homeEntry by remember(activeProfileId) { mutableStateOf<(() -> Boolean)?>(null) }
    var homeSetupOpen by rememberSaveable(activeProfileId) { mutableStateOf(false) }
    // The guide's entry hook: the TV Guide, or Live TV in Guide view (null while Live TV shows its list).
    var guideEntry by remember(activeProfileId) { mutableStateOf<(() -> Boolean)?>(null) }
    var vodEntry by remember(activeProfileId) { mutableStateOf<(() -> Boolean)?>(null) }
    var downloadsEntry by remember(activeProfileId) { mutableStateOf<(() -> Boolean)?>(null) }
    var moreEntry by remember(activeProfileId) { mutableStateOf<(() -> Boolean)?>(null) }
    // More › Settings opens today's Settings at a group, or with its search open (until P10 redraws it).
    var minTvSettingsStart by remember { mutableStateOf<tv.own.owntv.features.home.MinTvSettingsDestination?>(null) }
    var settingsFromHome by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(selectedSection) {
        if (selectedSection !in listOf(MainSection.SETTINGS, MainSection.HOME)) settingsFromHome = false
    }
    var searchEntry by remember { mutableStateOf<(() -> Boolean)?>(null) }
    // Search opened from the rail leaves focus there, like every section; the remote's Search key,
    // Home's trending search and the way back from a "Go to" go straight into it.
    var searchTakesFocus by remember { mutableStateOf(true) }
    // Home's Live sports row opens a match page through the same request the player's Match button uses.
    val sportsMatchRequests = koinInject<tv.own.owntv.features.sports.SportsPlayback>()
    var settingsStart by remember { mutableStateOf<tv.own.owntv.features.shell.components.SettingsStart?>(null) }
    // The playlist pill's place on screen, where the playlist menu redraws it above its scrim.
    var playlistPillBounds by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    var miniHasFocus by remember { mutableStateOf(false) }
    val subtitleController = koinInject<tv.own.owntv.core.subtitles.SubtitleController>()
    val subtitleContext by subtitleController.current.collectAsStateWithLifecycle()
    val subtitleFolder by settingsRepo.subtitleFolder.collectAsStateWithLifecycle(null)
    var showSubtitleSearch by remember { mutableStateOf(false) }
    // Local subtitle-file picker — the same TV-safe in-app browser local M3U import uses.
    var showLocalSubPicker by remember { mutableStateOf(false) }
    // "Find in folder": the folder's subtitle list, and the folder browser that chooses it (first use, or
    // "Change folder"). Two separate windows — a popup opened inside another loses the popup theme.
    var showFolderSubs by remember { mutableStateOf(false) }
    var showSubFolderPicker by remember { mutableStateOf(false) }
    val localSubToast = tv.own.owntv.ui.components.rememberInAppToast()
    // Metadata allowance: tell the user ONCE per app start that their daily share of the shared
    // metadata service is gone, rather than letting posters and plots quietly stop appearing. Lives in
    // the shell because it can happen on any screen, and the shell is the one toast that is always
    // composed. `remember` (not rememberSaveable) is the once-per-launch scope we want.
    val metadataBudget = koinInject<tv.own.owntv.core.metadata.MetadataBudget>()
    val budgetRefusedAt by metadataBudget.refusedAt.collectAsStateWithLifecycle()
    var budgetNoticeShown by remember { mutableStateOf(false) }
    val budgetNotice = androidx.compose.ui.res.stringResource(tv.own.owntv.R.string.settings_metadata_limit_reached)
    LaunchedEffect(budgetRefusedAt) {
        if (budgetRefusedAt > 0L && !budgetNoticeShown) {
            budgetNoticeShown = true
            localSubToast.show(budgetNotice)
        }
    }
    // After a crash: say so once at the next start, well after the first frame and off the main
    // thread, so it never touches the startup path (B21b).
    val crashNotice = androidx.compose.ui.res.stringResource(tv.own.owntv.R.string.mintv_crash_notice)
    val crashNoticeContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        withFrameNanos { }
        kotlinx.coroutines.delay(tv.own.owntv.features.more.CrashNotice.DELAY_AFTER_FIRST_FRAME_MS)
        val unseen = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { tv.own.owntv.features.more.CrashNotice.takeUnseen(crashNoticeContext) }.getOrDefault(false)
        }
        if (unseen) localSubToast.show(crashNotice, tv.own.owntv.features.more.CrashNotice.SHOW_MS)
    }
    val mpvEngine = remember(player) { tv.own.owntv.player.MpvPlaybackEngine(player) }
    // Audio focus + MediaSession. This is the only place that knows which engine currently owns
    // the speaker, so it hands that engine over and takes it back when the player closes.
    val playbackSession = koinInject<tv.own.owntv.player.PlaybackSession>()
    val launcherIntegrationRepository = koinInject<LauncherIntegrationRepository>()
    val homeVm = org.koin.androidx.compose.koinViewModel<HomeViewModel>()
    val movieVm = org.koin.androidx.compose.koinViewModel<MovieViewModel>()
    val seriesVm = org.koin.androidx.compose.koinViewModel<SeriesViewModel>()
    val searchVm = org.koin.androidx.compose.koinViewModel<SearchViewModel>()
    // Same activity-scoped instances the Live/Guide screens use — lets the fullscreen HUD zap channels
    // up/down (CH+/CH-). Guide tunes start through LiveViewModel too (they set zapSource = LIVE_TV), so
    // there is exactly ONE zap path: liveVm's. The Guide keeps its own EpgViewModel only for the grid.
    val liveVm = org.koin.androidx.compose.koinViewModel<LiveViewModel>()
    // "Previous" from the system media controls on a live channel goes back a channel.
    DisposableEffect(playbackSession, liveVm) {
        playbackSession.livePrevious = { liveVm.previousChannel() }
        onDispose { playbackSession.livePrevious = null }
    }
    val epgVm = org.koin.androidx.compose.koinViewModel<tv.own.owntv.features.epg.EpgViewModel>()
    val liveCanZap by liveVm.canZap.collectAsStateWithLifecycle()
    // Full-screen is running on the ExoPlayer engine (a promoted Live preview) rather than mpv.
    val liveOnExo by liveVm.liveOnExo.collectAsStateWithLifecycle()
    val previousLiveChannel by liveVm.previousChannelTarget.collectAsStateWithLifecycle()
    // A catch-up archive programme is playing (Guide "Watch from start" or the Live TV catch-up picker)
    // rather than the live stream — the HUD swaps live-only controls for the VOD ones.
    val catchupActive by liveVm.catchupActive.collectAsStateWithLifecycle()
    val vodExoActive by player.exoActiveState.collectAsStateWithLifecycle()
    // Auto frame rate: only ever applied to the FULL-SCREEN surface (never the mini-player or the
    // in-pane Live preview) — see FrameRateController.
    val autoFrameRateFilms by settingsRepo.autoFrameRateFilms.collectAsStateWithLifecycle(initialValue = false)
    val autoFrameRateLive by settingsRepo.autoFrameRateLive.collectAsStateWithLifecycle(initialValue = false)
    val afrMatchResolution by settingsRepo.afrMatchResolution.collectAsStateWithLifecycle(initialValue = false)
    val afrPauseSecs by settingsRepo.afrPauseSecs.collectAsStateWithLifecycle(initialValue = 0)
    // ...and the one-time suggestion to turn it on, for the 25-fps-on-60-Hz judder the direct render path
    // cannot fix by itself. `true` until the flag is read, so it can never flash on first frame.
    val afrPrompted by settingsRepo.autoFrameRatePrompted.collectAsStateWithLifecycle(initialValue = true)
    // Direct tune (type a channel number on the remote). Settings › Live TV › Channel numbers; default on.
    val directTuneEnabled by settingsRepo.directTune.collectAsStateWithLifecycle(initialValue = true)
    val playerRemoteOptions by settingsRepo.playerRemoteOptions.collectAsStateWithLifecycle(initialValue = tv.own.owntv.core.settings.PlayerRemoteOptions())
    // "Prefer EPG logos": start following the setting once, here rather than in Application.onCreate —
    // the store queries nothing at all while the toggle is off, so cold start stays free of EPG reads.
    val epgDaoForLogos = koinInject<tv.own.owntv.core.database.dao.EpgDao>()
    val customizeForLogos = koinInject<tv.own.owntv.core.customize.CustomizationStore>()
    val logoScope = tv.own.owntv.core.coroutines.rememberScreenScope("OwnTVShell")
    LaunchedEffect(Unit) {
        tv.own.owntv.core.epg.EpgLogoStore.start(logoScope, settingsRepo, epgDaoForLogos, customizeForLogos)
    }
    // Live rewind / timeshift: whether the live channel supports catch-up, and how far behind live we are.
    val canRewindLive by liveVm.canRewindLive.collectAsStateWithLifecycle()
    // The offset itself ticks once a second while an archive plays. Held as State and deliberately NOT
    // read here — reading it in the shell's own scope invalidated the whole shell body every second.
    // It is handed to the HUD as a lambda, so only the HUD reads the ticking value; the shell needs
    // just the on/off fact, which changes when the user enters or leaves the rewind and no oftener.
    val timeshiftOffsetState = liveVm.timeshiftOffsetSec.collectAsStateWithLifecycle()
    val watchingWallState = liveVm.watchingWallMs.collectAsStateWithLifecycle()
    val onLocalCopy by liveVm.onLocalCopy.collectAsStateWithLifecycle()
    val timeshifted by remember(liveVm) {
        liveVm.timeshiftOffsetSec.map { it != null }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    // Which section armed the current fullscreen stream — picks whose channel list CH+/CH- step through.
    var zapSource by shellVm.zapSource
    // The multi-day guide for the rewind timeline is read only while it can be shown (the same test
    // the HUD applies below); otherwise its query would re-run on every channel-list focus step.
    val wantTimeline = playerMode == PlayerMode.FULLSCREEN && zapSource == MainSection.LIVE_TV && !catchupActive && canRewindLive
    val timelineProgrammes by remember(liveVm, wantTimeline) {
        if (wantTimeline) liveVm.timelineProgrammes else flowOf(emptyList()) // B36: a ViewModel StateFlow, which cannot throw
    }.collectAsStateWithLifecycle(emptyList())
    // In-player channel-list overlay (Left while controls hidden, live only).
    var showChannelList by remember { mutableStateOf(false) }
    // In-player watch-history list (Right while controls hidden, live only).
    var showHistoryList by remember { mutableStateOf(false) }
    // Multiview: the grid, while it is up, and which tile is waiting for a channel to be picked.
    val multiviewEnabled by settingsRepo.multiviewEnabled.collectAsStateWithLifecycle(false)
    val recordWatchingEnabled by settingsRepo.recordWhatImWatching.collectAsStateWithLifecycle(false)
    val liveLeftRightRewinds by settingsRepo.liveLeftRightRewinds.collectAsStateWithLifecycle(false)
    val multiviewTileCount by settingsRepo.multiviewTiles.collectAsStateWithLifecycle(
        tv.own.owntv.core.live.DEFAULT_MULTIVIEW_TILES,
    )
    val enginePool = koinInject<tv.own.owntv.player.LiveEnginePool>()
    val streamRegistry = koinInject<tv.own.owntv.core.live.OpenStreamRegistry>()
    var multiview by remember { mutableStateOf<tv.own.owntv.features.multiview.MultiviewState?>(null) }
    var multiviewPickFor by remember { mutableStateOf<Int?>(null) }
    androidx.compose.runtime.SideEffect {
        onPlaybackResumeAllowed(playerMode != PlayerMode.NONE || multiview != null)
    }
    DisposableEffect(Unit) {
        onDispose { onPlaybackResumeAllowed(false) }
    }
    // Publish the active engine to the system (audio focus + MediaSession), and detach when the player
    // is closed — an inactive session must not keep answering the TV's transport keys or the Assistant.
    // During Multiview that is the tile with the sound; the preview engine it used to stay on is stopped.
    val multiviewAudibleEngine = multiview?.let { it.pool.peek(it.audible) }
    LaunchedEffect(liveOnExo, playerMode, multiviewAudibleEngine) {
        playbackSession.attach(
            when {
                multiview != null -> multiviewAudibleEngine
                playerMode == PlayerMode.NONE -> null
                liveOnExo -> liveVm.previewEngine
                else -> mpvEngine
            },
        )
    }
    // The pool outlives this composable (it is app-wide), the grid state does not. If the shell is torn
    // down with the grid up, release its engines and stream claims, or they play on as ghosts that
    // refuse later tiles and recordings.
    val currentMultiview by rememberUpdatedState(multiview)
    DisposableEffect(Unit) {
        onDispose { currentMultiview?.releaseAll() }
    }
    // Channels kept from the Live list (the second way into the grid). Pressing play on any channel is
    // what says "now": the grid opens with them already in it, and the selection is spent.
    val multiviewSelection by liveVm.multiviewSelection.collectAsStateWithLifecycle()
    val zapChannels by liveVm.zapChannels.collectAsStateWithLifecycle()
    val zapListTitle by liveVm.zapListTitle.collectAsStateWithLifecycle()
    val zapListKey by liveVm.zapListKey.collectAsStateWithLifecycle()
    // Favorites and History have no provider name to show — their labels are UI strings, so the overlay
    // used to head both of them "All channels".
    // Read unconditionally and chosen by a plain function: a composable call skipped on one side of `?:`
    // changed this screen's group structure, and the player below — video surface and HUD — was rebuilt
    // whenever the channel browser's heading switched between a built-in rail and a named category.
    val favoritesTitle = stringResource(R.string.content_category_favorites)
    val historyTitle = stringResource(R.string.content_category_history)
    val catchupTitle = stringResource(R.string.content_catchup)
    val allChannelsTitle = stringResource(R.string.content_category_all_channels)
    fun builtInListTitle(key: LiveKey?): String = when (key) {
        LiveKey.Favorites -> favoritesTitle
        LiveKey.History -> historyTitle
        LiveKey.Catchup -> catchupTitle
        else -> allChannelsTitle
    }
    val zapOverlayTitle = zapListTitle ?: builtInListTitle(zapListKey)
    val showCategoryBrowser by liveVm.showCategoryBrowser.collectAsStateWithLifecycle()
    val browserRailItems = liveVm.railItems.collectAsStateWithLifecycle().value.let { all -> remember(all) { all.filterNot { it.sealed } } }
    // The channel browser's right-hand list (◀◀ in the player) and its heading.
    val peekChannels by liveVm.peekChannels.collectAsStateWithLifecycle()
    val peekKey by liveVm.peekKey.collectAsStateWithLifecycle()
    val peekTitle = browserRailItems.firstOrNull { it.key == peekKey }?.title?.takeIf { it.isNotBlank() }
        ?: if (peekChannels == zapChannels) zapOverlayTitle else builtInListTitle(peekKey)
    val browserRailCounts by liveVm.railCounts.collectAsStateWithLifecycle()
    val previewChannel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val playerRecording by liveVm.playerRecording.collectAsStateWithLifecycle()
    val overlayProgrammes by liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val overlayFavoriteIds by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val overlayPlaylistMarks by liveVm.playlistMarks.collectAsStateWithLifecycle()
    // Favorite state for the player HUD's in-stream favorite toggle (live channel / movie / series).
    val liveFavoriteIds by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val playingMovie by movieVm.playingMovie.collectAsStateWithLifecycle()
    val movieFavoriteIds by movieVm.favoriteIds.collectAsStateWithLifecycle()
    val playingSeries by seriesVm.playingSeries.collectAsStateWithLifecycle()
    val seriesFavoriteIds by seriesVm.favoriteIds.collectAsStateWithLifecycle()
    // Favorite toggle for whatever is playing: the live channel, the movie, or the series (episodes
    // favorite their parent series). Picked by the section that armed the stream. Hoisted here because
    // the audio capsule in the top bar carries the same control as the fullscreen HUD.
    val favToggle: (() -> Unit)? = when (zapSource) {
        MainSection.LIVE_TV -> previewChannel?.let { ch -> { liveVm.toggleFavorite(ch) } }
        MainSection.MOVIES -> playingMovie?.let { m -> { movieVm.toggleFavorite(m) } }
        MainSection.SERIES -> playingSeries?.let { s -> { seriesVm.toggleFavorite(s) } }
        else -> null
    }
    val favActive = when (zapSource) {
        MainSection.LIVE_TV -> previewChannel?.let { liveFavoriteIds.contains(it.id) } ?: false
        MainSection.MOVIES -> playingMovie?.let { movieFavoriteIds.contains(it.id) } ?: false
        MainSection.SERIES -> playingSeries?.let { seriesFavoriteIds.contains(it.id) } ?: false
        else -> false
    }
    // Tell core which playlist is on screen, so its background catalogue drain steps aside while the
    // user is watching. Core cannot work this out alone: the player engines are handed
    // a URL and have no notion of a sourceId, and fullscreen playback deliberately never claims a
    // connection in OpenStreamRegistry — that register is the Multiview/recording budget. This screen
    // holds the row, so this is the only place the answer exists.
    val watchSession = koinInject<tv.own.owntv.core.live.WatchSession>()
    val watchingSourceId = if (playerMode == PlayerMode.NONE) {
        null
    } else {
        when (zapSource) {
            MainSection.LIVE_TV -> previewChannel?.sourceId
            MainSection.MOVIES -> playingMovie?.sourceId
            MainSection.SERIES -> playingSeries?.sourceId
            else -> null
        }
    }
    // DisposableEffect, not LaunchedEffect: zapping to another playlist has to close the old session
    // before opening the new one, and leaving the shell has to close the last one — a leaked session
    // would hold the drain off for good.
    DisposableEffect(watchingSourceId) {
        watchingSourceId?.let { watchSession.open(it) }
        onDispose { watchingSourceId?.let { watchSession.close(it) } }
    }
    // Current programme per channel for the in-player channel list overlay (small subtitle under each row).
    // Only resolved while the overlay is actually open. Keyed on the channel set so a zap-list change re-resolves.
    // Shares the Live list's resolved titles, so opening the overlay over a list already on screen
    // asks for nothing, and only genuinely new channels cost a query.
    val overlayNowPlaying by liveVm.nowPlaying.collectAsStateWithLifecycle()
    LaunchedEffect(showChannelList, zapChannels) {
        if (showChannelList && zapChannels.size > 1) liveVm.ensureNowPlaying(zapChannels)
    }
    LaunchedEffect(showChannelList, showCategoryBrowser, peekChannels) {
        if (showChannelList && showCategoryBrowser && peekChannels.isNotEmpty()) liveVm.ensureNowPlaying(peekChannels)
    }
    // Recently-watched channels for the right-hand history overlay — re-read each time it opens (and
    // after a zap, since tuning writes a new history row) so the newest channel is always on top.
    // E1d: null while the first read runs, the count found, or -1 when the read failed. An empty or
    // failed read used to open nothing while the controls still went inert for the invisible list.
    var historyRead by remember { mutableStateOf<Int?>(null) }
    var historyAttempt by remember { mutableIntStateOf(0) }
    val historyEntries by produceState(emptyList<tv.own.owntv.core.database.dao.ChannelWithWatchedAt>(), showHistoryList, previewChannel?.id, historyAttempt) {
        if (!showHistoryList) { value = emptyList(); historyRead = null; return@produceState }
        val read = tv.own.owntv.core.coroutines.readOrNull { liveVm.historyChannels() }
        value = read.orEmpty()
        historyRead = read?.size ?: -1
    }
    val historyChannels = remember(historyEntries) { historyEntries.map { it.channel } }
    val historyWatchedAt = remember(historyEntries) { historyEntries.associate { it.channel.id to it.watchedAt } }
    val historyNowPlaying = overlayNowPlaying // one shared map; the history rail adds to it below
    LaunchedEffect(historyChannels) { liveVm.ensureNowPlaying(historyChannels) }
    // The single most-recent resumable item, surfaced as a shared top-bar "Continue" chip.
    val continueTarget by homeVm.continueTarget.collectAsStateWithLifecycle()

    // Min TV opens Home without autoplay. Keep stored legacy startup preferences intact,
    // but do not execute LAST_CHANNEL/SPECIFIC_CHANNEL/FAVORITES actions on app launch.
    // Deliberate Continue, channel picks and explicit playback links retain their normal paths.
    // Min TV never autoplays at launch, but the activity still waits for the shell to say it settled
    // (MainActivity keeps the splash until then), so report it straight away.
    LaunchedEffect(Unit) {
        tv.own.owntv.core.util.Perf.stamp("startup-settled")
        onStartupSettled()
    }
    // At launch focus rests on the selected tab (Home), not inside the page; ▼ enters the page.
    // Without this, Compose hands initial focus to the first focusable it finds in the content.
    // The same on a warm app-icon entry (see normalAppEntry below). Asks until the bar reports focus,
    // since the first frames can still be laying the bar out.
    var tabFocusSeen by remember { mutableStateOf(false) }
    suspend fun focusSelectedTab() {
        tabFocusSeen = false
        repeat(90) {
            withFrameNanos { }
            if (tabFocusSeen) return
            runCatching { sidebarFocus.requestFocus() }
        }
    }
    // Saveable: an activity recreation restores the focus it had (e.g. a channel card) instead.
    var launchFocusDone by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    // True only in a recreated activity: the saved flag is already set at the first composition.
    val recreated = remember { launchFocusDone }
    LaunchedEffect(activeProfileId) {
        if (launchFocusDone || activeProfileId == null) return@LaunchedEffect
        launchFocusDone = true
        if (selectedSection != MainSection.HOME || playerMode != PlayerMode.NONE) return@LaunchedEffect
        focusSelectedTab()
    }

    // Movies/Series/Live load on first open via their reactive Paging flows — their indexed first page is
    // cheap, so they need NO preloading (a Live-TV-only user pays nothing for them). The TV Guide is the ONE
    // exception: load() pulls every guide channel + a programme window, which is heavy enough that doing it on
    // open felt slow. So warm EPG in the background shortly after the shell renders — opening the Guide is then
    // instant, matching how it behaved before. (EpgScreen also calls load() on mount, so this is a pure pre-warm
    // and is skipped if the user is already on EPG.)
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1_200)
        if (selectedSection != MainSection.EPG) { tv.own.owntv.core.util.Perf.stamp("epg-preload"); epgVm.load() }
    }

    // Opening content from a browse screen goes fullscreen — UNLESS the player is already docked as a
    // mini-player, in which case it stays docked and just swaps to the newly-selected stream (the VM
    // already started it), so picking a channel updates the PiP window in place (#6).
    fun openFullscreen(source: MainSection = selectedSection) {
        restoreFocus = false
        zapSource = source
        homeVm.stopPreview()
        // Only Live TV promotes a channel to the ExoPlayer engine. Movies/Series/Search/EPG/Downloads all
        // play on mpv — clear any stale live-on-ExoPlayer flag so the shell renders mpv, not the old channel.
        if (source != MainSection.LIVE_TV) liveVm.clearLiveOnExo()
        // Only Movies/Series/Downloads carry an external-subtitle item context (set by their play
        // paths). Anything else (Live/EPG/Search-channel) clears it so ADD SUBTITLES never shows stale.
        if (source != MainSection.MOVIES && source != MainSection.SERIES && source != MainSection.DOWNLOADS) {
            subtitleController.clear()
        }
        // A new stream is opening — make sure any Audio Mode video-off state is cleared, else mpv keeps
        // `vid=no` and the new item would play with no picture.
        player.exitAudioOnly(); runCatching { liveVm.previewEngine.exitAudioOnly() }
        if (playerMode != PlayerMode.MINI) {
            sportPlaybackReturn.opened()
            playerMode = PlayerMode.FULLSCREEN
        }
    }
    // Restore video output on both engines (no-op unless we were in Audio Mode). mpv `vid=auto` /
    // ExoPlayer surface is re-attached by the surface remount right after.
    val resumeVideo = {
        player.exitAudioOnly()
        runCatching { liveVm.previewEngine.exitAudioOnly() }
    }
    // The mini-player's own expand button always maximizes.
    val expandPlayer = {
        // Before the mode flips, so the HUD's first frame already shows the channel playing, not the
        // row last highlighted behind the mini player.
        liveVm.onPlayerMode(mini = false, open = true)
        resumeVideo(); restoreFocus = false
        sportPlaybackReturn.opened()
        playerMode = PlayerMode.FULLSCREEN
    }
    // Every other mode change (the mini player opening, the player closing) reaches Live TV here.
    LaunchedEffect(playerMode) { liveVm.onPlayerMode(mini = playerMode == PlayerMode.MINI, open = playerMode != PlayerMode.NONE) }
    val exitPlayer = {
        sportPlaybackReturn.closed(playerMode == PlayerMode.FULLSCREEN)
        // Flush the resume position BEFORE the stream is torn down — stop() drops the loaded item's
        // identity, after which neither view model can tell the position was theirs. Both calls are
        // no-ops unless the player is on that section's item.
        movieVm.saveProgressNow()
        seriesVm.saveEpisodeProgressNow()
        resumeVideo() // restore mpv `vid=auto` before stop so the next played item isn't left video-less
        playerMode = PlayerMode.NONE
        showChannelList = false
        showHistoryList = false
        liveVm.hideCategoryBrowser()
        liveVm.onFullscreenExited() // no longer full-screen on ExoPlayer → let the preview re-take the engine
        player.stop()
        subtitleController.clear() // leaving the player drops the OpenSubtitles item context
        if (selectedSection == MainSection.HOME) liveVm.homePreview.endPromotion()
        if (selectedSection != MainSection.LIVE_TV) liveVm.clearLiveOnExo()
        // Closing back into a guide: it focuses the channel that was playing (zapped-to included).
        epgVm.focusPlayingOnLoad = selectedSection == MainSection.EPG ||
            (selectedSection == MainSection.LIVE_TV && liveVm.liveView.value == tv.own.owntv.core.settings.SettingsRepository.LiveView.GUIDE)
        restoreFocus = true
        focusRail()
        Unit
    }
    val liveEntryNotice by liveVm.liveEntryNotice.collectAsStateWithLifecycle()
    LaunchedEffect(liveEntryNotice) {
        val notice = liveEntryNotice ?: return@LaunchedEffect
        if (playerMode != PlayerMode.NONE && zapSource == MainSection.LIVE_TV) exitPlayer()
        if (notice.second == LiveViewModel.HomePlayback.UNAVAILABLE) localSubToast.show(homeChannelUnavailable)
        liveVm.consumeLiveEntryNotice(notice.first)
    }

    SealedPlaybackEffect(shellVm, liveVm, movieVm, seriesVm, player, { currentMultiview }, exitPlayer)
    // A one-stream playlist that a download was using: core paused the download; this asks what next.
    tv.own.owntv.features.downloads.DownloadWatchPrompt(onClosePlayer = { if (playerMode != PlayerMode.NONE) exitPlayer() })
    /**
     * Turn the channel on screen into tile 1 of the grid, with [extra] filling the tiles after it.
     *
     * The fullscreen stream is stopped first, always: tile 1 opens an engine of its own, and a
     * playlist that allows two streams would otherwise be asked for three.
     */
    val openMultiview = { first: tv.own.owntv.core.database.entity.ChannelEntity?,
                          extra: List<tv.own.owntv.core.database.entity.ChannelEntity> ->
        liveVm.previewEngine.stop()
        player.stop()
        val state = tv.own.owntv.features.multiview.MultiviewState(
            pool = enginePool,
            registry = streamRegistry,
            live = liveVm,
            maxTiles = multiviewTileCount,
        )
        var tile = 0
        first?.let { state.fill(tile++, it) }
        // Channels kept with "Add to Multiview" grow the grid as they are placed, up to the ceiling —
        // the user asked for these by name, so they are the one case that sizes the grid itself.
        extra.filter { it.id != first?.id }.forEach { channel ->
            if (tile >= state.tiles.size) state.addTile()
            if (tile < state.tiles.size) state.fill(tile++, channel)
        }
        liveVm.clearMultiviewSelection()
        state
    }
    // The sleep timer's "stop" on a television. Closing the player alone is not a stop here: a
    // live channel carries on in the preview pane, and a Multiview grid is not the player at all. So
    // all three go, in the order Multiview's own Back uses, and the preview last.
    val sleepTimer = koinInject<tv.own.owntv.player.SleepTimer>()
    val stopForSleep by rememberUpdatedState {
        multiview?.let { grid ->
            grid.releaseAll()
            multiview = null
            multiviewPickFor = null
        }
        if (playerMode != PlayerMode.NONE) exitPlayer()
        liveVm.stopPreview()
    }
    DisposableEffect(sleepTimer) {
        sleepTimer.stopPlayback = { stopForSleep() }
        onDispose { sleepTimer.stopPlayback = null }
    }
    DisposableEffect(shellVm) {
        shellVm.leavePlayback = { stopForSleep() }
        onDispose { shellVm.leavePlayback = null }
    }
    // The kept selection is spent the moment a channel actually starts playing full screen: that
    // press is the "and now open it" the plan describes, and nothing else in the app claims it.
    LaunchedEffect(playerMode, previewChannel?.id, multiviewSelection.size) {
        if (multiviewEnabled &&
            multiview == null &&
            multiviewSelection.isNotEmpty() &&
            playerMode == PlayerMode.FULLSCREEN &&
            zapSource == MainSection.LIVE_TV &&
            previewChannel != null
        ) {
            multiview = openMultiview(previewChannel, multiviewSelection)
        }
    }

    val dockPlayer = {
        resumeVideo()
        playerMode = PlayerMode.MINI
        restoreFocus = true
        focusRail()
        Unit
    }
    // Switch the current stream to audio-only and surface the now-playing bar in the top bar. Stop the
    // video decoder FIRST, then drop the video surface by leaving FULLSCREEN/MINI.
    val toAudioMode = {
        (if (liveOnExo) liveVm.previewEngine else mpvEngine).enterAudioOnly()
        playerMode = PlayerMode.AUDIO
        restoreFocus = true
        focusRail()
        Unit
    }

    // Whichever engine is on the speaker right now — what the rail item pictures and what the media
    // keys act on while the window is docked.
    val dockedEngine = if (liveOnExo) liveVm.previewEngine else mpvEngine
    val dockedPlaying by dockedEngine.isPlaying.collectAsStateWithLifecycle()
    // Leaving the app while video plays can keep it going in a picture-in-picture window, which shows
    // the video alone. Coming back from the window always lands on full screen.
    val (inPip, pipSource) = tv.own.owntv.features.pip.rememberShellPictureInPicture(
        playerShown = playerMode == PlayerMode.FULLSCREEN || playerMode == PlayerMode.MINI,
        multiview = multiview != null,
        engine = dockedEngine,
        videoAspect = if (liveOnExo) liveVm.previewEngine.videoAspect else player.videoAspect,
        onReturnToApp = { if (playerMode == PlayerMode.MINI) expandPlayer() },
    )
    var clusterFocused by remember { mutableStateOf(false) }
    // The playlist chip reflects the active filter: "All playlists" when none is chosen (id <= 0), the
    // chosen playlist's name otherwise. With a single playlist there's nothing to switch, so just its name.
    val playlistLabel = when {
        playlists.size <= 1 -> sourceSummary ?: noSourceLabel
        activePlaylistId <= 0L -> stringResource(R.string.content_all_playlists)
        else -> playlists.firstOrNull { it.id == activePlaylistId }?.name ?: (sourceSummary ?: noSourceLabel)
    }
    // OK on the rail item moves focus INTO the window (it is not a section and navigates nowhere).
    val enterNowPlaying = {
        when (playerMode) {
            PlayerMode.MINI -> runCatching { miniEntryFocus.requestFocus() }
            PlayerMode.AUDIO -> runCatching { audioEntryFocus.requestFocus() }
            else -> Unit
        }
        Unit
    }
    // Long-press Back toggles: into the window, and back out to the control you came from.
    val toggleNowPlayingFocus = {
        if (miniHasFocus) runCatching { shellContentFocus.requestFocus() } else enterNowPlaying()
        Unit
    }

    val continueLastWatched = {
        continueTarget?.let { target ->
            scope.launch {
                when (target.kind) {
                    tv.own.owntv.features.home.ContinueKind.LIVE ->
                        if (liveVm.ensurePlayingByIdAsync(target.channelId)) openFullscreen(MainSection.LIVE_TV)
                    tv.own.owntv.features.home.ContinueKind.MOVIE ->
                        if (movieVm.playByIdAsync(target.movieId, target.positionMs) && !movieVm.externalPlayerOn.value) openFullscreen(MainSection.MOVIES)
                    tv.own.owntv.features.home.ContinueKind.EPISODE ->
                        if (seriesVm.playFromHomeAsync(target.seriesId, target.episodeId, target.positionMs) && !seriesVm.externalPlayerOn.value) openFullscreen(MainSection.SERIES)
                }
            }
        }
        Unit
    }
    val openShortcutSection: (MainSection) -> Unit = { section ->
        if (playerMode == PlayerMode.FULLSCREEN) dockPlayer()
        if (section == MainSection.SEARCH) {
            searchVm.setQuery("")
            trendingSearchActive = false
            restoreTrendingSearchFocus = false
            searchTakesFocus = true
        }
        onSelectSection(section)
        // A shortcut may be fired by a control inside the destination being replaced (most notably
        // Settings). Once that screen leaves composition its focused node disappears, so hand focus
        // to the persistent sidebar after the new destination has rendered. Search takes it itself.
        if (section != MainSection.SEARCH) scope.launch {
            withFrameNanos { }
            focusRail()
        }
    }
    val dispatchRemoteShortcut: (RemoteShortcutAction) -> Unit = { action ->
        when (action) {
            RemoteShortcutAction.OPEN_HOME -> openShortcutSection(MainSection.HOME)
            RemoteShortcutAction.OPEN_LIVE_TV -> openShortcutSection(MainSection.LIVE_TV)
            RemoteShortcutAction.OPEN_MOVIES -> openShortcutSection(MainSection.MOVIES)
            RemoteShortcutAction.OPEN_SERIES -> openShortcutSection(MainSection.SERIES)
            RemoteShortcutAction.OPEN_DOWNLOADS -> openShortcutSection(MainSection.DOWNLOADS)
            RemoteShortcutAction.OPEN_GUIDE -> openShortcutSection(MainSection.EPG)
            RemoteShortcutAction.OPEN_SEARCH -> openShortcutSection(MainSection.SEARCH)
            RemoteShortcutAction.OPEN_SETTINGS -> openShortcutSection(MainSection.SETTINGS)
            RemoteShortcutAction.OPEN_PROFILE_SWITCHER -> {
                if (playerMode == PlayerMode.FULLSCREEN) dockPlayer()
                onSwitchProfile()
            }
            RemoteShortcutAction.OPEN_PLAYLIST_SWITCHER -> {
                if (playerMode == PlayerMode.FULLSCREEN) dockPlayer()
                if (playlists.size > 1) showPlaylistPicker = true
            }
            RemoteShortcutAction.CONTINUE_LAST_WATCHED -> continueLastWatched()
            RemoteShortcutAction.FOCUS_NOW_PLAYING -> enterNowPlaying()
            RemoteShortcutAction.EXPAND_NOW_PLAYING -> if (playerMode == PlayerMode.MINI || playerMode == PlayerMode.AUDIO) expandPlayer()
            RemoteShortcutAction.ENTER_MINI_PLAYER -> if (playerMode == PlayerMode.FULLSCREEN) dockPlayer()
            RemoteShortcutAction.ENTER_AUDIO_MODE -> if (playerMode == PlayerMode.FULLSCREEN || playerMode == PlayerMode.MINI) toAudioMode()
            RemoteShortcutAction.PLAY_PAUSE -> if (playerMode != PlayerMode.NONE) dockedEngine.togglePlayPause()
            RemoteShortcutAction.RETURN_TO_LIVE -> if (playerMode != PlayerMode.NONE && zapSource == MainSection.LIVE_TV && timeshifted) liveVm.goToLive()
            RemoteShortcutAction.PREVIOUS_CHANNEL -> if (playerMode != PlayerMode.NONE && zapSource == MainSection.LIVE_TV) liveVm.previousChannel()
            RemoteShortcutAction.PAGE_TOWARD_FIRST,
            RemoteShortcutAction.PAGE_TOWARD_LAST,
            RemoteShortcutAction.JUMP_TO_FIRST,
            RemoteShortcutAction.JUMP_TO_LAST,
            RemoteShortcutAction.OPEN_SUBTITLE_CONTROLS,
            RemoteShortcutAction.OPEN_AUDIO_CONTROLS,
            RemoteShortcutAction.OPEN_ASPECT_CONTROLS,
            RemoteShortcutAction.TOGGLE_PLAYBACK_INFO,
            -> Unit
        }
    }
    val latestRemoteShortcutDispatch by rememberUpdatedState(dispatchRemoteShortcut)
    val remoteShortcutEnvironment = remember(remoteShortcutsEnabled, remoteShortcutBindings) {
        RemoteShortcutEnvironment(
            enabled = remoteShortcutsEnabled,
            bindings = remoteShortcutBindings,
            dispatch = { action -> latestRemoteShortcutDispatch(action) },
        )
    }

    LaunchedEffect(sidebarFocus, activeProfileId) {
        tv.own.owntv.core.util.Perf.stamp("shell-composed")
        withFrameNanos { }
        focusRail()
    }

    LaunchedEffect(pendingDeepLink, activeProfileId) {
        val deepLink = pendingDeepLink ?: return@LaunchedEffect
        val pid = activeProfileId ?: return@LaunchedEffect
        if (pid < 0) return@LaunchedEffect
        when (deepLink) {
            LauncherDeepLink.OpenLiveSection -> {
                onSelectSection(MainSection.LIVE_TV)
                onDeepLinkConsumed()
            }
            // B36: a read that fails consumes the link like one that finds nothing, instead of closing the app.
            else -> when (val launch = tv.own.owntv.core.coroutines.runCatchingCancellable { launcherIntegrationRepository.resolveLaunch(pid, deepLink) }.getOrNull()) {
                is LauncherLaunch.Movie -> {
                    onSelectSection(MainSection.MOVIES)
                    movieVm.play(launch.movie, launch.startPositionMs)
                    openFullscreen(MainSection.MOVIES)
                    onDeepLinkConsumed()
                }
                is LauncherLaunch.Episode -> {
                    onSelectSection(MainSection.SERIES)
                    seriesVm.playEpisodeQueue(launch.show, launch.queue, launch.episode, launch.startPositionMs)
                    openFullscreen(MainSection.SERIES)
                    onDeepLinkConsumed()
                }
                is LauncherLaunch.Live -> {
                    onSelectSection(MainSection.LIVE_TV)
                    // A launcher tile has no browse rail, so arm the channel's provider context before
                    // opening the player. A bare ensurePlaying() leaves CH+/CH- with no list to step through.
                    if (liveVm.watchFullscreenAsync(launch.channel, emptyList(), tv.own.owntv.player.LiveEntryOrigin.DEEP_LINK) == LiveViewModel.HomePlayback.IN_APP) openFullscreen(MainSection.LIVE_TV)
                    onDeepLinkConsumed()
                }
                is LauncherLaunch.Series -> {
                    onSelectSection(MainSection.SERIES)
                    seriesVm.openSeries(launch.show)
                    onDeepLinkConsumed()
                }
                null -> {
                    onDeepLinkConsumed()
                }
            }
        }
    }

    var entryRuns by remember { mutableStateOf(0) }
    LaunchedEffect(normalAppEntry) {
        val firstRun = entryRuns++ == 0
        when (appEntryAction(normalAppEntry, recreated, firstRun)) {
            AppEntryAction.NONE -> Unit
            // The same activity recreated (configuration change, process restore): it still carries the
            // launcher intent, but keeps its restored tab and player, and goes back to the card it had.
            AppEntryAction.KEEP_RESTORED -> restoreFocus = true
            AppEntryAction.RESET_TO_HOME -> {
                stopForSleep() // includes retained Multiview/mini/audio sessions, not just fullscreen
                liveVm.clearMultiviewSelection()
                liveVm.homePreview.endPromotion()
                liveVm.stopPreview()
                onSelectSection(MainSection.HOME)
                // Opened from the app icon, cold or warm: focus on the Home tab; ▼ enters the page.
                restoreFocus = false
                launchFocusDone = true
                focusSelectedTab()
            }
        }
    }

    // Stop a leftover live preview when you leave the Live section or the Guide, which previews through it
    // too (but never while fullscreen/mini plays).
    // The preview runs on the ExoPlayer live engine, not mpv: stopping only mpv here (as when the preview
    // was mpv) left it decoding and holding a provider connection after a shortcut or deep link out.
    LaunchedEffect(selectedSection, presentation, playerMode) {
        if ((selectedSection != MainSection.HOME || presentation != null) && selectedSection != MainSection.LIVE_TV && selectedSection != MainSection.EPG && playerMode == PlayerMode.NONE) liveVm.stopBrowsePreview()
        if (selectedSection != MainSection.HOME || presentation != null || playerMode != PlayerMode.NONE) homeVm.stopPreview()
    }


    // The section a Search result opened ("Go to"), so the first Back there returns to Search. Leaving
    // that section any other way forgets it. The series page closes itself on Back (its own handler),
    // so for a series the return follows the show closing.
    fun returnToSearch() {
        searchReturn = null
        searchTakesFocus = true
        onSelectSection(MainSection.SEARCH)
    }
    LaunchedEffect(selectedSection) {
        if (selectedSection != MainSection.SEARCH && selectedSection != searchReturn) searchReturn = null
    }
    val openedSeries by seriesVm.openedSeries.collectAsStateWithLifecycle()
    LaunchedEffect(openedSeries == null) {
        if (openedSeries == null && searchReturn == MainSection.SERIES && selectedSection == MainSection.SERIES) returnToSearch()
    }

    BackHandler {
        when {
            playerMode == PlayerMode.FULLSCREEN -> exitPlayer()
            showAvatarPicker -> showAvatarPicker = false
            showPlaylistPicker -> showPlaylistPicker = false
            showExit -> showExit = false
            // Reached from a Search result: Back returns to Search once, its query, tab and row kept.
            searchReturn == selectedSection && focusedLayer != ShellLayer.SIDEBAR -> returnToSearch()
            nativeBack(focusedLayer == ShellLayer.SIDEBAR, primary) == NativeBack.HOME -> {
                // Back asked for the Home tab, not a page: a restore left armed by a page that never
                // consumed it (Sport) made Home pull focus off the tab onto its last card a moment later.
                restoreFocus = false
                onSelectSection(MainSection.HOME)
                scope.launch { withFrameNanos { }; sidebarFocus.requestFocus() }
            }
            focusedLayer == ShellLayer.SIDEBAR -> showExit = true
            else -> { restoreFocus = false; focusRail() }
        }
    }

    // With Glass on, the shell's own base paints must be transparent so the background (rendered in
    // MainActivity behind this shell) shows through the gaps between and around panels. Solid otherwise.
    val shellBase = if (LocalGlass.current.enabled) Color.Transparent else tv.own.owntv.ui.theme.LocalStagePalette.current.page

    // Long-press Back (the second way in). Deliberately timed from the FIRST KeyDown rather than counted from
    // key repeats: several TVs re-fire KeyDown while a key is held, so a repeat-counting version fires
    // the long-press the instant Back is touched. Short Back is never consumed, so every existing Back
    // handler — HUD hide, search clear, dialog dismiss, direct-tune cancel — behaves exactly as before.
    val backDispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    var backHoldJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var backLongFired by remember { mutableStateOf(false) }
    var shortcutKeyCode by remember { mutableStateOf(android.view.KeyEvent.KEYCODE_UNKNOWN) }
    var shortcutLongFired by remember { mutableStateOf(false) }
    var shortcutHoldJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val longPressBackArmed = playerMode == PlayerMode.MINI && !showExit && !showAvatarPicker && !showPlaylistPicker
    // Media keys (the third way in) act on the docked window wherever focus is — but only if nothing nearer
    // claimed them first, which is why this is a bubbling handler: a focused browse list still gets its
    // CH+/CH− paging, and the full-screen HUD still owns zapping.
    val dockedZap: ((Int) -> Unit)? = when {
        playerMode != PlayerMode.MINI -> null
        zapSource == MainSection.LIVE_TV && liveCanZap && (liveOnExo || player.isLiveContent) -> liveVm::zap
        else -> null
    }

    CompositionLocalProvider(
        LocalNativeTopNavigation provides true,
        LocalRemoteShortcuts provides remoteShortcutEnvironment,
        tv.own.owntv.features.shell.components.LocalClockWeather provides (weatherInfo to weatherFahrenheit),
    ) {
    Box(
        modifier = modifier.fillMaxSize().background(shellBase)
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) {
                    settingsMenuPending[0] = false
                    if (e.key == Key.DirectionLeft || e.key == Key.DirectionRight) railKeyAt = android.os.SystemClock.uptimeMillis()
                }
                if (e.key != Key.Back) return@onPreviewKeyEvent false
                when (e.type) {
                    KeyEventType.KeyDown -> {
                        if (longPressBackArmed && backHoldJob == null) {
                            backLongFired = false
                            backHoldJob = scope.launch {
                                kotlinx.coroutines.delay(600)
                                backLongFired = true
                                toggleNowPlayingFocus()
                            }
                        }
                        false
                    }
                    KeyEventType.KeyUp -> {
                        backHoldJob?.cancel()
                        backHoldJob = null
                        val fired = backLongFired
                        backLongFired = false
                        fired // consume ONLY when the long-press already acted, so Back isn't run twice
                    }
                    else -> false
                }
            }
            .onKeyEvent { e ->
                val shortcutKey = e.nativeKeyEvent.keyCode
                val shellBindings = remoteShortcutBindings.filter {
                    it.keyCode == shortcutKey &&
                        it.action != RemoteShortcutAction.PAGE_TOWARD_FIRST &&
                        it.action != RemoteShortcutAction.PAGE_TOWARD_LAST &&
                        it.action != RemoteShortcutAction.JUMP_TO_FIRST &&
                        it.action != RemoteShortcutAction.JUMP_TO_LAST
                }
                if (remoteShortcutsEnabled && shellBindings.isNotEmpty()) {
                    when (e.type) {
                        KeyEventType.KeyDown -> {
                            if (shortcutKeyCode != shortcutKey) {
                                shortcutHoldJob?.cancel()
                                shortcutKeyCode = shortcutKey
                                shortcutLongFired = false
                                shellBindings.firstOrNull { it.press == tv.own.owntv.core.settings.RemoteShortcutPress.LONG }
                                    ?.let { binding ->
                                        shortcutHoldJob = scope.launch {
                                            kotlinx.coroutines.delay(600)
                                            if (shortcutKeyCode == shortcutKey) {
                                                shortcutLongFired = true
                                                dispatchRemoteShortcut(binding.action)
                                            }
                                        }
                                    }
                            }
                            return@onKeyEvent true
                        }
                        KeyEventType.KeyUp -> if (shortcutKeyCode == shortcutKey) {
                            shortcutHoldJob?.cancel()
                            shortcutHoldJob = null
                            if (!shortcutLongFired) {
                                shellBindings.firstOrNull { it.press == tv.own.owntv.core.settings.RemoteShortcutPress.SHORT }
                                    ?.let { dispatchRemoteShortcut(it.action) }
                            }
                            shortcutKeyCode = android.view.KeyEvent.KEYCODE_UNKNOWN
                            shortcutLongFired = false
                            return@onKeyEvent true
                        }
                    }
                }
                // Back that bubbled all the way up here is a Back nothing nearer wanted as a key, so it
                // is ours to turn into a back-press. Compose would otherwise map it to
                // FocusDirection.Exit and spend it moving focus one level out of whatever focus target
                // holds it — silently, because the highlight usually does not visibly move. That
                // consumed the KeyDown before Activity.onKeyDown could startTracking(), so the KeyUp
                // was discarded as untracked and NO BackHandler ran: Back out of Settings looked dead
                // until a second press, by which time the exit had nowhere left to go. Running the
                // dispatcher here keeps the answer the same on the first press, everywhere.
                // Deeper key handlers (a text field's Back-to-close, the direct-tune cancel) still win,
                // because this is a bubbling handler and they have already declined by the time it runs.
                if (e.key == Key.Back) {
                    if (e.type == KeyEventType.KeyUp && !e.nativeKeyEvent.isCanceled) backDispatcher?.onBackPressed()
                    return@onKeyEvent backDispatcher != null
                }
                if (e.type != KeyEventType.KeyDown || playerMode != PlayerMode.MINI) return@onKeyEvent false
                when (e.key) {
                    Key.MediaPlayPause -> { dockedEngine.togglePlayPause(); true }
                    // PLAY and PAUSE say which one: a toggle turned a PLAY sent while already playing (a
                    // remote, or the system after the television comes back) into a pause.
                    Key.MediaPlay -> { if (!dockedEngine.isPlaying.value) dockedEngine.togglePlayPause(); true }
                    Key.MediaPause -> { if (dockedEngine.isPlaying.value) dockedEngine.togglePlayPause(); true }
                    Key.ChannelUp -> dockedZap?.let { it(tv.own.owntv.player.zapDirection(up = true, playerRemoteOptions)); true } ?: false
                    Key.ChannelDown -> dockedZap?.let { it(tv.own.owntv.player.zapDirection(up = false, playerRemoteOptions)); true } ?: false
                    else -> false
                }
            },
    ) {
      // Browse UI — hidden while the player is fullscreen (stays visible behind the docked mini-player).
      if (playerMode != PlayerMode.FULLSCREEN) {
        Column(
            modifier = Modifier.fillMaxSize()
                .cancelPlaybackReturnOnInput(sportPlaybackReturn.pending, sportPlaybackReturn::cancel)
                // One group with a restorer: leaving for the mini player and coming back lands on the
                // exact control that was focused, without every screen having to remember its own.
                .focusRequester(shellContentFocus)
                .focusRestorer()
                .focusGroup(),
        ) {
          if (isOffline) OfflineBanner()
          val selectFromNav: (MainSection) -> Unit = { section ->
              if (trendingSearchActive || section == MainSection.SEARCH) {
                  searchVm.setQuery("")
                  trendingSearchActive = false
                  restoreTrendingSearchFocus = false
              }
              if (section == MainSection.SEARCH) searchTakesFocus = false
              onSelectSection(section)
          }
          // Audio Mode: the now-playing bar — in the top bar left of the weather chip, or in the Stage
          // cluster in the Continue pill's place. Present only while PlayerMode.AUDIO.
          val audioBarContent: (@Composable () -> Unit)? = if (playerMode == PlayerMode.AUDIO) {
              {
                  val isLiveStream = liveOnExo || player.isLiveContent
                  val zapFn: ((Int) -> Unit)? = when {
                      !isLiveStream -> null
                      zapSource == MainSection.LIVE_TV && liveCanZap -> liveVm::zap
                      else -> null
                  }
                  val audioEngine = if (liveOnExo) liveVm.previewEngine else mpvEngine
                  val vodNav by audioEngine.nav.collectAsStateWithLifecycle()
                  tv.own.owntv.player.AudioNowPlayingBar(
                      player = audioEngine,
                      isLive = isLiveStream,
                      canPrev = if (isLiveStream) zapFn != null else vodNav.hasPrev,
                      canNext = if (isLiveStream) zapFn != null else vodNav.hasNext,
                      onPrev = { if (isLiveStream) zapFn?.invoke(-1) else mpvEngine.previous() },
                      onNext = { if (isLiveStream) zapFn?.invoke(1) else mpvEngine.next() },
                      onExpand = expandPlayer,
                      onClose = exitPlayer,
                      // Always reachable while Audio Mode is active (from the Search/Continue
                      // pills on the left or the playlist chip on the right) — not gated on the
                      // nav panel like the other chips, because its own D-pad trap keeps focus
                      // inside once entered and Back is the only way out.
                      focusable = true,
                      entryFocusRequester = audioEntryFocus,
                      favorite = favActive,
                      onToggleFavorite = favToggle,
                  )
              }
          } else null
          val tryEnterNativeContent: () -> Boolean = {
              val sport = presentation == TopDestination.SPORT || selectedSection == MainSection.SPORTS
              // Sport enters through its own hook and never consumes the shared restore; left armed, it
              // made the next page (Home after Back) pull focus away from the tab bar.
              restoreFocus = !sport
              // 0.20: MainSection.SPORTS (Settings → My teams, the player's match button) shows the one Sport destination.
              val hook = if (sport) sportEntry else when (selectedSection) {
                  MainSection.HOME -> homeEntry
                  MainSection.EPG, MainSection.LIVE_TV -> guideEntry
                  MainSection.MOVIES, MainSection.SERIES -> vodEntry
                  MainSection.DOWNLOADS -> downloadsEntry
                  MainSection.MORE -> moreEntry
                  // Search registers its field as the way in; without it ▼ from the Search button landed
                  // on whatever control the content area restored, not the field.
                  MainSection.SEARCH -> searchEntry
                  else -> null
              }
              runCatching { hook?.invoke() == true || contentAreaFocus.requestFocus() }.getOrDefault(false)
          }
          val enterNativeContent: () -> Unit = {
              if (!tryEnterNativeContent()) {
                  restoreFocus = false
                  runCatching { sidebarFocus.requestFocus() }
              }
          }
          var settingsCategoryEntry by remember(activeProfileId) { mutableStateOf<(() -> Boolean)?>(null) }
          var tvCategoryEntry by remember(activeProfileId) { mutableStateOf<(() -> Boolean)?>(null) }
          var nativeEntryRequest by remember(activeProfileId) { mutableStateOf(0) }
          // Frames waited for the TV channels entry in the current request; not state, no recomposition.
          val settingsEntryWaits = remember { intArrayOf(0) }
          LaunchedEffect(nativeEntryRequest) { settingsEntryWaits[0] = 0 }
          LaunchedEffect(settingsCategoryEntry, selectedSection) {
              val menu = settingsCategoryEntry
              if (selectedSection != MainSection.SETTINGS) settingsMenuPending[0] = false
              if (!settingsMenuPending[0] || menu == null) return@LaunchedEffect
              repeat(30) {
                  if (!settingsMenuPending[0]) return@LaunchedEffect
                  if (menu()) { settingsMenuPending[0] = false; return@LaunchedEffect }
                  withFrameNanos { }
              }
              settingsMenuPending[0] = false
          }
          val activateNative: (TopDestination) -> Unit = { destination ->
              restoreFocus = false // A new header selection must not inherit a previous page's entry request.
              val target = nativeEntry(destination, nativeVisible, lastTv)
              selectFromNav(target ?: MainSection.MORE)
              presentation = destination.takeIf { it == TopDestination.SPORT || target == null }
          }
          NativeContentEntry(nativeEntryRequest, nativePageKey(activeProfileId, selectedSection, presentation), {
              when (selectedSection) {
                  // ▼ from the TV tab goes straight to the channels (the last one watched or focused);
                  // the collection selector stays one ▲ above them. The grid reports no entry until its
                  // channels have loaded: wait a few frames, then settle for the selector.
                  MainSection.LIVE_TV -> guideEntry?.invoke() == true || (settingsEntryWaits[0]++ >= 8 &&
                      (tvCategoryEntry?.invoke() == true || tryEnterNativeContent()))
                  // ▼ into Profil always lands on the category menu, like Back does. The menu registers its
                  // entry only after the page has composed, which can take longer than the entry's frame
                  // budget; entering the rows meanwhile made the first visit land in the rows and later
                  // visits in the menu. Keep focus on the tab and enter the menu when it registers.
                  MainSection.SETTINGS -> settingsCategoryEntry?.invoke() ?: run { settingsMenuPending[0] = true; true }
                  else -> tryEnterNativeContent()
              }
          }, { restoreFocus = false; runCatching { sidebarFocus.requestFocus() } }, { nativeEntryRequest = 0 })

          NativeTopNavigation(primary, sidebarFocus, { destination ->
              // OK on a tab opens it and keeps focus on the tab, the same for every tab; ▼ enters the page.
              nativeEntryRequest = 0
              activateNative(destination)
          }, { destination ->
              activateNative(destination)
              nativeEntryRequest++
          }, { focusedLayer = ShellLayer.SIDEBAR; tabFocusSeen = true }, utilities = {
              NativeHeaderActions(epgVm, activeProfileId, { selectFromNav(MainSection.EPG) },
                  { selectFromNav(MainSection.SEARCH) },
                  enterNowPlaying.takeIf { playerMode == PlayerMode.MINI || playerMode == PlayerMode.AUDIO })
          }, onEnterUtilityContent = { nativeEntryRequest++ })
          // Screens already redrawn for Stage own the whole canvas.
          val stageScreen = selectedSection in StageSections
          Box(Modifier.weight(1f).fillMaxWidth()) {
          Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    // Home paints its own opaque page over this whole area, so the page colour and the Stage
                    // lights under it are never seen: skipping them saves several screen-sized fills in every
                    // frame Home draws, the first frame at start-up included (roadmap A2f).
                    .then(if (selectedSection == MainSection.HOME && !homeSetupOpen) Modifier else Modifier
                        // Transparent while Glass is on, so the picture or the Stage page shows through the gaps
                        // between the panels; the page colour otherwise.
                        .background(shellBase)
                        // The Stage page, across the whole width — under a docked rail's reserve too.
                        // Over a picture it draws only the Accent light; the picture shows through.
                        .stageBackground(tv.own.owntv.ui.theme.stageAccent.accent)),
            ) {
                // Live TV's view (List / Guide), and how a guide — the TV Guide or Live TV's Guide view —
                // starts a channel or an archive programme: through LiveViewModel, the one live path.
                val guidePlayChannel: (ChannelEntity, List<ChannelEntity>, tv.own.owntv.core.live.LiveKey) -> Unit = { ch, channels, _ ->
                    restoreFocus = false
                    scope.launch { if (liveVm.watchFromGuideAsync(ch, channels) == LiveViewModel.HomePlayback.IN_APP) openFullscreen(MainSection.LIVE_TV) }
                }
                val guidePlayCatchup: (ChannelEntity, tv.own.owntv.core.database.entity.EpgProgrammeEntity) -> Unit = { ch, prog ->
                    restoreFocus = false
                    liveVm.playCatchupProgramme(ch, prog)
                    zapSource = MainSection.LIVE_TV
                    homeVm.stopPreview()
                    if (playerMode != PlayerMode.MINI) playerMode = PlayerMode.FULLSCREEN
                }
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth()
                        .then(
                            // The floating rail sits over the content, so the content starts at the screen
                            // edge (or beside a docked rail).
                            Modifier
                                .padding(
                                    start = 0.dp,
                                    top = if (stageScreen) 0.dp else tv.own.owntv.features.shell.components.StageContentTop,
                                )
                                .nativeContentNavigation(sidebarFocus, contentFocusManager)
                                .focusRequester(contentAreaFocus)
                                .focusRestorer()
                                .focusGroup(),
                        ),
                ) {
                    pageStateHolder.SaveableStateProvider(nativePageKey(activeProfileId, selectedSection, presentation)) {
                    when {
                        presentation == TopDestination.SPORT || selectedSection == MainSection.SPORTS -> tv.own.owntv.features.home.NativeSportScreen(
                            liveVm, homeVm, activeProfileId, playerMode == PlayerMode.NONE,
                            { channel, favorites -> scope.launch {
                                when (liveVm.requestLivePlayback(channel.id, favorites, tv.own.owntv.player.LiveEntryOrigin.SPORT, channel)) {
                                    LiveViewModel.HomePlayback.IN_APP -> openFullscreen(MainSection.LIVE_TV)
                                    LiveViewModel.HomePlayback.EXTERNAL -> Unit
                                    LiveViewModel.HomePlayback.UNAVAILABLE, LiveViewModel.HomePlayback.SUPERSEDED -> Unit
                                }
                            } },
                            { openHomeSources = true; onSelectSection(MainSection.SETTINGS) },
                            { settingsFromHome = false; minTvSettingsStart = it; onSelectSection(MainSection.SETTINGS) },
                            { sportEntry = it }, onChildFocused = { focusedLayer = ShellLayer.CONTENT }, modifier = Modifier.fillMaxSize(),
                            onHeader = { runCatching { sidebarFocus.requestFocus() } },
                            restoreAfterPlayback = sportPlaybackReturn.pending, onPlaybackReturnFinished = { sportPlaybackReturn.cancel(); restoreFocus = false })
                        presentation != null -> Column(Modifier.padding(64.mpx)) {
                            Text(stringResource(R.string.mintv_nav_unavailable), style = tv.own.owntv.ui.theme.stageText(28, 600))
                            tv.own.owntv.ui.stage.StagePill(stringResource(R.string.settings_title), { onSelectSection(MainSection.SETTINGS) })
                        }
                        // Plan Z — the hub the rail's last item now opens. Settings is a row in it.
                        selectedSection == MainSection.MORE -> tv.own.owntv.features.more.MoreScreen(
                            nativeLibrary = true,
                            profileName = profileName.ifBlank { stringResource(R.string.common_own_tv_user) },
                            playlistLabel = playlistLabel,
                            avatarId = avatarId,
                            avatarPath = avatarPath,
                            onSwitchProfile = onSwitchProfile,
                            onPickAvatar = { showAvatarPicker = true },
                            onOpenSettings = { group, search ->
                                settingsFromHome = false
                                settingsStart = tv.own.owntv.features.shell.components.SettingsStart(group, search)
                                onSelectSection(MainSection.SETTINGS)
                            },
                            // The same paths Home uses, so the engine ladder, resume and Continue all apply.
                            onPlayChannel = { id -> scope.launch { if (liveVm.ensurePlayingByIdAsync(id)) openFullscreen(MainSection.LIVE_TV) } },
                            onPlayMovie = { id, pos -> scope.launch { if (movieVm.playByIdAsync(id, pos) && !movieVm.externalPlayerOn.value) openFullscreen(MainSection.MOVIES) } },
                            onPlayEpisode = { seriesId, epId, pos -> scope.launch { if (seriesVm.playFromHomeAsync(seriesId, epId, pos) && !seriesVm.externalPlayerOn.value) openFullscreen(MainSection.SERIES) } },
                            onOpenSeries = { id -> seriesVm.openSeriesById(id); restoreFocus = true; onSelectSection(MainSection.SERIES) },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            onEntryHook = { moreEntry = it },
                            restoreFocus = restoreFocus,
                            onRestored = { restoreFocus = false },
                            modifier = Modifier
                                .fillMaxSize()
                                .onFocusChanged { if (it.hasFocus) focusedLayer = ShellLayer.CONTENT }
                                .focusGroup(),
                        )

                        selectedSection == MainSection.SETTINGS -> tv.own.owntv.features.settings.lock.SettingsPinGate(onDismiss = { settingsStart = null; openEpgAdd = false; restoreFocus = true; onSelectSection(shellVm.sectionToLeaveLockedSettings()) }) { SettingsScreen(
                            themeMode = themeMode,
                            uiZoomPercent = uiZoomPercent,
                            onSetZoom = onSetZoom,
                            fontCustomization = fontCustomization,
                            onSetFontCustomization = onSetFontCustomization,
                            onOpenPlaylist = { /* Phase 6: open setup/playlist */ },
                            onCategoryEntryHook = { settingsCategoryEntry = it },
                            onTvFullscreen = { openFullscreen(MainSection.LIVE_TV) },
                            onGuide = { selectFromNav(MainSection.EPG) },
                            onLibrary = { selectFromNav(MainSection.MORE) },
                            onDownloads = { selectFromNav(MainSection.DOWNLOADS) },
                            onSwitchProfile = onSwitchProfile,
                            reserveStatusHeader = playerMode == PlayerMode.MINI || playerMode == PlayerMode.AUDIO,
                            // Settings is reached through More now, so Back out of its root goes
                            // back there rather than to the rail — one level out, not two.
                            onBack = { restoreFocus = false; runCatching { sidebarFocus.requestFocus() } },
                            openEpgAdd = openEpgAdd,
                            openSources = openHomeSources,
                            onSourcesConsumed = { openHomeSources = false },
                            onEpgAddConsumed = { openEpgAdd = false },
                            minTvStart = minTvSettingsStart,
                            onMinTvStartConsumed = { minTvSettingsStart = null },
                            start = settingsStart,
                            onStartConsumed = { settingsStart = null },
                            onOpenSportsTeam = { t ->
                                sportsMatchRequests.pendingTeam.value = t
                                onSelectSection(MainSection.SPORTS)
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .onFocusChanged { if (it.hasFocus) focusedLayer = ShellLayer.CONTENT }
                                .focusGroup(),
                        ) }

                        selectedSection == MainSection.HOME -> {
                            if (homeSetupOpen && activeProfileId != null) tv.own.owntv.features.setup.Onboarding(
                                firstRun = false, minTvProfileId = activeProfileId,
                                onDone = { id ->
                                    homeSetupOpen = false
                                    if (id == null) onSwitchProfile() // A restore never authenticates its profiles.
                                },
                                onCancel = { homeSetupOpen = false },
                            ) else MinTvContentHome(
                            vm = homeVm,
                            liveVm = liveVm,
                            activeProfileId = activeProfileId,
                            previewEnabled = playerMode == PlayerMode.NONE,
                            onPlayChannel = { channel, favorites ->
                                homeTuneJob?.cancel()
                                liveVm.homePreview.beginPromotion()
                                homeTuneJob = scope.launch {
                                    when (liveVm.playHomeChannel(channel.id, favorites, channel)) {
                                        LiveViewModel.HomePlayback.IN_APP -> openFullscreen(MainSection.LIVE_TV)
                                        LiveViewModel.HomePlayback.EXTERNAL -> liveVm.homePreview.endPromotion()
                                        LiveViewModel.HomePlayback.UNAVAILABLE -> liveVm.homePreview.endPromotion()
                                        LiveViewModel.HomePlayback.SUPERSEDED -> Unit
                                    }
                                }
                            },
                            onPauseOrDispose = {
                                if (playerMode == PlayerMode.NONE) {
                                    homeTuneJob?.cancel()
                                    liveVm.homePreview.cancelPendingPromotion()
                                }
                            },
                            onLiveTv = { onSelectSection(MainSection.LIVE_TV) },
                            onGuide = { onSelectSection(MainSection.EPG) },
                            onOpenSeries = { id -> seriesVm.openSeriesById(id); onSelectSection(MainSection.SERIES) },
                            onOpenMovie = { card -> movieVm.requestDetails(card); onSelectSection(MainSection.MOVIES) },
                            onPlayMovie = { id, pos -> scope.launch { if (movieVm.playByIdAsync(id, pos) && !movieVm.externalPlayerOn.value) openFullscreen(MainSection.MOVIES) } },
                            onPlayEpisode = { seriesId, epId, pos -> scope.launch { if (seriesVm.playFromHomeAsync(seriesId, epId, pos) && !seriesVm.externalPlayerOn.value) openFullscreen(MainSection.SERIES) } },
                            onSources = {
                                homeSetupOpen = true
                            },
                            onManageSources = { settingsFromHome = true; openHomeSources = true; onSelectSection(MainSection.SETTINGS) },
                            onOpenSettings = { destination ->
                                settingsFromHome = true; minTvSettingsStart = destination; onSelectSection(MainSection.SETTINGS)
                            },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            restoreFocus = restoreFocus,
                            onRestored = { restoreFocus = false },
                            firstRowFocusRequester = homeFirstRowFocus,
                            onEntryHook = { homeEntry = it },
                            onHeader = { runCatching { sidebarFocus.requestFocus() } },
                            contentStart = 64.mpx,
                            reservedTop = 24.mpx,
                            statusWidth = homeStatusWidth,
                            modifier = Modifier.fillMaxSize(),
                        ) }

                        selectedSection == MainSection.SEARCH -> SearchScreen(
                            vm = searchVm,
                            liveVm = liveVm,
                            previewEnabled = playerMode == PlayerMode.NONE,
                            // OK on a result goes to it and Back comes back here once
                            // (searchReturn). The series page is the same SeriesViewModel the Series
                            // section shows; a channel or movie is revealed in its own category.
                            onOpenSeries = { series ->
                                seriesVm.openSeries(series)
                                searchReturn = MainSection.SERIES
                                onSelectSection(MainSection.SERIES)
                            },
                            onGoToChannel = { ch ->
                                restoreFocus = false
                                liveVm.revealInGrid(ch)
                                searchReturn = MainSection.LIVE_TV
                                onSelectSection(MainSection.LIVE_TV)
                            },
                            onGoToMovie = { movie ->
                                restoreFocus = false
                                movieVm.openFromSearch(movie)
                                searchReturn = MainSection.MOVIES
                                onSelectSection(MainSection.MOVIES)
                            },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            returnToHomeOnBack = trendingSearchActive,
                            onReturnToHome = {
                                trendingSearchActive = false
                                restoreTrendingSearchFocus = true
                                restoreFocus = false
                                onSelectSection(MainSection.HOME)
                            },
                            focusOnOpen = searchTakesFocus,
                            onEntryHook = { searchEntry = it },
                            modifier = Modifier.fillMaxSize(),
                        )

                        // Native TV always shows the Swedish channel grid. An older Stable install
                        // may still store LiveView.GUIDE; that preference must not replace the
                        // focusable native TV screen. The separate EPG section remains available.
                        nativeTvSurface(selectedSection) == NativeTvSurface.CHANNEL_GRID -> LiveScreen(
                            onHeader = { runCatching { sidebarFocus.requestFocus() } },
                            onEntryHook = { guideEntry = it },
                            onCategoryEntryHook = { tvCategoryEntry = it },
                            onFullscreen = { openFullscreen() },
                            onFullscreenMovie = { openFullscreen(MainSection.MOVIES) },
                            onOpenGuide = { selectFromNav(MainSection.EPG) },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            previewEnabled = playerMode == PlayerMode.NONE,
                            restoreFocus = restoreFocus,
                            onRestored = { restoreFocus = false },
                            modifier = Modifier.fillMaxSize(),
                        )

                        selectedSection in listOf(MainSection.MOVIES, MainSection.SERIES) && searchReturn == null ->
                            tv.own.owntv.features.home.NativeVodHost(activeProfileId, selectedSection, playerMode == PlayerMode.NONE,
                                movieVm, seriesVm, { onSelectSection(it) }, { openFullscreen(it) },
                                { focusedLayer = ShellLayer.CONTENT }, { runCatching { sidebarFocus.requestFocus() } },
                                { vodEntry = it }, { selectFromNav(MainSection.SEARCH) }, Modifier.fillMaxSize(),
                                onGoToChannel = { ch ->
                                    restoreFocus = false
                                    liveVm.revealInGrid(ch)
                                    onSelectSection(MainSection.LIVE_TV)
                                })

                        selectedSection == MainSection.MOVIES -> MoviesScreen(
                            onFullscreen = { openFullscreen() },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            restoreFocus = restoreFocus,
                            onRestored = { restoreFocus = false },
                            onEntryHook = { vodEntry = it },
                            modifier = Modifier.fillMaxSize(),
                        )

                        selectedSection == MainSection.SERIES -> SeriesScreen(
                            onFullscreen = { openFullscreen() },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            restoreFocus = restoreFocus,
                            onRestored = { restoreFocus = false },
                            onEntryHook = { vodEntry = it },
                            onGoToChannel = { ch ->
                                restoreFocus = false
                                liveVm.revealInGrid(ch)
                                onSelectSection(MainSection.LIVE_TV)
                            },
                            modifier = Modifier.fillMaxSize(),
                        )

                        selectedSection == MainSection.DOWNLOADS -> DownloadsScreen(
                            onFullscreen = { openFullscreen() },
                            onChildFocused = { focusedLayer = ShellLayer.CONTENT },
                            onOpenGuide = { onSelectSection(MainSection.EPG) },
                            restoreFocus = restoreFocus,
                            onRestored = { restoreFocus = false },
                            onEntryHook = { downloadsEntry = it },
                            contentStart = 64.mpx,
                            modifier = Modifier.fillMaxSize(),
                        )

                        nativeTvSurface(selectedSection) == NativeTvSurface.PROGRAMME_GUIDE -> EpgScreen(
                            onFullscreen = { openFullscreen() },
                            onFullscreenMovie = { openFullscreen(MainSection.MOVIES) },
                            onPlayChannel = guidePlayChannel,
                            onPlayCatchup = guidePlayCatchup,
                            previewEnabled = playerMode == PlayerMode.NONE,
                            onEntryHook = { guideEntry = it },
                            onAddEpg = { openEpgAdd = true; onSelectSection(MainSection.SETTINGS) },
                            restoreFocus = restoreFocus,
                            onRestored = { restoreFocus = false },
                            modifier = Modifier
                                .fillMaxSize()
                                .onFocusChanged { if (it.hasFocus) focusedLayer = ShellLayer.CONTENT }
                                .focusGroup(),
                        )

                    }
                    }
                }
            }
          }
            if ((primary == TopDestination.PROFILE && selectedSection != MainSection.SETTINGS) || playerMode == PlayerMode.MINI || playerMode == PlayerMode.AUDIO)
            tv.own.owntv.features.shell.components.StageStatusCluster(
                // Not on Sports: its header runs to the top right, and in a long language the pill
                // covered its tabs.
                continuePill = continueTarget?.takeIf { selectedSection != MainSection.SPORTS }?.let { target ->
                    val live = target.kind == tv.own.owntv.features.home.ContinueKind.LIVE
                    tv.own.owntv.features.shell.components.ContinuePill(
                        icon = if (live) OwnTVIcon.LIVE_TV else OwnTVIcon.PLAY,
                        iconFilled = !live,
                        action = stringResource(
                            when (target.action) {
                                tv.own.owntv.features.home.ContinueAction.RESUME -> R.string.content_action_resume
                                tv.own.owntv.features.home.ContinueAction.PLAY -> R.string.content_action_play
                                tv.own.owntv.features.home.ContinueAction.NEXT_UP -> R.string.content_action_next_episode
                                tv.own.owntv.features.home.ContinueAction.LAST_CHANNEL -> R.string.content_action_last_channel
                            },
                        ),
                        title = target.name,
                        onClick = continueLastWatched,
                        onLongClick = tv.own.owntv.features.home.holdAction(tv.own.owntv.features.home.ContinueRemoval.target(target) != null, target, openContinueChipMenu),
                    )
                },
                audioBar = audioBarContent,
                playlistLabel = playlistLabel,
                playlistInteractive = playlists.size > 1,
                onPlaylistClick = { showPlaylistPicker = true },
                // Out of reach from deep in a list: from the rail or on Home only.
                pillsFocusable = focusedLayer == ShellLayer.SIDEBAR || clusterFocused || selectedSection == MainSection.HOME,
                weatherInfo = weatherInfo,
                weatherFahrenheit = weatherFahrenheit,
                clockColors = clockColors,
                playlistDownFocusRequester = homeFirstRowFocus.takeIf { selectedSection == MainSection.HOME },
                onPlaylistPillBounds = { playlistPillBounds = it },
                topInset = if (primary == TopDestination.HOME) 8.mpx else 34.mpx,
                modifier = Modifier.align(Alignment.TopEnd).onSizeChanged {
                    homeStatusHeight = with(statusDensity) { it.height.toDp() }
                    homeStatusWidth = with(statusDensity) { it.width.toDp() }
                }
                    .onFocusChanged { clusterFocused = it.hasFocus }.focusGroup(),
            )

          }
        }
        // The solid-mode wizard aura is deliberately drawn after the opaque browse surfaces so it
        // remains visible, exactly like the approved concept. It never intercepts input; fullscreen
        // video and glass mode skip it entirely. Global Animations Off also freezes the slow pulse.
        SolidAmbientBackdrop(
            glowEnabled = ambientGlowEnabled,
            pulseEnabled = ambientGlowPulse && shellAnimationLevel != tv.own.owntv.core.theme.AnimationLevel.OFF,
            modifier = Modifier.fillMaxSize(),
        )
      }

      // Unobtrusive background-sync pill (bottom middle): visible while any catalog sync runs —
      // backgrounded first import, remainder worker, auto refresh — but never over fullscreen video.
      if (playerMode != PlayerMode.FULLSCREEN) {
          tv.own.owntv.features.shell.components.SyncStatusPill(modifier = Modifier.align(Alignment.BottomCenter))
      }

      // Player surface — hoisted so it persists across fullscreen <-> mini (same call site = the
      // SurfaceView isn't recreated when docking/expanding, so playback never blips). NOT composed in
      // AUDIO mode: there's no video surface — audio plays and the top-bar now-playing bar drives it.
      // Multiview draws over everything, including the player it grew out of, and owns its own
      // engines. The player surface below is not composed while it is up: its stream was stopped when
      // the grid opened, so there is nothing behind the tiles to keep alive.
      multiview?.let { grid ->
          tv.own.owntv.features.multiview.MultiviewScreen(
              state = grid,
              // Categories first, then that category's channels. The player's overlay starts at the
              // channels because it already has one playing and its category is the obvious place to
              // look; an empty tile has no such context, and a flat list of every channel across
              // every playlist is tens of thousands of rows to scroll.
              onPickChannel = { tile -> multiviewPickFor = tile; liveVm.showCategories() },
              onFullscreen = { channel ->
                  grid.releaseAll()
                  multiview = null
                  multiviewPickFor = null
                  scope.launch { if (liveVm.watchFullscreenAsync(channel, emptyList(), tv.own.owntv.player.LiveEntryOrigin.MULTIVIEW) == LiveViewModel.HomePlayback.IN_APP) openFullscreen(MainSection.LIVE_TV) }
              },
              // Leaving the grid leaves *playback*, by design.
              //
              // It used to promote the focused tile to full screen, which is what the plan asked for.
              // In use that is wrong twice over: a grid of four is put away by someone who has
              // finished watching, and being handed one of the four full screen means a stream is
              // still running and still costing a connection when the user believes they closed
              // everything. Back now lands on the Live TV list, with nothing playing.
              onExit = {
                  grid.releaseAll()
                  multiview = null
                  multiviewPickFor = null
                  exitPlayer()
              },
              modifier = Modifier.fillMaxSize(),
          )
          // Filling a tile reuses the very list the Live screen and the in-player overlay use, so the
          // categories, ordering and hidden channels can never disagree between them.
          multiviewPickFor?.let { tile ->
              if (showCategoryBrowser) {
                  // Step one, and where the picker always starts: every Live TV category across every
                  // playlist, so a tile can be filled from a playlist the user was not browsing —
                  // which is the whole point of the grid. Back here leaves the picker entirely.
                  tv.own.owntv.features.shell.components.CategoryBrowserOverlay(
                      railItems = browserRailItems,
                      railCounts = browserRailCounts,
                      currentKey = grid.tiles.getOrNull(tile)?.channel?.categoryId?.let { tv.own.owntv.core.live.LiveKey.Folder(it) },
                      onSelect = { key -> liveVm.loadChannelsForCategory(key) },
                      onDismiss = { liveVm.hideCategoryBrowser(); multiviewPickFor = null },
                      modifier = Modifier.fillMaxSize(),
                  )
              } else if (zapChannels.isNotEmpty()) {
                  tv.own.owntv.features.shell.components.ChannelListOverlay(
                      channels = zapChannels,
                      currentId = grid.tiles.getOrNull(tile)?.channel?.id,
                      title = zapOverlayTitle,
                      showNumbers = directTuneEnabled,
                      nowProgrammes = overlayProgrammes,
                      favoriteIds = overlayFavoriteIds,
                      playlistMarks = overlayPlaylistMarks,
                      alignEnd = true,
                      // Step two: that category's channels. Back goes up to the categories rather than
                      // out, so a wrong turn costs one press instead of starting again.
                      onOpenCategories = { liveVm.showCategories() },
                      onSelect = { grid.fill(tile, it); multiviewPickFor = null },
                      onDismiss = { liveVm.showCategories() },
                      modifier = Modifier.fillMaxSize(),
                  )
              } else {
                  // A category that turns out to be empty must not leave the picker with nothing
                  // drawn: Back would fall past it to the grid's own handler and close Multiview
                  // altogether. Go back to the categories instead, which is where the user was.
                  LaunchedEffect(Unit) { liveVm.showCategories() }
              }
          }
      }

      if (multiview == null && (playerMode == PlayerMode.FULLSCREEN || playerMode == PlayerMode.MINI)) {
        val isFull = playerMode == PlayerMode.FULLSCREEN
        Box(
            modifier = (if (isFull || inPip) {
                Modifier.fillMaxSize().background(Color.Black)
            } else {
                // Dynamic docked size/position: a screen-width fraction at the chosen corner/edge, so it
                // scales with the panel + UI zoom (never a fixed-size box).
                Modifier.align(miniPos.alignment).padding(24.dp)
                    .fillMaxWidth(tv.own.owntv.core.player.MiniPlayerSize.fraction(miniSizePct)).aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(14.dp)).background(Color.Black)
            }).then(pipSource),
        ) {
            // "Promote Preview": a Live channel playing on ExoPlayer renders the ExoPlayer surface — in BOTH
            // full-screen AND the docked mini-player (same call site = the surface persists across dock/
            // expand, so playback never blips). Everything else (mpv) renders mpv's surface.
            if (liveOnExo) {
                tv.own.owntv.player.ExoPreviewSurface(
                    engine = liveVm.previewEngine, modifier = Modifier.fillMaxSize(),
                    keepAwake = true, autoFrameRate = isFull && !inPip && autoFrameRateLive,
                )
            } else {
                MpvVideoSurface(
                    player = player, modifier = Modifier.fillMaxSize(),
                    autoFrameRateFilms = isFull && !inPip && autoFrameRateFilms,
                    autoFrameRateLive = isFull && !inPip && autoFrameRateLive,
                    afrMatchResolution = afrMatchResolution, afrHoldSecs = afrPauseSecs,
                )
            }
            // The item has no video track of its own (a radio channel, a music-only "movie"). Playing it is
            // correct — but a black screen with sound reads as a broken player, so name what is happening.
            // Read from whichever engine is on screen; only ever composed when there is no video to lose.
            val audioOnlyMedia by if (liveOnExo) {
                liveVm.previewEngine.audioOnlyMedia.collectAsStateWithLifecycle()
            } else {
                player.audioOnlyMedia.collectAsStateWithLifecycle()
            }
            if (audioOnlyMedia && !inPip) {
                tv.own.owntv.player.AudioOnlyBadge(modifier = Modifier.fillMaxSize(), compact = !isFull)
            }
            // Direct render mode: mpv can't draw subtitles on the decoder-owned surface — the app does.
            // Also drawn docked: the mini-player is a real watching mode for a subtitled film, and
            // dropping the only line of dialogue there made subtitles look broken. Scaled to the box.
            if (!liveOnExo && !inPip) {
                tv.own.owntv.player.SubtitleOverlay(
                    player = player, modifier = Modifier.fillMaxSize(),
                    // Tied to the chosen mini size, but nudged up and floored: a strictly proportional
                    // line would be unreadable in the smallest box.
                    sizeScale = if (isFull) 1f else {
                        (tv.own.owntv.core.player.MiniPlayerSize.fraction(miniSizePct) * 1.5f).coerceIn(0.35f, 0.7f)
                    },
                )
            }
            // The switch for what is on screen: Live TV's for a channel, films and series' otherwise.
            val afrLive = liveOnExo || player.isLiveContent
            val autoFrameRate = if (afrLive) autoFrameRateLive else autoFrameRateFilms
            if (isFull && !inPip && !autoFrameRate && !afrPrompted) {
                // Frame rate of whichever engine is on screen. On the mpv side this is what the direct
                // path judders on; on Exo it now survives "Measured stream stats" being off.
                val activeFps by if (liveOnExo) {
                    liveVm.previewEngine.videoFps.collectAsStateWithLifecycle()
                } else {
                    player.videoFps.collectAsStateWithLifecycle()
                }
                tv.own.owntv.player.AutoFrameRatePrompt(
                    fps = activeFps,
                    afrEnabled = autoFrameRate,
                    alreadyPrompted = afrPrompted,
                    // Mark it answered on BOTH paths. Enabling only set the setting, so a user who later
                    // turned Auto frame rate back off was offered the "once ever" suggestion all over again.
                    onEnable = {
                        scope.launch {
                            if (afrLive) settingsRepo.setAutoFrameRateLive(true) else settingsRepo.setAutoFrameRateFilms(true)
                            settingsRepo.setAutoFrameRatePrompted()
                        }
                    },
                    onDismiss = { scope.launch { settingsRepo.setAutoFrameRatePrompted() } },
                )
            }
            if (isFull && !inPip) {
                // Engine state still distinguishes the live edge from catch-up/archive playback for
                // controls such as direct number tuning. It must not gate the physical CH keys below.
                val isLiveStream = liveOnExo || player.isLiveContent
                // Dedicated CH+/CH- belong to a Live TV/catch-up player for its whole lifetime. Do not
                // derive this callback from the active engine or current list readiness: both legitimately
                // go through short false/empty windows during startup and ExoPlayer/mpv handoffs. Browse
                // panels keep their configurable paging because PlayerHud exists only in full-screen here.
                // Kvällens kanal (QA only): the channel's now/next card and "Watch from the start" while its film plays.
                val eveningHud = if (tv.own.owntv.BuildConfig.EVENING_CHANNELS) tv.own.owntv.features.eveningchannel.rememberEveningHud(movieVm, player) else null
                // ...and CH+/CH− zap between the evening channels then (null without a session: unchanged).
                val zap: ((Int) -> Unit)? =
                    if (zapSource == MainSection.LIVE_TV) liveVm::zap else eveningHud?.onZap
                // Live rewind controls apply to a Live-TV channel (live OR its timeshift archive).
                val isLiveChannel = zapSource == MainSection.LIVE_TV
                // ...but NOT to a catch-up archive programme. That's VOD-style playback of a past
                // programme, so it gets the VOD engine toggle (reloads the same archive URL at the same
                // position on the other engine) rather than Live TV's compatibility toggle, which would
                // re-tune the live stream and jump the user to the current programme.
                val isTunedLive = isLiveChannel && !catchupActive
                // Sports Hub: the extras exist only while the playing channel is one of the match's.
                val sportsPlayback = koinInject<tv.own.owntv.features.sports.SportsPlayback>()
                val sportsSession by sportsPlayback.session.collectAsStateWithLifecycle()
                val sportsConfig by settingsRepo.activeSportsConfig.collectAsStateWithLifecycle(tv.own.owntv.core.sports.SportsConfig())
                val matchSession = sportsSession?.takeIf { s -> isTunedLive && s.options.any { it.channel.id == previewChannel?.id } }
                var showOtherChannels by remember { mutableStateOf(false) }
                // Names the catch-up button; the press asks again.
                val archiveHasGuide by produceState(false, previewChannel?.id, catchupActive) {
                    value = catchupActive || previewChannel?.takeIf { it.catchup }?.let { liveVm.hasGuideData(it) } == true
                }
                // "Watch from the start" on every channel with an archive, once the programme on air has run
                // [RESTART_AFTER_MS]: a press rewinds this channel to the programme's start (the same stream
                // swap as "Go back to…", never a second stream) and "Live" returns. Nothing while the start is
                // unknown or older than the archive, and nothing once rewound.
                val nowOnAir by liveVm.nowNext.collectAsStateWithLifecycle()
                val restartFrom by produceState<tv.own.owntv.core.live.CatchupProgrammeStart?>(null, previewChannel?.id, nowOnAir?.now?.startMs, isTunedLive, timeshifted) {
                    value = null
                    if (!isTunedLive || timeshifted || previewChannel?.catchup != true) return@produceState
                    val start = tv.own.owntv.core.coroutines.runCatchingCancellable { liveVm.currentProgrammeStart() }.getOrNull() ?: return@produceState
                    restartWaitMs(start.startMs, System.currentTimeMillis())?.let { kotlinx.coroutines.delay(it) } ?: return@produceState
                    value = start
                }
                var archiveFor by remember { mutableStateOf<tv.own.owntv.core.database.entity.ChannelEntity?>(null) }
                // The programme on screen when the page was opened from an archive replay; null opens on yesterday.
                var archiveFocusMs by remember { mutableStateOf<Long?>(null) }
                var goalToast by remember { mutableStateOf<tv.own.owntv.core.sports.MatchAlert?>(null) }
                LaunchedEffect(isTunedLive) { if (isTunedLive) sportsPlayback.goals().loggingReadFailures("SportsGoals").collect { goalToast = it } }
                LaunchedEffect(goalToast) { if (goalToast != null) { kotlinx.coroutines.delay(GOAL_TOAST_MS); goalToast = null } }
                // A goal elsewhere: play that match's best channel if Find channels already found one,
                // else open its match page, where they can be found.
                val switchToMatch: (tv.own.owntv.core.sports.model.Match) -> Unit = { m ->
                    goalToast = null
                    scope.launch {
                        val options = sportsPlayback.channelsFor(m)
                        val best = options.firstOrNull()
                        if (best == null) {
                            sportsPlayback.pendingMatch.value = m to previewChannel
                            exitPlayer()
                            onSelectSection(MainSection.SPORTS)
                        } else if (liveVm.ensurePlayingByIdAsync(best.channel.id, options.map { it.channel })) {
                            sportsPlayback.start(m, options)
                        }
                    }
                }
                val logicalTrackMemory = koinInject<tv.own.owntv.features.live.LogicalTrackMemory>()
                val appScope = koinInject<kotlinx.coroutines.CoroutineScope>()
                val liveTrackContext by liveVm.homeLibraryContext.collectAsStateWithLifecycle()
                PlayerHud(
                    player = if (liveOnExo) liveVm.previewEngine else mpvEngine, // HUD drives the active engine
                    onBack = exitPlayer,
                    onPip = dockPlayer, // PiP/dock works for live on either engine now
                    onAudioMode = toAudioMode,
                    // The channel-list overlay draws ABOVE the HUD; while it's open the HUD goes inert so
                    // its hide/error focus grabs can't yank D-pad focus off the overlay.
                    inert = showChannelList || showHistoryList || showCategoryBrowser || showSubtitleSearch || showLocalSubPicker || showFolderSubs || showSubFolderPicker || showOtherChannels || archiveFor != null,
                    onChannelUp = zap?.let { z -> { z(-1) } },
                    onChannelDown = zap?.let { z -> { z(1) } },
                    eveningZap = zapSource != MainSection.LIVE_TV && eveningHud?.onZap != null,
                    onOpenChannelList = if (isTunedLive && liveCanZap) { { showChannelList = true } } else null,
                    // Live channels only, and only once Multiview is switched on: the channel on screen
                    // becomes tile 1 and the grid takes over. Everything it needs is already tuned.
                    onMultiview = if (multiviewEnabled && isTunedLive && previewChannel != null) {
                        { multiview = openMultiview(previewChannel, emptyList()) }
                    } else {
                        null
                    },
                    // The button exists only once the setting is on, and only on a live
                    // channel: there is nothing to record off a film that is already a file.
                    // The engine does not come into it. Recording fetches the channel itself rather
                    // than copying the open stream, so it works the same whichever engine is playing.
                    onRecordThis = previewChannel
                        ?.takeIf { recordWatchingEnabled && isTunedLive }
                        ?.let { channel -> { liveVm.togglePlayerRecording(channel) } },
                    recordingThis = playerRecording != null,
                    onOpenHistoryList = if (isTunedLive) { { showHistoryList = true } } else null,
                    onRewindLive = if (isTunedLive && canRewindLive) liveVm::rewindLive else null,
                    onForwardLive = if (isTunedLive) liveVm::forwardLive else null,
                    onGoToLive = if (isTunedLive) liveVm::goToLive else null,
                    onScrubLive = if (isTunedLive && canRewindLive) liveVm::scrubLive else null,
                    // Only collected where there is a timeline to draw them on.
                    liveProgrammes = if (isTunedLive && canRewindLive) timelineProgrammes else emptyList(),
                    liveGaps = liveVm::timeshiftGaps,
                    // "Go back to…" is the provider archive's: a copy saved on this device rewinds with the
                    // bar and the buttons, and must not show a catch-up control on a channel without catch-up.
                    jumpBackOptions = if (isTunedLive && previewChannel?.catchup == true) liveVm::currentJumpOptions else null,
                    onJumpBack = if (isTunedLive && previewChannel?.catchup == true) liveVm::jumpBackTo else null,
                    // False when the channel has no guide: the HUD then opens "Go back to…" as before.
                    onOpenArchive = if ((isTunedLive || catchupActive) && previewChannel?.catchup == true) {
                        {
                            val ch = previewChannel
                            if (ch != null && (catchupActive || liveVm.hasGuideData(ch))) {
                                archiveFocusMs = liveVm.currentCatchupProgrammeStartMs(); archiveFor = ch; true
                            } else false
                        }
                    } else null,
                    catchupOpensArchive = archiveHasGuide,
                    onPreviousChannel = if (isTunedLive && previousLiveChannel != null) liveVm::previousChannel else null,
                    jumpBackWindowSec = if (isTunedLive && previewChannel?.catchup == true) liveVm::currentCatchupWindowSec else null,
                    jumpBackProgrammeStart = if (isTunedLive && previewChannel?.catchup == true) liveVm::currentProgrammeStart else null,
                    // Non-null only while an archive is on screen, so movies, episodes and live TV get
                    // the single real clock and catch-up gets the pair.
                    watchingWallMs = { watchingWallState.value },
                    // "End of programme" only at the live edge: rewound, the programme on air is not the one being watched.
                    sleepProgrammeEndMs = if (isTunedLive && !timeshifted) { { liveVm.nowNext.value?.now?.stopMs } } else null,
                    liveLeftRightRewinds = liveLeftRightRewinds,
                    timeshiftOffsetSec = if (isTunedLive) { { timeshiftOffsetState.value } } else null,
                    onTuneToNumber = if (tv.own.owntv.player.numberKeysTune(directTuneEnabled, playerRemoteOptions) && isTunedLive && isLiveStream && !timeshifted && previewChannel != null) liveVm::tuneByNumber else null,
                    directTuneContextKey = previewChannel?.id ?: 0L,
                    remoteOptions = playerRemoteOptions,
                    // Show the ACTUAL running engine (mpv when pinned OR auto-fallen-back), not just the pin —
                    // otherwise an auto-fallback to mpv still read "EXO". true = on mpv (pill shows MPV, teal).
                    compatMode = if (isTunedLive) !liveOnExo else null,
                    // Hidden while rewound into the archive (same `!timeshifted` rule direct
                    // tune follows above): switching engine restarts the channel at the live edge, which
                    // threw the user out of the rewind with the HUD still counting "behind live".
                    // Also hidden for a protected channel: only ExoPlayer can license it, so the
                    // toggle's other position is not a compatibility choice but a guaranteed failure.
                    // A copy saved on this device is the exception: the other engine re-opens the same copy
                    // at the same moment, so the rewind survives the switch.
                    onToggleCompatMode = if (isTunedLive && (!timeshifted || onLocalCopy) && previewChannel?.drmConfig == null) liveVm::toggleForceMpv else null,
                    // VOD engine toggle (movies/series only — live and catch-up channels keep their own
                    // engine handling above): flip the current item between mpv and ExoPlayer.
                    vodOnExo = if (!isLiveStream && !isTunedLive) vodExoActive else null,
                    onToggleVodEngine = if (!isLiveStream && !isTunedLive) player::toggleVodEngine else null,
                    // ADD SUBTITLES entry: movies/episodes only, and only when the play path set an
                    // item context. Opens the OpenSubtitles search overlay below.
                    // A language picked on a Min TV channel also holds for its other streams (HD/FHD, other source).
                    onTrackPicked = previewChannel?.takeIf { isTunedLive }?.let { channel -> { audio, lang ->
                        val (profile, sources) = liveTrackContext
                        appScope.launch { logicalTrackMemory.share(profile, sources, channel, audio,
                            lang ?: tv.own.owntv.core.player.PlaybackPrefsStore.SUBTITLES_OFF) }
                    } },
                    onSearchSubtitles = if (!isLiveStream && !isLiveChannel && subtitleContext != null) {
                        { showSubtitleSearch = true }
                    } else null,
                    // Local subtitle file: same movie/episode gating, no account needed.
                    onSelectLocalSubtitle = if (!isLiveStream && !isLiveChannel && subtitleContext != null) {
                        { showLocalSubPicker = true }
                    } else null,
                    // Subtitles from the chosen folder: the folder browser first while none is chosen.
                    onFindSubtitleInFolder = if (!isLiveStream && !isLiveChannel && subtitleContext != null) {
                        { if (subtitleFolder == null) showSubFolderPicker = true else showFolderSubs = true }
                    } else null,
                    // In-stream favorite toggle for the current channel/movie/series.
                    favorite = favActive,
                    onToggleFavorite = favToggle,
                    // The zap banner's now/next. Collected inside the slot, so only the banner redraws.
                    zapGuide = if (isLiveChannel) {
                        {
                            val guide by liveVm.zapGuide.collectAsStateWithLifecycle()
                            tv.own.owntv.features.shell.components.ZapGuideLines(guide)
                        }
                    } else null,
                    zapChannel = if (isLiveChannel) {
                        previewChannel?.let { tv.own.owntv.player.DirectTuneChannelInfo(it.number, it.name, it.logoUrl) }
                    } else null,
                    // Guide card for the playing channel (nowNext follows previewChannel = what's playing).
                    liveEpgCard = if (isLiveChannel) {
                        {
                            val epg by liveVm.nowNext.collectAsStateWithLifecycle()
                            val archiveEpg by liveVm.archiveNowNext.collectAsStateWithLifecycle()
                            val watching by liveVm.watchingWallMs.collectAsStateWithLifecycle()
                            // Stacked: what was on air at the replayed moment, then what is on air now.
                            // The live row is dimmed while an archive plays — it is context, not the
                            // thing being watched — and returns to full strength back at the live edge.
                            androidx.compose.foundation.layout.Column(
                                horizontalAlignment = androidx.compose.ui.Alignment.End,
                                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(7.dp),
                            ) {
                                if (watching != null) {
                                    tv.own.owntv.features.shell.components.LiveEpgCard(
                                        epg = archiveEpg,
                                        variant = tv.own.owntv.features.shell.components.EpgCardVariant.ARCHIVE,
                                        atMs = watching,
                                    )
                                }
                                tv.own.owntv.features.shell.components.LiveEpgCard(
                                    epg = epg,
                                    modifier = if (watching == null) Modifier else Modifier.alpha(0.55f),
                                )
                            }
                        }
                    } else null,
                    matchLine = matchSession?.takeIf { sportsConfig.scoreInInfoBar }?.let { s ->
                        { tv.own.owntv.features.sports.MatchScoreLine(sportsPlayback, s.match, sportsConfig.spoilerFree) }
                    },
                    onOtherChannels = matchSession?.takeIf { it.options.size > 1 }?.let { { showOtherChannels = true } },
                    otherChannelsCount = (matchSession?.options?.size ?: 1) - 1,
                    onToastOk = goalToast?.let { a -> { switchToMatch(a.match) } },
                    // The channel's other versions, read when the button is pressed; a pick is an
                    // ordinary tune, the same as picking it in the channel list.
                    sources = previewChannel?.takeIf { isTunedLive }?.let { ch ->
                        tv.own.owntv.features.live.reliableSources(
                            tv.own.owntv.player.HudSources(load = { channelVersions.of(ch) }, playingId = ch.id, onPick = liveVm::ensurePlaying),
                            channelReliability,
                        )
                    },
                    vodInfoCard = eveningHud?.card,
                    onWatchFromStart = eveningHud?.onFromStart ?: restartFrom?.let { start ->
                        { liveVm.jumpBackTo(start.offsetSec(System.currentTimeMillis())) }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                goalToast?.let { a ->
                    tv.own.owntv.features.sports.GoalToast(a, Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(top = 45.mpx, end = 60.mpx))
                }
                // Lärd introhoppning (prototype, QA build): a series' intro, once learned, skips itself.
                tv.own.owntv.player.IntroSkipper(
                    player = player,
                    modifier = Modifier.align(androidx.compose.ui.Alignment.TopStart).padding(top = 100.mpx, start = 60.mpx),
                )
                // Osynlig reservström (prototype, QA build): a failed stream moves to the channel's twin.
                tv.own.owntv.features.live.ReserveStreamSwitcher(
                    // The engine on screen: live plays on ExoPlayer by default, and mpv's flows say nothing then.
                    player = if (liveOnExo) liveVm.previewEngine else mpvEngine, channel = previewChannel, tunedLive = isTunedLive,
                    versions = { ch -> channelVersions.of(ch).map { it.channel } }, tune = liveVm::ensurePlaying,
                    frozen = liveVm.previewEngine.frozenPictures,
                    modifier = Modifier.align(androidx.compose.ui.Alignment.TopStart).padding(top = 45.mpx, start = 60.mpx),
                )
                archiveFor?.let { ch ->
                    tv.own.owntv.features.epg.ProgrammeDayPage(
                        vm = epgVm,
                        channel = ch,
                        focusStartMs = archiveFocusMs,
                        startDay = -1,
                        onWatch = { if (timeshifted || catchupActive) liveVm.goToLive() },
                        onPlayFromStart = { p -> liveVm.playCatchupProgramme(ch, p) },
                        onDismiss = { archiveFor = null },
                    )
                }
                if (showOtherChannels) {
                    val s = matchSession
                    if (s == null) showOtherChannels = false
                    else tv.own.owntv.features.sports.OtherChannelsPanel(
                        session = s,
                        playingId = previewChannel?.id,
                        onSwitch = { session, i -> liveVm.ensurePlaying(session.options[i].channel); showOtherChannels = false },
                        onDismiss = { showOtherChannels = false },
                    )
                }
                // OpenSubtitles search overlay (movies/episodes) — drawn above the HUD; the HUD is inert
                // while it's open so the D-pad stays on the overlay.
                if (showSubtitleSearch) {
                    tv.own.owntv.features.subtitles.SubtitleSearchScreen(
                        onDismiss = { showSubtitleSearch = false },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // Local subtitle-file picker — hosted in a Dialog window, so D-pad focus
                // can't fall through to the HUD behind; picking imports a managed UTF-8 copy and
                // attaches it live to whichever engine is playing.
                if (showLocalSubPicker) {
                    tv.own.owntv.ui.components.StorageBrowser(
                        title = stringResource(R.string.content_subtitle_select_file),
                        mode = tv.own.owntv.ui.components.BrowseMode.FILE,
                        fileExtensions = setOf("srt", "ass", "ssa", "vtt", "webvtt"),
                        onPick = { file ->
                            showLocalSubPicker = false
                            scope.launch {
                                runCatching { subtitleController.applyLocal(file) }
                                    .onFailure { e ->
                                        localSubToast.show(e.message ?: subtitleLoadFailed)
                                    }
                            }
                        },
                        onDismiss = { showLocalSubPicker = false },
                    )
                }
                if (showFolderSubs) {
                    tv.own.owntv.features.subtitles.FolderSubtitleScreen(
                        onChangeFolder = { showFolderSubs = false; showSubFolderPicker = true },
                        onFailed = { localSubToast.show(subtitleLoadFailed) },
                        onDismiss = { showFolderSubs = false },
                    )
                }
                if (showSubFolderPicker) {
                    tv.own.owntv.ui.components.StorageBrowser(
                        title = stringResource(R.string.player_subtitle_folder_choose),
                        mode = tv.own.owntv.ui.components.BrowseMode.FOLDER,
                        onPick = { dir ->
                            showSubFolderPicker = false
                            scope.launch {
                                settingsRepo.setSubtitleFolder(dir.absolutePath)
                                showFolderSubs = true
                            }
                        },
                        onDismiss = { showSubFolderPicker = false },
                    )
                }
                tv.own.owntv.ui.components.InAppToast(localSubToast)
                // Programme reminders: when one comes up, ask to switch, switch, or only say so (the
                // Programme reminders setting) — over whatever is on screen, the player included.
                val reminderManager = koinInject<tv.own.owntv.core.reminder.ReminderManager>()
                val reminderMode by settingsRepo.reminderMode.collectAsStateWithLifecycle(tv.own.owntv.core.settings.SettingsRepository.ReminderMode.ASK)
                val dueReminder = rememberDueReminder(activeProfileId)
                val watchReminder: (tv.own.owntv.core.database.entity.ReminderEntity) -> Unit = { r ->
                    scope.launch {
                        reminderManager.dismiss(r.id)
                        if (liveVm.ensurePlayingByIdAsync(r.channelId)) openFullscreen(MainSection.LIVE_TV)
                    }
                }
                val reminderText = dueReminder?.let { listOf(it.title, tv.own.owntv.features.epg.reminderEyebrow(it)).joinToString(" · ") }
                LaunchedEffect(dueReminder?.id, reminderMode) {
                    val r = dueReminder ?: return@LaunchedEffect
                    when (reminderMode) {
                        tv.own.owntv.core.settings.SettingsRepository.ReminderMode.SWITCH -> watchReminder(r)
                        tv.own.owntv.core.settings.SettingsRepository.ReminderMode.NOTIFY -> {
                            reminderText?.let(localSubToast::show)
                            reminderManager.dismiss(r.id)
                        }
                        tv.own.owntv.core.settings.SettingsRepository.ReminderMode.ASK -> Unit
                    }
                }
                if (dueReminder != null && reminderMode == tv.own.owntv.core.settings.SettingsRepository.ReminderMode.ASK) {
                    tv.own.owntv.features.epg.ReminderPrompt(
                        reminder = dueReminder,
                        onWatch = { watchReminder(dueReminder) },
                        onDismiss = { scope.launch { reminderManager.dismiss(dueReminder.id) } },
                    )
                }
                // A catch-up pick that could not be resolved. Raised from Live TV wherever an archive
                // URL comes back null — "Watch from start", "Go back to…" and the external hand-off —
                // all of which used to fail in complete silence.
                val catchupUnavailable = stringResource(R.string.content_epg_catchup_unavailable)
                LaunchedEffect(liveVm) {
                    liveVm.catchupUnavailable.collect { localSubToast.show(catchupUnavailable) }
                }
                // Back on a channel whose saved copy was kept: continue from there, or stay live.
                val timeshiftResumeAt by liveVm.timeshiftResumeAt.collectAsStateWithLifecycle()
                if (isFull && timeshiftResumeAt != null) {
                    tv.own.owntv.ui.components.TimeshiftResumeDialog(
                        onResume = liveVm::resumeTimeshift,
                        onGoLive = liveVm::dismissTimeshiftResume,
                    )
                }
                // Left — the playing channel's own provider category.
                if (showChannelList && isLiveChannel) {
                    if (showCategoryBrowser) {
                        // Second Left — every Live TV category beside the chosen one's channels. Back
                        // closes both panes and the list with them.
                        tv.own.owntv.features.shell.components.ChannelBrowserOverlay(
                            railItems = browserRailItems,
                            railCounts = browserRailCounts,
                            shownKey = peekKey,
                            channels = peekChannels,
                            channelsTitle = peekTitle,
                            playingId = previewChannel?.id,
                            entryChannelId = liveVm::peekEntryChannel,
                            onPickCategory = liveVm::peekCategory,
                            onFocusChannel = { liveVm.rememberPeekFocus(it.id) },
                            onWatch = { liveVm.watchFromPeek(it); showChannelList = false },
                            onDismiss = { liveVm.hideCategoryBrowser(); showChannelList = false },
                            nowPlaying = overlayNowPlaying,
                            nowProgrammes = overlayProgrammes,
                            favoriteIds = overlayFavoriteIds,
                            playlistMarks = overlayPlaylistMarks,
                            showNumbers = directTuneEnabled,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else if (zapChannels.isNotEmpty()) {
                        // First Left — the channels of the current category. A browsed-to category may
                        // hold a single channel, so this renders for any non-empty list.
                        tv.own.owntv.features.shell.components.ChannelListOverlay(
                            channels = zapChannels,
                            currentId = previewChannel?.id,
                            nowPlaying = overlayNowPlaying,
                            nowProgrammes = overlayProgrammes,
                            favoriteIds = overlayFavoriteIds,
                            playlistMarks = overlayPlaylistMarks,
                            title = zapOverlayTitle,
                            showNumbers = directTuneEnabled,
                            onSelect = { liveVm.ensurePlaying(it); showChannelList = false },
                            onDismiss = { showChannelList = false },
                            onOpenCategories = { liveVm.openChannelBrowser() },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                // Right — recently watched, to hop straight back to the previous channel.
                val historyShown = historyOverlay(showHistoryList && isLiveChannel, historyRead?.let { if (it < 0) it else historyChannels.size })
                if (historyShown == HistoryOverlay.EMPTY || historyShown == HistoryOverlay.READ_FAILED) {
                    HistoryStatePopup(
                        failed = historyShown == HistoryOverlay.READ_FAILED,
                        onRetry = { historyAttempt++ },
                        onDismiss = { showHistoryList = false },
                    )
                }
                if (historyShown == HistoryOverlay.LIST) {
                    tv.own.owntv.features.shell.components.ChannelListOverlay(
                        channels = historyChannels,
                        currentId = previewChannel?.id,
                        nowPlaying = historyNowPlaying,
                        nowProgrammes = overlayProgrammes,
                        favoriteIds = overlayFavoriteIds,
                        playlistMarks = overlayPlaylistMarks,
                        watchedAt = historyWatchedAt,
                        title = stringResource(R.string.content_category_recently_watched),
                        showNumbers = directTuneEnabled,
                        alignEnd = true,
                        onSelect = { liveVm.ensurePlaying(it); showHistoryList = false },
                        onDismiss = { showHistoryList = false },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else if (!inPip) {
                MiniPlayer(
                    player = if (liveOnExo) liveVm.previewEngine else mpvEngine,
                    onExpand = expandPlayer,
                    onClose = exitPlayer,
                    onCycleSize = { scope.launch { settingsRepo.setMiniPlayerSizePct(tv.own.owntv.core.player.MiniPlayerSize.next(miniSizePct)) } },
                    onCyclePosition = { scope.launch { settingsRepo.setMiniPlayerPosition(miniPos.next().name) } },
                    onAudioMode = toAudioMode,
                    entryFocusRequester = miniEntryFocus,
                    onBack = { runCatching { shellContentFocus.requestFocus() } },
                    modifier = Modifier.fillMaxSize().onFocusChanged { miniHasFocus = it.hasFocus },
                )
            }
        }
      }

    // The Settings PIN before a long-press change, when the Settings lock asks for it.
    tv.own.owntv.features.settings.lock.MenuChangeGateHost()
    if (showExit) {
        ExitDialog(onConfirm = onExitApp, onDismiss = { showExit = false })
    }
    if (showAvatarPicker) {
        AvatarPickerDialog(
                selectedId = avatarId,
                onSelect = onSetAvatar,
                customPath = avatarPath,
                onPickCustom = { showAvatarPicker = false; showAvatarChooser = true },
                onClearCustom = { onClearCustomAvatar(); showAvatarPicker = false },
                onDismiss = { showAvatarPicker = false },
        )
    }
    if (showAvatarChooser) {
        tv.own.owntv.features.profiles.ProfilePictureChooser(
                hasImage = avatarPath.isNotBlank(),
                onPicked = { file -> onSetCustomAvatar(file); showAvatarChooser = false },
                onClear = { onClearCustomAvatar(); showAvatarChooser = false },
                onDismiss = { showAvatarChooser = false },
            )
    }
    continueChipMenu?.let { target ->
        // The chip itself may vanish or retitle, so focus moves on to the page beneath it.
        val refocus = { scope.launch { withFrameNanos { }
            runCatching { (if (selectedSection == MainSection.HOME) homeFirstRowFocus else shellContentFocus).requestFocus() } } }
        tv.own.owntv.features.home.ContinueRemoveMenu(target.name, onDismiss = { continueChipMenu = null }, onRemove = {
            continueChipMenu = null
            tv.own.owntv.features.home.ContinueRemoval.target(target)?.let { homeVm.removeFromContinue(it) }
            refocus()
        })
    }
    if (showPlaylistPicker) {
        tv.own.owntv.ui.components.OwnTVPopup(onDismissRequest = { showPlaylistPicker = false }, stageLayout = true) {
            tv.own.owntv.features.shell.components.StagePlaylistMenu(
                playlists = playlists,
                activeId = activePlaylistId,
                pillLabel = playlistLabel,
                pillBounds = playlistPillBounds,
                onSelect = onSelectPlaylist,
                onResync = { shellVm.resync(playlists.filter { it.id == activePlaylistId }.ifEmpty { playlists }) },
                onDismiss = { showPlaylistPicker = false },
            )
        }
    }

    // A Guide auto-match keeps running when the Guide is left, and its review waits there for the
    // Guide to come back — but finishing off the Guide said nothing at all. Say how it went, here
    // because this layer is on screen everywhere, the player included. Not on the Guide itself:
    // there the line beside the button, or the review window, already says it.
    val epgMatchToast = tv.own.owntv.ui.components.rememberInAppToast()
    val shellLiveView by liveVm.liveView.collectAsStateWithLifecycle()
    val guideOnScreen = playerMode != PlayerMode.FULLSCREEN && multiview == null &&
        (selectedSection == MainSection.EPG ||
            (selectedSection == MainSection.LIVE_TV && shellLiveView == tv.own.owntv.core.settings.SettingsRepository.LiveView.GUIDE))
    val currentGuideOnScreen by rememberUpdatedState(guideOnScreen)
    var finishedMatch by remember { mutableStateOf<tv.own.owntv.features.epg.EpgMatchSummary?>(null) }
    LaunchedEffect(epgVm) {
        epgVm.matchFinished.collect { if (!currentGuideOnScreen) finishedMatch = it }
    }
    finishedMatch?.let { summary ->
        val text = tv.own.owntv.features.epg.epgMatchSummaryText(summary)
        LaunchedEffect(summary) {
            epgMatchToast.show(text, durationMs = EPG_MATCH_TOAST_MS)
            finishedMatch = null
        }
    }
    tv.own.owntv.ui.components.InAppToast(epgMatchToast)

    // Automatic update check (GitHub Releases) shortly after launch, once per session: a small
        // top-right status card shows "Checking… / up to date" (auto-hides) or stays with
        // Update now / Later when a release is newer. Hidden while in Settings (its manual
        // "Check for updates" dialog drives the same state machine) and during playback.
        // Interrupted restore: the marker outlives the process, so if it's still set at launch
        // the last restore didn't complete. Acknowledging clears it.
        val restoreSettings = koinInject<tv.own.owntv.core.settings.SettingsRepository>()
    val incompleteRestore by restoreSettings.restoreInProgress.collectAsStateWithLifecycle(initialValue = null)
    var restoreNoticeDismissed by remember { mutableStateOf(false) }
    incompleteRestore?.takeIf { !restoreNoticeDismissed }?.let { description ->
        val dismissRestoreNotice: () -> Unit = {
            restoreNoticeDismissed = true
            scope.launch { restoreSettings.clearRestoreMarker() }
        }
        IncompleteRestoreDialog(
                description = description,
                onDismiss = dismissRestoreNotice,
            )
    }

        tv.own.owntv.features.update.UpdateForegroundHost(
            homeUsable = selectedSection == MainSection.HOME && playerMode == PlayerMode.NONE,
            allowPrompt = playerMode == PlayerMode.NONE && selectedSection != MainSection.SETTINGS,
        )

    }
    }
}

/** A goal toast stays this long. */
private const val GOAL_TOAST_MS = 8_000L

/** Long enough to read "Auto-matched 12 channels. 40 channels need review." from the sofa. */
private const val EPG_MATCH_TOAST_MS = 6_000L

/** The line under a rail item at Size = Extra wide; real data only, so most items can have none. */
@Composable
private fun railDetail(section: MainSection, d: RailDetails): String? = when (section) {
    MainSection.LIVE_TV -> d.lastChannel?.let { stringResource(R.string.shell_rail_detail_last, it) }
    MainSection.MOVIES -> d.resumeMovie?.let { stringResource(R.string.shell_rail_detail_resume, it) }
    MainSection.SERIES -> d.episode?.let { e ->
        val title = stringResource(R.string.shell_rail_detail_episode, e.series, stringResource(R.string.content_season_episode, e.season, e.episode))
        stringResource(if (e.resume) R.string.shell_rail_detail_resume else R.string.shell_rail_detail_next, title)
    }
    MainSection.DOWNLOADS -> if (d.downloading == 0) null else {
        val progress = d.downloadProgress?.let {
            java.text.NumberFormat.getPercentInstance(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]).format(it)
        }
        if (progress == null) null
        else androidx.compose.ui.res.pluralStringResource(R.plurals.shell_rail_detail_downloads, d.downloading, d.downloading, progress)
    }
    MainSection.MORE -> stringResource(R.string.shell_rail_detail_more)
    else -> null
}

/** How recently ◀ / ▶ or [focusRail] must have happened for a rail visit to open the rail. */
private const val RAIL_KEY_WINDOW_MS = 400L

/** Screens drawn for Stage own the whole canvas (Min TV keeps this upstream 5.1 list; Sports too). */
private val StageSections = setOf(MainSection.SEARCH, MainSection.HOME, MainSection.LIVE_TV, MainSection.EPG, MainSection.MOVIES, MainSection.SERIES, MainSection.DOWNLOADS, MainSection.MORE, MainSection.SETTINGS, MainSection.SPORTS)

/** How long a live programme runs before "Watch from the start" is offered on it. */
internal const val RESTART_AFTER_MS = 2 * 60_000L

/** Milliseconds until "Watch from the start" is offered for a programme that began at [startMs]; 0 when it
 *  already is, null for a start that is unknown. */
internal fun restartWaitMs(startMs: Long, nowMs: Long): Long? =
    if (startMs <= 0L) null else (startMs + RESTART_AFTER_MS - nowMs).coerceAtLeast(0L)
