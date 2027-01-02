package tv.own.owntv.home

import android.content.res.Configuration
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.MaterialTheme
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement
import java.util.Locale
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.home.*
import tv.own.owntv.ui.theme.mpx

/** Min TV's Sport rows (live sports channels, followed teams on TV) under the remote; synthetic data only. */
class MinTvSportRowsTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val rules: TestRule = RuleChain.outerRule(TestRule { base, description ->
        object : Statement() {
            override fun evaluate() {
                assumeTrue(InstrumentationRegistry.getArguments().getString("disposableEmulator") == "true" && shell("getprop ro.kernel.qemu").trim() == "1")
                val small = description.methodName.contains("720")
                shell(if (small) "wm size 1280x720" else "wm size 1920x1080")
                val deadline = android.os.SystemClock.uptimeMillis() + 5_000
                do {
                    val bitmap = instrumentation.uiAutomation.takeScreenshot()
                    val ready = bitmap.width == (if (small) 1280 else 1920) && bitmap.height == (if (small) 720 else 1080)
                    bitmap.recycle()
                    if (ready) break
                    check(android.os.SystemClock.uptimeMillis() < deadline)
                    Thread.sleep(50)
                } while (true)
                try { base.evaluate() } finally { shell("wm size reset") }
            }
        }
    }).around(compose)
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val now = java.time.Instant.parse("2026-11-09T18:30:00Z").toEpochMilli()
    private fun channel(id: Long, name: String = "TV4 Sport Live $id HD") =
        ChannelEntity(id = id, sourceId = 101, name = name, streamUrl = "https://example.invalid/synthetic/$id")
    private var channels by mutableStateOf((1L..6L).map { channel(500 + it) })
    private var games by mutableStateOf<List<TeamBroadcast>>(emptyList())
    private var teamNames by mutableStateOf<List<String>?>(listOf("Färjestad BK"))
    private val played = mutableListOf<Long>()
    private var reminders by mutableStateOf<List<tv.own.owntv.core.database.entity.ReminderEntity>>(emptyList())
    private var entry: (() -> Boolean)? = null

    private fun shell(command: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }
    @Before fun disposableOnly() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("disposableEmulator") == "true" && shell("getprop ro.kernel.qemu").trim() == "1")
        instrumentation.setInTouchMode(false)
        MinTvSportRows.forgetFocus()
        compose.runOnUiThread {
            WindowCompat.setDecorFitsSystemWindows(compose.activity.window, false)
            WindowCompat.getInsetsController(compose.activity.window, compose.activity.window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    private fun press(code: Int) { instrumentation.sendKeyDownUpSync(code); compose.waitForIdle() }
    private fun focused(tag: String) = runCatching { compose.onNodeWithTag(tag).assertIsFocused(); true }.getOrDefault(false)
    /** Either locale's copy: Compose may render in another locale than Activity.getString in this process. */
    private fun copy(id: Int, vararg args: Any): SemanticsMatcher = listOf(Locale.ENGLISH, Locale.forLanguageTag("sv")).map { locale ->
        hasText(compose.activity.createConfigurationContext(Configuration(compose.activity.resources.configuration)
            .apply { setLocale(locale) }).getString(id, *args), substring = true)
    }.reduce { a, b -> a or b }

    private fun game(i: Int, start: Long, vararg on: ChannelEntity, replay: Boolean = false) =
        TeamBroadcast("farjestad", "SHL: Skellefteå AIK – Färjestad BK" + if (i > 0) " ($i)" else "", start, start + 9_000_000, on.toList(), replay)

    /** The production rows on a page like OwnTV's: a top bar above and [fillers] focusable rows below. */
    private fun mount(fillers: Int = 1) {
        compose.setContent {
            val config = Configuration(compose.activity.resources.configuration).apply { setLocale(Locale.forLanguageTag("sv")) }
            CompositionLocalProvider(LocalDensity provides Density(1.8f, 1f), LocalContext provides compose.activity.createConfigurationContext(config),
                LocalConfiguration provides config) {
                MaterialTheme {
                    val top = remember { FocusRequester() }
                    val below = remember { FocusRequester() }
                    val rows = MinTvSportRows(channels, HomeGuideState(now, emptyMap()), games, teamNames, now,
                        reminders = reminders, clock = { now }, onRemind = { b ->
                            reminders = reminders + tv.own.owntv.core.database.entity.ReminderEntity(id = reminders.size + 1L, profileId = 1,
                                channelId = b.channels.first().id, channelName = b.channels.first().name, title = b.title,
                                startMs = b.startMs, stopMs = b.stopMs, leadMinutes = 5, createdAt = now)
                        }) { c, _ -> played += c.id }
                    Column(Modifier.fillMaxSize().background(MinTvNavy)) {
                        HomeSurface({}, Modifier.testTag("top-SPORT").padding(16.mpx)) { TvText("Sport", size = 22) }
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(24.mpx)) {
                            with(rows) { rows(64.mpx, top) }
                            items(fillers) { i ->
                                HomeSurface({}, Modifier.padding(start = 64.mpx).width(600.mpx).height(220.mpx)
                                    .then(if (i == 0) Modifier.focusRequester(below) else Modifier).testTag("sport-page-$i")) { TvText("OwnTV $i", size = 22) }
                            }
                        }
                    }
                    DisposableEffect(Unit) {
                        entry = { listOf(top, below).any { runCatching { it.requestFocus() }.getOrDefault(false) } }
                        onDispose { entry = null }
                    }
                }
            }
        }
        compose.waitUntil(5_000) { entry != null }
    }
    private fun enter(): Boolean { var ok = false; compose.runOnIdle { ok = entry?.invoke() == true }; compose.waitForIdle(); return ok }

    /** v0.20: a background reload (guide refresh) keeps the remote on the same card. */
    @Test fun liveSportRowKeepsFocusWhileChannelsReload() {
        mount(); enter()
        compose.onNodeWithTag("sport-live-501").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_RIGHT); compose.onNodeWithTag("sport-live-502").assertIsFocused()
        compose.runOnIdle { channels = channels.map { it.copy() } + channel(599) }
        compose.waitForIdle(); compose.onNodeWithTag("sport-live-502").assertIsFocused()
        // Entering again (back from the player) restores the same card.
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("top-SPORT").assertIsFocused()
        assertTrue(enter()); compose.onNodeWithTag("sport-live-502").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(listOf(502L), played)
    }

    /** v0.20: channels loading after the page opened become the entry when nothing was focused yet. */
    @Test fun liveSportRowArrivingLaterIsTheNextEntry() {
        channels = emptyList()
        mount(); assertTrue(enter())
        compose.onNodeWithTag("sport-page-0").assertIsFocused() // no game, no channel: the page below takes the entry
        compose.onNode(copy(R.string.v023_team_tv_no_game, "Färjestad BK")).assertIsDisplayed()
        compose.runOnIdle { channels = (1L..2L).map { channel(600 + it) } }
        compose.waitForIdle(); assertTrue(enter())
        compose.onNodeWithTag("sport-live-601").assertIsFocused()
    }

    /** Another profile's channels never recall a card that is gone: entry falls back to the first one. */
    @Test fun profileSwitchAndEmptyArrivalNeverRecallAnotherProfilesFocus() {
        mount(); enter()
        press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_RIGHT)
        compose.onNodeWithTag("sport-live-503").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("top-SPORT").assertIsFocused()
        compose.runOnIdle { channels = emptyList(); teamNames = null }
        compose.waitForIdle(); compose.onNodeWithTag("sport-live-503").assertDoesNotExist()
        assertTrue(enter()); compose.onNodeWithTag("sport-page-0").assertIsFocused()
        compose.runOnIdle { channels = (1L..3L).map { channel(800 + it) } }
        compose.waitForIdle(); assertTrue(enter())
        compose.onNodeWithTag("sport-live-801").assertIsFocused()
    }

    /** ▲ from far below, after the row scrolled away and was disposed, lands on the card last focused. */
    private fun returnFromBelow() {
        games = listOf(game(0, now + 1_800_000, channel(501)))
        mount(fillers = 6); enter()
        repeat(3) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        compose.onNodeWithTag("sport-live-504").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("sport-teamtv-0").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("sport-live-504").assertIsFocused()
        repeat(7) { press(KeyEvent.KEYCODE_DPAD_DOWN) }
        compose.onNodeWithTag("sport-live-504").assertDoesNotExist() // scrolled out and disposed
        val path = mutableListOf<String>()
        repeat(8) {
            if (focused("sport-live-504")) return@repeat
            press(KeyEvent.KEYCODE_DPAD_UP)
            path += compose.onAllNodes(isFocused()).fetchSemanticsNodes().joinToString { n ->
                n.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { "?" } }
        }
        assertTrue("Up path: $path", focused("sport-live-504"))
        // Evidence for CI's Sport screenshot collection (tools/run-tv-regressions.sh).
        val small = instrumentation.uiAutomation.takeScreenshot().let { val w = it.width; it.recycle(); w == 1280 }
        val output = java.io.File(instrumentation.targetContext.getExternalFilesDir(null), "sport-hub-screenshots").apply { mkdirs() }
        java.io.File(output, if (small) "SPORT-ROWS-SYNTHETIC-1280x720.png" else "SPORT-ROWS-SYNTHETIC-1920x1080.png").outputStream().use { out ->
            val shot = instrumentation.uiAutomation.takeScreenshot()
            assertTrue(shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)); shot.recycle()
        }
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("top-SPORT").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("sport-live-504").assertIsFocused()
    }
    @Test fun returnFromBelowLandsOnTheLastLiveCardAt1080() = returnFromBelow()
    @Test fun returnFromBelowLandsOnTheLastLiveCardAt720() = returnFromBelow()

    /**
     * A followed team's game on now puts its channel first in Live nu (no separate team row); games to come
     * lead "Coming up", a replay says so and a game on several channels says how many more. OK plays the
     * channel on now and sets a reminder for a game to come, which the card then shows.
     */
    @Test fun teamGamesLeadLiveAndComingUpAndPlayTheirChannel() {
        channels = listOf(channel(410, "Sportkanalen"))
        games = listOf(game(0, now - 1_800_000, channel(401, "TV4 Hockey"), channel(402, "C More Hockey")),
            game(1, now + 7_200_000, channel(401, "TV4 Hockey"), channel(402, "C More Hockey")),
            game(2, now + 10_800_000, channel(401, "TV4 Hockey"), replay = true))
        mount(); assertTrue(enter())
        // The card has no guide row of its own here: it shows the team's game it carries.
        compose.onNodeWithTag("sport-live-401").assertIsFocused().assert(hasText("Färjestad", substring = true))
        press(KeyEvent.KEYCODE_DPAD_RIGHT); compose.onNodeWithTag("sport-live-410").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_LEFT); press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(listOf(401L), played)
        // The game on now is the live card, not again below it: the first game card is the next game.
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("sport-teamtv-0").assertIsFocused()
            .assert(copy(R.string.v023_team_tv_channels, "TV4 Hockey", 1))
        compose.onNodeWithTag("sport-teamtv-0").assert((hasText("Repris", substring = true) or hasText("Replay", substring = true)).not())
        compose.onNodeWithTag("sport-teamtv-1").assert(hasText("Repris", substring = true) or hasText("Replay", substring = true))
        compose.onNodeWithTag("sport-teamtv-reminder-0", useUnmergedTree = true).assert(copy(R.string.v027_team_tv_remind_me))
        press(KeyEvent.KEYCODE_DPAD_CENTER); assertEquals(listOf(401L), played)
        assertEquals(listOf(now + 7_200_000), reminders.map { it.startMs })
        compose.onNodeWithTag("sport-teamtv-reminder-0", useUnmergedTree = true).assert(copy(R.string.v027_team_tv_reminder_set))
        compose.onNodeWithTag("sport-teamtv-0").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("sport-page-0").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP); compose.onNodeWithTag("sport-teamtv-0").assertIsFocused()
        compose.runOnIdle { games = emptyList() }
        compose.waitForIdle(); compose.onNode(copy(R.string.v023_team_tv_no_game, "Färjestad BK")).assertIsDisplayed()
        compose.onNodeWithTag("sport-teamtv-0").assertDoesNotExist()
        compose.onNodeWithTag("sport-live-401").assertDoesNotExist()
    }

    /**
     * Kommande is a grid, four cards across: the fifth game is on the next line, under the first, and every
     * card is on screen without scrolling sideways (owner's TV, 2027-01-02: a game scrolled out to the left
     * went unseen, and half the screen under the single row stood empty).
     */
    @Test fun comingUpIsAGridWithEveryCardOnScreen() {
        games = (0 until 6).map { i -> game(i, now + (i + 1) * 3_600_000L, channel(600L + i, "TV4 Hockey")) }
        mount(); assertTrue(enter())
        compose.onNodeWithTag("sport-teamtv-0").assertIsFocused()
        (0 until 6).forEach { compose.onNodeWithTag("sport-teamtv-$it").assertIsDisplayed() }
        val first = compose.onNodeWithTag("sport-teamtv-0").fetchSemanticsNode().boundsInRoot
        val fourth = compose.onNodeWithTag("sport-teamtv-3").fetchSemanticsNode().boundsInRoot
        val fifth = compose.onNodeWithTag("sport-teamtv-4").fetchSemanticsNode().boundsInRoot
        assertTrue("Four across: $first $fourth", fourth.top == first.top && fourth.left > first.right)
        assertTrue("Fifth under the first: $first $fifth", fifth.top >= first.bottom && kotlin.math.abs(fifth.left - first.left) < 2f)
        press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("sport-teamtv-4").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_RIGHT); compose.onNodeWithTag("sport-teamtv-5").assertIsFocused()
        press(KeyEvent.KEYCODE_DPAD_UP); assertTrue(focused("sport-teamtv-1") || focused("sport-teamtv-0"))
        press(KeyEvent.KEYCODE_DPAD_DOWN); press(KeyEvent.KEYCODE_DPAD_DOWN); compose.onNodeWithTag("sport-page-0").assertIsFocused()
    }
}
