package tv.own.owntv.features.home

import androidx.compose.ui.draw.alpha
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
    ((kind == DiscoveryKind.FAVORITES || kind == DiscoveryKind.HISTORY) && cards.size >= PERSONAL_ROW_LIMIT) ||
    (kind == DiscoveryKind.MINE && showAllAs != null)

internal const val PERSONAL_ROW_LIMIT = 20

internal fun vodRowId(row: DiscoveryRow) = "vod-row-${row.key}"
internal fun vodCardKey(row: DiscoveryRow, card: DiscoveryCard) = "vod-${row.key}-${card.stableKey}"
internal fun vodAllKey(row: DiscoveryRow) = "vod-${row.key}-all"
internal const val VOD_SEARCH_KEY = "vod-search"
internal const val VOD_HIDDEN_KEY = "vod-hidden-rows"
internal const val VOD_END_KEY = "vod-end"

/**
 * The scene before any poster has focus. With "My series" on the page focus starts on its first card,
 * a continue-watching title, so the scene shows that same title: one title at the top, never a second
 * personal title (on beta 3 a favourite filled the scene while the rows below repeated it).
 */
internal fun vodSceneStart(rows: List<DiscoveryRow>, resumes: List<SmartResume>, type: MetadataType): Pair<DiscoveryCard, DiscoveryRow>? {
    // Continue watching always comes first: as the head of "My series", or as its own row above everything.
    resumes.firstOrNull()?.let { return it.sceneCard(type) to (vodMergedMine(rows, resumes) ?: DiscoveryRow(DiscoveryKind.HISTORY, emptyList())) }
    return rows.firstOrNull { it.cards.isNotEmpty() }?.let { it.cards.first() to it }
}

/** The landing's rows, and when the titles that left "Tonight on TV" are on air (keyed by title id). */
internal data class VodPage(val rows: List<DiscoveryRow>, val airings: Map<Long, SeriesAiring>)

/**
 * Each personal title once (owner, beta 3): "My series" goes first, and "Tonight on TV" or the wish list no
 * longer stand above it repeating what the user watches. A personal title leaves "Tonight on TV"; its airing
 * moves onto its own card instead ("21:00 på SVT1"), so nothing is lost. Other shelves keep their titles.
 */
internal fun vodPage(rows: List<DiscoveryRow>, resumes: List<SmartResume>): VodPage {
    val mine = rows.firstOrNull { it.kind == DiscoveryKind.MINE }
    val resumed = resumes.mapTo(HashSet()) { it.seriesId ?: it.itemId }
    val personal = resumed + mine?.cards.orEmpty().map { it.id }
    if (personal.isEmpty()) return VodPage(rows, emptyMap())
    val airings = rows.filter { it.kind == DiscoveryKind.ON_AIR }.flatMap { it.cards }
        .mapNotNull { c -> c.airing?.takeIf { c.id in personal }?.let { c.id to it } }.toMap()
    val rest = rows.filterNot { it === mine }.mapNotNull { row ->
        if (row.kind != DiscoveryKind.ON_AIR) row else row.copy(cards = row.cards.filterNot { it.id in personal }).takeIf { it.cards.isNotEmpty() }
    }
    val lead = mine?.let { m -> m.copy(cards = m.cards.map { c -> airings[c.id]?.let { c.copy(airing = it) } ?: c }) }
    return VodPage(listOfNotNull(lead) + rest, airings)
}

