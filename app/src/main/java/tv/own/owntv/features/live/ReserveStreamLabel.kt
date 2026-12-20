package tv.own.owntv.features.live

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import tv.own.owntv.BuildConfig
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.home.TvText
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.ui.theme.mpx

/** Which version held per channel, for as long as the app runs. */
private val reserveMemory = ReserveMemory()

/**
 * Watches the tuned live channel and, when its stream fails, tunes another version of it
 * ([ReserveStream] has the rules). Shows "Bytte till reservström" for a few seconds after a switch.
 * Draws nothing at all otherwise, so it costs no frames while the picture plays.
 */
@Composable
internal fun ReserveStreamSwitcher(
    player: OwnTVPlayer,
    channel: ChannelEntity?,
    tunedLive: Boolean,
    versions: suspend (ChannelEntity) -> List<ChannelEntity>,
    tune: (ChannelEntity) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = ReserveStream.enabledByDefault(BuildConfig.FLAVOR),
) {
    if (!enabled) return
    var session by remember { mutableStateOf<ReserveStream.Session?>(null) }
    var label by remember { mutableStateOf(false) }
    val id = channel?.id

    // A channel the user picked (not one of this run's switches) starts over.
    LaunchedEffect(id) { if (id != null && session?.owns(id) != true) session = null }

    // A reserve that keeps playing is the one to try first next time.
    LaunchedEffect(id, session) {
        val run = session ?: return@LaunchedEffect
        if (id == null || id == run.originId) return@LaunchedEffect
        delay(ReserveStream.HELD_MS)
        if (player.error.value == null) reserveMemory.remember(run.originId, id)
    }

    LaunchedEffect(id, tunedLive) {
        val playing = channel ?: return@LaunchedEffect
        if (!tunedLive) return@LaunchedEffect
        player.error.collectLatest { failure ->
            if (!ReserveStream.switches(failure)) return@collectLatest
            delay(ReserveStream.SETTLE_MS)
            if (player.error.value != failure) return@collectLatest
            val run = session?.takeIf { it.owns(playing.id) } ?: ReserveStream.start(playing.id)
            val all = try { versions(playing) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
            val target = ReserveStream.next(run, all.map { it.id }, reserveMemory.held(run.originId)) ?: return@collectLatest
            session = ReserveStream.advance(run, target)
            tune(all.first { it.id == target })
            label = true
        }
    }

    LaunchedEffect(label) {
        if (label) { delay(ReserveStream.LABEL_MS); label = false }
    }
    if (label) {
        TvText(
            stringResource(R.string.mintv_reserve_switched), size = 20, lines = 1,
            modifier = modifier.background(androidx.compose.ui.graphics.Color(0xCC000000), RoundedCornerShape(8.mpx))
                .padding(horizontal = 16.mpx, vertical = 8.mpx),
        )
    }
}
