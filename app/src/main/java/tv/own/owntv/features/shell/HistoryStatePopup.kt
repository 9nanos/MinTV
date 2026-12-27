package tv.own.owntv.features.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.components.StateAction
import tv.own.owntv.ui.components.StateKind
import tv.own.owntv.ui.components.StatePanel
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.StagePopup

/**
 * The player's "recently watched" list when there is nothing to list (E1d): no channel watched yet, or
 * a read that failed, with a retry. A popup has its own window, so focus and Back stay with it.
 */
@Composable
internal fun HistoryStatePopup(failed: Boolean, onRetry: () -> Unit, onDismiss: () -> Unit) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(failed) {
        kotlinx.coroutines.delay(60)
        runCatching { firstFocus.requestFocus() }
    }
    StagePopup(
        onDismiss = onDismiss,
        title = stringResource(R.string.content_category_recently_watched),
        eyebrow = null,
        scroll = false,
        buttons = { StageButton(stringResource(R.string.content_close), onClick = onDismiss, height = 56.mpx, textSize = 19) },
    ) {
        if (failed) {
            StatePanel(
                title = stringResource(R.string.state_history_failed_title),
                kind = StateKind.ERROR,
                body = stringResource(R.string.state_history_failed_body),
                action = StateAction(stringResource(R.string.state_retry), onClick = onRetry),
                actionFocus = firstFocus,
            )
        } else {
            StatePanel(
                title = stringResource(R.string.state_history_empty_title),
                body = stringResource(R.string.state_history_empty_body),
                action = StateAction(stringResource(R.string.content_close), onClick = onDismiss),
                actionFocus = firstFocus,
            )
        }
    }
}
