package tv.own.owntv.features.epg

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.features.eveningchannel.EveningChannel
import tv.own.owntv.features.eveningchannel.EveningChannelStore
import tv.own.owntv.features.eveningchannel.EveningPlayback
import tv.own.owntv.features.eveningchannel.EveningSchedule
import tv.own.owntv.features.eveningchannel.EveningSession
import tv.own.owntv.features.eveningchannel.eveningChannelName
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel

/**
 * Kvällens kanal, prototype part 5 (QA only, roadmap C17): the evening channels as the last rows of
 * the TV Guide. Everything here is reached only behind `BuildConfig.EVENING_CHANNELS`, so a standard
 * build reads, computes and creates nothing (and R8 can drop it).
 */

/** Where the guide's evening-channel cells come from: none in the guide's own feeds, so no real source. */
private const val EVENING_SOURCE_ID = -1L

/**
 * The guide's cells for [channel] over [windowStart, windowEnd): one per film of the tablå, with the
 * tablå's own start and end (the first may begin before the window, as any guide programme can). Id 0:
 * no stored programme behind it, so the guide never reads a description or a catch-up for it.
 */
internal fun eveningGuideProgrammes(channel: EveningChannel, windowStart: Long, windowEnd: Long): List<EpgProgrammeEntity> =
    EveningSchedule.between(channel.films, channel.seed, windowStart, windowEnd).map { slot ->
        EpgProgrammeEntity(
            id = 0L,
            sourceId = EVENING_SOURCE_ID,
            epgChannelId = channel.key,
            startMs = slot.startMs,
            stopMs = slot.endMs,
            title = slot.film.title,
            lengthMin = (slot.durationMs / 60_000L).toInt(),
        )
    }

/** Whether OK on [programme] tunes in: only the film on now. Later ones have no reminder, earlier ones are gone. */
internal fun eveningGuideTunes(programme: EpgProgrammeEntity?, nowMs: Long): Boolean =
    programme != null && nowMs in programme.startMs until programme.stopMs

/** The row label's channel: the evening channel's name, no number and no logo (the plate's placeholder). */
internal fun eveningGuideLabel(channel: EveningChannel, name: String): ChannelEntity =
    ChannelEntity(id = 0L, sourceId = EVENING_SOURCE_ID, name = name, streamUrl = "", epgChannelId = channel.key)

/**
 * The guide row of the evening channel [key] (C17 part 6): after the [channelRows] ordinary rows, at its
 * place in [eveningKeys] (the evening rows' order on screen). Null when [key] is null or not among them,
 * so a reload with a different number of channels, or without that evening channel, never lands on a
 * row by an old index.
 */
internal fun guideEveningRowIndex(channelRows: Int, eveningKeys: List<String>, key: String?): Int? {
    if (key == null) return null
    val i = eveningKeys.indexOf(key)
    return if (i < 0) null else channelRows + i
}

/**
 * The focused guide row: an evening row by its key when [focusedEveningKey] is on screen, otherwise the
 * ordinary rule ([guideRowIndex]) with the evening rows counted after the channels. With no evening rows
 * and no key (a standard build) this is exactly [guideRowIndex].
 */
internal fun guideFocusIndex(
    channels: List<ChannelEntity>,
    focusedChannelId: Long?,
    fallbackIndex: Int,
    eveningKeys: List<String>,
    focusedEveningKey: String?,
): Int = guideEveningRowIndex(channels.size, eveningKeys, focusedEveningKey)
    ?: guideRowIndex(channels, focusedChannelId, fallbackIndex, eveningKeys.size)

/** The evening rows' state in the guide: the channels once read, and how to tune one in. */
@Stable
internal class GuideEvening(private val tune: (EveningChannel, List<EveningChannel>) -> Unit) {
    /** Empty until read, and on any failure: the guide then simply has no evening rows. */
    var channels by mutableStateOf<List<EveningChannel>>(emptyList())
        internal set

    /** True once a read has finished (even an empty or failed one): a focus restore waits for it. */
    var loaded by mutableStateOf(false)
        internal set

