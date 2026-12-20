package tv.own.owntv.features.series

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.tv.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.launcher.LauncherContinuationKind
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.discovery.DiscoveryCard
import tv.own.owntv.features.home.TvText
import tv.own.owntv.features.shell.components.VodPosterArt
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPlaceholderRows
import tv.own.owntv.ui.stage.StagePoster
import tv.own.owntv.ui.theme.StageRadii
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

private const val PosterWidth = 176
private const val PosterHeight = 264

/** Key prefix of the row's cards in the discovery screen's focus targets. */
internal const val NEW_EPISODES_KEY = "new-episodes"

/**
 * Reads, on IO, the cached episode lists of at most [NewEpisodeSelection.MAX_SERIES] shows from
 * [history] (the Serier tab's own "Recently watched" cards, most recent first, so hidden, locked and
 * adult shows are already gone). No network: a show's episodes are as fresh as the last time it was
 * opened. Shows a Continue / Next episode card already points into are skipped.
 */
internal suspend fun loadNewEpisodes(db: OwnTVDatabase, profileId: Long, history: List<DiscoveryCard>,
    continuationEpisodeIds: Set<Long>, now: Long = System.currentTimeMillis()): List<Pair<DiscoveryCard, NewEpisodePick>> =
    withContext(Dispatchers.IO) {
        val seriesDao = db.seriesDao(); val historyDao = db.historyDao(); val progressDao = db.progressDao()
        history.take(NewEpisodeSelection.MAX_SERIES).mapNotNull { card ->
            coroutineContext.ensureActive()
            val episodes = seriesDao.episodesBySeriesOnce(card.id)
            if (episodes.isEmpty() || NewEpisodeSelection.inContinuation(episodes.map { it.id }, continuationEpisodeIds)) return@mapNotNull null
            val seen = historyDao.episodeIdsInHistory(profileId, card.id).toHashSet()
                .apply { addAll(progressDao.episodeIdsWithProgress(profileId, card.id)) }
            val lastWatchedAt = historyDao.watchedAt(profileId, MediaType.SERIES, card.id)
            NewEpisodeSelection.pick(card.id, episodes.map { EpisodeRef(it.id, it.seasonNumber, it.episodeNumber, it.airDateMs) },
                seen, lastWatchedAt, now)?.let { card to it }
        }
    }

/**
 * Lazy: reads only while the Serier discovery page is composed, never on Home or at start-up.
 * Null while the first read runs; empty when nothing is new. A finished read updates the profile's
 * [NewEpisodesMemory] flag, which decides whether the next visit shows a placeholder while reading.
 */
@Composable
internal fun rememberNewEpisodes(enabled: Boolean, profileId: Long, history: List<DiscoveryCard>,
    continuation: List<LauncherContinuationItem>): List<Pair<DiscoveryCard, NewEpisodePick>>? {
    val db: OwnTVDatabase = koinInject()
    val memory = rememberNewEpisodesMemory()
    val skip = remember(continuation) {
        continuation.filter { it.kind == LauncherContinuationKind.EPISODE }.flatMap { listOf(it.sourceItemId, it.targetItemId) }.toSet()
    }
    val active = enabled && profileId >= 0 && history.isNotEmpty()
    var result by remember(profileId, enabled) { mutableStateOf<List<Pair<DiscoveryCard, NewEpisodePick>>?>(null) }
    LaunchedEffect(active, profileId, history, skip) {
        if (!active) { result = emptyList(); return@LaunchedEffect }
        result = try { loadNewEpisodes(db, profileId, history, skip).also { memory.remember(profileId, it.isNotEmpty()) } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { emptyList() }
    }
    return if (active) result else emptyList()
}

/**
 * The "New episodes" row: the same 2:3 posters as the other Serier rows, one badge in the top right
 * corner ("New episode" / "3 new"), OK opens the show (focus never plays anything).
 */
@Composable
internal fun NewEpisodesRow(items: List<Pair<DiscoveryCard, NewEpisodePick>>, onSelect: (DiscoveryCard) -> Unit,
    onFocused: (String) -> Unit, targets: MutableMap<String, FocusRequester>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.mpx)) {
        TvText(stringResource(R.string.mintv_new_episodes_row), size = 26, bold = true)
        LazyRow(Modifier.focusRestorer().testTag("series-new-episodes"), horizontalArrangement = Arrangement.spacedBy(20.mpx),
            contentPadding = PaddingValues(8.mpx)) {
            items(items, key = { it.first.stableKey }) { (card, pick) ->
                val key = "$NEW_EPISODES_KEY:${card.stableKey}"
                val focus = remember(targets, key) { targets.getOrPut(key) { FocusRequester() } }
                StagePoster(title = card.name, line = stringResource(R.string.mintv_new_episode_next, pick.episode.season, pick.episode.episode),
                    width = PosterWidth.mpx, height = PosterHeight.mpx, onClick = { onSelect(card) },
                    modifier = Modifier.focusRequester(focus).onFocusChanged { if (it.isFocused) onFocused(key) }) {
                    VodPosterArt(card.poster, OwnTVIcon.SERIES)
                    NewEpisodeBadge(pick.newCount, Modifier.align(Alignment.TopEnd).padding(8.mpx))
                }
            }
        }
    }
}

@Composable
private fun NewEpisodeBadge(count: Int, modifier: Modifier) {
    val accent = stageAccent
    val label = if (count == 1) stringResource(R.string.mintv_new_episode_badge) else pluralStringResource(R.plurals.mintv_new_episodes_badge, count, count)
    Text(label, modifier.background(accent.accent, RoundedCornerShape(10.mpx)).padding(horizontal = 10.mpx, vertical = 4.mpx),
        style = stageText(18, 800), color = accent.onAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** The row while its first read runs, when it had content last time: the heading and posters in their final size, no shimmer. */
@Composable
internal fun NewEpisodesPlaceholder(count: Int = 6) {
    Column(verticalArrangement = Arrangement.spacedBy(10.mpx)) {
        TvText(stringResource(R.string.mintv_new_episodes_row), size = 26, bold = true)
        Row(Modifier.padding(8.mpx), horizontalArrangement = Arrangement.spacedBy(20.mpx)) {
            repeat(count) {
                Column(Modifier.width(PosterWidth.mpx)) {
                    OwnTVPlaceholderRows(1, PosterHeight.mpx, 0.mpx, radius = StageRadii.Poster)
                    Spacer(Modifier.height(12.mpx))
                    OwnTVPlaceholderRows(2, 20.mpx, 4.mpx)
                }
            }
        }
    }
}
