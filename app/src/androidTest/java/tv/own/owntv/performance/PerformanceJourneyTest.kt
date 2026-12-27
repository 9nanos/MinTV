package tv.own.owntv.performance

import android.content.Intent
import android.net.TrafficStats
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.KeyEvent
import android.view.Window
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.koin.core.context.GlobalContext
import tv.own.owntv.MainActivity
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.*
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.StartupMode
import java.io.File
import java.util.Collections

/** Opt-in, actual production owners. Refuses physical devices and never runs in normal home suite. */
class PerformanceJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val app get() = instrumentation.targetContext
    private val db get() = GlobalContext.get().get<OwnTVDatabase>()
    private val settings get() = GlobalContext.get().get<SettingsRepository>()
    private val name = "Synthetic performance profile"
    private val profile = 99000L
    @Before fun disposableOnly() {
        assertEquals("true", InstrumentationRegistry.getArguments().getString("performanceProbe"))
        assertEquals("1", shell("getprop ro.kernel.qemu").trim())
        assertEquals("tv.mintv.app.qa", app.packageName)
        instrumentation.setInTouchMode(false)
    }
    private fun shell(command: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    @Test fun seedControlledLibrary(): Unit = runBlocking {
        // Dedicated synthetic IDs, no deletion/reset. The host also refuses non-emulator serials.
        if (db.profileDao().getById(profile) == null) {
            db.profileDao().insert(ProfileEntity(id = profile, name = name, avatarColor = 1, createdAt = 99000))
            db.sourceDao().insert(SourceEntity(id = profile, name = "Synthetic performance source", type = SourceType.M3U,
                url = "http://127.0.0.1:9/performance.m3u", syncMovies = true, syncSeries = true))
            db.sourceDao().link(ProfileSourceCrossRef(profile, profile))
            val names = listOf("SVT1 HD", "SVT2 HD", "TV3 HD", "TV4 HD", "Kanal 5 HD", "TV6 HD", "Sjuan HD", "TV8 HD", "Kanal 9 HD", "TV10 HD", "TV4 Hockey HD") +
                (1..12).map { "TV4 Sport Live $it HD" }
            for (batch in (0 until 12000).chunked(400)) db.channelDao().insertAll(batch.map { index ->
                ChannelEntity(id = 9900000L + index, sourceId = profile,
                    name = names.getOrNull(index) ?: "Synthetic other channel $index", remoteId = "perf-$index",
                    streamUrl = "http://127.0.0.1:9/perf/$index", epgChannelId = "perf-$index")
            })
            db.favoriteDao().add(FavoriteEntity(profileId = profile, mediaType = MediaType.LIVE, itemId = 9900000))
            db.historyDao().record(WatchHistoryEntity(profileId = profile, mediaType = MediaType.LIVE, itemId = 9900000))
        }
        // Films and series with generated posters (own guard): Film/Serier scrolling and the design captures.
        SyntheticVodLibrary.seed(app, db, profile)
        // Re-normalize opt-in synthetic settings even on a previously seeded disposable image.
        // Otherwise a prior populated screenshot journey can enable SHL/weather in later timings.
        settings.setWeatherEnabled(false)
        settings.setActiveProfile(profile)
        settings.setStartupMode(profile, StartupMode.HOME)
        settings.setUpdateCheckOnStart(false)
        settings.setHeroPreviewEnabled(false)
        settings.setLivePreviewEnabled(false)
        app.getSharedPreferences("mintv-companion", 0).edit().putBoolean("shl-enabled", false).putBoolean("broadcast-enabled", false).commit()
    }

    private fun waitTag(tag: String) {
        try { compose.waitUntil(20_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() } }
        catch (error: Throwable) {
            val dir = File(app.getExternalFilesDir(null), "performance").apply { mkdirs() }
            File(dir, "probe-failure-tree.txt").writeText(compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 8))
            instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
                File(dir, "probe-failure.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; bitmap.recycle()
            }
            throw error
        }
    }
    private fun chooseSyntheticProfile(profileName: String = name) {
        compose.waitUntil(20_000) { compose.onAllNodesWithTag("top-HOME").fetchSemanticsNodes().isNotEmpty() || compose.onAllNodesWithText(profileName).fetchSemanticsNodes().isNotEmpty() }
        if (compose.onAllNodesWithTag("top-HOME").fetchSemanticsNodes().isNotEmpty()) return
        // The label intentionally sits outside the clickable avatar. Use its aligned remote target.
        val label = compose.onNodeWithText(profileName).fetchSemanticsNode().boundsInRoot
        val tile = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            .filter { it.boundsInRoot.bottom <= label.top && it.boundsInRoot.center.x in label.left..label.right }
            .minByOrNull { kotlin.math.abs(it.boundsInRoot.center.x - label.center.x) } ?: error("Synthetic profile avatar unavailable")
        compose.onNode(SemanticsMatcher("synthetic profile avatar") { it.id == tile.id }).performSemanticsAction(SemanticsActions.RequestFocus)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
    }
    private fun press(code: Int) {
        val down = SystemClock.uptimeMillis()
        instrumentation.sendKeySync(KeyEvent(down, down, KeyEvent.ACTION_DOWN, code, 0))
        instrumentation.sendKeySync(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
        compose.waitForIdle()
    }
    private fun focus(tag: String) { compose.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.RequestFocus); compose.waitForIdle() }
    private fun ready(destination: String) {
        waitTag("top-$destination")
        compose.onNodeWithTag("top-$destination").assertIsSelected()
        when (destination) {
            "HOME" -> { waitTag("smart-channel-svt1"); waitTag("smart-hero-play") }
            "TV" -> waitTag("swedish-channel-svt1")
            // Search when the dataset syncs no movies or series; otherwise the tab's first rows.
            "MOVIES", "SERIES" -> compose.waitUntil(20_000) { compose.onAllNodes(SemanticsMatcher("Film/Serier content") {
                it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.TestTag) &&
                    it.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag].startsWith("vod-")
            }).fetchSemanticsNodes().isNotEmpty() }
            "PROFILE" -> waitTag("settings-categories")
            "SPORT" -> waitTag("sport-scores")
        }
    }
    private val workKinds = listOf("CATALOG", "GUIDE_SUMMARIES", "PUBLIC_HTTP", "CATALOG_VERSION")
    private fun readerWork(): List<Long>? = runCatching {
        val type = Class.forName("tv.own.owntv.features.catalog.NativeReadWork")
        @Suppress("UNCHECKED_CAST")
        (type.getMethod("snapshot").invoke(type.getField("INSTANCE").get(null)) as List<Long>)
    }.getOrNull()
    private val memorySummaries = mutableListOf<Map<String, String>>()
    private fun pss(): Int {
        val info = Debug.MemoryInfo().also(Debug::getMemoryInfo)
        memorySummaries += info.memoryStats
        return info.totalPss
    }

    @Test fun captureNativeProductionScreens() {
        val intent = app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            chooseSyntheticProfile(); ready("HOME")
            for (destination in listOf("HOME", "TV", "SPORT", "MOVIES", "SERIES", "PROFILE")) {
                focus("top-$destination"); press(KeyEvent.KEYCODE_DPAD_CENTER); ready(destination)
                capture(scenario, destination)
            }
            // Optional global route is present only in the v0.16 update workstream. The same
            // harness remains usable against the untouched baseline production APK.
            if (compose.onAllNodesWithTag("header-update").fetchSemanticsNodes().isNotEmpty()) {
                focus("header-update"); press(KeyEvent.KEYCODE_DPAD_CENTER)
                compose.waitUntil(5_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
                capture(scenario, "UPDATE")
                press(KeyEvent.KEYCODE_BACK); compose.onNodeWithTag("header-update").assertIsFocused()
            }
        }
    }

    private fun capture(scenario: ActivityScenario<MainActivity>, destination: String) {
                val drawn = java.util.concurrent.CountDownLatch(1)
                scenario.onActivity { activity -> activity.window.decorView.postOnAnimation {
                    activity.window.decorView.postOnAnimation { drawn.countDown() }
                } }
                assertTrue("Wait for real presentation frames", drawn.await(3, java.util.concurrent.TimeUnit.SECONDS))
                // Native activity/dialog window transitions are outside Compose's idle clock.
                // Capture only their settled presentation; measured journeys never call this helper.
                Thread.sleep(300)
                val bitmap = instrumentation.uiAutomation.takeScreenshot()
                val dir = File(app.getExternalFilesDir(null), "performance/native").apply { mkdirs() }
                File(dir, "$destination-${bitmap.width}x${bitmap.height}.png").outputStream().use { output ->
                    assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output))
                }; bitmap.recycle()
    }

    /** Isolates the visible horizontal row; the full journey also includes scrolling and idling. */
    @Test fun capturePopulatedNativeShell(): Unit = runBlocking {
        seedDesignReview(app, db, settings)
        // Reproduce the actual upgraded-Stable regression with old persisted settings.
        // This is an emulator-only synthetic profile, never the owner's device data.
        settings.setNavMenuMode(SettingsRepository.NavMenuMode.STATIC)
        settings.setNavMenuHidden(setOf("LIVE_TV"))
        settings.setLiveView(SettingsRepository.LiveView.GUIDE)
        val baseline = InstrumentationRegistry.getArguments().getString("reviewBaseline") == "true"
        val video = tv.own.owntv.home.LoopbackVideoFixture(instrumentation.context.assets.open("live-entry-bars.mp4").use { it.readBytes() })
        val hockeyId = 9900013L
        val original = db.channelDao().getById(hockeyId)!!
        db.channelDao().updateAll(listOf(original.copy(streamUrl = video.url(3))))
        try {
            for (size in listOf("1920x1080", "1280x720")) {
                // This journey also plays a synthetic Sport stream, which records TV4 as
                // the last Live channel. Reset only the disposable synthetic profile's
                // Live history before each screen-size pass, so the SVT1 Home assertion
                // tests the intended initial state rather than the previous pass's playback.
                db.historyDao().clearType(profile, MediaType.LIVE)
                db.historyDao().record(WatchHistoryEntity(profileId = profile, mediaType = MediaType.LIVE, itemId = 9900000))
                shell("wm size $size")
                shell("wm density ${if (size == "1280x720") 213 else 320}")
                settings.setActiveProfile(profile)
                val intent = app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!
                ActivityScenario.launch<MainActivity>(intent).use { scenario ->
                    chooseSyntheticProfile(); waitTag("smart-channel-svt1")
                    for (destination in listOf("HOME", "TV", "SPORT", "MOVIES", "SERIES", "PROFILE")) {
                        focus("top-$destination"); press(KeyEvent.KEYCODE_DPAD_CENTER)
                        if (destination == "HOME") {
                            waitTag("smart-channel-svt1")
                            compose.waitUntil(15_000) { compose.onAllNodes(hasText("Färjestad", substring = true)).fetchSemanticsNodes().isNotEmpty() }
                        } else ready(destination)
                        press(KeyEvent.KEYCODE_DPAD_DOWN)
                        if (destination == "TV") press(KeyEvent.KEYCODE_DPAD_DOWN)
                        capture(scenario, "POPULATED_$destination")
                        if (destination == "HOME" && !baseline) {
                            compose.onNodeWithTag("smart-last-live").assertTextContains("SVT1", substring = true)
                            compose.waitUntil(5_000) { compose.onAllNodes(hasText("Syntetiskt program 0", substring = true) and
                                hasAnyAncestor(hasTestTag("smart-hero"))).fetchSemanticsNodes().isNotEmpty() }
                            // Compose's locale can differ from Activity.getString after a locale
                            // change in this process. Identify the focused hero action structurally;
                            // opening the exact match below still verifies the action's meaning.
                            val hero = hasAnyAncestor(hasTestTag("smart-hero"))
                            // The matchday hero is one focusable match card (C1); other heroes focus an action button.
                            val action = if (compose.onAllNodes(hasTestTag("smart-hero-match")).fetchSemanticsNodes().isNotEmpty()) {
                                compose.onNode(hasTestTag("smart-hero-match"))
                            } else {
                                val text = compose.onNode(isFocused() and hero).fetchSemanticsNode()
                                    .config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString("") { it.text }
                                compose.onNode(hasText(text) and isFocusable() and hero)
                            }
                            action.assertIsFocused(); press(KeyEvent.KEYCODE_DPAD_CENTER)
                            waitTag("sport-match-details"); capture(scenario, "HOME_MATCH_DETAILS")
                            press(KeyEvent.KEYCODE_BACK)
                            compose.waitUntil(5_000) { runCatching { action.assertIsFocused(); true }.getOrDefault(false) }
                            val held = SystemClock.uptimeMillis()
                            instrumentation.sendKeySync(KeyEvent(held, held, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
                            Thread.sleep(650)
                            instrumentation.sendKeySync(KeyEvent(held, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0))
                            waitTag("sport-manual-picker"); press(KeyEvent.KEYCODE_BACK)
                            waitTag("sport-match-details"); press(KeyEvent.KEYCODE_BACK)
                            compose.waitUntil(5_000) { runCatching { action.assertIsFocused(); true }.getOrDefault(false) }
                        }
                    }
                    focus("header-update"); press(KeyEvent.KEYCODE_DPAD_CENTER)
                    compose.waitUntil(5_000) { compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
                    capture(scenario, "POPULATED_UPDATE")
                    press(KeyEvent.KEYCODE_BACK); compose.onNodeWithTag("header-update").assertIsFocused()

                    focus("top-TV"); press(KeyEvent.KEYCODE_DPAD_CENTER); ready("TV")
                    focus("tv-category-GENERAL"); press(KeyEvent.KEYCODE_DPAD_CENTER)
                    val lateChannelTag = if (size == "1920x1080") "swedish-channel-tv6" else "swedish-channel-svt1varmland"
                    val lateGuideKey = if (size == "1920x1080") "perf-5" else "perf-60"
                    waitTag(lateChannelTag); focus(lateChannelTag)
                    val guideBounds = compose.onNodeWithTag(lateChannelTag).getUnclippedBoundsInRoot()
                    val lateTitle = "Syntetiskt sent program med en lång svensk titel som fyller två rader"
                    db.epgDao().upsertProgrammes(listOf(EpgProgrammeEntity(sourceId = profile, epgChannelId = lateGuideKey,
                        startMs = System.currentTimeMillis() - 60_000, stopMs = System.currentTimeMillis() + 3_600_000, title = lateTitle)))
                    compose.waitUntil(10_000) { compose.onAllNodesWithText(lateTitle).fetchSemanticsNodes().isNotEmpty() }
                    compose.onNodeWithTag(lateChannelTag).assertIsFocused()
                    if (!baseline) assertEquals(guideBounds, compose.onNodeWithTag(lateChannelTag).getUnclippedBoundsInRoot())
                    capture(scenario, "TV_LATE_GUIDE")
                    focus("tv-category-OTHER"); press(KeyEvent.KEYCODE_DPAD_CENTER)
                    press(KeyEvent.KEYCODE_DPAD_DOWN)
                    repeat(6) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
                    val channelMatcher = SemanticsMatcher("logical TV channel") {
                        it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.TestTag) &&
                            it.config[androidx.compose.ui.semantics.SemanticsProperties.TestTag].startsWith("swedish-channel-")
                    }
                    val focused = compose.onNode(isFocused() and channelMatcher)
                    focused.assertIsDisplayed()
                    val tag = focused.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.TestTag]
                    capture(scenario, "TV_32_CHANNELS")
                    val down = SystemClock.uptimeMillis()
                    instrumentation.sendKeySync(KeyEvent(down, down, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0))
                    Thread.sleep(650)
                    instrumentation.sendKeySync(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER, 0))
                    waitTag("channel-quick-menu"); capture(scenario, "QUICK_MENU")
                    focus("quick-sources"); press(KeyEvent.KEYCODE_DPAD_CENTER)
                    waitTag("source-picker"); capture(scenario, "SOURCE_PICKER")
                    press(KeyEvent.KEYCODE_BACK)
                    compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag(tag).assertIsFocused(); true }.getOrDefault(false) }

                    focus("header-epg-refresh"); press(KeyEvent.KEYCODE_DPAD_CENTER)
                    compose.onNodeWithTag("header-epg-refresh").assertIsFocused()
                    focus("top-SPORT"); press(KeyEvent.KEYCODE_DPAD_CENTER); ready("SPORT")
                    press(KeyEvent.KEYCODE_DPAD_DOWN)
                    val hockeyLabels = listOf("TV4 Hockey HD", "TV4 Sport Live 1 HD", "TV4 Sport Live 2 HD", "TV4 Sport Live 3 HD")
                    fun hockeyCard(label: String) = compose.onNode(hasText(label) and isFocusable())
                    fun focusedSportChannel(): Int = hockeyLabels.indexOfFirst {
                        runCatching { hockeyCard(it).assertIsFocused(); true }.getOrDefault(false)
                    }
                    repeat(5) { if (focusedSportChannel() < 0) press(KeyEvent.KEYCODE_DPAD_DOWN) }
                    val channelEntry = focusedSportChannel()
                    check(channelEntry == 0 || channelEntry == 3) {
                        // Diagnostics: where focus is and what Sport shows, in the log itself.
                        val focused = runCatching { compose.onNode(isFocused()).printToString() }.getOrDefault("no focused node")
                        // The runner prints only the end of the message: the focused node goes last.
                        "Unexpected synthetic Sport entry: $channelEntry\nTREE:\n" +
                            runCatching { compose.onRoot(useUnmergedTree = false).printToString(maxDepth = 6) }.getOrDefault("").take(4_000) +
                            "\nFOCUSED: $focused"
                    }
                    if (channelEntry != 3) repeat(3) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
                    hockeyCard(hockeyLabels[3]).assertIsFocused()
                    lateinit var vm: tv.own.owntv.features.live.LiveViewModel
                    scenario.onActivity { activity ->
                        vm = androidx.lifecycle.ViewModelProvider(activity, object : androidx.lifecycle.ViewModelProvider.Factory {
                            @Suppress("UNCHECKED_CAST") override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                                GlobalContext.get().get<tv.own.owntv.features.live.LiveViewModel>() as T
                        })[tv.own.owntv.features.live.LiveViewModel::class.java]
                    }
                    press(KeyEvent.KEYCODE_DPAD_CENTER)
                    compose.waitUntil(15_000) { compose.onAllNodesWithTag("navigation-global").fetchSemanticsNodes().isEmpty() }
                    compose.waitUntil(15_000) { vm.previewEngine.state.value == tv.own.owntv.player.LivePreviewEngine.State.PLAYING }
                    capture(scenario, "SPORT_LOOPBACK_PLAYBACK")
                    press(KeyEvent.KEYCODE_BACK) // The existing visible HUD is the first finite Back level.
                    if (compose.onAllNodesWithTag("navigation-global").fetchSemanticsNodes().isEmpty()) press(KeyEvent.KEYCODE_BACK)
                    waitTag("top-SPORT")
                    try {
                        compose.waitUntil(5_000) { runCatching { hockeyCard(hockeyLabels[3]).assertIsFocused(); true }.getOrDefault(false) }
                    } catch (error: Throwable) {
                        val dir = File(app.getExternalFilesDir(null), "performance/native").apply { mkdirs() }
                        File(dir, "SPORT_RETURN-${size}-focus.txt").writeText(compose.onRoot(useUnmergedTree = true).printToString(maxDepth = 12))
                        capture(scenario, "SPORT_RETURN_FAILURE")
                        if (!baseline) throw error // Baseline collection records the defect; candidate/CI must pass.
                    }
                    settings.setActiveProfile(99001)
                    compose.waitUntil(15_000) { vm.homeLibraryContext.value.first == 99001L }
                    assertTrue(vm.homeLibraryContext.value.second.isEmpty())
                    compose.waitUntil(5_000) { compose.onAllNodesWithText("Synthetic empty profile").fetchSemanticsNodes().isNotEmpty() }
                    chooseSyntheticProfile("Synthetic empty profile")
                    waitTag("top-HOME")
                    focus("top-HOME"); press(KeyEvent.KEYCODE_DPAD_CENTER)
                    compose.onNodeWithTag("smart-channel-svt1").assertDoesNotExist()
                    compose.onNodeWithTag("sport-live-$hockeyId").assertDoesNotExist()
                    settings.setActiveProfile(profile)
                    compose.waitUntil(5_000) { compose.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
                    chooseSyntheticProfile(); waitTag("top-HOME")
                }
            }
        } finally {
            settings.setLiveView(SettingsRepository.LiveView.LIST)
            settings.setNavMenuHidden(emptySet())
            video.close()
            db.channelDao().updateAll(listOf(original))
            shell("wm size reset")
            shell("wm density reset")
        }
    }

    /** 0.24 one Sport: Min TV's rows on top of OwnTV's Sports page, and the remote moving between them. */
    @Test fun captureNativeSportHubRoutes(): Unit = runBlocking {
        seedDesignReview(app, db, settings)
        val teams = GlobalContext.get().get<tv.own.owntv.features.home.SportsPreferences>()
        val before = teams.read(profile)
        try {
            for (size in listOf("1920x1080", "1280x720")) {
                shell("wm size $size"); shell("wm density ${if (size == "1280x720") 213 else 320}")
                settings.setActiveProfile(profile)
                ActivityScenario.launch<MainActivity>(app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!).use { scenario ->
                    chooseSyntheticProfile(); waitTag("top-SPORT")
                    focus("top-SPORT"); press(KeyEvent.KEYCODE_DPAD_CENTER); ready("SPORT")
                    fun focusedTag(): String? = runCatching<String?> { compose.onNode(isFocused()).fetchSemanticsNode().config
                        .getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { null } }.getOrNull()
                    fun inPage() = compose.onAllNodes(isFocused() and hasAnyAncestor(hasTestTag("sport-scores"))).fetchSemanticsNodes().isNotEmpty()
                    // The channel row loads asynchronously; before it is there, Down rightly enters the chips.
                    compose.waitUntil(15_000) { compose.onAllNodes(SemanticsMatcher("sport-live card") {
                        it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { null }?.startsWith("sport-live-") == true
                    }).fetchSemanticsNodes().isNotEmpty() }
                    press(KeyEvent.KEYCODE_DPAD_DOWN)
                    // The first row is the profile's sports channels now.
                    compose.waitUntil(10_000) { focusedTag()?.startsWith("sport-live-") == true }
                    capture(scenario, "SPORT_ONE_TOP")
                    // Move to the second channel: the remembered card, not the first, is what Up and Down return to.
                    press(KeyEvent.KEYCODE_DPAD_RIGHT)
                    compose.waitUntil(5_000) { focusedTag()?.startsWith("sport-live-") == true }
                    val live = focusedTag()!!
                    // Down leaves Min TV's rows for OwnTV's page (team games, then scores and chips).
                    repeat(3) { if (focusedTag()?.startsWith("sport-") != false) press(KeyEvent.KEYCODE_DPAD_DOWN) }
                    compose.waitUntil(5_000) { inPage() && focusedTag()?.startsWith("sport-live-") != true }
                    capture(scenario, "SPORT_ONE_PAGE")
                    // Up comes back through the page's chips and tabs to the same channel card (Min TV's rows
                    // are above the section's header), and one more Up reaches the top tab.
                    val path = mutableListOf<String?>()
                    repeat(6) { if (focusedTag() != live) { press(KeyEvent.KEYCODE_DPAD_UP); compose.waitForIdle(); path += focusedTag() } }
                    try { compose.waitUntil(5_000) { focusedTag() == live } } catch (error: Throwable) {
                        throw AssertionError("Up did not return to $live; focus went: $path", error)
                    }
                    press(KeyEvent.KEYCODE_DPAD_UP)
                    compose.waitUntil(5_000) { runCatching { compose.onNodeWithTag("top-SPORT").assertIsFocused(); true }.getOrDefault(false) }
                    // Down again lands on the same card, not the first one or the chips.
                    press(KeyEvent.KEYCODE_DPAD_DOWN)
                    compose.waitUntil(5_000) { focusedTag() == live }
                    assertEquals(before, teams.read(profile))
                }
            }
        } finally {
            shell("wm size reset"); shell("wm density reset")
        }
    }

    @Test fun visibleSportRowProbe() {
        val label = InstrumentationRegistry.getArguments().getString("perfLabel", "unlabelled")!!
        require(label.matches(Regex("[a-z0-9-]{1,60}")))
        val intent = app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!
        ActivityScenario.launch<MainActivity>(intent).use {
            chooseSyntheticProfile(); ready("HOME")
            focus("top-SPORT"); press(KeyEvent.KEYCODE_DPAD_CENTER); ready("SPORT")
            val firstCard = compose.onNode(hasText("TV4 Hockey HD") and isFocusable())
            val secondCard = compose.onNode(hasText("TV4 Sport Live 1 HD") and isFocusable())
            compose.waitUntil(5_000) { runCatching { firstCard.assertExists(); secondCard.assertExists(); true }.getOrDefault(false) }
            firstCard.performSemanticsAction(SemanticsActions.RequestFocus); compose.waitForIdle()
            val samples = mutableListOf<Double>()
            repeat(42) { iteration ->
                val at = SystemClock.elapsedRealtimeNanos()
                press(KeyEvent.KEYCODE_DPAD_RIGHT); secondCard.assertIsFocused()
                press(KeyEvent.KEYCODE_DPAD_LEFT); firstCard.assertIsFocused()
                if (iteration >= 2) samples += (SystemClock.elapsedRealtimeNanos() - at) / 1e6
            }
            val result = org.json.JSONObject().put("label", label).put("dataset", "synthetic-12000-channel-v1")
                .put("measurement", "visible_sport_right_left_ms").put("samples_ms", org.json.JSONArray(samples))
            val dir = File(app.getExternalFilesDir(null), "performance").apply { mkdirs() }
            File(dir, "$label.json").writeText(result.toString(2))
        }
    }

    @Test fun repeatedProductionNavigation(): Unit = runBlocking {
        assertNotNull(db.profileDao().getById(profile))
        val label = InstrumentationRegistry.getArguments().getString("perfLabel", "unlabelled")!!
        require(label.matches(Regex("[a-z0-9-]{1,60}")))
        val samples = mutableMapOf<String, MutableList<Double>>()
        val memory = mutableListOf<Int>()
        val frames = Collections.synchronizedList(mutableListOf<Long>())
        var lostCallbacks = 0L
        val worker = HandlerThread("MinTV-frame-metrics").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, metric, lost ->
            frames.add(metric.getMetric(FrameMetrics.TOTAL_DURATION)); lostCallbacks += lost
        }
        val workBefore = readerWork()
        val runtimeBefore = Debug.getRuntimeStats()
        val cpuBefore = Process.getElapsedCpuTime()
        val rxBefore = TrafficStats.getUidRxBytes(Process.myUid())
        val txBefore = TrafficStats.getUidTxBytes(Process.myUid())
        fun measure(key: String, block: () -> Unit) {
            val at = SystemClock.elapsedRealtimeNanos(); block(); compose.waitForIdle()
            samples.getOrPut(key) { mutableListOf() }.add((SystemClock.elapsedRealtimeNanos() - at) / 1e6)
        }
        val launchAt = SystemClock.elapsedRealtimeNanos()
        val intent = app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            chooseSyntheticProfile()
            ready("HOME")
            samples.getOrPut("instrumented_launch_to_useful_home_ms") { mutableListOf() }.add((SystemClock.elapsedRealtimeNanos() - launchAt) / 1e6)
            scenario.onActivity { it.window.addOnFrameMetricsAvailableListener(listener, Handler(worker.looper)) }
            memory += pss()
            // Two unreported warmups, then 20 identical cycles. No provider playback or fabricated TTFF.
            repeat(22) { iteration ->
                for (destination in listOf("TV", "SPORT", "MOVIES", "SERIES", "PROFILE", "HOME")) {
                    focus("top-$destination")
                    val action = { press(KeyEvent.KEYCODE_DPAD_CENTER); ready(destination) }
                    if (iteration < 2) action() else measure("enter_${destination.lowercase()}_ms", action)
                    if (destination == "MOVIES") {
                        // From the tab into the content and back. With films in the library the first row
                        // takes focus (the search field only exists when it is empty), so wait on the tab.
                        focus("top-MOVIES")
                        fun tabFocused() = runCatching { compose.onNodeWithTag("top-MOVIES").assertIsFocused(); true }.getOrDefault(false)
                        val content: () -> Unit = {
                            press(KeyEvent.KEYCODE_DPAD_DOWN); compose.waitUntil(5_000) { !tabFocused() }
                            press(KeyEvent.KEYCODE_DPAD_UP); compose.waitUntil(5_000) { tabFocused() }
                        }
                        if (iteration < 2) content() else measure("vod_content_down_up_ms", content)
                    }
                }
                focus("top-HOME")
                val dpad: () -> Unit = { press(KeyEvent.KEYCODE_DPAD_RIGHT); compose.onNodeWithTag("top-TV").assertIsFocused(); press(KeyEvent.KEYCODE_DPAD_LEFT); compose.onNodeWithTag("top-HOME").assertIsFocused() }
                if (iteration < 2) dpad() else measure("dpad_right_left_ms", dpad)
                if (iteration % 5 == 0) memory += pss()
            }
            repeat(10) {
                measure("background_resume_ms") {
                    scenario.moveToState(Lifecycle.State.CREATED)
                    scenario.moveToState(Lifecycle.State.RESUMED)
                    ready("HOME")
                }
            }
            memory += pss()
            scenario.onActivity { it.window.removeOnFrameMetricsAvailableListener(listener) }
        }
        worker.quitSafely(); worker.join(2_000)
        val rxAfter = TrafficStats.getUidRxBytes(Process.myUid())
        val txAfter = TrafficStats.getUidTxBytes(Process.myUid())
        val root = JSONObject().put("label", label).put("dataset", "synthetic-12000-channel-v1")
            .put("package", app.packageName).put("sdk", android.os.Build.VERSION.SDK_INT)
            .put("measurements_ms", JSONObject().apply { samples.forEach { (k,v) -> put(k, JSONArray(v)) } })
            .put("pss_kib_samples", JSONArray(memory)).put("cpu_process_ms", Process.getElapsedCpuTime() - cpuBefore)
            .put("memory_summary_samples", JSONArray(memorySummaries.map { JSONObject(it) }))
            .put("art_runtime_before", JSONObject(runtimeBefore)).put("art_runtime_after", JSONObject(Debug.getRuntimeStats()))
            .put("app_reader_work_delta", JSONObject().apply {
                val after = readerWork()
                if (workBefore != null && after != null) after.forEachIndexed { i, count -> put(workKinds[i], count - workBefore[i]) }
                else put("instrumented", false)
            })
            .put("network_rx_bytes", if (rxBefore >= 0 && rxAfter >= rxBefore) rxAfter - rxBefore else JSONObject.NULL)
            .put("network_tx_bytes", if (txBefore >= 0 && txAfter >= txBefore) txAfter - txBefore else JSONObject.NULL)
            .put("frame_duration_ns", JSONArray(frames.toList())).put("frame_callback_drops", lostCallbacks)
            .put("unmeasured", JSONArray(listOf("real_provider_first_video_frame", "channel_zap_first_frame", "SVT_Play_Telenor_Twitch_return", "physical_peak_pss")))
        val directory = File(app.getExternalFilesDir(null), "performance").apply { mkdirs() }
        File(directory, "$label.json").writeText(root.toString())
        assertEquals(profile, settings.activeProfileIdNow())
        assertEquals(12000, db.channelDao().countForSourceOnce(profile))
    }

    /**
     * Channel-change time on a disposable emulator: fullscreen live on the synthetic SVT1, then
     * isolated CH+ presses (3 s apart, so the zap burst delay does not apply) over local loopback
     * video. Per press: key to the new channel's engine PLAYING, from the app's own state. The engine's
     * "zap key press to first frame" lines (OwnTV-LivePreviewEngine) are read by the caller's logcat.
     */
    @Test fun zapTiming(): Unit = runBlocking {
        val video = tv.own.owntv.home.LoopbackVideoFixture(instrumentation.context.assets.open("live-entry-bars.mp4").use { it.readBytes() })
        // CH+ from SVT1 can land on any seeded channel up to the regional 9900060, so all of them get a
        // playable loopback URL. The fixture only serves /0.mp4../4.mp4; the query keeps each URL unique.
        val ids = (0L..60L).map { 9900000L + it }
        val originals = ids.mapNotNull { db.channelDao().getById(it) }
        db.channelDao().updateAll(originals.mapIndexed { index, channel -> channel.copy(streamUrl = video.url(index % 5) + "?ch=$index") })
        val fixtureBase = video.url(0).substringBeforeLast('/')
        val times = JSONArray()
        try {
            settings.setActiveProfile(profile)
            ActivityScenario.launch<MainActivity>(app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!).use { scenario ->
                chooseSyntheticProfile(); waitTag("top-HOME")
                lateinit var vm: tv.own.owntv.features.live.LiveViewModel
                scenario.onActivity { activity ->
                    vm = androidx.lifecycle.ViewModelProvider(activity, object : androidx.lifecycle.ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST") override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                            GlobalContext.get().get<tv.own.owntv.features.live.LiveViewModel>() as T
                    })[tv.own.owntv.features.live.LiveViewModel::class.java]
                }
                focus("top-TV"); press(KeyEvent.KEYCODE_DPAD_CENTER); ready("TV")
                focus("swedish-channel-svt1"); press(KeyEvent.KEYCODE_DPAD_CENTER)
                fun playing() = vm.previewEngine.state.value == tv.own.owntv.player.LivePreviewEngine.State.PLAYING
                compose.waitUntil(20_000) { compose.onAllNodesWithTag("navigation-global").fetchSemanticsNodes().isEmpty() && playing() }
                Thread.sleep(3_000)
                repeat(8) { step ->
                    val before = vm.previewChannel.value?.id
                    val pressed = SystemClock.elapsedRealtime()
                    press(KeyEvent.KEYCODE_CHANNEL_UP)
                    var changedAt = 0L
                    val arrived = runCatching { compose.waitUntil(15_000) {
                        if (changedAt == 0L && vm.previewChannel.value?.id != before) changedAt = SystemClock.elapsedRealtime()
                        // The engine's URL moves with the new tune; until then PLAYING is the old channel's.
                        changedAt != 0L && vm.previewEngine.currentUrl == vm.previewChannel.value?.streamUrl && playing()
                    } }.isSuccess
                    if (!arrived) {
                        // Evidence instead of a bare timeout: which half (channel change or playback) never came.
                        val channel = vm.previewChannel.value
                        instrumentation.sendStatus(2, android.os.Bundle().apply { putString("stream",
                            "ZAP step=$step timeout before=$before now=${channel?.id} changed=${changedAt != 0L} " +
                                "fixture=${channel?.streamUrl?.startsWith(fixtureBase) == true} " +
                                "engineMatches=${vm.previewEngine.currentUrl == channel?.streamUrl} state=${vm.previewEngine.state.value} " +
                                "onExo=${vm.liveOnExo.value} notice=${vm.liveEntryNotice.value}\n" +
                                tv.own.owntv.player.LiveEntryDiagnostics.trace.report().lines().takeLast(8).joinToString("\n") + "\n") })
                        times.put(JSONObject().put("step", step).put("timeout", true).put("changed", changedAt != 0L))
                        Thread.sleep(3_000)
                        return@repeat
                    }
                    val done = SystemClock.elapsedRealtime()
                    times.put(JSONObject().put("step", step).put("channelMs", changedAt - pressed).put("playingMs", done - pressed))
                    instrumentation.sendStatus(2, android.os.Bundle().apply { putString("stream", "ZAP step=$step channelMs=${changedAt - pressed} playingMs=${done - pressed}\n") })
                    Thread.sleep(3_000)
                }
            }
        } finally {
            db.channelDao().updateAll(originals)
            video.close()
        }
        val dir = File(app.getExternalFilesDir(null), "performance").apply { mkdirs() }
        File(dir, "zap.json").writeText(JSONObject().put("zaps", times).toString(2))
    }

    /**
     * Long-running stability (the app stays on for hours on the television): one process, for
     * `soakMinutes` (default 30), alternating fullscreen live with CH+ over local loopback video and
     * a pass through every tab. Memory is sampled after a GC once per cycle, so a cache or engine that
     * keeps growing shows as a rising line rather than as noise. Opt-in like the rest of this class;
     * tools/performance/summarize-soak.py compares the start and end against the Chromecast budget.
     */
    @Test fun soak(): Unit = runBlocking {
        val minutes = InstrumentationRegistry.getArguments().getString("soakMinutes", "30")!!.toInt().coerceIn(1, 240)
        val video = tv.own.owntv.home.LoopbackVideoFixture(instrumentation.context.assets.open("live-entry-bars.mp4").use { it.readBytes() })
        val ids = (0L until 11L).map { 9900000L + it }
        val originals = ids.mapNotNull { db.channelDao().getById(it) }
        db.channelDao().updateAll(originals.mapIndexed { index, channel -> channel.copy(streamUrl = video.url(index)) })
        val samples = JSONArray()
        val failures = JSONArray()
        val started = SystemClock.elapsedRealtime()
        // Thread names grouped with digits stripped ("pool-3-thread-2" -> "pool-#-thread-#"), to name a thread leak.
        fun threadCensus(): JSONObject = JSONObject().apply {
            (File("/proc/self/task").listFiles().orEmpty())
                .mapNotNull { runCatching { File(it, "comm").readText().trim().replace(Regex("[0-9]+"), "#") }.getOrNull() }
                .groupingBy { it }.eachCount().toSortedMap().forEach { (name, count) -> put(name, count) }
        }
        var censusStart: JSONObject? = null
        var censusEnd: JSONObject? = null
        fun sample(cycle: Int, phase: String) {
            Runtime.getRuntime().gc(); Thread.sleep(300); Runtime.getRuntime().gc()
            val info = Debug.MemoryInfo().also(Debug::getMemoryInfo)
            val stats = info.memoryStats
            val runtime = Runtime.getRuntime()
            val threads = runCatching { File("/proc/self/status").readLines().first { it.startsWith("Threads:") }.substringAfter(':').trim().toInt() }.getOrDefault(-1)
            val row = JSONObject().put("t_s", (SystemClock.elapsedRealtime() - started) / 1000).put("cycle", cycle).put("phase", phase)
                .put("pss_kib", info.totalPss).put("java_heap_kib", stats["summary.java-heap"]?.toIntOrNull() ?: -1)
                .put("native_heap_kib", stats["summary.native-heap"]?.toIntOrNull() ?: -1).put("graphics_kib", stats["summary.graphics"]?.toIntOrNull() ?: -1)
                .put("code_kib", stats["summary.code"]?.toIntOrNull() ?: -1).put("private_other_kib", stats["summary.private-other"]?.toIntOrNull() ?: -1)
                .put("system_kib", stats["summary.system"]?.toIntOrNull() ?: -1)
                .put("java_used_kib", (runtime.totalMemory() - runtime.freeMemory()) / 1024).put("threads", threads)
                // Decoded images live in the native heap; the cache's share tells a full cache from a leak.
                // mpv's demuxer cache is native too; a box that learned ExoPlayer cannot keep up moves to mpv.
                .put("mpv_loaded", runCatching { java.io.File("/proc/self/maps").useLines { l -> l.any { "libmpv" in it } } }.getOrDefault(false))
                .put("image_cache_kib", runCatching { coil3.SingletonImageLoader.get(app).memoryCache?.size?.div(1024) }.getOrNull() ?: -1)
            samples.put(row)
            instrumentation.sendStatus(2, android.os.Bundle().apply { putString("stream", "SOAK $row\n") })
        }
        try {
            settings.setActiveProfile(profile)
            ActivityScenario.launch<MainActivity>(app.packageManager.getLeanbackLaunchIntentForPackage(app.packageName)!!).use { scenario ->
                chooseSyntheticProfile(); ready("HOME")
                lateinit var vm: tv.own.owntv.features.live.LiveViewModel
                scenario.onActivity { activity ->
                    vm = androidx.lifecycle.ViewModelProvider(activity, object : androidx.lifecycle.ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST") override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                            GlobalContext.get().get<tv.own.owntv.features.live.LiveViewModel>() as T
                    })[tv.own.owntv.features.live.LiveViewModel::class.java]
                }
                fun playing() = vm.previewEngine.state.value == tv.own.owntv.player.LivePreviewEngine.State.PLAYING
                sample(0, "start")
                var cycle = 0
                while (SystemClock.elapsedRealtime() - started < minutes * 60_000L) {
                    cycle++
                    try {
                        // Fullscreen live and ten channel changes, 2 s apart (past the zap-burst delay).
                        focus("top-TV"); press(KeyEvent.KEYCODE_DPAD_CENTER); ready("TV")
                        focus("swedish-channel-svt1"); press(KeyEvent.KEYCODE_DPAD_CENTER)
                        compose.waitUntil(20_000) { compose.onAllNodesWithTag("navigation-global").fetchSemanticsNodes().isEmpty() && playing() }
                        repeat(10) {
                            press(KeyEvent.KEYCODE_CHANNEL_UP)
                            Thread.sleep(2_000)
                        }
                        compose.waitUntil(20_000) { playing() }
                        sample(cycle, "playing")
                        // A long evening (B38): the set sleeps and wakes, and the network drops, while a channel
                        // plays. Each must end with the channel playing again by itself; one that does not is a
                        // state the viewer cannot leave without the remote. Recorded per step, the cycle goes on.
                        for ((step, withinMs) in listOf("woke" to 30_000L, "network-back" to 60_000L)) {
                            if (step == "woke") {
                                shell("input keyevent KEYCODE_SLEEP"); Thread.sleep(8_000); shell("input keyevent KEYCODE_WAKEUP")
                            } else {
                                shell("cmd connectivity airplane-mode enable"); Thread.sleep(20_000); shell("cmd connectivity airplane-mode disable")
                            }
                            try {
                                compose.waitUntil(withinMs) { playing() }
                                sample(cycle, step)
                            } catch (error: Throwable) {
                                failures.put(JSONObject().put("cycle", cycle).put("step", step)
                                    .put("error", "after $step: the channel did not play again within ${withinMs / 1000} s"))
                                if (failures.length() >= 3) throw error
                            }
                        }
                        press(KeyEvent.KEYCODE_BACK) // The visible HUD is the first Back level.
                        if (compose.onAllNodesWithTag("navigation-global").fetchSemanticsNodes().isEmpty()) press(KeyEvent.KEYCODE_BACK)
                        waitTag("top-TV")
                        // Browse every tab once.
                        for (destination in listOf("HOME", "SPORT", "MOVIES", "SERIES", "PROFILE", "HOME")) {
                            focus("top-$destination"); press(KeyEvent.KEYCODE_DPAD_CENTER); ready(destination)
                        }
                        sample(cycle, "browsing")
                        if (cycle == 2) censusStart = threadCensus()
                    } catch (error: Throwable) {
                        // One stuck cycle is recorded and the run goes on from Home; three end it.
                        failures.put(JSONObject().put("cycle", cycle).put("error", (error.message ?: error.javaClass.simpleName).take(300)))
                        if (failures.length() >= 3) throw error
                        repeat(3) { press(KeyEvent.KEYCODE_BACK) }
                        runCatching { focus("top-HOME"); press(KeyEvent.KEYCODE_DPAD_CENTER); ready("HOME") }
                    }
                }
                sample(cycle, "end")
                censusEnd = threadCensus()
            }
        } finally {
            // Never leave the emulator offline or asleep for the next job.
            runCatching { shell("cmd connectivity airplane-mode disable"); shell("input keyevent KEYCODE_WAKEUP") }
            db.channelDao().updateAll(originals)
            video.close()
            val dir = File(app.getExternalFilesDir(null), "performance").apply { mkdirs() }
            File(dir, "soak.json").writeText(JSONObject().put("minutes", minutes).put("sdk", android.os.Build.VERSION.SDK_INT)
                .put("samples", samples).put("failures", failures)
                .put("threads_cycle2", censusStart ?: JSONObject.NULL).put("threads_end", censusEnd ?: JSONObject.NULL).toString(2))
        }
    }
}
