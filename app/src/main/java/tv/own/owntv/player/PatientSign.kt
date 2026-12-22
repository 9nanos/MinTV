package tv.own.owntv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import tv.own.owntv.features.home.TvType
import tv.own.owntv.ui.theme.mpx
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
    Column(
        modifier.fillMaxWidth(0.6f).signPlate(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            stringResource(if (wait.seemsGone) R.string.live_patience_gone_title else R.string.live_patience_title),
            style = tv.own.owntv.ui.theme.stageText(36, 600),
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            if (wait.trying) stringResource(R.string.live_patience_trying)
            else if (wait.seemsGone) stringResource(R.string.live_patience_gone_next, time(wait.nextAtWallMs))
            else stringResource(R.string.live_patience_next, time(wait.nextAtWallMs)),
            style = tv.own.owntv.ui.theme.stageText(TvType.Title, 400),
            color = tv.own.owntv.ui.theme.StageColors.Muted,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(18.dp))
        tv.own.owntv.ui.stage.StageButton(
            stringResource(R.string.live_patience_try_now),
            onClick = onRetryNow,
            modifier = Modifier.focusRequester(retryFocus),
            icon = OwnTVIcon.PLAY,
            tinted = true,
        )
    }
}

/** B31's line under the stall spinner: the measured cause, or that it cannot be told. */
@Composable
internal fun StallCauseLine(cause: StallCause, modifier: Modifier = Modifier) {
    val mbit = tv.own.owntv.ui.format.rememberLocalizedDecimalFormatter(maximumFractionDigits = 1)
    val text = when (cause) {
        is StallCause.ProviderSlow -> stringResource(
            R.string.stall_cause_provider,
            mbit(cause.deliveredBps / 1_000_000.0),
            mbit(cause.neededBps / 1_000_000.0),
        )
        StallCause.WeakWifi -> stringResource(R.string.stall_cause_wifi)
        StallCause.Device -> stringResource(R.string.stall_cause_device)
        StallCause.Unknown -> stringResource(R.string.stall_cause_unknown)
    }
    Text(
        text,
        style = tv.own.owntv.ui.theme.stageText(TvType.Title, 400),
        color = tv.own.owntv.ui.theme.StageColors.Muted,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.signPlate(),
    )
}
/** The dark plate under the player's own notices: readable over a bright still picture (design review). */
internal fun Modifier.signPlate(): Modifier =
    background(SignPlate, RoundedCornerShape(tv.own.owntv.ui.theme.StageRadii.Plate))
        .padding(horizontal = 32.mpx, vertical = 24.mpx)

private val SignPlate = Color(0xE6000000)
