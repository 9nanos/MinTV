package tv.own.owntv.di

import tv.own.owntv.features.sports.SportsPlayback
import tv.own.owntv.features.pip.PictureInPicture
import tv.own.owntv.features.sports.SportsSettingsViewModel
import tv.own.owntv.features.sports.SportsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import tv.own.owntv.features.more.MoreCountsViewModel
import tv.own.owntv.features.shell.RailCountsViewModel
import org.koin.dsl.module
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.customize.CustomizeItemsViewModel
import tv.own.owntv.features.customize.CustomizeViewModel
import tv.own.owntv.features.settings.lock.SettingsPinViewModel
import tv.own.owntv.features.downloads.DownloadsViewModel
import tv.own.owntv.features.recordings.RecordingsViewModel
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.core.content.SearchReader
import tv.own.owntv.core.home.HomeFeedReader
import tv.own.owntv.core.live.GuideReader
import tv.own.owntv.core.live.LiveEpgReader
import tv.own.owntv.features.home.HomeViewModel
import tv.own.owntv.features.live.SwedishChannelStore
import tv.own.owntv.features.discovery.DiscoveryRepository
import tv.own.owntv.features.home.HomeSections
import tv.own.owntv.features.home.PublicHockeySource
import tv.own.owntv.features.home.ShlRepository
import tv.own.owntv.features.home.SportsPreferences
import tv.own.owntv.features.home.SportsRepository
import tv.own.owntv.features.home.ShlChannelOverrides
import tv.own.owntv.features.home.TvmatchenBroadcastSource
import tv.own.owntv.features.home.TwitchStatus
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.profiles.ProfileGateSessionViewModel
import tv.own.owntv.features.profiles.ProfilesViewModel
import tv.own.owntv.features.search.SearchViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.settings.LocalAutoSyncViewModel
import tv.own.owntv.features.settings.LocalSyncViewModel
import tv.own.owntv.features.settings.BackupViewModel
import tv.own.owntv.features.settings.ChannelNameCleanupViewModel
import tv.own.owntv.features.settings.DeleteSubtitlesViewModel
import tv.own.owntv.features.settings.EpgSourcesViewModel
import tv.own.owntv.features.settings.HomeSettingsViewModel
import tv.own.owntv.features.settings.LanguageSettingsViewModel
import tv.own.owntv.features.settings.OpenSubtitlesViewModel
import tv.own.owntv.features.settings.PlayerButtonsSettingsViewModel
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.setup.DisplaySizeViewModel
import tv.own.owntv.features.setup.SetupViewModel
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.features.subtitles.FolderSubtitleViewModel
import tv.own.owntv.features.subtitles.SubtitleSearchViewModel

/**
 * Root Koin module. Each feature will contribute its own bindings as the app grows;
 * for now this wires settings persistence and the shell view model.
 *
 * ViewModels are bound with `viewModelOf(::X)` constructor references, never positional `get()`
 * lists: with 15-23 parameters, a positional list only has to *count* right, so inserting or
 * reordering two same-typed parameters would silently swap two dependencies at runtime with no
 * compile error and no Koin error. A constructor reference binds by the declared constructor, so
 * reordering is safe and a missing binding fails immediately, naming the type.
 */
