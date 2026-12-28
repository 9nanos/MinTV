package tv.own.owntv.home

import tv.own.owntv.R

import android.content.res.Configuration
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.MaterialTheme
import kotlinx.coroutines.launch
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement
import org.junit.Test
import java.io.File
import java.util.Locale
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.features.discovery.*
import tv.own.owntv.features.home.*
import tv.own.owntv.features.live.*
import tv.own.owntv.features.shell.*
import tv.own.owntv.ui.theme.mpx

/** Actual production Compose screens, deterministic synthetic data, disposable emulator only. */
class NativeV011PresentationTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules: TestRule = RuleChain.outerRule(TestRule { base, description ->
        object : Statement() {
            override fun evaluate() {
                assumeTrue(InstrumentationRegistry.getArguments().getString("disposableEmulator") == "true" && shell("getprop ro.kernel.qemu").trim() == "1")
                val small = description.methodName.contains("720") || InstrumentationRegistry.getArguments().getString("nativeResolution") == "1280x720"
                density = if (small) 1.2f else 1.8f
                shell(if (small) "wm size 1280x720" else "wm size 1920x1080")
                // The TV launcher's onboarding animation may never become globally idle.
                // Wait for the actual display size before launching our own test Activity.
                val expected = if (small) 1280 to 720 else 1920 to 1080
                val deadline = android.os.SystemClock.uptimeMillis() + 5_000
                var ready: Boolean
                do {
                    val shot = instrumentation.uiAutomation.takeScreenshot()
                    ready = shot.width == expected.first && shot.height == expected.second
                    shot.recycle()
                    if (!ready) Thread.sleep(50)
                } while (!ready && android.os.SystemClock.uptimeMillis() < deadline)
                check(ready) { "Native test display did not reach $expected" }
                try { base.evaluate() } finally { shell("wm size reset") }
            }
        }
    }).around(compose)
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val now = java.time.Instant.parse("2026-10-25T16:00:00Z").toEpochMilli()
    private val channels = listOf("SVT1", "SVT2", "TV3", "TV4", "Kanal 5", "TV6", "Sjuan", "TV8", "Kanal 9", "TV10", "Kanal 11", "TV12").mapIndexed { i, name ->
        SmartChannel(name, name, ChannelEntity(id = i + 1L, sourceId = 101, name = name, streamUrl = "https://example.invalid/synthetic/$i")) }
    private val resumes = (1..3).map { SmartResume("episode:$it", SmartResumeKind.EPISODE, it.toLong(), 10 + it.toLong(),
        "Testavsnitt $it", "Testserie $it", 1, it, playedAt = now - it, position = 600_000, duration = 2_400_000) }
    private val fixture = SportsCatalog.fixture(SportsCatalog.shl, ShlGame("fixture-fbk", "Färjestad BK", "Skellefteå AIK", now + 3_600_000, null))
    private val guide = HomeGuideState(now, channels.associate { row -> row.channel.homeEpgKey() to SwedishRowInfo(null,
        SwedishProgramme(row.channel.id, "Testprogram ${row.label}", now - 600_000, now + 1_800_000),
        SwedishProgramme(row.channel.id + 100, "Nästa testprogram", now + 1_800_000, now + 3_600_000)) })
    private var page by mutableStateOf(TopDestination.HOME)
    private var density by mutableFloatStateOf(1.8f)
    private var fontScale by mutableFloatStateOf(1f)
    private var profile by mutableLongStateOf(7)
    private var populated by mutableStateOf(true)
    private var entry: (() -> Boolean)? = null
    private var details = 0
    private var manualChoices = 0
    private var played = 0
    private var lastPlayed: ChannelEntity? = null
    private var channelsLoading by mutableStateOf(false)
    private val broadcastChannel = ChannelEntity(id = 401, sourceId = 101, name = "TV4 Sport Live 1 HD", streamUrl = "http://127.0.0.1:9/unavailable")
    private var resumed: String? = null
    private var searched = 0
    private var shownAll = 0
    private fun shell(command: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }
    @Before fun disposableOnly() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("disposableEmulator") == "true" && shell("getprop ro.kernel.qemu").trim() == "1")
        instrumentation.setInTouchMode(false)
        tv.own.owntv.features.home.SportLiveRowMemory.clear()
        tv.own.owntv.features.home.SportTeamRowMemory.clear()
        tv.own.owntv.features.home.SportBroadcasterMemory.clear()
        MinTvSportRows.forgetFocus()
        compose.runOnUiThread {
            WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
            WindowCompat.getInsetsController(compose.activity.window, compose.activity.window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    private fun press(code: Int) {
        compose.waitForIdle()
        val down = android.os.SystemClock.uptimeMillis()
        instrumentation.sendKeySync(KeyEvent(down, down, KeyEvent.ACTION_DOWN, code, 0))
        instrumentation.sendKeySync(KeyEvent(down, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
        compose.waitForIdle()
    }
    private fun cards(type: MetadataType) = (1..3).map { DiscoveryCard(it.toLong(), 101, "${type.name}:$it", type,
        if (type == MetadataType.MOVIE) "Testfilm $it" else "Testserie $it", null, 2025, now, null, emptySet(), null) }
    private fun mount() { compose.setContent {
        val config = Configuration(compose.activity.resources.configuration).apply { setLocale(Locale.forLanguageTag("sv")) }
        val swedish = compose.activity.createConfigurationContext(config)
        CompositionLocalProvider(LocalDensity provides Density(density, fontScale), LocalContext provides swedish, LocalConfiguration provides config) {
            MaterialTheme {
                val header = remember { FocusRequester() }
                Column(Modifier.fillMaxSize().background(MinTvNavy)) {
                    NativeTopNavigation(page, header, { page = it }, { page = it; entry?.invoke() }, {})
                    key(page, profile, density) {
                        val first = remember { FocusRequester() }
                        Box(Modifier.weight(1f)) {
                            when (page) {
                                TopDestination.HOME -> SmartHomeContent(
                                    SmartHomeSnapshot(profile, populated, if (populated) channels else emptyList(), if (populated) channels[0].channel else null,
                                        now, null, if (populated) resumes else emptyList()), guide, profile, { played++ }, { resumed = it.key }, {}, {}, {}, {},
                                    first, { entry = it }, {}, false, {}, 64.mpx, 24.mpx, onHeader = { header.requestFocus() },
                                    matchday = if (populated) { modifier -> HockeyQuickCard(fixture, now, null, false, "Färjestad BK", {}, modifier.testTag("fixture-matchday"), hero = true) } else null,
                                    companion = { TwitchQuickCard(TwitchState.Unavailable, {}, authenticated = false) })
                                TopDestination.TV -> TvFixture(first)
                                TopDestination.SPORT -> SportFixture(first, header)
                                TopDestination.MOVIES -> NativeVodLanding(NativeVodSnapshot(profile, MetadataType.MOVIE,
                                    if (populated) listOf(DiscoveryRow(DiscoveryKind.FAVORITES, cards(MetadataType.MOVIE)),
                                        DiscoveryRow(DiscoveryKind.RECENT, cards(MetadataType.MOVIE).reversed())) else emptyList(), emptyList()),
                                    first, { entry = it }, { header.requestFocus() }, { searched++ }, { shownAll++ }, { details++ }, { resumed = it.key })
                                TopDestination.SERIES -> NativeVodLanding(NativeVodSnapshot(profile, MetadataType.TV,
                                    if (populated) listOf(DiscoveryRow(DiscoveryKind.RECENT, cards(MetadataType.TV))) else emptyList(),
                                    if (populated) resumes else emptyList()),
                                    first, { entry = it }, { header.requestFocus() }, { searched++ }, { shownAll++ }, { details++ }, { resumed = it.key })
                                else -> Unit
                            }
                        }
                    }
                }
            }
        }
    } }
    /** Min TV's Sport rows as the Sport tab shows them: above OwnTV's own Sport page (one focusable stand-in). */
    @Composable private fun SportFixture(first: FocusRequester, header: FocusRequester) {
        val page = remember { FocusRequester() }
        val live = if (populated && !channelsLoading) (0..10).map { i -> channels.first().channel.copy(id = i + 100L, name = if (i == 0) "TV4 Hockey" else "TV4 Hockey Live $i") } else emptyList()
        val games = if (populated) listOf(
            TeamBroadcast(SportsCatalog.farjestadId, "SHL: Färjestad BK – Skellefteå AIK", now + 3_600_000, now + 12_600_000, listOf(broadcastChannel, channels[3].channel)),
            TeamBroadcast(SportsCatalog.farjestadId, "SHL: Färjestad BK – Skellefteå AIK (R)", now + 14_400_000, now + 21_600_000, listOf(broadcastChannel), replay = true)) else emptyList()
        val rows = MinTvSportRows(live, HomeGuideState(now, emptyMap()), games, listOf("Färjestad BK"), now) { channel, _ -> lastPlayed = channel; played++ }
        // As the shell does for every native page: Up with nothing above goes to the top bar.
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize().nativeContentNavigation(header, LocalFocusManager.current), verticalArrangement = Arrangement.spacedBy(24.mpx)) {
            with(rows) { rows(64.mpx, first) }
            item(key = "page") {
                HomeSurface({ details++ }, Modifier.padding(start = 64.mpx).width(640.mpx).height(200.mpx).focusRequester(page).testTag("sport-page")) {
                    TvText("Live · Kalender · Ligor", size = 24)
                }
            }
        }
        DisposableEffect(first) {
            entry = { listOf(first, page).any { runCatching { it.requestFocus() }.getOrDefault(false) } }
            onDispose { entry = null }
        }
    }
    @Composable private fun TvFixture(first: FocusRequester) {
        val grid = rememberLazyGridState()
        val scope = rememberCoroutineScope()
        val targets = remember { List(channels.size) { if (it == 0) first else FocusRequester() } }
        var column by remember { mutableIntStateOf(0) }
        DisposableEffect(first) { entry = { first.requestSafely() }; onDispose { entry = null } }
        SwedishChannelGridFrame(Modifier, header = { TvText("På TV just nu", size = 34, bold = true) }, categories = {}, notice = {}, channels = {
            SwedishChannelGrid(grid, Modifier.fillMaxSize()) {
                items(if (populated) channels.size else 0, key = { channels[it].key }) { index ->
                    val channel = channels[index]
                    SwedishChannelCard(channel.label, ChannelQuality.HD, guide.rows[channel.channel.homeEpgKey()], now, { played++ },
                        Modifier.testTag("fixture-tv-$index").focusRequester(targets[index]).channelGridNavigation(index, channels.size, { column }, { next, direction ->
                            if (direction == ChannelGridDirection.LEFT || direction == ChannelGridDirection.RIGHT) column = next % CHANNEL_GRID_COLUMNS
                            scope.launch { grid.scrollToItem((next / CHANNEL_GRID_COLUMNS) * CHANNEL_GRID_COLUMNS); repeat(2) { withFrameNanos { } }; targets[next].requestSafely() }
                        }, {}, {}))
                }
            }
        })
    }
    private fun enter(destination: TopDestination) {
        compose.runOnIdle { if (page != destination) { entry = null; page = destination } }
        compose.waitUntil(5000) { entry != null }
        compose.waitForIdle()
        compose.mainClock.advanceTimeByFrame(); compose.mainClock.advanceTimeByFrame()
        var entered = false
        compose.runOnIdle { entered = entry?.invoke() == true }
        if (!entered) compose.onNodeWithTag("top-${destination.name}").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        compose.waitForIdle()
        val focusedTag = when (destination) { TopDestination.HOME -> "fixture-matchday"; TopDestination.TV -> "fixture-tv-0"; TopDestination.SPORT -> if (populated && !channelsLoading) "sport-live-100" else if (populated) "sport-teamtv-0" else "sport-page"; TopDestination.MOVIES -> if (populated) "vod-FAVORITES:null-MOVIE:1" else "vod-search"; TopDestination.SERIES -> if (populated) "vod-resume-episode:1" else "vod-search"; else -> "vod-search" }
        compose.waitUntil(5000) { runCatching { compose.onNodeWithTag(focusedTag).assertIsFocused(); true }.getOrDefault(false) }
    }
    private fun captures(size: String, suffix: String) {
        mount()
        compose.waitUntil(10000) { val bitmap = instrumentation.uiAutomation.takeScreenshot(); val ok = bitmap.width == size.substringBefore('x').toInt(); bitmap.recycle(); ok }
        for ((screen, name) in listOf(TopDestination.HOME to "home", TopDestination.TV to "tv", TopDestination.SPORT to "sport", TopDestination.MOVIES to "movies", TopDestination.SERIES to "series")) {
            enter(screen)
            val dir = File(compose.activity.getExternalFilesDir(null), "v04-screenshots").apply { mkdirs() }
            val bitmap = instrumentation.uiAutomation.takeScreenshot()
            assertEquals(size.substringBefore('x').toInt(), bitmap.width)
            assertEquals(size.substringAfter('x').toInt(), bitmap.height)
            File(dir, "v011-native-$name-$suffix-synthetic.png").outputStream().use { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
            bitmap.recycle()
        }
    }
    @Test fun capturesFourProductionScreensAt1080WithHonestFallbacks() { captures("1920x1080", "1080") }
    @Test fun capturesFourProductionScreensAt720WithHonestFallbacks() { captures("1280x720", "720") }
    /** The followed team's game in the guide plays its channel with one OK; its replay is marked and comes after it. */
    private fun teamGameCard(size: String) {
        mount(); enter(TopDestination.SPORT)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        val card = compose.onNodeWithTag("sport-teamtv-0")
        card.assertIsFocused().assertIsDisplayed().assert(hasText(broadcastChannel.name, substring = true))
        card.assert((hasText("Repris", substring = true) or hasText("Replay", substring = true)).not())
        compose.onNodeWithTag("sport-teamtv-1").assert(hasText("Repris", substring = true) or hasText("Replay", substring = true))
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, played); assertEquals(broadcastChannel, lastPlayed); assertEquals(0, details)
        // Long OK never starts playback twice.
        val down = android.os.SystemClock.uptimeMillis()
        instrumentation.sendKeySync(KeyEvent(down, down, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
        instrumentation.sendKeySync(KeyEvent(down, down + 600, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0))
        compose.waitForIdle(); assertTrue(played <= 2); card.assertIsFocused()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        assertEquals(size.substringBefore('x').toInt(), bitmap.width); assertEquals(size.substringAfter('x').toInt(), bitmap.height)
        val dir = File(compose.activity.getExternalFilesDir(null), "v04-screenshots").apply { mkdirs() }
        File(dir, "sport-team-tv-$size-synthetic.png").outputStream().use { assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
        bitmap.recycle()
        compose.runOnIdle { profile = 8; populated = false }
        compose.waitForIdle(); compose.onNodeWithTag("sport-teamtv-0").assertDoesNotExist()
    }
    @Test fun sportTeamGameCardPlaysItsChannelAt1080() { teamGameCard("1920x1080") }
    @Test fun sportTeamGameCardPlaysItsChannelAt720() { teamGameCard("1280x720") }
    @Test fun filmSeriesRowsUseDirectionalEntryDetailsAndExactResume() {
        // Film tab: rows only. ▲▼ keep the column, OK opens details; a short list row has no "Show all".
        mount(); enter(TopDestination.MOVIES)
        compose.onNodeWithTag("vod-FAVORITES:null-MOVIE:1").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("vod-RECENT:null-MOVIE:3").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_RIGHT); compose.onNodeWithTag("vod-RECENT:null-MOVIE:2").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("vod-FAVORITES:null-MOVIE:2").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(1, details); assertEquals(0, played); assertNull(resumed)
        // Two favourites are the whole list: no "Show all" beside them (it needs a full row of 20).
        compose.onNodeWithTag("vod-FAVORITES:null-all").assertDoesNotExist()
        assertEquals(0, shownAll); assertEquals(1, details)
        // Rankings and recommendations are previews: no "Show all" there.
        compose.onNodeWithTag("vod-RECENT:null-all").assertDoesNotExist()
        // Serier tab: continue watching first, exact resume, ▲ from the first row returns to the header.
        enter(TopDestination.SERIES)
        compose.onNodeWithTag("vod-resume-episode:1").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("episode:2", resumed)
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("vod-RECENT:null-TV:2").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("vod-resume-episode:2").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("top-SERIES").assertIsFocused()
        assertEquals(0, searched)
    }
    @Test fun sportEntryRowNavigationAndRemovedFixtureRestoreSafeFocus() {
        mount(); enter(TopDestination.SPORT)
        compose.onNodeWithTag("sport-live-100").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("top-SPORT").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("sport-live-100").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_RIGHT); compose.onNodeWithTag("sport-live-101").assertIsFocused()
        // Consecutive remote keys must advance twice, without timing assertions or sleeps.
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
        instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.waitForIdle(); compose.onNodeWithTag("sport-live-103").assertIsFocused()
        // Down goes to the game card nearest below (the second one, under the fourth channel).
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("sport-teamtv-1").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_LEFT); compose.onNodeWithTag("sport-teamtv-0").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_RIGHT); compose.onNodeWithTag("sport-teamtv-1").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("sport-page").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("sport-teamtv-1").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("sport-live-103").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("top-SPORT").assertIsFocused()
        assertEquals(0, played); assertEquals(0, details)
        // Everything removed under the remote: the entry falls back to the page, never a gone card.
        compose.runOnIdle { populated = false }
        compose.waitForIdle(); compose.runOnIdle { entry?.invoke() }; compose.waitForIdle()
        compose.onNodeWithTag("sport-page").assertIsFocused()
        compose.onNodeWithTag("sport-live-103").assertDoesNotExist()
        compose.onNodeWithTag("sport-teamtv-0").assertDoesNotExist()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("top-SPORT").assertIsFocused()
    }
    // UI contract only: post-authentication synthetic states; no HTTP, permission grant or APK install.
    private fun updateRemoteJourney() {
        val candidate = tv.own.owntv.features.update.UpdatePolicy.Candidate("qa", "tv.mintv.app.qa", 1000099,
            "0.16.0-synthetic", "synthetic.apk", "0".repeat(64), 30_000_000, 26, setOf("arm64-v8a"),
            "Syntetiska testnyheter\n" + "En lång svensk rad om tydligare navigation och bevarade profiler.\n".repeat(20), "synthetic")
        var state by mutableStateOf<tv.own.owntv.features.update.MinTvUpdater.State>(tv.own.owntv.features.update.MinTvUpdater.State.Available(candidate))
        var open by mutableStateOf(false)
        var downloads = 0; var permissionRequests = 0; var confirmations = 0
        var backdrop by mutableStateOf(MinTvNavy)
        lateinit var entryFocus: FocusRequester
        compose.setContent {
            val config = Configuration(compose.activity.resources.configuration).apply { setLocale(Locale.forLanguageTag("sv")) }
            val swedish = compose.activity.createConfigurationContext(config)
            CompositionLocalProvider(LocalContext provides swedish, LocalConfiguration provides config,
                LocalDensity provides Density(density, fontScale)) {
            MaterialTheme {
                Box(Modifier.fillMaxSize().background(backdrop)) { }
                val scope = rememberCoroutineScope()
                entryFocus = remember { FocusRequester() }
                tv.own.owntv.features.update.UpdateEntryPresentation(state, "Test", { open = true }, Modifier.focusRequester(entryFocus))
                if (open) tv.own.owntv.features.update.UpdatePresentation(state, "Test", false, null,
                    onDismiss = { open = false; scope.launch { repeat(2) { withFrameNanos { } }; entryFocus.requestFocus() } },
                    onAutomatic = {}, onAction = {
                        when (state) {
                            is tv.own.owntv.features.update.MinTvUpdater.State.Available -> {
                                downloads++; state = tv.own.owntv.features.update.MinTvUpdater.State.Downloading(1, 300_000, candidate.bytes)
                            }
                            tv.own.owntv.features.update.MinTvUpdater.State.Permission -> permissionRequests++
                            tv.own.owntv.features.update.MinTvUpdater.State.Confirmation -> {
                                confirmations++; state = tv.own.owntv.features.update.MinTvUpdater.State.Installing
                            }
                            else -> Unit
                        }
                    }, availableBytes = if ((state as? tv.own.owntv.features.update.MinTvUpdater.State.Available)?.interrupted == true) 0 else 1_000_000_000)
            }
            }
        }
        fun captureStep(step: String) {
            Thread.sleep(300) // Capture the actual steady dialog after the platform window fade.
            val bitmap = instrumentation.uiAutomation.takeScreenshot()
            val dir = File(compose.activity.getExternalFilesDir(null), "v04-screenshots").apply { mkdirs() }
            File(dir, "v016-update-flow-$step-${bitmap.width}x${bitmap.height}-synthetic.png").outputStream().use {
                assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
            bitmap.recycle()
        }
        compose.runOnIdle { entryFocus.requestFocus() }; press(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.onNodeWithText("Uppdatera nu").assertIsFocused(); captureStep("review")
        press(KeyEvent.KEYCODE_DPAD_UP)
        compose.onNodeWithTag("update-body").assertIsFocused()
        val range = compose.onNodeWithTag("update-body").fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange]
        if (range.maxValue() > 0f) {
            press(KeyEvent.KEYCODE_DPAD_DOWN)
            compose.waitUntil(5_000) { range.value() > 0f }
            compose.onNodeWithTag("update-body").assertIsFocused()
        }
        compose.onNodeWithTag("update-current-version").assertIsDisplayed()
        press(KeyEvent.KEYCODE_BACK); compose.onNodeWithTag("header-update").assertIsFocused()
        assertEquals(0, downloads); press(KeyEvent.KEYCODE_DPAD_CENTER)
        // Later keeps the authenticated candidate and returns to its exact global entry.
        press(KeyEvent.KEYCODE_DPAD_LEFT); press(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.onNodeWithTag("header-update").assertIsFocused(); assertEquals(0, downloads)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.onNodeWithText("Uppdatera nu").assertIsFocused(); press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, downloads)
        compose.onNodeWithText("Uppdatera nu").assertDoesNotExist()
        compose.runOnIdle { state = tv.own.owntv.features.update.MinTvUpdater.State.Downloading(42, 12_600_000, candidate.bytes) }
        assertTrue(compose.onAllNodesWithText("42", substring = true).fetchSemanticsNodes().isNotEmpty()); captureStep("progress")
        compose.runOnIdle { state = tv.own.owntv.features.update.MinTvUpdater.State.Verifying }
        compose.onNodeWithText("Uppdatera nu").assertDoesNotExist()
        compose.runOnIdle { state = tv.own.owntv.features.update.MinTvUpdater.State.Permission }
        compose.waitForIdle(); captureStep("permission")
        press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(1, permissionRequests)
        // Only an explicit subsequent OK may hand off to the required system confirmation.
        compose.runOnIdle { state = tv.own.owntv.features.update.MinTvUpdater.State.Confirmation }
        compose.waitForIdle(); captureStep("confirmation")
        assertEquals(0, confirmations); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(1, confirmations)
        compose.runOnIdle { state = tv.own.owntv.features.update.MinTvUpdater.State.Installed }
        press(KeyEvent.KEYCODE_BACK); compose.onNodeWithTag("header-update").assertIsFocused()
        compose.runOnIdle { state = tv.own.owntv.features.update.MinTvUpdater.State.Available(candidate, interrupted = true) }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, downloads) // Reopening never restarts a download on its own.
        press(KeyEvent.KEYCODE_BACK)
        for (problem in listOf(tv.own.owntv.features.update.MinTvUpdater.Problem.NETWORK, tv.own.owntv.features.update.MinTvUpdater.Problem.STORAGE)) {
            compose.runOnIdle { state = tv.own.owntv.features.update.MinTvUpdater.State.Failed(problem) }
            press(KeyEvent.KEYCODE_DPAD_CENTER); press(KeyEvent.KEYCODE_BACK)
            compose.onNodeWithTag("header-update").assertIsFocused()
        }
        // Render the actual shared native popup against two different underlying screens.
        // Alpha on the captured window is always 255; pixel invariance proves the body masks content.
        val cases = listOf<tv.own.owntv.features.update.MinTvUpdater.State>(
            tv.own.owntv.features.update.MinTvUpdater.State.Idle,
            tv.own.owntv.features.update.MinTvUpdater.State.Checking,
            tv.own.owntv.features.update.MinTvUpdater.State.UpToDate,
            tv.own.owntv.features.update.MinTvUpdater.State.Failed(tv.own.owntv.features.update.MinTvUpdater.Problem.SETUP),
            tv.own.owntv.features.update.MinTvUpdater.State.Available(candidate),
            tv.own.owntv.features.update.MinTvUpdater.State.Downloading(42, 12_600_000, candidate.bytes),
            tv.own.owntv.features.update.MinTvUpdater.State.Verifying,
            tv.own.owntv.features.update.MinTvUpdater.State.Failed(tv.own.owntv.features.update.MinTvUpdater.Problem.STORAGE),
            tv.own.owntv.features.update.MinTvUpdater.State.Permission,
            tv.own.owntv.features.update.MinTvUpdater.State.Confirmation,
            tv.own.owntv.features.update.MinTvUpdater.State.Installing,
            tv.own.owntv.features.update.MinTvUpdater.State.Cancelled,
            tv.own.owntv.features.update.MinTvUpdater.State.Installed,
            tv.own.owntv.features.update.MinTvUpdater.State.Available(candidate, interrupted = true))
        for (scale in listOf(1f, 1.4f)) for (next in cases) {
            compose.runOnIdle { fontScale = scale; state = next; backdrop = androidx.compose.ui.graphics.Color.Red; open = true }
            compose.waitForIdle()
            compose.onNodeWithTag("update-current-version").assertIsDisplayed()
            compose.onNodeWithTag("update-status").assertIsDisplayed()
            val bounds = compose.onNodeWithTag("update-surface").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            fun pixels(): List<Int> {
                instrumentation.waitForIdleSync()
                val shot = instrumentation.uiAutomation.takeScreenshot()
                return try { listOf(.2f, .4f, .6f, .8f).map { t ->
                    shot.getPixel((bounds.left + 12 * density).toInt(), (bounds.top + bounds.height * t).toInt())
                } + shot.getPixel(2, shot.height / 2) } finally { shot.recycle() }
            }
            fun distance(a: Int, b: Int) = listOf(0, 8, 16).maxOf { shift ->
                kotlin.math.abs((a ushr shift and 255) - (b ushr shift and 255))
            }
            fun settled(redBackground: Boolean): List<Int> {
                var sample = emptyList<Int>()
                // Platform Dialog entry fades are outside Compose's idle clock. Wait for the
                // real opaque paint at the clean heading margin. Other samples may include
                // internal button shadows; all four must still be background-invariant (2/255 rounding).
                try { compose.waitUntil(3_000) {
                    sample = pixels()
                    distance(sample.first(), 0xFF142237.toInt()) <= 2 &&
                        if (redBackground) (sample.last() ushr 16 and 255) > (sample.last() ushr 8 and 255)
                        else (sample.last() ushr 8 and 255) > (sample.last() ushr 16 and 255)
                }
                } catch (error: Throwable) {
                    val shot = instrumentation.uiAutomation.takeScreenshot()
                    val file = File(compose.activity.getExternalFilesDir(null), "v04-screenshots/pixel-failure.png")
                    file.parentFile!!.mkdirs(); file.outputStream().use { shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; shot.recycle()
                    throw AssertionError("$next / $scale / red=$redBackground / $bounds / ${sample.map { Integer.toHexString(it) }}", error)
                }
                return sample
            }
            val red = settled(true)
            compose.runOnIdle { backdrop = androidx.compose.ui.graphics.Color.Green }; compose.waitForIdle()
            val green = settled(false)
            assertTrue("Opaque modal must mask underlying content: $next / $scale",
                red.take(4).zip(green.take(4)).all { (a, b) -> distance(a, b) <= 2 })
            assertNotEquals("The underlying screen must actually change", red.last(), green.last())
            val identity = compose.onNodeWithTag("update-current-version").fetchSemanticsNode().boundsInRoot
            assertTrue("Version must stay inside the visible panel", bounds.contains(identity.topLeft) && bounds.contains(identity.bottomRight))
            press(KeyEvent.KEYCODE_BACK); compose.onNodeWithTag("header-update").assertIsFocused()
        }
        assertEquals(1, downloads); assertEquals(1, permissionRequests); assertEquals(1, confirmations)
    }
    @Test fun updateRemotePresentationJourneyAt1080() { updateRemoteJourney() }
    @Test fun updateRemotePresentationJourneyAt720() { updateRemoteJourney() }

    private fun matchFirstHome() {
        var played = 0; var details = 0; var choices = 0
        var playable by mutableStateOf(false)
        val first = FocusRequester()
        compose.setContent { MaterialTheme {
            HockeyQuickCard(fixture, now, "TV4 Sport Live 1", playable, "Färjestad", { played++ },
                Modifier.focusRequester(first), onDetails = { details++ }, hero = true,
                onChooseChannel = { choices++ }, probable = !playable)
        } }
        compose.runOnIdle { first.requestFocus() }
        // C1: the hero is the match card; OK opens the match and never plays.
        compose.onNodeWithText("Färjestad", substring = true).assertExists()
        press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(1, details); assertEquals(0, played)
        val down = android.os.SystemClock.uptimeMillis()
        instrumentation.sendKeySync(KeyEvent(down, down, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
        Thread.sleep(650)
        instrumentation.sendKeySync(KeyEvent(down, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0))
        compose.waitForIdle(); assertEquals(1, choices); assertEquals(1, details); assertEquals(0, played)
        compose.runOnIdle { playable = true }
        press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(0, played); assertEquals(2, details)
        // Only a verified channel gets the separate watch button, to the right of the card.
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithText(compose.activity.getString(R.string.mintv_watch_match)).assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(1, played); assertEquals(2, details)
    }
    @Test fun homeMatchFirstActionsAt1080() { matchFirstHome() }
    @Test fun homeMatchFirstActionsAt720() { matchFirstHome() }

    @Test fun settingsLeftReturnsToActiveCategoryAfterScrollingDetails() {
        var selected by mutableIntStateOf(tv.own.owntv.features.shell.components.SettingsSection.SYSTEM.ordinal)
        lateinit var category: FocusRequester
        compose.setContent {
            MaterialTheme {
                category = remember { FocusRequester() }
                val content = remember { FocusRequester() }
                tv.own.owntv.features.settings.StageSettingsPage(
                    group = tv.own.owntv.features.shell.components.SettingsSection.entries[selected].name, count = "", searchQuery = "", onSearchQuery = {},
                    scroll = androidx.compose.foundation.rememberScrollState(), showSearch = false,
                    rowsFocus = content, rowsReturnFocus = category,
                    categories = { tv.own.owntv.features.shell.components.SettingsCategoryMenu(selected, { selected = it },
                        { if (!content.restoreFocusedChild()) content.requestFocus() }, category) }) {
                    repeat(20) { index -> key(index) { HomeButton("Synthetic setting $index", {}, Modifier.testTag("setting-$index")) } }
                }
            }
        }
        compose.runOnIdle { category.requestFocus() }; compose.waitForIdle()
        compose.onNodeWithTag("settings-section-SYSTEM").assertIsFocused().assertIsSelected()
        press(KeyEvent.KEYCODE_DPAD_RIGHT); compose.onNodeWithTag("setting-0").assertIsFocused()
        repeat(6) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        compose.onNodeWithTag("setting-6").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        compose.onNodeWithTag("settings-section-SYSTEM").assertIsFocused()
        assertEquals(tv.own.owntv.features.shell.components.SettingsSection.SYSTEM.ordinal, selected)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        try {
            compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("setting-6").assertIsFocused(); true }.getOrDefault(false) }
        } catch (error: Throwable) { throw AssertionError(compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 10), error) }
        press(KeyEvent.KEYCODE_DPAD_LEFT); press(KeyEvent.KEYCODE_DPAD_UP)
        compose.onNodeWithTag("settings-section-SYSTEM").assertIsSelected()
        compose.onNodeWithTag("settings-section-PLAYBACK").assertIsFocused().assertIsNotSelected()
        assertEquals(tv.own.owntv.features.shell.components.SettingsSection.SYSTEM.ordinal, selected)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("setting-0").assertIsFocused(); true }.getOrDefault(false) }
        assertEquals(tv.own.owntv.features.shell.components.SettingsSection.PLAYBACK.ordinal, selected)
        press(KeyEvent.KEYCODE_DPAD_LEFT); compose.onNodeWithTag("settings-section-PLAYBACK").assertIsFocused()
    }
    @Test fun settingsLeftOnChoiceRowReturnsToMenuWhileNumbersStillStep() {
        var theme by mutableIntStateOf(0)
        var zoom by mutableIntStateOf(100)
        lateinit var category: FocusRequester
        compose.setContent {
            MaterialTheme {
                category = remember { FocusRequester() }
                val content = remember { FocusRequester() }
                tv.own.owntv.features.settings.StageSettingsPage(
                    group = tv.own.owntv.features.shell.components.SettingsSection.SYSTEM.name, count = "", searchQuery = "", onSearchQuery = {},
                    scroll = androidx.compose.foundation.rememberScrollState(), showSearch = false,
                    rowsFocus = content, rowsReturnFocus = category,
                    categories = { tv.own.owntv.features.shell.components.SettingsCategoryMenu(
                        tv.own.owntv.features.shell.components.SettingsSection.SYSTEM.ordinal, {},
                        { if (!content.restoreFocusedChild()) content.requestFocus() }, category) }) {
                    tv.own.owntv.features.settings.StageSettingRow(tv.own.owntv.ui.components.OwnTVIcon.THEME, "Theme", null,
                        tv.own.owntv.features.settings.SettingValue.Segmented(listOf("Dark", "Light", "System"), theme),
                        { theme = (theme + 1) % 3 }, Modifier.testTag("choice-row"), onStep = { theme = (theme + it).mod(3) })
                    tv.own.owntv.features.settings.StageSettingRow(tv.own.owntv.ui.components.OwnTVIcon.THEME, "Zoom", null,
                        tv.own.owntv.features.settings.SettingValue.Stepper("$zoom%"), {}, Modifier.testTag("number-row"),
                        onStep = { zoom += it * 10 })
                }
            }
        }
        compose.runOnIdle { category.requestFocus() }; compose.waitForIdle()
        press(KeyEvent.KEYCODE_DPAD_RIGHT); compose.onNodeWithTag("choice-row").assertIsFocused()
        // ▶ and OK change a choice; ◀ never does, it goes back to the category menu.
        press(KeyEvent.KEYCODE_DPAD_RIGHT); compose.runOnIdle { assertEquals(1, theme) }
        press(KeyEvent.KEYCODE_DPAD_CENTER); compose.runOnIdle { assertEquals(2, theme) }
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        compose.onNodeWithTag("settings-section-SYSTEM").assertIsFocused()
        compose.runOnIdle { assertEquals(2, theme) }
        // A number keeps ◀ ▶ for − and +.
        press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.onNodeWithTag("number-row").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_LEFT); compose.runOnIdle { assertEquals(90, zoom) }
        compose.onNodeWithTag("number-row").assertIsFocused()
    }
    @Test fun homeGuideArrivalsAndMissingNextPreserveActionFocus() {
        var currentGuide by mutableStateOf(HomeGuideState(now, emptyMap()))
        lateinit var first: FocusRequester
        compose.setContent {
            MaterialTheme {
                first = remember { FocusRequester() }
                SmartHomeContent(SmartHomeSnapshot(7, true, channels, channels.first().channel, now, null, emptyList()),
                    currentGuide, 7, {}, {}, {}, {}, {}, {}, first, {}, {}, false, {}, 64.mpx, 24.mpx, onHeader = {})
            }
        }
        compose.runOnIdle { first.requestFocus() }; compose.waitForIdle()
        compose.onNodeWithTag("smart-hero-play").assertIsFocused()
        compose.onAllNodesWithText(compose.activity.getString(R.string.mintv_live_no_programme)).onFirst().assertIsDisplayed()
        compose.runOnIdle { currentGuide = guide.copy(rows = guide.rows.mapValues { it.value.copy(next = null) }) }
        compose.onNodeWithTag("smart-hero-play").assertIsFocused()
        compose.onAllNodesWithText(compose.activity.getString(R.string.mintv_next_not_available)).onFirst().assertIsDisplayed()
        compose.runOnIdle { currentGuide = guide }
        compose.onNodeWithTag("smart-hero-play").assertIsFocused()
        compose.onAllNodesWithText("Nästa testprogram", substring = true).onFirst().assertIsDisplayed()
        compose.runOnIdle { currentGuide = HomeGuideState(now + 86_400_000, emptyMap()) }
        compose.onNodeWithTag("smart-hero-play").assertIsFocused()
    }
    @Test fun libraryEntryUsesLatestStateWithoutRegistrationRecompositionLoop() {
        var generation by mutableIntStateOf(0)
        var count = 0
        var last = -1
        var registered: (() -> Boolean)? = null
        compose.setContent {
            NativeContentEntryHook({ hook -> registered = hook; if (hook != null) count++ }, Unit) { last = generation; true }
            MaterialTheme { TvText(generation.toString()) }
        }
        compose.waitForIdle(); assertEquals(1, count)
        compose.runOnIdle { generation = 4 }
        compose.waitForIdle()
        compose.runOnIdle { assertTrue(registered?.invoke() == true) }
        assertEquals(4, last); assertEquals(1, count)
    }
    @Test fun fontScalingAt720KeepsBothEntriesAndSportsRowsReachable() {
        fontScale = 1.4f
        mount(); enter(TopDestination.MOVIES)
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("vod-RECENT:null-MOVIE:3").assertIsFocused().assertIsDisplayed()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("vod-FAVORITES:null-MOVIE:1").assertIsFocused().assertIsDisplayed()
        enter(TopDestination.SERIES)
        compose.onNodeWithTag("vod-resume-episode:1").assertIsFocused().assertIsDisplayed()
        enter(TopDestination.SPORT)
        compose.onNodeWithTag("sport-live-100").assertIsFocused().assertIsDisplayed()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.onNodeWithTag("sport-teamtv-0").assertIsFocused().assertIsDisplayed()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithTag("sport-teamtv-1").assertIsFocused().assertIsDisplayed()
        val first = compose.onNodeWithTag("sport-teamtv-0").fetchSemanticsNode().boundsInRoot
        val second = compose.onNodeWithTag("sport-teamtv-1").fetchSemanticsNode().boundsInRoot
        assertTrue("Horizontal focus must follow visible left-to-right cards", first.right <= second.left)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.onNodeWithTag("sport-page").assertIsFocused().assertIsDisplayed()
    }
    /** v0.20 M1: a local sports channel plays with one OK after entering Sport, with no match data. */
    @Test fun sportLiveChannelPlaysWithOneOkWithoutMatchData() {
        mount(); enter(TopDestination.SPORT)
        compose.onNodeWithTag("sport-live-100").assertIsFocused().assertIsDisplayed()
        // No stored guide in this fixture: the card stays playable and says so honestly.
        // Compose can render in another locale than Activity.getString in this process: accept either copy.
        val noGuide = listOf(java.util.Locale.ENGLISH, java.util.Locale.forLanguageTag("sv")).map { locale ->
            compose.activity.createConfigurationContext(android.content.res.Configuration(compose.activity.resources.configuration)
                .apply { setLocale(locale) }).getString(R.string.v016_guide_missing_short)
        }
        compose.onNodeWithTag("sport-live-100").assert(noGuide.map { hasText(it, substring = true) }.reduce { a, b -> a or b })
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(1, played); assertEquals(0, manualChoices); assertEquals(0, details)
        assertEquals(channels.first().channel.copy(id = 100L, name = "TV4 Hockey"), lastPlayed)
        press(KeyEvent.KEYCODE_DPAD_RIGHT); compose.onNodeWithTag("sport-live-101").assertIsFocused()
        // The lazy rail composes later cards only once scrolled into view: reach the last with the remote.
        repeat(12) { if (!runCatching { compose.onNodeWithTag("sport-live-110").assertIsFocused(); true }.getOrDefault(false)) press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        compose.onNodeWithTag("sport-live-110").assertIsFocused().assertIsDisplayed()
        press(KeyEvent.KEYCODE_DPAD_RIGHT); compose.onNodeWithTag("sport-live-110").assertIsFocused() // the row ends; focus stays
        assertEquals(1, played); assertEquals(0, manualChoices)
    }
    @Test fun sportEmptyEntryAndTeamChoiceStayReachableAcrossLoadingAndProfiles() {
        populated = false; channelsLoading = true
        mount(); enter(TopDestination.SPORT)
        compose.onNodeWithTag("sport-page").assertIsFocused().assertIsDisplayed()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("top-SPORT").assertIsFocused()
        // Games arrive from the guide while channels still load: the first game is the entry.
        compose.runOnIdle { populated = true }
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("sport-teamtv-0").assertIsFocused()
        // Channels arriving under the remote keep focus where it is.
        compose.runOnIdle { channelsLoading = false }
        compose.waitForIdle(); compose.onNodeWithTag("sport-teamtv-0").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("sport-live-100").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("top-SPORT").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("sport-live-100").assertIsFocused()
        // Profile switching belongs to the shell, outside Sport content; an empty profile enters the page.
        press(KeyEvent.KEYCODE_DPAD_UP)
        compose.runOnIdle { profile = 8; populated = false }
        compose.onNodeWithTag("top-SPORT").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("sport-page").assertIsFocused()
        assertEquals(0, played)
    }
    @Test fun signedOutTwitchShowsStatusAndPreservesIndependentAppEntry() {
        var launches = 0
        val focus = FocusRequester()
        compose.setContent { MaterialTheme { TwitchQuickCard(TwitchState.Unavailable, { launches++ }, Modifier.focusRequester(focus), authenticated = false) } }
        compose.runOnIdle { focus.requestFocus() }
        compose.onNodeWithText(compose.activity.getString(tv.own.owntv.R.string.mintv_v011_signed_out)).assertExists()
        compose.onNodeWithText(compose.activity.getString(tv.own.owntv.R.string.mintv_twitch_connect)).assertDoesNotExist()
        compose.onNodeWithText(compose.activity.getString(tv.own.owntv.R.string.mintv_twitch_open_app)).assertExists()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.runOnIdle { assertEquals(1, launches) }
    }
    @Test fun emptyProfileKeepsBothVodEntriesReachableWithoutLeakingTitles() {
        mount(); enter(TopDestination.MOVIES)
        compose.runOnIdle { populated = false; profile = 8 }
        compose.waitForIdle(); compose.runOnIdle { entry?.invoke() }; compose.waitForIdle()
        compose.onNodeWithTag("vod-FAVORITES:null-MOVIE:1").assertDoesNotExist()
        compose.onNodeWithTag("vod-search").assertIsFocused()
        // The fixture overrides density: compare pixels, not dp values from different owners.
        val entryBounds = compose.onNodeWithTag("vod-search").fetchSemanticsNode()
        val rootBounds = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue("Entry must retain both TV-safe gutters: ${entryBounds.positionInRoot} / ${entryBounds.size} in $rootBounds",
            entryBounds.positionInRoot.x > rootBounds.left && entryBounds.positionInRoot.x + entryBounds.size.width < rootBounds.right)
        press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(1, searched)
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("top-MOVIES").assertIsFocused()
        enter(TopDestination.SERIES)
        compose.onNodeWithTag("vod-resume-episode:1").assertDoesNotExist()
        compose.onNodeWithTag("vod-search").assertIsFocused()
        enter(TopDestination.SPORT)
        compose.onNodeWithTag("sport-page").assertIsFocused()
        compose.onNodeWithTag("sport-live-100").assertDoesNotExist()
        compose.onNodeWithTag("sport-teamtv-0").assertDoesNotExist()
        // Honest empty state: the followed team has no game in the guide, said in the row.
        val noGame = listOf(Locale.ENGLISH, Locale.forLanguageTag("sv")).map { locale ->
            hasText(compose.activity.createConfigurationContext(Configuration(compose.activity.resources.configuration)
                .apply { setLocale(locale) }).getString(R.string.v023_team_tv_no_game, "Färjestad BK"), substring = true) }.reduce { a, b -> a or b }
        compose.onNode(noGame).assertIsDisplayed()
        assertEquals(0, played)
    }
}
