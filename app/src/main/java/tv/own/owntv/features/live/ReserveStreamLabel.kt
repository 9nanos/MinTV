package tv.own.owntv.features.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import tv.own.owntv.BuildConfig
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.player.PlaybackEngine

/** Which version held per channel, for as long as the app runs. */
private val reserveMemory = ReserveMemory()

/**
 * Watches the tuned live channel and, when its stream fails, tunes another version of it
 * ([ReserveStream] has the rules), and one that keeps buffering ([StallWatch]). Shows "Bytte till reservström" for a few seconds after a switch.
 * Draws nothing at all otherwise, so it costs no frames while the picture plays.
 */
@Composable
internal fun ReserveStreamSwitcher(
    /** The engine the live channel plays on now: ExoPlayer's live engine or mpv (B33: both are watched). */
    player: PlaybackEngine,
    channel: ChannelEntity?,
    tunedLive: Boolean,
    versions: suspend (ChannelEntity) -> List<ChannelEntity>,
    tune: (ChannelEntity) -> Unit,
    modifier: Modifier = Modifier,
    /** F3c: the live engine's count of frozen pictures this tune (Core's `LivePreviewEngine.frozenPictures`). */
    frozen: kotlinx.coroutines.flow.StateFlow<Int>? = null,
    enabled: Boolean = ReserveStream.enabledByDefault(BuildConfig.FLAVOR),
) {
    if (!enabled) return
    val connectivity: tv.own.owntv.core.network.ConnectivityObserver = org.koin.compose.koinInject()
    val reliability: ChannelReliabilityStore = org.koin.compose.koinInject()
    var session by remember { mutableStateOf<ReserveStream.Session?>(null) }
    var label by remember { mutableStateOf(false) }
    val id = channel?.id

    // A channel the user picked (not one of this run's switches) starts over.
    LaunchedEffect(id) { if (id != null && session?.owns(id) != true) session = null }

    // A reserve that keeps playing is the one to try first next time.
    LaunchedEffect(id, session, player) {
        val run = session ?: return@LaunchedEffect
        if (id == null || id == run.originId) return@LaunchedEffect
        delay(ReserveStream.HELD_MS)
        if (player.error.value == null) reserveMemory.remember(run.originId, id)
    }

    // F9: any live channel that plays this long without trouble is remembered as one that holds.
    LaunchedEffect(id, tunedLive, player) {
        val playing = channel ?: return@LaunchedEffect
        if (!tunedLive) return@LaunchedEffect
        delay(ReserveStream.HELD_MS)
        if (player.error.value == null && !player.buffering.value) {
            withContext(Dispatchers.IO) { reliability.record(playing, ReliabilityEvent.HELD) }
        }
    }

    // An error, a long stall and a frozen picture are watched by three collectors, and one bad moment can
    // trip two of them at once. Each would read the same session before either advanced it and tune a
    // different version: two switches racing, and the hop limit spent twice. One switch at a time.
    val oneSwitch = remember(id) { OneAtATime() }

    suspend fun switchNow(playing: ChannelEntity, why: ReliabilityEvent) {
        val run = session?.takeIf { it.owns(playing.id) } ?: ReserveStream.start(playing.id)
        val all = try { versions(playing) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
        // B33: a stream that arrives below its bitrate needs a lighter version, not a steadier one.
        val starved = why == ReliabilityEvent.STALL && tv.own.owntv.player.StallCauses.starved(
            try { player.deliveryReading() } catch (e: CancellationException) { throw e } catch (_: Exception) { null },
        )
        val ordered = withContext(Dispatchers.IO) {
            reliability.record(playing, why)
            val now = System.currentTimeMillis()
            ReserveStream.lighterFirst(ChannelReliability.order(all) { reliability.score(it, now) }, playing.name, starved) { it.name }
        }
        val target = ReserveStream.next(run, ordered.map { it.id }, reserveMemory.held(run.originId), playing.id) ?: return
        session = ReserveStream.advance(run, target)
        tune(all.first { it.id == target })
        label = true
    }

    /** Remembers why [playing] failed (F9), then tunes its next version, steadiest first, if this run has one left. */
    suspend fun switchFrom(playing: ChannelEntity, why: ReliabilityEvent) = oneSwitch.run { switchNow(playing, why) }

    LaunchedEffect(id, tunedLive, player) {
        val playing = channel ?: return@LaunchedEffect
        if (!tunedLive) return@LaunchedEffect
        player.error.collectLatest { failure ->
            if (!ReserveStream.switchesWhenOnline(failure, connectivity.isOnlineNow())) return@collectLatest
            delay(ReserveStream.SETTLE_MS)
            if (player.error.value != failure || !ReserveStream.switchesWhenOnline(failure, connectivity.isOnlineNow())) return@collectLatest
            switchFrom(playing, ReliabilityEvent.FAIL)
        }
    }

    // F3b: a stream that keeps buffering moves too — one long stall, or repeated short ones.
    LaunchedEffect(id, tunedLive, player) {
        val playing = channel ?: return@LaunchedEffect
        if (!tunedLive) return@LaunchedEffect
        val watch = StallWatch(android.os.SystemClock.elapsedRealtime())
        var stallStart: Long? = null
        player.buffering.collectLatest { buffering ->
            val now = android.os.SystemClock.elapsedRealtime()
            if (buffering) {
                val start = stallStart ?: now.also { stallStart = it }
                delay((watch.longStallMs(start) - (now - start)).coerceAtLeast(0L))
                // An error has its own path above; a lost connection is not the stream's fault.
                if (player.buffering.value && player.error.value == null && connectivity.isOnlineNow()) switchFrom(playing, ReliabilityEvent.STALL)
            } else {
                val start = stallStart ?: return@collectLatest
                stallStart = null
                if (watch.ended(start, now) && player.error.value == null && connectivity.isOnlineNow()) switchFrom(playing, ReliabilityEvent.STALL)
            }
        }
    }

    // F3c: a picture that froze twice on one tune (the clock still running) is the stream, not the
    // decoder, often enough: try another version before the engine gives up on ExoPlayer.
    LaunchedEffect(id, tunedLive, frozen, player) {
        val playing = channel ?: return@LaunchedEffect
        if (!tunedLive || frozen == null) return@LaunchedEffect
        frozen.collectLatest { hits ->
            if (ReserveStream.switchesOnFreeze(hits) && player.error.value == null && connectivity.isOnlineNow()) {
                switchFrom(playing, ReliabilityEvent.STALL)
            }
        }
    }

    LaunchedEffect(label) {
        if (label) { delay(ReserveStream.LABEL_MS); label = false }
    }
    if (label) tv.own.owntv.ui.components.OsdToast(stringResource(R.string.mintv_reserve_switched), modifier)
}