val appModule = module {
    single { tv.own.owntv.features.update.MinTvUpdater(get(), get()) }
    single { tv.own.owntv.features.epg.GuideKeepFresh(get(), get(), get(), get()) }
    // Darts' times come from foreign channels' guides the owner has no channel for (see MinTvSports).
    single<tv.own.owntv.core.repository.GuideExtraIds> {
        tv.own.owntv.core.repository.GuideExtraIds { tv.own.owntv.features.sports.MinTvSports.DARTS_GUIDE_IDS }
    }
    viewModelOf(::ShellViewModel)
    // Home's rails are core's, shared with the phone app; the view model only decorates them.
    // LiveEpgReader is registered because GuideReader now needs one: a guide row whose stored data
    // has run out falls back to the provider's short-EPG, which is this reader's to fetch. One
    // instance, so the grid, the Live rows and the preview pane share its cache instead of each
    // asking the provider the same question.
    singleOf(::LiveEpgReader)
    singleOf(::GuideReader)
    singleOf(::SearchReader)
    singleOf(::HomeFeedReader)
    singleOf(::HomeSections)
    single { tv.own.owntv.features.discovery.WishlistStore(get()) }
    single { tv.own.owntv.features.discovery.VisitStore(get()) }
    single { tv.own.owntv.player.IntroStore(get()) }
    single { tv.own.owntv.features.live.ChannelReliabilityStore(get()) }
    single { tv.own.owntv.features.discovery.FavoriteShadowStore(get()) }
    single { tv.own.owntv.features.series.SeasonWatchStore(get()) }
    single { tv.own.owntv.features.series.SeriesOnAirReader(get(), get(), get()) }
    single { tv.own.owntv.features.series.SeasonWatchChecker(get(), get(), get()) }
    singleOf(::DiscoveryRepository)
    single { tv.own.owntv.features.metadata.TmdbTitles(get(), get()) }
    single { tv.own.owntv.features.discovery.UndatedTrends(get(), get(), get()) }
    single { tv.own.owntv.features.discovery.GenreFill(get(), get(), get()) }
    single { tv.own.owntv.features.discovery.StudioFill(get(), get(), get(), get(), get()) }
    singleOf(::SwedishChannelStore)
    single { tv.own.owntv.features.live.LogicalTrackMemory(get(), get(), get()) }
    singleOf(::ShlRepository)
    singleOf(::SportsPreferences)
    singleOf(::SportsRepository)
    single { tv.own.owntv.features.sporthub.HubSourceReader(tv.own.owntv.features.sporthub.PublicHubTransport(),
        tv.own.owntv.features.sporthub.FileHubCache(get())) }
    singleOf(::TvmatchenBroadcastSource)
    singleOf(::PublicHockeySource)
    singleOf(::ShlChannelOverrides)
    singleOf(::TwitchStatus)
    // Sports Hub: which match the playing channel came from. Lazy; nothing runs until it is asked.
    singleOf(::SportsPlayback)
    // Picture-in-picture when leaving the app: one instance shared by the activity and the shell.
    singleOf(::PictureInPicture)
    // Process-long scope for work that must outlive the screen that started it (a first-run restore).
    // A failure left uncaught in one of its jobs is logged, not a process crash; siblings keep running.
    single<kotlinx.coroutines.CoroutineScope> {
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default +
                tv.own.owntv.core.coroutines.loggingExceptionHandler("AppScope"),
        )
    }
    viewModelOf(::HomeViewModel)
    viewModelOf(::SetupViewModel)
    viewModelOf(::DisplaySizeViewModel)
    // Takes a Context first; Koin resolves it from androidContext().
    //
    // Spelled out rather than `viewModelOf(::LiveViewModel)`: that reflective helper is generated for
    // up to 22 constructor parameters and this class now has 25. The failure is a "none of the
    // following candidates is applicable" at the call above, which says nothing about arity — hence
    // this note. Every argument is resolved by type, so the order here does not matter.
    single { tv.own.owntv.features.home.HomeChannelDefaults(context = get(), db = get(), settings = get(), scheduler = get()) }
    viewModel {
        LiveViewModel(
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
        )
    }
    viewModelOf(::MovieViewModel)
    viewModelOf(::SportsViewModel)
    viewModelOf(::SportsSettingsViewModel)
    viewModelOf(::PlayerButtonsSettingsViewModel)
    // 25 dependencies: past what viewModelOf can wire.
    viewModel {
        SeriesViewModel(
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
        )
    }
    single { tv.own.owntv.features.search.AskReader(get(), get(), get()) }
    single { tv.own.owntv.features.search.FilmSeriesReader(get(), get(), get(), get(), get(), get()) }
    viewModelOf(::SearchViewModel)
    viewModelOf(::ProfilesViewModel)
    // Activity-scoped session state for the profile gate (configuration-only retention, no saved
    // state — see ProfileGateSessionViewModel).
    viewModelOf(::ProfileGateSessionViewModel)
    // 24 constructor parameters — past the highest arity Koin's `*Of` DSL generates, so this one
    // binding stays explicit. Named arguments give it the same guarantee viewModelOf gives the rest:
    // reordering the constructor is safe, and adding a parameter is a compile error here, not a
    // silently mis-wired dependency at runtime.
    viewModel {
        SettingsViewModel(
            profileDao = get(),
            sourceDao = get(),
            sourceRepository = get(),
            settings = get(),
            importFinalizer = get(),
            channelDao = get(),
            categoryDao = get(),
            customizationStore = get(),
            navVisibility = get(),
            userDataWriter = get(),
            epgRepository = get(),
            epgSourceStore = get(),
            launcherIntegrationRepository = get(),
            catalogSyncScheduler = get(),
            okHttpClient = get(),
            metadataProvider = get(),
            metadataRepository = get(),
            metadataBudget = get(),
            stalkerAuth = get(),
            stalkerClient = get(),
            xtreamClient = get(),
            sourceTester = get(),
            companion = get(),
            vodEngineStore = get(),
            forceMpvStore = get(),
            playbackPrefs = get(),
            connectionLimits = get(),
            player = get(),
            livePreview = get(),
            enginePool = get(),
            importer = get(),
            sourceEditor = get(),
        )
    }
    viewModelOf(::LocalSyncViewModel)
    viewModelOf(::LocalAutoSyncViewModel)
    viewModelOf(::HomeSettingsViewModel)
    viewModelOf(::LanguageSettingsViewModel)
    viewModelOf(::OpenSubtitlesViewModel)
    viewModelOf(::DeleteSubtitlesViewModel)
    viewModelOf(::SubtitleSearchViewModel)
    viewModelOf(::FolderSubtitleViewModel)
    viewModelOf(::DownloadsViewModel)
    viewModelOf(::RecordingsViewModel)
    // 24 constructor parameters — spelled out like LiveViewModel, at the edge of what viewModelOf generates.
    viewModel {
        EpgViewModel(
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
        )
    }
    viewModelOf(::CustomizeViewModel)
    viewModelOf(::SettingsPinViewModel)
    viewModelOf(::CustomizeItemsViewModel)
    viewModelOf(::BackupViewModel)
    viewModelOf(::EpgSourcesViewModel)
    viewModelOf(::ChannelNameCleanupViewModel)
    // The counts the More rows and the Favourites / History tabs carry.
    viewModelOf(::MoreCountsViewModel)
    // The counts beside the sections in the open Stage rail.
    viewModelOf(::RailCountsViewModel)
    viewModelOf(::CategoryLockViewModel)
    single { tv.own.owntv.features.settings.lock.MenuChangeGate(get()) }
}
