package tv.own.owntv.home

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.MaterialTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.home.*
import tv.own.owntv.features.live.*
import tv.own.owntv.features.shell.*
import tv.own.owntv.ui.theme.mpx

/**
 * Roadmap D4: Home → channel → Back returns focus to the exact channel card.
 *
 * Production SmartHomeContent with the same synthetic channels/guide as [SmartHomeDeviceTest].
 * The harness mirrors OwnTVShell: the Home page lives in a SaveableStateProvider, is removed from
 * composition while the player is fullscreen, and closing the player sets `restoreFocus = true`.
 * No provider, network or real player.
 */
class HomeChannelBackFocusTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val now = 1_800_000_000_000L
    private val names = listOf("SVT1", "SVT2", "TV3", "TV4", "Kanal 5", "TV6", "Sjuan", "TV8", "Kanal 9", "TV10")
    private val channels = names.mapIndexed { i, label -> SmartChannel(label, label,
        ChannelEntity(id = i + 1L, sourceId = 101, name = label, streamUrl = "http://127.0.0.1:9/synthetic/$i")) }
    private val snapshot = SmartHomeSnapshot(7, true, channels, channels[0].channel, now - 1, null, emptyList())
    private val guide = HomeGuideState(now, channels.associate { it.channel.homeEpgKey() to
        SwedishRowInfo(null, SwedishProgramme(it.channel.id, "Synthetic current", now - 1000, now + 1000), null) })
    private val opened = java.util.concurrent.CopyOnWriteArrayList<Long>()
    private var playing by mutableStateOf(false)
    private var restore by mutableStateOf(false)
    private var launched = false

    @Before fun remote() { InstrumentationRegistry.getInstrumentation().setInTouchMode(false) }

    // Same key delivery as SmartHomeDeviceTest: one down/up pair sharing a down time.
    private fun press(code: Int) {
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val down = android.os.SystemClock.uptimeMillis()
        instrumentation.sendKeySync(KeyEvent(down, down, KeyEvent.ACTION_DOWN, code, 0))
        instrumentation.sendKeySync(KeyEvent(down, android.os.SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0))
        compose.waitForIdle()
    }

    private fun focused(tag: String) = compose.onAllNodes(hasTestTag(tag) and isFocused()).fetchSemanticsNodes().size == 1

    /** Presses [code] until [tag] has focus, at most [max] times: the path there is not what this test is about. */
    private fun pressUntilFocused(code: Int, tag: String, max: Int) {
        repeat(max) { if (focused(tag)) return; press(code) }
        awaitFocus(tag)
    }

    private fun awaitFocus(tag: String) {
        compose.waitUntil(5_000) { focused(tag) }
        compose.onNodeWithTag(tag).assertIsFocused().assertIsDisplayed()
    }

    private fun mount() { compose.setContent {
        MaterialTheme {
            val pages = rememberSaveableStateHolder()
            val header = remember { FocusRequester() }
            val first = remember { FocusRequester() }
            val manager = LocalFocusManager.current
            if (playing) {
                // Stand-in for the fullscreen player: the browse UI is gone, Back closes it.
                val player = remember { FocusRequester() }
                BackHandler { playing = false; restore = true }
                Box(Modifier.fillMaxSize().testTag("synthetic-player").focusRequester(player).focusable())
                LaunchedEffect(Unit) { player.requestFocus() }
            } else Column {
                // ▼ on the tab enters through Home's own entry hook, as OwnTVShell's NativeContentEntry does.
                // The header consumes ▼ itself, so a no-op here left focus on the tab for every press.
                var entry by remember { mutableStateOf<(() -> Boolean)?>(null) }
                NativeTopNavigation(TopDestination.HOME, header, {}, { entry?.invoke() }, {})
                pages.SaveableStateProvider("home-7") {
                    SmartHomeContent(snapshot, guide, 7, { opened.add(it.id); playing = true }, {}, {}, {}, {}, {},
                        first, { entry = it }, {}, restore, { restore = false }, 64.mpx, 0.mpx,
                        Modifier.weight(1f).nativeContentNavigation(header, manager), onHeader = { header.requestFocus() })
                }
                // Only the first launch starts on the Home tab, like OwnTVShell; a return relies on restoreFocus.
                LaunchedEffect(Unit) { if (!launched) { launched = true; withFrameNanos { }; header.requestFocus() } }
            }
        }
    } }

    @Test fun okOnNonFirstChannelThenBackRestoresSameChannelFocus() {
        mount()
        awaitFocus("top-HOME")
        // header → hero → apps → channels, then right to the third channel (not the first card).
        pressUntilFocused(KeyEvent.KEYCODE_DPAD_DOWN, "smart-channel-SVT1", 6)
        pressUntilFocused(KeyEvent.KEYCODE_DPAD_RIGHT, "smart-channel-TV3", 4)

        press(KeyEvent.KEYCODE_DPAD_CENTER)
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("synthetic-player").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("smart-channel-TV3").assertDoesNotExist()
        assertEquals(listOf(3L), opened.toList())

        press(KeyEvent.KEYCODE_BACK)
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("synthetic-player").fetchSemanticsNodes().isEmpty() }
        awaitFocus("smart-channel-TV3")
        compose.waitUntil(5_000) { !restore }

        // The restored focus is live remote focus, not a stale semantics flag.
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        awaitFocus("smart-channel-TV4")
        assertEquals(listOf(3L), opened.toList())
    }
}
