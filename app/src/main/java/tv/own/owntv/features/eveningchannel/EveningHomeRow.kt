package tv.own.owntv.features.eveningchannel

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.features.home.TvText
import tv.own.owntv.ui.components.awaitMainIdle
import tv.own.owntv.ui.stage.StageTile
import tv.own.owntv.ui.theme.mpx

/**
 * Kvällens kanal, prototype part 2 (QA only): the computed channels as a row on Home.
 *
 * Home is the first screen, so nothing here reads or computes before the first frame: the channels
 * are read once the main thread first goes idle (the same wait as the A6b logo prefetch), from the
 * local database on IO through [EveningChannelStore]. Created only behind `BuildConfig.EVENING_CHANNELS`.
 */
@Stable
internal class EveningHomeState {
    /** null while waiting or reading; empty when the library has no channel (the row then shows nothing). */
    var channels by mutableStateOf<List<EveningChannel>?>(null)
        internal set

    /** Whether the row has tiles to focus, i.e. whether Home's D-pad navigation should stop on it. */
    val shown: Boolean get() = !channels.isNullOrEmpty()
}

@Composable
internal fun rememberEveningHome(profile: Long?, sources: List<Long>): EveningHomeState {
    val db: OwnTVDatabase = koinInject()
    val customize: CustomizationStore = koinInject()
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val state = remember(profile, sources) { EveningHomeState() }
    LaunchedEffect(state) {
        awaitMainIdle()
        state.channels = try { EveningChannelStore(db, customize, context).channels(profile ?: -1L, sources) }
        catch (cancelled: CancellationException) { throw cancelled }
        // Home is no place for an error panel: a failed read just leaves the row out.
        catch (_: Exception) { emptyList() }
    }
    return state
}

/** At most this many channel tiles on Home, always laid out as this many equal slots. */
internal const val EVENING_HOME_SLOTS = 3

/** Which channels Home shows at [atMs], in the channels' own order: those with something on, at most [EVENING_HOME_SLOTS]. */
internal fun eveningHomeTiles(channels: List<EveningChannel>, atMs: Long): List<Pair<EveningChannel, EveningNow>> =
    channels.asSequence().mapNotNull { channel -> EveningSchedule.at(channel.films, channel.seed, atMs)?.let { channel to it } }
        .take(EVENING_HOME_SLOTS).toList()

/** The row's place in Home's lazy list: the item right after every other row, or -1 when there is nothing to focus. */
internal fun eveningHomeSectionIndex(otherSections: List<Int>, shown: Boolean): Int =
    if (shown) (otherSections.maxOrNull() ?: 0) + 1 else -1

private const val HOME_TILE_HEIGHT = 112 // Home fits on one screen (owner, 2026-12-22)

/**
 * The row itself. [entry] goes on the tile Home's D-pad navigation enters (the last focused, else the
 * first); [onFocused] tells Home the row holds focus. Focus only highlights; OK calls [onPlay] with the
 * film on now and its computed position, read at the moment of the press.
 */
@Composable
internal fun EveningHomeRow(state: EveningHomeState, entry: Modifier, onFocused: () -> Unit, onPlay: (Long, Long) -> Unit) {
    val channels = state.channels
    if (channels != null && channels.isEmpty()) return
    val now by rememberEveningClock(channels)
    val tiles = channels?.let { eveningHomeTiles(it, now) }
    if (tiles != null && tiles.isEmpty()) return
    var focusedKind by rememberSaveable { mutableStateOf<String?>(null) }
    val entryKind = focusedKind?.takeIf { kind -> tiles.orEmpty().any { it.first.tag == kind } } ?: tiles?.firstOrNull()?.first?.tag
    val height = HOME_TILE_HEIGHT.mpx * maxOf(1f, LocalDensity.current.fontScale)
    Column(Modifier.onFocusChanged { if (it.hasFocus) onFocused() }.focusGroup().testTag("evening-home-row"),
        verticalArrangement = Arrangement.spacedBy(8.mpx)) {
        TvText(stringResource(R.string.mintv_evening_tab), size = 27, bold = true, lines = 1)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.mpx)) {
            for (slot in 0 until EVENING_HOME_SLOTS) {
                val tile = tiles?.getOrNull(slot)
                when {
                    // Placeholders in the final size, no shimmer, not focusable.
                    tiles == null -> StageTile(Modifier.weight(1f).height(height)) { }
                    tile == null -> Spacer(Modifier.weight(1f))
                    else -> {
                        val (channel, on) = tile
                        val kind = channel.tag
                        StageTile(
                            (if (kind == entryKind) entry else Modifier).weight(1f).height(height)
                                .testTag("evening-home-$kind").onFocusChanged { if (it.isFocused) focusedKind = kind },
                            onClick = {
                                val at = EveningSchedule.at(channel.films, channel.seed, System.currentTimeMillis())
                                if (at != null) {
                                    EveningPlayback.arm(EveningSession.of(channel, at.current, channels.orEmpty()), android.os.SystemClock.elapsedRealtime())
                                    onPlay(at.current.film.id, at.positionMs)
                                }
                            },
                        ) { focused -> EveningNowLines(channel.kind, on, focused, channel.decade) }
                    }
                }
            }
        }
    }
}