    fun play(channel: EveningChannel) = tune(channel, channels)
}

/**
 * Reads the evening channels for the guide: once per profile and library, on IO through
 * [EveningChannelStore], and only after the guide's own first load ([ready]) so its rows come first.
 * OK tunes in exactly as the TV tab does: the session is armed, the film starts at the computed position
 * and the player opens as a movie.
 */
@Composable
internal fun rememberGuideEvening(liveVm: LiveViewModel, ready: Boolean, onFullscreenMovie: () -> Unit): GuideEvening {
    val db: OwnTVDatabase = koinInject()
    val customize: CustomizationStore = koinInject()
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val movieVm: MovieViewModel = org.koin.androidx.compose.koinViewModel()
    val context by liveVm.homeLibraryContext.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val openPlayer by rememberUpdatedState(onFullscreenMovie)
    val state = remember(movieVm) {
        GuideEvening { channel, lineup ->
            scope.launch {
                try {
                    val at = EveningSchedule.at(channel.films, channel.seed, System.currentTimeMillis()) ?: return@launch
                    EveningPlayback.arm(EveningSession.of(channel, at.current, lineup), android.os.SystemClock.elapsedRealtime())
                    // The guide's preview decoder gives way to the film, as it does when the preview is turned off.
                    liveVm.stopPreview()
                    if (movieVm.playByIdAsync(at.current.film.id, at.positionMs) && !movieVm.externalPlayerOn.value) openPlayer()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    android.util.Log.w("GuideEvening", "Could not tune in an evening channel", e)
                }
            }
        }
    }
    var readFor by remember { mutableStateOf<Pair<Long, List<Long>>?>(null) }
    LaunchedEffect(context, ready) {
        if (!ready || readFor == context) return@LaunchedEffect
        val (profile, sources) = context
        state.channels = try {
            EveningChannelStore(db, customize, appContext).channels(profile, sources)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (e: Exception) {
            // Never the guide's problem: a failed read only leaves the evening rows out.
            android.util.Log.w("GuideEvening", "Could not read the evening channels", e)
            emptyList()
        }
        readFor = context
        state.loaded = true
    }
    return state
}

/**
 * One evening channel as a guide row: the guide's own label, cells and keys ([GuideRowStrip]), with the
 * tablå over the guide's window as the programmes, computed when the row is composed (so only for rows
 * in view) and again only when the window moves.
 */
@Composable
internal fun EveningGuideRow(
    channel: EveningChannel,
    labelWidth: Dp,
    numberWidth: Dp,
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    scrollPx: () -> Int,
    focusRequester: FocusRequester,
    selectedRow: Boolean,
    cursorTime: Long,
    cellMode: Boolean,
    onEnterCell: () -> Unit,
    onFocused: () -> Unit,
    onCursor: (Long) -> Unit,
    onStep: (Int) -> Boolean,
    onOk: (EpgProgrammeEntity?) -> Unit,
) {
    val name = eveningChannelName(channel.kind, channel.decade)
    val label = remember(channel.key, name) { eveningGuideLabel(channel, name) }
    val programmes = remember(channel, windowStart, windowEnd) { eveningGuideProgrammes(channel, windowStart, windowEnd) }
    GuideRowStrip(
        channel = label, name = name, dot = null, labelWidth = labelWidth, numberWidth = numberWidth,
        programmes = programmes, catchupIds = emptySet(),
        windowStart = windowStart, windowEnd = windowEnd, now = now, scrollPx = scrollPx,
        focusRequester = focusRequester, selectedRow = selectedRow, cursorTime = cursorTime, cellMode = cellMode,
        onEnterCell = onEnterCell, recordingStarts = emptySet(), reminderStarts = emptySet(),
        onFocused = onFocused, onCursor = onCursor, onStep = onStep, onOk = onOk,
        // No programme menu or day page for a computed channel: nothing there applies to it.
        onMenu = NO_PROGRAMME_ACTION, onDetails = NO_PROGRAMME_ACTION,
    )
}

private val NO_PROGRAMME_ACTION: (EpgProgrammeEntity?) -> Unit = {}
