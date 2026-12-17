package tv.own.owntv.home

import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.MaterialTheme
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import tv.own.owntv.features.home.*
import tv.own.owntv.features.live.*
import tv.own.owntv.features.live.source.*
import tv.own.owntv.ui.theme.mpx

/** Hold OK on a channel opens the quick menu; its own release presses nothing; Back returns focus. */
class ChannelQuickMenuDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private var plays = 0
    private val picked = mutableListOf<QuickAction>()
    private val next = SwedishProgramme(1, "Rapport", Long.MAX_VALUE - 2, Long.MAX_VALUE - 1)
    @Before fun remote() { instrumentation.setInTouchMode(false) }
    private fun send(action: Int, down: Long, code: Int = KeyEvent.KEYCODE_DPAD_CENTER) =
        instrumentation.sendKeySync(KeyEvent(down, SystemClock.uptimeMillis(), action, code, 0))
    private fun press(code: Int) {
        val down = SystemClock.uptimeMillis(); send(KeyEvent.ACTION_DOWN, down, code); send(KeyEvent.ACTION_UP, down, code)
        compose.waitForIdle()
    }
    private fun focused(tag: String) =
        compose.waitUntil(5000) { runCatching { compose.onNodeWithTag(tag).assertIsFocused(); true }.getOrDefault(false) }
    private fun mount() { compose.setContent { MaterialTheme {
        val origin = remember { FocusRequester() }
        var menu by remember { mutableStateOf<Long?>(null) }
        var open by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().background(MinTvNavy).padding(40.mpx)) {
            SmartAction("Synthetic SVT1", { plays++ }, Modifier.testTag("origin").focusRequester(origin)
                .logicalChannelKeys({ plays++ }, { menu = it; open = true }))
        }
        if (open) ChannelQuickMenu(QuickMenuState("SVT1", null, next, channelKnown = true, favorite = false, reminded = false, recording = false),
            at = 0L, openingDownTime = menu, onAction = { picked += it; open = false; origin.requestSafely() },
            onDismiss = { open = false; origin.requestSafely() })
    } } }

    @Test fun holdOpensMenuReleaseDoesNothingAndRowsAct() {
        mount()
        compose.onNodeWithTag("origin").performSemanticsAction(SemanticsActions.RequestFocus)
        val down = SystemClock.uptimeMillis(); send(KeyEvent.ACTION_DOWN, down); Thread.sleep(650)
        compose.waitUntil(5000) { compose.onAllNodesWithTag("channel-quick-menu").fetchSemanticsNodes().isNotEmpty() }
        focused("quick-play")
        send(KeyEvent.ACTION_UP, down); compose.waitForIdle()
        assertEquals(0, plays); assertEquals(emptyList<QuickAction>(), picked)
        for (tag in listOf("quick-sources", "quick-favorite", "quick-remind", "quick-record", "quick-hide")) compose.onNodeWithTag(tag).assertExists()
        press(KeyEvent.KEYCODE_DPAD_DOWN); focused("quick-sources")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(listOf(QuickAction.SOURCES), picked)
        compose.onNodeWithTag("channel-quick-menu").assertDoesNotExist()
        focused("origin")
    }

    @Test fun backClosesWithoutActing() {
        mount()
        compose.onNodeWithTag("origin").performSemanticsAction(SemanticsActions.RequestFocus)
        val down = SystemClock.uptimeMillis(); send(KeyEvent.ACTION_DOWN, down); Thread.sleep(650); send(KeyEvent.ACTION_UP, down)
        compose.waitUntil(5000) { compose.onAllNodesWithTag("channel-quick-menu").fetchSemanticsNodes().isNotEmpty() }
        press(KeyEvent.KEYCODE_BACK)
        compose.onNodeWithTag("channel-quick-menu").assertDoesNotExist()
        focused("origin"); assertEquals(0, plays); assertEquals(emptyList<QuickAction>(), picked)
    }
}
