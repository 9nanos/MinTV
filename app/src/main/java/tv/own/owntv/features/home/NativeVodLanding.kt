package tv.own.owntv.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.features.discovery.*
import tv.own.owntv.features.shell.components.VodPosterArt
import tv.own.owntv.features.shell.components.vodRating
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.stage.StagePoster
import tv.own.owntv.ui.theme.mpx

/** One tab's content (Film or Serier): already-read discovery rows, never a network fetch. */
internal data class NativeVodSnapshot(val profile: Long?, val type: MetadataType, val rows: List<DiscoveryRow>,
    val resumes: List<SmartResume>, val loading: Boolean = false)

/** Rows that end in "Show all": the user's own lists and provider folders. Rankings and genres are previews only. */
/**
 * Favourites and history are read 20 at a time: with fewer the row already shows them all, and a lone
 * "Show all" beside one poster (as on the beta) only promised more than there was.
 */
internal fun DiscoveryRow.opensAll(): Boolean = folder != null ||
    ((kind == DiscoveryKind.FAVORITES || kind == DiscoveryKind.HISTORY) && cards.size >= PERSONAL_ROW_LIMIT)

internal const val PERSONAL_ROW_LIMIT = 20

internal fun vodRowId(row: DiscoveryRow) = "vod-row-${row.key}"
internal fun vodCardKey(row: DiscoveryRow, card: DiscoveryCard) = "vod-${row.key}-${card.stableKey}"
internal fun vodAllKey(row: DiscoveryRow) = "vod-${row.key}-all"
internal const val VOD_SEARCH_KEY = "vod-search"

/**
 * The scene before any poster has focus. With "My series" on the page focus starts on its first card,
 * a continue-watching title, so the scene shows that same title: one title at the top, never a second
 * personal title (on beta 3 a favourite filled the scene while the rows below repeated it).
 */
internal fun vodSceneStart(rows: List<DiscoveryRow>, resumes: List<SmartResume>, type: MetadataType): Pair<DiscoveryCard, DiscoveryRow>? {
    val mine = rows.firstOrNull { it.kind == DiscoveryKind.MINE }
    val lead = resumes.firstOrNull()
    val first = rows.firstOrNull { it.cards.isNotEmpty() }
    // Continue watching is the first row when it stands alone, or the head of "My series" when that row leads.
    if (lead != null && (mine == null || first === mine)) return lead.sceneCard(type) to (mine ?: DiscoveryRow(DiscoveryKind.HISTORY, emptyList()))
    return first?.let { it.cards.first() to it }
}

/** A continue-watching title as the scene shows it: the series (or film) name and its poster. */
internal fun SmartResume.sceneCard(type: MetadataType) = DiscoveryCard(id = seriesId ?: itemId, sourceId = 0, stableKey = key,
    type = type, name = seriesTitle ?: title, poster = poster, year = null, addedAt = null, rating = null, genres = emptySet(), tmdbId = null)

/**
 * Min TV 0.21 Film / Serier tab: Continue watching, then the profile's Favourites and Recently watched,
 * then one row per provider folder and the local recommendations. No sub-menus: the only way deeper is a
 * title's details or a row's "Show all". Every card is a real focus target owned by [rememberNativeRowsNavigation],
 * so ▲▼ move row to row and ◀▶ along a row without nearest-rectangle jumps.
 */
