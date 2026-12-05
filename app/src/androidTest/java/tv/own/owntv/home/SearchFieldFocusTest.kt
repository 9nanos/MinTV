package tv.own.owntv.home

import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import tv.own.owntv.ui.components.LocalTvImeMetrics
import tv.own.owntv.ui.components.TvImeMetrics
import tv.own.owntv.ui.stage.StageSearchField

/**
 * The search field when typing ends. ▼ off the TV keyboard's last row closes it and hands focus back
 * to the window from the top, which landed on the top bar: the field now sends focus to its results.
 */
class SearchFieldFocusTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var ime by mutableStateOf(TvImeMetrics(displayHeightPx = 1080))
    private var done by mutableIntStateOf(0)
    private val top = FocusRequester()
    private val result = FocusRequester()

    private fun content(withDone: Boolean = true) = compose.setContent {
        var query by remember { mutableStateOf("") }
        CompositionLocalProvider(LocalTvImeMetrics provides ime) {
            Column {
                Box(Modifier.size(80.dp).testTag("top").focusRequester(top).focusable())
                StageSearchField(query, { query = it }, "Search", Modifier.width(400.dp).testTag("field"),
                    onDone = if (withDone) ({ done++; runCatching { result.requestFocus() }.getOrDefault(false) }) else null)
                Box(Modifier.size(80.dp).testTag("result").focusRequester(result).focusable())
            }
        }
    }

    private fun typeThenKeyboardCloses(focusJumpsToTop: Boolean) {
        compose.onNodeWithTag("field").performClick()
        compose.waitForIdle()
        ime = ime.copy(visible = true, keyboardTopPx = 600, source = TvImeMetrics.Source.IME_INSET)
        compose.waitForIdle()
        // The window hands focus back from the top, as after ▼ off the keyboard's last row.
        if (focusJumpsToTop) compose.runOnIdle { top.requestFocus() }
        ime = ime.copy(visible = false, keyboardTopPx = 1080)
        compose.waitForIdle()
    }

    @Test fun keyboardClosingWhileTypingSendsFocusToTheResultsNotTheTop() {
        content()
        typeThenKeyboardCloses(focusJumpsToTop = true)
        compose.onNodeWithTag("result").assertIsFocused()
        assertEquals(1, done)
    }

    @Test fun withoutAResultTargetFocusStaysOnTheField() {
        content(withDone = false)
        typeThenKeyboardCloses(focusJumpsToTop = true)
        compose.onNodeWithTag("field").assertIsFocused()
    }

    @Test fun keyboardThatNeverOpenedDoesNothing() {
        content()
        compose.runOnIdle { top.requestFocus() }
        ime = ime.copy(visible = false)
        compose.waitForIdle()
        compose.onNodeWithTag("top").assertIsFocused()
        assertEquals(0, done)
    }
}
