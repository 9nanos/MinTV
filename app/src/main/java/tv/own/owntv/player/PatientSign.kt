package tv.own.owntv.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.rememberSystemTimeFormatter

/**
 * B30's calm sign: the channel is not answering, MinTV tries again by itself at the time shown, and the
 * viewer may switch channel or press "Try now". No spinner and no error colour: nothing is wrong with the
 * app, and nothing is asked of the viewer.
 */
@Composable
internal fun PatientSign(
    wait: PatientWait,
    onRetryNow: () -> Unit,
    retryFocus: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val time = rememberSystemTimeFormatter()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(R.string.live_patience_title),
            style = tv.own.owntv.ui.theme.stageText(36, 600),
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            if (wait.trying) stringResource(R.string.live_patience_trying)
            else stringResource(R.string.live_patience_next, time(wait.nextAtWallMs)),
            style = tv.own.owntv.ui.theme.stageText(25, 400),
            color = Color.White.copy(alpha = 0.8f),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(0.7f),
        )
        Spacer(Modifier.height(18.dp))
        tv.own.owntv.ui.stage.StageButton(
            stringResource(R.string.live_patience_try_now),
            onClick = onRetryNow,
            modifier = Modifier.focusRequester(retryFocus),
            icon = OwnTVIcon.PLAY,
        )
    }
}