@Composable
internal fun NativeVodLanding(data: NativeVodSnapshot, first: FocusRequester, onEntry: ((() -> Boolean)?) -> Unit,
    onHeader: () -> Unit, onSearch: () -> Unit, onShowAll: (DiscoveryRow) -> Unit, onTitle: (DiscoveryCard) -> Unit,
    onResume: (SmartResume) -> Unit, modifier: Modifier = Modifier) {
    val movie = data.type == MetadataType.MOVIE
    val resumes = data.resumes.take(6)
    val empty = resumes.isEmpty() && data.rows.isEmpty()
    // Redesign step 3: with "My movies/series" on the page, continue-watching posters open that row instead
    // of a row of their own, so the same title never stands in two rows and a discovery shelf fits above the fold.
    val mine = data.rows.firstOrNull { it.kind == DiscoveryKind.MINE }?.takeIf { resumes.isNotEmpty() }
    val rows = buildList {
        // Not a horizontal rail: an unattached LazyListState would make the row navigation wait for a first layout forever.
        if (empty) add(NativeRow(VOD_SEARCH_KEY, listOf(VOD_SEARCH_KEY), horizontalRail = false))
        if (resumes.isNotEmpty() && mine == null) add(NativeRow("vod-continue", resumes.map { "vod-resume-${it.key}" }))
        data.rows.forEach { row ->
            val lead = if (row === mine) resumes.map { "vod-resume-${it.key}" } else emptyList()
            add(NativeRow(vodRowId(row), lead + row.cards.map { vodCardKey(row, it) } + listOfNotNull(vodAllKey(row).takeIf { row.opensAll() })))
        }
    }
    val nav = rememberNativeRowsNavigation(rows, data.profile, first, onEntry, onHeader)
    // The scene follows the poster that has focus; before any has, it shows the first shelf's first title.
    var sceneCard by androidx.compose.runtime.remember(data.type) { androidx.compose.runtime.mutableStateOf<Pair<DiscoveryCard, DiscoveryRow>?>(null) }
    val scene = sceneCard ?: vodSceneStart(data.rows, resumes, data.type)
    BoxWithConstraints(modifier.fillMaxSize().background(DesignLabBackground)) {
        val resumeWidth = (maxWidth - 164.mpx) / 3
        Column(Modifier.fillMaxSize()) {
        if (scene != null) VodScene(scene.first, if (scene.second.cards.isEmpty()) stringResource(R.string.search_continue) else discoveryRowTitle(scene.second, data.type), Modifier.padding(start = 64.mpx, end = 64.mpx, top = 20.mpx))
        LazyColumn(state = nav.list, contentPadding = PaddingValues(horizontal = 64.mpx, vertical = 28.mpx),
            verticalArrangement = Arrangement.spacedBy(26.mpx), modifier = Modifier.weight(1f).fillMaxWidth().then(nav.modifier).focusGroup()) {
            if (empty) item(key = VOD_SEARCH_KEY) {
                Column(verticalArrangement = Arrangement.spacedBy(18.mpx)) {
                    TvText(stringResource(if (data.loading) R.string.mintv_companion_loading else R.string.mintv_v021_vod_empty),
                        size = 22, color = MinTvMuted, lines = 2)
                    HomeButton(stringResource(if (movie) R.string.mintv_v021_search_movies else R.string.mintv_v021_search_series),
                        onSearch, nav.item(VOD_SEARCH_KEY).testTag(VOD_SEARCH_KEY))
                }
            }
            if (resumes.isNotEmpty() && mine == null) item(key = "vod-continue") {
                Column(verticalArrangement = Arrangement.spacedBy(12.mpx)) {
                    TvText(stringResource(R.string.search_continue), size = 26, bold = true)
                    LazyRow(state = nav.rails.getValue("vod-continue"), horizontalArrangement = Arrangement.spacedBy(18.mpx), contentPadding = PaddingValues(5.mpx)) {
                        items(resumes, key = { it.key }) { item ->
                            SmartResumeCard(item, { onResume(item) }, nav.item("vod-resume-${item.key}").testTag("vod-resume-${item.key}").width(resumeWidth)
                                .onFocusChanged { if (it.isFocused) sceneCard = item.sceneCard(data.type) to DiscoveryRow(DiscoveryKind.HISTORY, emptyList()) })
                        }
                    }
                }
            }
            items(data.rows, key = { vodRowId(it) }, contentType = { "vod-row" }) { row ->
                Column(verticalArrangement = Arrangement.spacedBy(10.mpx)) {
                    TvText(discoveryRowTitle(row, data.type), size = 26, bold = true)
                    // Design review: the instruction lives above the row, never under each card, so OK is never read as "play".
                    if (row.kind == DiscoveryKind.MISSING) TvText(stringResource(R.string.mintv_wish_missing_hint), size = 20, color = MinTvMuted, lines = 1)
                    LazyRow(state = nav.rails.getValue(vodRowId(row)), horizontalArrangement = Arrangement.spacedBy(20.mpx), contentPadding = PaddingValues(8.mpx)) {
                        if (row === mine) items(resumes, key = { "resume-" + it.key }, contentType = { "poster" }) { item ->
                            VodResumePoster(item, movie, { onResume(item) }, nav.item("vod-resume-${item.key}").testTag("vod-resume-${item.key}")
                                .onFocusChanged { if (it.isFocused) sceneCard = item.sceneCard(data.type) to row })
                        }
                        items(row.cards, key = { it.stableKey }, contentType = { "poster" }) { card ->
                            val key = vodCardKey(row, card)
                            StagePoster(title = tv.own.owntv.features.metadata.VodTitles.display(card.name), rating = card.rating?.takeIf { it > 0 }?.let(::vodRating),
                                line = when { card.lost -> stringResource(R.string.mintv_wish_lost); card.arrivedSeason != null -> stringResource(R.string.mintv_season_arrived, card.arrivedSeason); card.airing != null && row.kind == DiscoveryKind.ON_AIR -> airingLine(card.airing); else -> card.year?.toString() }, width = 150.mpx, height = 225.mpx, onClick = { onTitle(card) },
                                modifier = nav.item(key).testTag(key).onFocusChanged { if (it.isFocused) sceneCard = card to row }) {
                                VodPosterArt(card.poster, if (movie) OwnTVIcon.MOVIES else OwnTVIcon.SERIES)
                                // One badge at most: only watched titles outside the library carry it, still and in the accent.
                                if (card.external && card.wished) TvText(stringResource(R.string.mintv_wish_watching), size = 18,
                                    color = tv.own.owntv.ui.theme.stageAccent.onAccent, lines = 1,
                                    modifier = Modifier.align(androidx.compose.ui.Alignment.TopEnd).padding(8.mpx)
                                        .background(tv.own.owntv.ui.theme.stageAccent.accent, androidx.compose.foundation.shape.RoundedCornerShape(6.mpx))
                                        .padding(horizontal = 8.mpx, vertical = 2.mpx))
                            }
                        }
                        if (row.opensAll()) item(key = "all", contentType = "all") {
                            val key = vodAllKey(row)
                            HomeButton(stringResource(R.string.mintv_v021_show_all), { onShowAll(row) }, nav.item(key).testTag(key))
                        }
                    }
                }
            }
        }
        }
    }
}