/** "My series" takes the continue-watching cards only when it is the page's first row with titles. */
internal fun vodMergedMine(rows: List<DiscoveryRow>, resumes: List<SmartResume>): DiscoveryRow? =
    rows.firstOrNull { it.cards.isNotEmpty() }?.takeIf { it.kind == DiscoveryKind.MINE && resumes.isNotEmpty() }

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
    onResume: (SmartResume) -> Unit, modifier: Modifier = Modifier, onResumeDetails: (SmartResume) -> Unit = {},
    /** F13: hold OK on a poster to hide its row; null where rows cannot be hidden. */
    onHoldRow: ((DiscoveryRow) -> Unit)? = null,
    /** F13: how many rows are hidden, and the button at the end of the page that brings them back. */
    hiddenRows: Int = 0, onShowHidden: () -> Unit = {}) {
    val movie = data.type == MetadataType.MOVIE
    val resumes = data.resumes.take(6)
    val page = androidx.compose.runtime.remember(data.rows, resumes) { vodPage(data.rows, resumes) }
    val pageRows = page.rows
    val empty = resumes.isEmpty() && pageRows.isEmpty()
    // Redesign step 3: with "My movies/series" on the page, continue-watching posters open that row instead
    // of a row of their own, so the same title never stands in two rows and a discovery shelf fits above the fold.
    // Only when that row leads the page: with "Tonight on TV" or the wish list above it, Continue watching keeps
    // its own row on top, so focus and the scene still start on what the user is watching.
    val mine = vodMergedMine(pageRows, resumes)
    val rows = buildList {
        // Not a horizontal rail: an unattached LazyListState would make the row navigation wait for a first layout forever.
        if (empty) add(NativeRow(VOD_SEARCH_KEY, listOf(VOD_SEARCH_KEY), horizontalRail = false))
        if (resumes.isNotEmpty() && mine == null) add(NativeRow("vod-continue", resumes.map { "vod-resume-${it.key}" }))
        pageRows.forEach { row ->
            val lead = if (row === mine) resumes.map { "vod-resume-${it.key}" } else emptyList()
            add(NativeRow(vodRowId(row), lead + row.cards.map { vodCardKey(row, it) } + listOfNotNull(vodAllKey(row).takeIf { row.opensAll() })))
        }
        if (hiddenRows > 0) add(NativeRow(VOD_HIDDEN_KEY, listOf(VOD_HIDDEN_KEY), horizontalRail = false))
    }
    val nav = rememberNativeRowsNavigation(rows, data.profile, first, onEntry, onHeader)
    // The scene follows the poster that has focus; before any has, it shows the first shelf's first title.
    var sceneCard by androidx.compose.runtime.remember(data.type) { androidx.compose.runtime.mutableStateOf<Pair<DiscoveryCard, DiscoveryRow>?>(null) }
    val scene = sceneCard ?: vodSceneStart(pageRows, resumes, data.type)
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
                            SmartResumeCard(item, { onResume(item) }, onLongClick = item.seriesId?.let { { onResumeDetails(item) } }, modifier = nav.item("vod-resume-${item.key}").testTag("vod-resume-${item.key}").width(resumeWidth)
                                .onFocusChanged { if (it.isFocused) sceneCard = item.sceneCard(data.type) to DiscoveryRow(DiscoveryKind.HISTORY, emptyList()) })
                        }
                    }
                }
            }
            items(pageRows, key = { vodRowId(it) }, contentType = { "vod-row" }) { row ->
                Column(verticalArrangement = Arrangement.spacedBy(10.mpx)) {
                    TvText(discoveryRowTitle(row, data.type), size = 26, bold = true)
                    // Design review: the instruction lives above the row, never under each card, so OK is never read as "play".
                    if (row.kind == DiscoveryKind.MISSING) TvText(stringResource(R.string.mintv_wish_missing_hint), size = 20, color = MinTvMuted, lines = 1)
                    LazyRow(state = nav.rails.getValue(vodRowId(row)), horizontalArrangement = Arrangement.spacedBy(20.mpx), contentPadding = PaddingValues(8.mpx)) {
                        if (row === mine) items(resumes, key = { "resume-" + it.key }, contentType = { "poster" }) { item ->
                            VodResumePoster(item, page.airings[item.seriesId ?: item.itemId], movie, { onResume(item) },
                                item.seriesId?.let { { onResumeDetails(item) } }, nav.item("vod-resume-${item.key}").testTag("vod-resume-${item.key}")
                                .onFocusChanged { if (it.isFocused) sceneCard = item.sceneCard(data.type) to row })
                        }
                        items(row.cards, key = { it.stableKey }, contentType = { "poster" }) { card ->
                            val key = vodCardKey(row, card)
                            StagePoster(title = tv.own.owntv.features.metadata.VodTitles.display(card.name), rating = card.rating?.takeIf { it > 0 }?.let(::vodRating),
                                line = when { card.lost -> stringResource(R.string.mintv_wish_lost); card.wished && !card.external -> stringResource(R.string.mintv_wish_arrived); card.external && row.kind == DiscoveryKind.COLLECTION -> stringResource(R.string.mintv_details_series_missing); card.arrivedSeason != null -> stringResource(R.string.mintv_season_arrived, card.arrivedSeason); card.airing != null && (row.kind == DiscoveryKind.ON_AIR || row.kind == DiscoveryKind.MINE) -> airingLine(card.airing); else -> card.year?.toString() }, width = 150.mpx, height = 225.mpx, onClick = { onTitle(card) },
                                onLongClick = onHoldRow?.takeIf { tv.own.owntv.features.discovery.HiddenRows.canHide(row) }?.let { hold -> { hold(row) } },
                                modifier = nav.item(key).testTag(key).onFocusChanged { if (it.isFocused) sceneCard = card to row }) {
                                // A film of the series the provider lacks: the poster is dimmed (not its text), seen from across the room.
                                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().then(if (card.external && row.kind == DiscoveryKind.COLLECTION)
                                    Modifier.alpha(tv.own.owntv.features.discovery.FilmSeriesShelf.MISSING_POSTER_ALPHA) else Modifier)) { VodPosterArt(card.poster, if (movie) OwnTVIcon.MOVIES else OwnTVIcon.SERIES, tv.own.owntv.features.metadata.VodTitles.display(card.name)) }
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
            if (hiddenRows > 0) item(key = VOD_HIDDEN_KEY) {
                HomeButton(stringResource(R.string.mintv_rows_show_hidden, hiddenRows), onShowHidden, nav.item(VOD_HIDDEN_KEY).testTag(VOD_HIDDEN_KEY))
            }
            // Room after the last shelf, so the last rows can also reach the top and never leave the row above cut.
            item(key = VOD_END_KEY, contentType = VOD_END_KEY) { VodEndRoom(nav.list) }
        }
        }
    }
}

