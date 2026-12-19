package tv.own.owntv.features.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.features.epg.GuideMenuHost
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StageMenuHeader
import tv.own.owntv.ui.stage.StageMenuItem
import tv.own.owntv.ui.theme.mpx

/**
 * The hold-OK menu of a Continue watching card or the Continue chip: the same Stage popup (scrim,
 * long-press guard, Back closes) the Guide and the VOD cards open on a long press. Focus starts on
 * Remove; nothing here ever plays.
 */
@Composable
internal fun ContinueRemoveMenu(title: String, onRemove: () -> Unit, onDismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    GuideMenuHost(x = 690f, top = 330.mpx, width = 540.mpx, onDismiss = onDismiss) {
        StageMenuHeader(title, null)
        StageMenuItem(stringResource(R.string.continue_remove_action), onClick = onRemove, icon = OwnTVIcon.TRASH,
            modifier = Modifier.focusRequester(focus).testTag("continue-remove"))
        StageMenuItem(stringResource(R.string.common_cancel), onClick = onDismiss, icon = OwnTVIcon.CLOSE)
    }
}
