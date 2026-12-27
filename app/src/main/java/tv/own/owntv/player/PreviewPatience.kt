package tv.own.owntv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import tv.own.owntv.R
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.theme.mpx

/**
 * B30 for the preview panes (TV, Guide): after the engine's reconnect ladder gives up, the pane used to
 * show the channel logo on black with no word and no further attempt, so a channel that came back at
 * the provider stayed dark until the viewer moved off it and back. Now it runs the same patient schedule
 * as the full-screen player ([PatientRetry]: a quick look, then twice a minute, once a minute after ten
 * minutes) on the one stream the preview already had, and says so in two short lines.
 *
 * [active] is false while the full-screen or mini player owns the engine; that player runs its own
 * schedule, so the two never retry the same stream at once.
 */
@Composable
internal fun BoxScope.PreviewPatience(engine: PlaybackEngine, channelKey: Any?, active: Boolean) {
    val error by engine.error.collectAsStateWithLifecycle()
    val isPlaying by engine.isPlaying.collectAsStateWithLifecycle()
    // Browsing panes have no key history of their own: count from when the pane opened, so the schedule
    // slows to once a minute if the pane is left on a dead channel.
    val openedAt = remember(channelKey) { android.os.SystemClock.elapsedRealtime() }
    val patient = rememberPatientWait(
        failure = if (active) error else null,
        isLive = true,
        isPlaying = isPlaying,
        channelKey = if (active) channelKey else null,
        lastKeyAtMs = { openedAt },
        retry = { engine.retry() },
    )
    val wait = patient.wait?.takeIf { active && !isPlaying } ?: return
    val time = rememberSystemTimeFormatter()
    Column(
        Modifier.align(Alignment.Center).padding(24.mpx)
            .background(Color.Black.copy(alpha = 0.72f), RoundedCornerShape(14.mpx))
            .padding(horizontal = 20.mpx, vertical = 14.mpx),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.mpx),
    ) {
        Text(
            stringResource(if (wait.seemsGone) R.string.live_patience_gone_title else R.string.live_patience_title),
            style = tv.own.owntv.ui.theme.stageText(22, 600),
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            if (wait.trying) stringResource(R.string.live_patience_trying)
            else if (wait.seemsGone) stringResource(R.string.live_patience_gone_next, time(wait.nextAtWallMs))
            else stringResource(R.string.live_patience_next, time(wait.nextAtWallMs)),
            style = tv.own.owntv.ui.theme.stageText(20, 400),
            color = tv.own.owntv.ui.theme.StageColors.Muted,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