/** A continue-watching title as a shelf poster: its own artwork, the accent progress bar, minutes left. */
@Composable
private fun VodResumePoster(item: SmartResume, movie: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val left = ((item.duration - item.position).coerceAtLeast(0) / 60_000L).toInt()
    val line = if (item.season != null && item.episode != null) stringResource(R.string.mintv_smart_episode_remaining, item.season, item.episode, left)
        else stringResource(R.string.mintv_smart_remaining, left)
    StagePoster(title = tv.own.owntv.features.metadata.VodTitles.display(item.seriesTitle ?: item.title), line = line,
        progress = (item.position.toDouble() / item.duration).toFloat().coerceIn(0f, 1f), width = 150.mpx, height = 225.mpx,
        onClick = onClick, modifier = modifier) {
        VodPosterArt(item.poster, if (movie) OwnTVIcon.MOVIES else OwnTVIcon.SERIES)
    }
}

/** F10: "21:00 på SVT1", or "Nu på SVT1" once it has begun; an airing that has ended says nothing. */
@androidx.compose.runtime.Composable
private fun airingLine(airing: tv.own.owntv.features.discovery.SeriesAiring): String? {
    val formatTime = tv.own.owntv.ui.format.rememberSystemTimeFormatter()
    val now = System.currentTimeMillis()
    return when {
        airing.stopMs <= now -> null
        airing.startMs <= now -> stringResource(R.string.mintv_onair_now, airing.channel)
        else -> stringResource(R.string.mintv_onair_at, formatTime(airing.startMs), airing.channel)
    }
}
