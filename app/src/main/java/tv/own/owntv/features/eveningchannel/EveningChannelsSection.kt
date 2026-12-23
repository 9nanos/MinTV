package tv.own.owntv.features.eveningchannel

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.ui.components.StateAction
import tv.own.owntv.ui.components.StateKind
import tv.own.owntv.ui.components.StatePanel
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.StageTile
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.features.home.TvType
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

private const val TILE_HEIGHT = 150

/**
 * Kvällens kanal, prototype part 1 (QA only): the computed channels in the Live TV screen.
 * Read lazily, the first time this section is shown. Focus never plays anything: OK on a channel
 * starts its film at the computed position, "Watch from the start" from 0.
 */
@Composable
internal fun EveningChannelsSection(
    profile: Long,
    sources: List<Long>,
    entry: FocusRequester,
    onFullscreenMovie: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val db: OwnTVDatabase = koinInject()
    val customize: CustomizationStore = koinInject()
    val movieVm: MovieViewModel = org.koin.androidx.compose.koinViewModel()
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val store = remember(db, customize, context) { EveningChannelStore(db, customize, context) }
    val scope = rememberCoroutineScope()
    var channels by remember(profile, sources) { mutableStateOf<List<EveningChannel>?>(null) }
    var failed by remember(profile, sources) { mutableStateOf(false) }
    var attempt by remember(profile, sources) { mutableIntStateOf(0) }
    LaunchedEffect(profile, sources, attempt) {
        failed = false
        channels = try { store.channels(profile, sources) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true; emptyList() }
    }
    val now by rememberEveningClock(channels)
    fun play(channel: EveningChannel, fromStart: Boolean) {
        scope.launch {
            val at = EveningSchedule.at(channel.films, channel.seed, System.currentTimeMillis()) ?: return@launch
            val position = if (fromStart) 0L else at.positionMs
            // Tuned in, the film plays as the channel; from the start it is ordinary watching.
            if (!fromStart) EveningPlayback.arm(EveningSession.of(channel, at.current, channels.orEmpty()), android.os.SystemClock.elapsedRealtime())
            if (movieVm.playByIdAsync(at.current.film.id, position) && !movieVm.externalPlayerOn.value) onFullscreenMovie()
        }
    }
    val list = channels
    // Part 4: focus enters on the channel played last (zapped-to included), so Back from the player lands there.
    val lastPlayed by EveningPlayback.lastPlayedKey.collectAsStateWithLifecycle()
    val entryKey = list?.let { EveningChannels.entryKey(it, lastPlayed) }
    val listState = rememberLazyListState()
    LaunchedEffect(list, entryKey) {
        val index = list?.indexOfFirst { it.key == entryKey } ?: -1
        if (index > 0) listState.scrollToItem(index + 1) // +1: the explanation line is item 0
    }
    Column(modifier.testTag("evening-channels"), verticalArrangement = Arrangement.spacedBy(18.mpx)) {
        when {
            list == null -> repeat(PLACEHOLDERS) { StageTile(Modifier.fillMaxWidth().height(TILE_HEIGHT.mpx)) { } }
            failed -> StatePanel(
                stringResource(R.string.mintv_evening_failed_title),
                kind = StateKind.ERROR,
                body = stringResource(R.string.mintv_evening_failed_body),
                action = StateAction(stringResource(R.string.common_retry), { attempt++ }),
                actionFocus = entry,
            )
            list.isEmpty() -> StatePanel(stringResource(R.string.mintv_evening_empty_title), body = stringResource(R.string.mintv_evening_empty_body))
            else -> LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(18.mpx)) {
                item(key = "evening-about") {
                    Text(stringResource(R.string.mintv_evening_about), style = stageText(TvType.Meta, 500), color = StageColors.Muted,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                items(list, key = { it.key }) { channel ->
                    val on = EveningSchedule.at(channel.films, channel.seed, now) ?: return@items
                    val first = channel.key == entryKey
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.mpx)) {
                        StageTile(
                            Modifier.weight(1f).height(TILE_HEIGHT.mpx).testTag("evening-channel-${channel.tag}")
                                .then(if (first) Modifier.focusRequester(entry) else Modifier),
                            onClick = { play(channel, fromStart = false) },
                        ) { focused ->
                            EveningNowLines(channel.kind, on, focused, channel.decade)
                        }
                        StageButton(stringResource(R.string.mintv_evening_from_start), { play(channel, fromStart = true) },
                            Modifier.testTag("evening-from-start-${channel.tag}"))
                    }
                }
            }
        }
    }
}

/**
 * The tablå's own clock: the current time, moved on at the next film change in [channels] and at
 * least once a minute. Shared by the TV section and the Home row so both tick the same way.
 */
@Composable
internal fun rememberEveningClock(channels: List<EveningChannel>?): State<Long> {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(channels) {
        val list = channels ?: return@LaunchedEffect
        while (true) {
            now.longValue = System.currentTimeMillis()
            val boundary = list.mapNotNull { EveningSchedule.at(it.films, it.seed, now.longValue)?.current?.endMs }.minOrNull()
            delay(minOf(60_000L, (boundary ?: Long.MAX_VALUE) - now.longValue).coerceAtLeast(1_000L))
        }
    }
    return now
}

/** A channel tile's text: its name, "Now: title · N min left" and "Next: title". */
@Composable
internal fun ColumnScope.EveningNowLines(kind: EveningChannelKind, on: EveningNow, focused: Boolean, decade: Int = 0) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(eveningChannelName(kind, decade), style = stageText(TvType.Meta, 700), color = stageAccent.accent,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        // Part 9: why "Ikväll för dig" chose the film that is on, on the same line so the tile keeps its height.
        on.current.film.reason?.let { reason ->
            Spacer(Modifier.width(8.mpx))
            Text(stringResource(R.string.mintv_evening_because, reason), style = stageText(TvType.Meta, 500),
                color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
    }
    Spacer(Modifier.height(6.mpx))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.mintv_evening_now, on.current.film.title), style = stageText(TvType.Title, 700),
            color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(10.mpx))
        val minutes = minutesLeft(on.remainingMs)
        Text(pluralStringResource(R.plurals.mintv_evening_minutes_left, minutes, minutes), style = stageText(TvType.Meta, 600),
            color = if (focused) StageColors.Text else StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Spacer(Modifier.height(4.mpx))
    Text(stringResource(R.string.mintv_evening_next, on.next.film.title), style = stageText(TvType.Meta, 500),
        color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Whole minutes left, rounded up so the last minute reads "1 min", never "0 min". */
internal fun minutesLeft(remainingMs: Long): Int = ((remainingMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)

@Composable
internal fun eveningChannelName(kind: EveningChannelKind, decade: Int): String = when (kind) {
    EveningChannelKind.TONIGHT -> stringResource(R.string.mintv_evening_tonight)
    EveningChannelKind.HORROR -> stringResource(R.string.mintv_evening_horror)
    EveningChannelKind.SWEDISH -> stringResource(R.string.mintv_evening_swedish)
    EveningChannelKind.DECADE -> stringResource(R.string.mintv_evening_decade, EveningChannels.decadeLabel(decade))
}

private const val PLACEHOLDERS = 3
