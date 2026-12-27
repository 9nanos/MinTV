package tv.own.owntv.features.eveningchannel

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.ui.theme.mpx

/**
 * Kvällens kanal, prototype part 3 (QA only): what the player shows while a film plays as part of an
 * evening channel. [card] goes where a live channel has its guide card; [onFromStart] is the player's
 * "Watch from the start". [onZap] (part 4) is the player's CH+/CH− while the session has other channels
 * to go to: +1 the next channel, -1 the previous. All exist only while the player is on the session's film.
 */
internal class EveningHud(val card: @Composable () -> Unit, val onFromStart: () -> Unit, val onZap: ((Int) -> Unit)?)

/** The player's evening-channel pieces, or null when no evening film is on screen. */
@Composable
internal fun rememberEveningHud(movieVm: MovieViewModel, player: OwnTVPlayer): EveningHud? {
    // Part 9: a film seen to the end on a channel is kept off that channel for a week.
    val context = LocalContext.current
    LaunchedEffect(movieVm) {
        val store = EveningSeenStore(context)
        movieVm.eveningSeen.collect { (profile, seen) -> withContext(Dispatchers.IO) { tv.own.owntv.core.coroutines.runCatchingCancellable { store.record(profile, seen, seen.atMs) } } }
    }
    val session by movieVm.eveningOnScreen.collectAsStateWithLifecycle()
    val on = session ?: return null
    return remember(on, movieVm, player) {
        val zap: (Int) -> Unit = movieVm::eveningZap
        EveningHud(card = { EveningPlayerCard(on, player) }, onFromStart = movieVm::eveningWatchFromStart,
            onZap = zap.takeIf { EveningRules.canZap(on) })
    }
}

/** "Channel · Now: title · N min left · Next: title", ticking with the film rather than the clock. */
@Composable
private fun EveningPlayerCard(session: EveningSession, player: OwnTVPlayer) {
    val position = player.position.collectAsStateWithLifecycle()
    val duration = player.duration.collectAsStateWithLifecycle()
    // Redraws when the minute changes, not on every position tick.
    val minuteLeft by remember(session) {
        derivedStateOf { minutesLeft(EveningRules.remainingMs(session, duration.value, position.value)).toLong() }
    }
    val now = remember(session, minuteLeft) { EveningRules.osdNow(session, minuteLeft * 60_000L) } ?: return
    Column(Modifier.widthIn(max = 420.mpx).testTag("player-evening-card")) {
        EveningNowLines(session.kind, now, focused = false, decade = session.decade)
    }
}