/**
 * Empty room below the last shelf: the list's height less the smallest shelf, so the last shelf can scroll to
 * the top like every other one. Read from the list's own layout, so it follows the font size.
 */
@Composable
private fun VodEndRoom(list: LazyListState) {
    val spacing = with(androidx.compose.ui.platform.LocalDensity.current) { 26.mpx.roundToPx() }
    val room by androidx.compose.runtime.remember(list) { androidx.compose.runtime.derivedStateOf {
        val info = list.layoutInfo
        val shelf = info.visibleItemsInfo.filter { it.contentType == "vod-row" }.minOfOrNull { it.size } ?: return@derivedStateOf 0
        (info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding - shelf - spacing).coerceAtLeast(0)
    } }
    Spacer(Modifier.height(with(androidx.compose.ui.platform.LocalDensity.current) { room.toDp() }))
}

/** A continue-watching title as a shelf poster: its own artwork, the accent progress bar, minutes left. */
@Composable
private fun VodResumePoster(item: SmartResume, airing: SeriesAiring?, movie: Boolean, onClick: () -> Unit,
    /** Hold OK on an episode: the series page (all episodes, tonight's airing, Remind me); OK itself plays on. */
    onLongClick: (() -> Unit)?, modifier: Modifier) {
    val left = ((item.duration - item.position).coerceAtLeast(0) / 60_000L).toInt()
    // On TV tonight says more than minutes left; the bar still shows how far the user got.
    val line = airing?.let { airingLine(it) } ?: if (item.season != null && item.episode != null) stringResource(R.string.mintv_smart_episode_remaining, item.season, item.episode, left)
        else stringResource(R.string.mintv_smart_remaining, left)
    StagePoster(title = tv.own.owntv.features.metadata.VodTitles.display(item.seriesTitle ?: item.title), line = line,
        progress = (item.position.toDouble() / item.duration).toFloat().coerceIn(0f, 1f), width = 150.mpx, height = 225.mpx,
        onClick = onClick, onLongClick = onLongClick, modifier = modifier) {
        VodPosterArt(item.poster, if (movie) OwnTVIcon.MOVIES else OwnTVIcon.SERIES, tv.own.owntv.features.metadata.VodTitles.display(item.seriesTitle ?: item.title))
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
