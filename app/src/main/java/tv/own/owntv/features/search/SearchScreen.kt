package tv.own.owntv.features.search

import tv.own.owntv.ui.theme.stageTone
import tv.own.owntv.ui.theme.stageShadow
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.content.SearchIntent
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.core.content.ProgrammeSearchResult
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.core.database.dao.ChannelSearchResult
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.metadata.HeadlineTitle
import tv.own.owntv.features.live.LivePlate
import tv.own.owntv.features.live.LiveStagePane
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.features.movies.movieTitleInfo
import tv.own.owntv.features.series.seriesTitleInfo
import tv.own.owntv.features.settings.dotSeparator
import tv.own.owntv.features.shell.components.VodCast
import tv.own.owntv.features.shell.components.VodHeader
import tv.own.owntv.features.shell.components.VodMeta
import tv.own.owntv.features.shell.components.VodTitleInfo
import tv.own.owntv.features.shell.components.vodRating
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.ui.components.BlurredPoster
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.StateAction
import tv.own.owntv.ui.components.StateKind
import tv.own.owntv.ui.components.StatePanel
import tv.own.owntv.ui.format.localizedInteger
import tv.own.owntv.ui.stage.PlaylistMark
import tv.own.owntv.ui.stage.StageKeyHints
import tv.own.owntv.ui.stage.StagePlaylistMark
import tv.own.owntv.ui.stage.StageRow
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.stage.StageTab
import tv.own.owntv.ui.stage.StageTag
import tv.own.owntv.ui.stage.StageTool
import tv.own.owntv.ui.stage.drawBoxShadow
import tv.own.owntv.ui.stage.drawInnerRing
import tv.own.owntv.ui.stage.stageGlass
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.gradientWash
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText
import tv.own.owntv.ui.format.rememberSystemTimeFormatter

@Composable
private fun SearchIntent.displayLabel(): String = stringResource(
    when (this) {
        SearchIntent.CONTINUE -> R.string.search_continue
        SearchIntent.UNWATCHED -> R.string.search_unwatched
        SearchIntent.CHANNELS -> R.string.search_channels
    },
)

/** A wish part's button text (F7d): "Filmer", "Komedi", "1990–1999", "Betyg 7+", "Svenska", "Korta", a name. */
@Composable
private fun wishLabel(w: AskQuery, part: AskPart): String {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    return when (part) {
        AskPart.KIND -> stringResource(if (w.kind == AskQuery.Kind.SERIES) R.string.common_nav_series else R.string.common_nav_movies)
        AskPart.GENRE -> w.genres.toList().let { it.getOrNull(1) ?: it.first() }
        AskPart.YEARS -> {
            val from = w.yearFrom ?: 0
            val to = w.yearTo
            if (to == null) stringResource(R.string.mintv_wish_from_year, localizedInteger(from, grouping = false))
            else if (to == from) localizedInteger(from, grouping = false)
            else stringResource(R.string.mintv_wish_years, localizedInteger(from, grouping = false), localizedInteger(to, grouping = false))
        }
        AskPart.RATING -> stringResource(R.string.mintv_wish_rating, localizedInteger(w.minRating?.toInt() ?: 0))
        AskPart.LANGUAGE -> java.util.Locale(w.language.orEmpty()).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
        AskPart.SHORT -> stringResource(R.string.mintv_wish_short)
        AskPart.PERSON -> w.person.orEmpty()
    }
}

@Composable
private fun SearchKind.label(): String = stringResource(
    when (this) {
        SearchKind.LIVE -> R.string.common_nav_live_tv
        SearchKind.TV_SHOWS -> R.string.search_on_tv
        SearchKind.MOVIES -> R.string.common_nav_movies
        SearchKind.SERIES -> R.string.common_nav_series
    },
)

/** One line of the results column: a group heading, a result, or the "All n channels" row. */
internal sealed interface Entry {
    val key: String
    data class Heading(val text: String, override val key: String) : Entry
    data class Channel(val row: ChannelSearchResult) : Entry { override val key = "c${row.channel.id}" }
    data class Movie(val movie: MovieEntity) : Entry { override val key = "m${movie.id}" }
    data class Series(val series: SeriesEntity) : Entry { override val key = "s${series.id}" }
    data class Programme(val found: ProgrammeSearchResult) : Entry {
        override val key = "p${found.programme.id}-${found.channel.id}"
    }
    data class AllChannels(val count: Int) : Entry { override val key = "all-channels" }
}

/** With several kinds shown: the first four channels, then the "All n channels" row, so the rest stay on screen. */
internal const val ALL_TAB_CHANNELS = 4

/**
 * Global search in the Stage design: the title band, the field, tabs over grouped
 * results on the left, and on the right the focused result — Live TV's own preview pane for a channel,
 * the poster panel for a movie or series. Search only shows: OK goes to the item, where
 * playing, downloading and every option already live. Back clears the search first, then leaves.
 */
@Composable
fun SearchScreen(
    /** OK on a result goes to it: the channel in Live TV, the movie in Movies, the series on its page. */
    onGoToChannel: (ChannelEntity) -> Unit,
    onGoToMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
    onChildFocused: () -> Unit,
    /** The channel panel is Live TV's own: its preview engine, guide data and Preview setting. */
    liveVm: LiveViewModel,
    /** False while the fullscreen or mini player owns the picture. */
    previewEnabled: Boolean,
    modifier: Modifier = Modifier,
    vm: SearchViewModel = koinViewModel(),
    returnToHomeOnBack: Boolean = false,
    onReturnToHome: () -> Unit = {},
    /**
     * Take focus on opening: the field, or the row a "Go to" left from. False when picked on the rail,
     * which keeps focus like every other section; Right then enters through [onEntryHook].
     */
    focusOnOpen: Boolean = true,
    /** Hands the shell Search's way in from the rail: the field. Null on leaving. */
    onEntryHook: (((() -> Boolean)?) -> Unit)? = null,
) {
    val query by vm.query.collectAsStateWithLifecycle()
    val searchOutcome by vm.searchOutcome.collectAsStateWithLifecycle()
    val curatedOutcome by vm.curatedOutcome.collectAsStateWithLifecycle()
    val results = searchOutcome.results
    tv.own.owntv.perf.ReportWaitReady("search", query.trim().length >= 2 &&
        (results.channels.isNotEmpty() || results.movies.isNotEmpty() || results.series.isNotEmpty()))
    val curated = curatedOutcome.results
    val wishSuggestions by vm.wishSuggestions.collectAsStateWithLifecycle()
    val copies by vm.copies.collectAsStateWithLifecycle()
    // F2: the row whose other copies are listed (held OK), as its entries: the shown copy first.
    var copiesOf by remember { mutableStateOf<List<Entry>?>(null) }
    val intent by vm.intent.collectAsStateWithLifecycle()
    val recent by vm.recentSearches.collectAsStateWithLifecycle()
    val popular by vm.popularChannels.collectAsStateWithLifecycle()
    val kinds by vm.kinds.collectAsStateWithLifecycle()
    val wish by vm.wish.collectAsStateWithLifecycle()
    val wishOff by vm.wishOff.collectAsStateWithLifecycle()
    val corrected by vm.corrected.collectAsStateWithLifecycle()
    val marks by vm.playlistMarks.collectAsStateWithLifecycle()
    val categoryNames by vm.categoryNames.collectAsStateWithLifecycle()
    val focusedMeta by vm.focusedMeta.collectAsStateWithLifecycle()
    val metadataMode by vm.metadataMode.collectAsStateWithLifecycle()
    val nowPlaying by liveVm.nowPlaying.collectAsStateWithLifecycle()
    val nowNext by liveVm.nowNext.collectAsStateWithLifecycle()
    val livePreviewSetting by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
    val singleSessionBlocked by liveVm.previewBlockedSingleSession.collectAsStateWithLifecycle()

    val fieldFocus = remember { FocusRequester() }
    val filterFocus = remember { SearchKind.entries.associateWith { FocusRequester() } }
    val jumpFocus = remember { FocusRequester() }
    val rowFocus = remember { HashMap<String, FocusRequester>() }
    fun requesterFor(key: String) = rowFocus.getOrPut(key) { FocusRequester() }

    val searching = query.trim().length >= 2
    val showingResults = searching || intent != null
    // A recent search picked on the launcher: the launcher (and the row that had focus) goes away, so
    // focus waits on the field and moves to the first result once that query's results are in. Without
    // it focus fell out of Search onto the top bar, and ▼ then scrolled Home (beta 3).
    var recentPicked by remember { mutableStateOf<String?>(null) }
    var fieldHasFocus by remember { mutableStateOf(false) }
    val shown = if (searching) results.only(kinds) else curated
    // The library could not be read: the error panel with "Try again" replaces the results (B24).
    val readFailed = if (searching) searchOutcome.failed else intent != null && curatedOutcome.failed
    val retryFocus = remember { FocusRequester() }
    // One filter button on lists that kind alone, uncapped; otherwise the kinds are grouped under headings.
    val singleKind = searching && kinds.size == 1
    val asked by vm.asked.collectAsStateWithLifecycle()
    val filmSeries by vm.series.collectAsStateWithLifecycle()
    val entries = searchEntries(shown, grouped = !singleKind, capChannels = searching && !singleKind, asked = asked,
        filmSeries = filmSeries.takeIf { searching })
    // ▼ from the field and ▲ out of the results land on the first button that is on, else the first.
    val filterEntry = filterFocus.getValue(kinds.minOrNull() ?: SearchKind.entries.first())
    var filterFocused by remember { mutableStateOf<SearchKind?>(null) }

    // The focused row drives the right side; nothing focused yet = the first result.
    var focusedKey by remember { mutableStateOf<String?>(null) }
    val active = entries.firstOrNull { it.key == focusedKey && it.isResult() } ?: entries.firstOrNull { it.isResult() }
    // The preview plays only while the user is on a channel row (or its schedule), never just because
    // a channel is the first result under the field.
    var listHasFocus by remember { mutableStateOf(false) }
    val activeChannel = active?.channel()?.takeIf { showingResults && listHasFocus }
    val previewOn = previewEnabled && livePreviewSetting

    // A channel shows Live TV's preview: the same guide lookup, and the same 700 ms settle before playing.
    LaunchedEffect(activeChannel?.id, previewOn) {
        val ch = activeChannel
        if (ch == null) { liveVm.stopBrowsePreview(); return@LaunchedEffect }
        liveVm.onChannelFocused(ch)
        if (!previewOn) return@LaunchedEffect
        delay(700)
        liveVm.playPreview(ch)
    }
    LaunchedEffect(active?.key, showingResults) {
        vm.focusVod(if (!showingResults) null else when (active) { is Entry.Movie -> active.movie; is Entry.Series -> active.series; else -> null })
    }
    // The "now on" part of a channel row's line (the cache the Live TV list fills).
    val channelRows = if (showingResults) shown.channels.map { it.channel } else popular
    val formatTime = rememberSystemTimeFormatter()
    LaunchedEffect(channelRows.map { it.id }) { liveVm.ensureNowPlaying(channelRows) }

    // Back clears an active query/intent (returning to the launcher) before leaving the screen.
    BackHandler(enabled = returnToHomeOnBack || query.isNotBlank() || intent != null) {
        vm.setQuery("")
        vm.setIntent(null)
        vm.clearKinds()
        if (returnToHomeOnBack) onReturnToHome()
        else runCatching { fieldFocus.requestFocus() }
    }

    val listState = rememberLazyListState()
    val scope = tv.own.owntv.core.coroutines.rememberScreenScope("SearchScreen")
    DisposableEffect(onEntryHook) {
        onEntryHook?.invoke { runCatching { fieldFocus.requestFocus() }.getOrDefault(false) }
        onDispose { onEntryHook?.invoke(null) }
    }
    // Back from a "Go to" lands on the row it left from; otherwise the field, never the lists under it.
    val latestEntries by rememberUpdatedState(entries)
    LaunchedEffect(Unit) {
        val target = SearchOpenFocus.on(focusOnOpen, vm.lastFocusKey, showingResults)
        if (target == SearchOpenFocus.Stay) return@LaunchedEffect
        if (target is SearchOpenFocus.Row) {
            val back = target.key
            repeat(30) {
                val idx = latestEntries.indexOfFirst { it.key == back }
                if (idx >= 0) {
                    runCatching { listState.scrollToItem(idx) }
                    withFrameNanos { }
                    if (runCatching { requesterFor(back).requestFocus() }.getOrDefault(false)) return@LaunchedEffect
                }
                delay(100)
            }
        }
        runCatching { fieldFocus.requestFocus() }
    }
    // A launcher intent that could not be read: land on "Try again", as on the list it replaces.
    // A typed query keeps focus in the field; ▼ reaches the button (the filter row is hidden then).
    LaunchedEffect(readFailed, searching) {
        if (readFailed && !searching) {
            withFrameNanos { }
            runCatching { retryFocus.requestFocus() }
        }
    }
    // A picked recent search lands on its first result, unless the user has moved on or typed meanwhile.
    val firstResult = entries.firstOrNull { it.isResult() }?.key
    LaunchedEffect(recentPicked, firstResult) {
        val picked = recentPicked ?: return@LaunchedEffect
        if (query != picked) { recentPicked = null; return@LaunchedEffect }
        if (firstResult == null) return@LaunchedEffect
        if (!fieldHasFocus) { recentPicked = null; return@LaunchedEffect }
        // The first answer known may be a stale one, or its row not drawn yet: try for a few frames, and keep
        // the pick until focus lands, so the next answer list (when the search settles) tries again. The
        // user moving on (focus leaves the field) or typing (the query changes) drops it.
        repeat(RECENT_FOCUS_FRAMES) {
            withFrameNanos { }
            if (!fieldHasFocus) { recentPicked = null; return@LaunchedEffect }
            if (runCatching { requesterFor(firstResult).requestFocus() }.getOrDefault(false)) {
                recentPicked = null
                return@LaunchedEffect
            }
        }
    }
    // An intent's list replaces the launcher under the cursor: land on its first row.
    LaunchedEffect(intent, entries.isNotEmpty()) {
        if (intent != null && !searching) entries.firstOrNull { it !is Entry.Heading }?.let { e ->
            withFrameNanos { }
            runCatching { requesterFor(e.key).requestFocus() }
        }
    }

    val goTo: (Entry) -> Unit = { e ->
        vm.lastFocusKey = e.key
        vm.rememberCurrentQuery()
        when (e) {
            is Entry.Channel -> onGoToChannel(e.row.channel)
            is Entry.Programme -> onGoToChannel(e.found.channel)
            is Entry.Movie -> onGoToMovie(e.movie)
            is Entry.Series -> onOpenSeries(e.series)
            else -> Unit
        }
    }
    copiesOf?.let { list -> CopiesPicker(list, onSelect = { copiesOf = null; goTo(it) }, onDismiss = { copiesOf = null }) }

    BoxWithConstraints(modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onChildFocused() }) {
        val screenW = maxWidth
        fun fx(px: Int) = screenW * (px / 1920f)
        val listX = fx(64)
        val listW = fx(846)
        val panelX = fx(944)
        val panelW = fx(912)

        // Title band: "Search" + "“sky” · 12 results".
        val titleModifier = Modifier.padding(start = fx(84), top = 52.mpx).width(fx(826))
        if (showingResults) {
            val total = shown.channels.size + shown.movies.size + shown.series.size + shown.programmes.size
            VodHeader(
                section = stringResource(R.string.search_title),
                category = if (searching) corrected?.let { stringResource(R.string.search_query_corrected, it) }
                    ?: stringResource(R.string.search_query_quoted, query.trim()) else intent?.displayLabel().orEmpty(),
                count = pluralStringResource(R.plurals.search_result_count, total, total),
                showChevron = false,
                modifier = titleModifier,
            )
        } else {
            Text(stringResource(R.string.search_title), style = stageText(46, 800, (-1).mpxSp), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = titleModifier)
        }
        SearchFieldRow(
            query = query,
            onQueryChange = vm::setQuery,
            fieldFocus = fieldFocus,
            // ▼ lands on a filter button that is on, not whichever one is nearest below.
            focusDown = if (searching) filterEntry else if (!showingResults) jumpFocus else FocusRequester.Default,
            modifier = Modifier.padding(start = listX, top = 118.mpx).width(listW)
                .onFocusChanged { fieldHasFocus = it.hasFocus },
            // Done typing: the first result, else the filter buttons; never the top bar.
            onDone = {
                val first = entries.firstOrNull { it.isResult() }?.key
                (first != null && runCatching { requesterFor(first).requestFocus() }.getOrDefault(false)) ||
                    (searching && runCatching { filterEntry.requestFocus() }.getOrDefault(false))
            },
        )

        if (!showingResults) {
            Launcher(
                firstFocus = jumpFocus,
                recent = recent,
                onIntent = vm::setIntent,
                onRecent = { term ->
                    runCatching { fieldFocus.requestFocus() }
                    recentPicked = term
                    vm.setQuery(term)
                },
                // The button goes with the list: hand focus to the field first so it is never lost.
                onClearRecent = {
                    runCatching { fieldFocus.requestFocus() }
                    vm.clearRecentSearches()
                },
                modifier = Modifier.padding(start = listX, top = 192.mpx).width(listW),
            )
            Column(Modifier.padding(start = panelX, top = 200.mpx).width(panelW)) {
                LauncherCard()
                if (popular.isNotEmpty()) {
                    PopularChannels(
                        channels = popular,
                        nowPlaying = nowPlaying,
                        // No lastFocusKey: Back returns to the field, as from the launcher.
                        onClick = { ch -> vm.lastFocusKey = null; onGoToChannel(ch) },
                        modifier = Modifier.padding(top = 34.mpx),
                    )
                }
            }
        } else if (readFailed) {
            StatePanel(
                title = stringResource(R.string.state_search_failed_title),
                kind = StateKind.ERROR,
                body = stringResource(R.string.state_search_failed_body),
                // A typed query hands focus back to the field first, so it is never lost when the panel goes.
                action = StateAction(stringResource(R.string.state_retry), onClick = {
                    if (searching) runCatching { fieldFocus.requestFocus() }
                    vm.retrySearch()
                }),
                actionFocus = retryFocus,
                modifier = Modifier.padding(start = fx(84), top = if (searching) 300.mpx else 230.mpx).width(fx(820)),
            )
        } else if (shown.isEmpty) {
            Column(Modifier.padding(start = fx(84), top = if (searching) 300.mpx else 230.mpx).width(fx(820))) {
                NothingFound(
                    title = if (searching) stringResource(R.string.search_nothing_found, query.trim())
                    else stringResource(R.string.search_nothing_in_list, intent?.displayLabel().orEmpty()),
                )
                if (searching) WishFromSearch(wishSuggestions, vm::toggleWish, Modifier.padding(top = 28.mpx))
            }
        }

        if (searching && !readFailed) {
            // Filter buttons: OK switches one on or off, several can be on, none on shows everything.
            Row(Modifier.padding(start = fx(84) - 12.mpx, top = 192.mpx), horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
                SearchKind.entries.forEach { k ->
                    StageTab(
                        label = k.label(),
                        count = localizedInteger(results.count(k)),
                        selected = k in kinds,
                        onClick = { vm.toggleKind(k) },
                        modifier = Modifier
                            .focusRequester(filterFocus.getValue(k))
                            .onFocusChanged { if (it.isFocused) filterFocused = k else if (filterFocused == k) filterFocused = null },
                    )
                }
                // F7d: how Fråga MinTV read the wish, one button per part; OK turns a part off or on again.
                wish?.let { w ->
                    Spacer(Modifier.width(24.mpx))
                    w.parts().forEach { part ->
                        StageTab(label = wishLabel(w, part), count = "", selected = part !in wishOff,
                            onClick = { vm.toggleWishPart(part) }, modifier = Modifier.testTag("search-wish-part-${part.name}"))
                    }
                }
            }
        }

        if (showingResults && !shown.isEmpty) {
            val sep = dotSeparator()
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .padding(start = listX, top = if (searching) 252.mpx else 192.mpx, bottom = 80.mpx)
                    .width(listW)
                    .fillMaxHeight()
                    .onFocusChanged { listHasFocus = it.hasFocus }
                    // ▲ out of the results lands on the first button that is on, not the one nearest the row.
                    .focusProperties {
                        onExit = {
                            if (searching && requestedFocusDirection == FocusDirection.Up) {
                                cancelFocusChange()
                                runCatching { filterEntry.requestFocus() }
                            }
                        }
                    }
                    .focusGroup(),
                verticalArrangement = Arrangement.spacedBy(8.mpx),
            ) {
                itemsIndexed(entries, key = { _, e -> e.key }) { i, e ->
                    val rowModifier = Modifier
                        .testTag("search-row-${e.key}")
                        .focusRequester(requesterFor(e.key))
                        .onFocusChanged { if (it.isFocused) focusedKey = e.key }
                    when (e) {
                        is Entry.Heading -> GroupHeading(e.text, Modifier.padding(top = if (i == 0) 0.mpx else 18.mpx))
                        is Entry.AllChannels -> StageTool(
                            text = pluralStringResource(R.plurals.search_all_channels, e.count, e.count),
                            icon = OwnTVIcon.LIST,
                            // The first channel keeps its row (same key) with only Live TV on, so focus moves
                            // onto it first rather than up onto the filter buttons.
                            onClick = {
                                scope.launch {
                                    shown.channels.firstOrNull()?.let { first ->
                                        val key = Entry.Channel(first).key
                                        runCatching { listState.scrollToItem(entries.indexOfFirst { it.key == key }.coerceAtLeast(0)) }
                                        withFrameNanos { }
                                        runCatching { requesterFor(key).requestFocus() }
                                    }
                                    vm.showOnly(SearchKind.LIVE)
                                }
                            },
                            modifier = rowModifier.padding(top = 10.mpx),
                        )
                        is Entry.Channel -> {
                            val ch = e.row.channel
                            val name = ProviderTags.parse(ch.name)
                            val line = listOfNotNull(
                                e.row.categoryName?.takeIf { it.isNotBlank() }?.let { ProviderTags.parse(it).name },
                                ch.number?.toString(),
                                nowPlaying[ch.id],
                            ).joinToString(sep)
                            SearchRow(
                                title = name.name, line = AnnotatedString(line), tags = name.tags, mark = marks[ch.sourceId],
                                onClick = { goTo(e) },
                                leading = { LivePlate(ch.displayLogoUrl, 76.mpx, 54.mpx) },
                                modifier = rowModifier,
                            )
                        }
                        is Entry.Programme -> {
                            val ch = e.found.channel
                            val p = e.found.programme
                            SearchRow(
                                title = p.title,
                                line = AnnotatedString(
                                    ProviderTags.parse(ch.name).name + sep +
                                        stringResource(R.string.content_live_time_range_plain, formatTime(p.startMs), formatTime(p.stopMs)),
                                ),
                                tags = emptyList(), mark = marks[ch.sourceId],
                                onClick = { goTo(e) },
                                leading = { LivePlate(ch.displayLogoUrl, 76.mpx, 54.mpx) },
                                modifier = rowModifier,
                            )
                        }
                        is Entry.Movie -> SearchRow(
                            title = tv.own.owntv.features.metadata.VodTitles.display(e.movie.name),
                            line = vodRowLine(e.movie.year, e.movie.rating, e.movie.categoryId?.let { categoryNames[it] }, copies.movies[e.movie.id]?.size),
                            tags = emptyList(), mark = marks[e.movie.sourceId],
                            onClick = { goTo(e) },
                            onLongClick = copies.movies[e.movie.id]?.let { others -> { copiesOf = listOf(e) + others.map { Entry.Movie(it) } } },
                            leading = { SmallPoster(e.movie.posterUrl, OwnTVIcon.MOVIES) },
                            modifier = rowModifier,
                        )
                        is Entry.Series -> SearchRow(
                            title = tv.own.owntv.features.metadata.VodTitles.display(e.series.name),
                            line = vodRowLine(e.series.year, e.series.rating, e.series.categoryId?.let { categoryNames[it] }, copies.series[e.series.id]?.size),
                            tags = emptyList(), mark = marks[e.series.sourceId],
                            onClick = { goTo(e) },
                            onLongClick = copies.series[e.series.id]?.let { others -> { copiesOf = listOf(e) + others.map { Entry.Series(it) } } },
                            leading = { SmallPoster(e.series.posterUrl, OwnTVIcon.SERIES) },
                            modifier = rowModifier,
                        )
                    }
                }
            }

            // The right side, in one slot (x 944, w 912): Live TV's preview pane or the poster panel.
            val panelModifier = Modifier.padding(start = panelX, top = 120.mpx).width(panelW)
            val activeCh = active?.channel()
            when {
                activeCh != null -> LiveStagePane(
                    channel = activeCh,
                    channelName = ProviderTags.parse(activeCh.name).name,
                    nowNext = nowNext,
                    previewEngine = liveVm.previewEngine,
                    showVideo = previewOn,
                    singleSessionBlocked = singleSessionBlocked,
                    modifier = panelModifier,
                )
                active is Entry.Movie -> PosterPanel(
                    movieTitleInfo(active.movie, focusedMeta?.takeIf { it.first == active.key }?.second, metadataMode.tmdbWins),
                    series = false, modifier = panelModifier,
                )
                active is Entry.Series -> PosterPanel(
                    seriesTitleInfo(active.series, focusedMeta?.takeIf { it.first == active.key }?.second, metadataMode.tmdbWins),
                    series = true, modifier = panelModifier,
                )
                else -> Unit
            }
        }

        // Key hints, bottom left.
        val hints = buildList {
            val onFilter = filterFocused
            if (onFilter != null) {
                add(stringResource(R.string.common_ok) to stringResource(if (onFilter in kinds) R.string.content_key_unselect else R.string.content_key_select))
            } else if (showingResults && !shown.isEmpty) {
                add(
                    stringResource(R.string.common_ok) to stringResource(
                        when (active) {
                            is Entry.Channel, is Entry.Programme -> R.string.search_go_to_channel
                            is Entry.Series -> R.string.search_open_series
                            else -> R.string.search_go_to_movie
                        },
                    ),
                )
            }
            if (showingResults) {
                add("▲" to stringResource(R.string.common_search))
                add(stringResource(R.string.common_back) to stringResource(R.string.common_clear))
            } else {
                add(stringResource(R.string.common_ok) to stringResource(R.string.content_key_select))
                add(stringResource(R.string.common_back) to stringResource(R.string.content_key_menu))
            }
        }
        StageKeyHints(hints, Modifier.align(Alignment.BottomStart).padding(start = fx(84), bottom = 40.mpx))
    }
}

private fun Entry.isResult() = this is Entry.Channel || this is Entry.Programme || this is Entry.Movie || this is Entry.Series

/** The channel a row is about — its own, or the one showing the programme. */
private fun Entry.channel(): ChannelEntity? = when (this) {
    is Entry.Channel -> row.channel
    is Entry.Programme -> found.channel
    else -> null
}

/** The rows in display order; [grouped] puts each kind under its heading, else one flat list. */
@Composable
private fun searchEntries(results: SearchResults, grouped: Boolean, capChannels: Boolean, asked: AskedIds? = null,
    filmSeries: SeriesHits? = null): List<Entry> {
    val ask = stringResource(R.string.mintv_ask_heading)
    val live = stringResource(R.string.common_nav_live_tv)
    val movies = stringResource(R.string.common_nav_movies)
    val series = stringResource(R.string.common_nav_series)
    val onTv = stringResource(R.string.search_on_tv)
    val sep = dotSeparator()
    return remember(results, grouped, capChannels, live, movies, series, onTv, sep, asked, ask, filmSeries) {
        searchEntryRows(results, grouped, capChannels, SearchHeadings(live, onTv, movies, series, sep, ask), java.util.Locale.getDefault(), asked,
            filmSeries)
    }
}

/** The group headings' labels and separator, already resolved from resources. */
internal data class SearchHeadings(val live: String, val onTv: String, val movies: String, val series: String, val separator: String,
    val ask: String = "")

/** [searchEntries] without Compose: channels, programmes, movies, series in that order; grouped adds a
 *  "LABEL · n" heading per kind and, with [capChannels], keeps the first [ALL_TAB_CHANNELS] channels plus
 *  an "All n channels" row. Pure, so it is unit-tested. */
internal fun searchEntryRows(results: SearchResults, grouped: Boolean, capChannels: Boolean, labels: SearchHeadings, locale: java.util.Locale,
    asked: AskedIds? = null, filmSeries: SeriesHits? = null): List<Entry> {
    fun heading(label: String, n: Int, key: String) = Entry.Heading(label.uppercase(locale) + labels.separator + n.toString(), key)
    return if (!grouped) {
        results.channels.map { Entry.Channel(it) } + results.programmes.map { Entry.Programme(it) } +
            results.movies.map { Entry.Movie(it) } + results.series.map { Entry.Series(it) }
    } else {
        buildList {
            if (results.channels.isNotEmpty()) {
                add(heading(labels.live, results.channels.size, "h-live"))
                val cap = capChannels && results.channels.size > ALL_TAB_CHANNELS
                (if (cap) results.channels.take(ALL_TAB_CHANNELS) else results.channels).forEach { add(Entry.Channel(it)) }
                if (cap) add(Entry.AllChannels(results.channels.size))
            }
            if (results.programmes.isNotEmpty()) {
                add(heading(labels.onTv, results.programmes.size, "h-ontv"))
                results.programmes.forEach { add(Entry.Programme(it)) }
            }
            // Filmserier: the films of the series the search named lead, in release order, under its name.
            val byId = results.movies.associateBy { it.id }
            val seriesMovies = filmSeries?.movies?.mapNotNull { byId[it] }.orEmpty()
            if (seriesMovies.size >= 2) {
                add(heading(filmSeries!!.name, seriesMovies.size, "h-film-series"))
                seriesMovies.forEach { add(Entry.Movie(it)) }
            }
            val inSeries = if (seriesMovies.size >= 2) seriesMovies.mapTo(HashSet()) { it.id } else emptySet()
            // F7b: the answers to a wish ("svensk komedi från 90-talet") lead under their own heading.
            val askedMovies = asked?.let { a -> results.movies.filter { it.id in a.movies && it.id !in inSeries } }.orEmpty()
            val askedSeries = asked?.let { a -> results.series.filter { it.id in a.series } }.orEmpty()
            if (askedMovies.size + askedSeries.size > 0 && labels.ask.isNotEmpty()) {
                add(heading(labels.ask, askedMovies.size + askedSeries.size, "h-ask"))
                askedMovies.forEach { add(Entry.Movie(it)) }
                askedSeries.forEach { add(Entry.Series(it)) }
            }
            val movies = (if (labels.ask.isEmpty()) results.movies else results.movies.filterNot { m -> askedMovies.any { it.id == m.id } })
                .filterNot { it.id in inSeries }
            val series = if (labels.ask.isEmpty()) results.series else results.series.filterNot { s -> askedSeries.any { it.id == s.id } }
            if (movies.isNotEmpty()) {
                add(heading(labels.movies, movies.size, "h-movies"))
                movies.forEach { add(Entry.Movie(it)) }
            }
            if (series.isNotEmpty()) {
                add(heading(labels.series, series.size, "h-series"))
                series.forEach { add(Entry.Series(it)) }
            }
        }
    }
}

/** "2005 · ★ 6.2 · Disney+ Movies": only the parts the title has. */
@Composable
private fun vodRowLine(year: Int?, rating: Double?, category: String?, otherCopies: Int? = null): AnnotatedString {
    val sep = dotSeparator()
    val yearText = year?.let { localizedInteger(it, grouping = false) }
    val copiesText = otherCopies?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.search_copies, it + 1, it + 1) }
    return buildAnnotatedString {
        var first = true
        fun next() { if (!first) append(sep); first = false }
        yearText?.let { next(); append(it) }
        rating?.takeIf { it > 0 }?.let { r ->
            next()
            withStyle(SpanStyle(color = StageColors.RatingStar)) { append("★") }
            append(" " + vodRating(r))
        }
        category?.takeIf { it.isNotBlank() }?.let { next(); append(ProviderTags.parse(it).name) }
        copiesText?.let { next(); append(it) }
    }
}

/** `.sgh`: "LIVE TV · 9", 12.5/800 with wide tracking, dim, 20 in from the rows. */
@Composable
private fun GroupHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = stageText(12.5f, 800, 0.13.em), color = StageColors.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(start = 20.mpx),
    )
}

/** `.srow`: 84 high, 18 padding and gap; art, title 22/700, a 20 px muted line, then tags and the playlist mark. Focused = FX. */
@Composable
private fun SearchRow(
    title: String,
    line: AnnotatedString,
    tags: List<String>,
    mark: PlaylistMark?,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    // Hold OK lists a title's other copies (F2); otherwise it does nothing: the item's options live where OK takes you.
    StageRow(onClick = onClick, onLongClick = onLongClick ?: {}, height = 84.mpx, horizontalPadding = 18.mpx, gap = 18.mpx, modifier = modifier.fillMaxWidth()) { focused ->
        leading()
        Column(Modifier.weight(1f)) {
            Text(title, style = stageText(21, 700), color = if (focused) StageColors.FxText else StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.mpx))
            Text(line, style = stageText(20, 400), color = if (focused) StageColors.FxLine else StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.mpx), verticalAlignment = Alignment.CenterVertically) {
            tags.forEach { StageTag(it) }
            mark?.let { StagePlaylistMark(it) }
        }
    }
}

/** A result's poster, 50 × 74, radius 8. */
@Composable
private fun SmallPoster(url: String?, placeholder: OwnTVIcon) {
    Box(Modifier.size(50.mpx, 74.mpx).clip(RoundedCornerShape(8.mpx)).background(StageColors.Ink.copy(alpha = 0.06f)), contentAlignment = Alignment.Center) {
        if (!url.isNullOrBlank()) AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else OwnTVIcon(placeholder, StageColors.Dim, Modifier.size(22.mpx))
    }
}

/**
 * The poster panel, in the Live TV preview's frame and place: the backdrop 16:9 (or the
 * poster blurred, with the sharp poster at the right), a MOVIE / SERIES tag, the title art or name at
 * the bottom left; under it year • genres • runtime • ★ rating and tags, three lines of plot, five cast.
 */
@Composable
private fun PosterPanel(info: VodTitleInfo, series: Boolean, modifier: Modifier = Modifier) {
    val videoR = 28.mpx
    val videoShadow = tv.own.owntv.ui.theme.stageShadow(0.55f)
    Column(modifier) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .then(if (tv.own.owntv.ui.theme.SolidPage.ENABLED) Modifier else Modifier.drawBehind { drawBoxShadow(videoShadow, 80.mpx.toPx(), videoR.toPx(), dy = 30.mpx.toPx()) })
                .clip(RoundedCornerShape(videoR))
                .background(if (tv.own.owntv.ui.theme.SolidPage.ENABLED) tv.own.owntv.features.home.MinTvCard else Color.Black),
        ) {
            val frameH = maxHeight
            val posterUrl = info.posterUrl
            if (!info.backdropUrl.isNullOrBlank()) {
                AsyncImage(
                    model = info.backdropUrl, contentDescription = null, contentScale = ContentScale.Crop,
                    alignment = BiasAlignment(0f, -0.4f), modifier = Modifier.fillMaxSize(),
                )
            } else if (!posterUrl.isNullOrBlank()) {
                // Min TV: the sharp poster on the plain card; no blurred copy behind it (Chromecast budget, no haze).
                if (!tv.own.owntv.ui.theme.SolidPage.ENABLED) {
                    BlurredPoster(url = posterUrl, modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)))
                }
                AsyncImage(
                    model = posterUrl, contentDescription = null, contentScale = ContentScale.Fit,
                    modifier = Modifier.align(Alignment.TopEnd).padding(end = 40.mpx, top = 36.mpx).height(frameH - 72.mpx).clip(RoundedCornerShape(14.mpx)),
                )
            }
            // `.shade`: black 72% at the bottom, clear by 42% up.
            Box(Modifier.fillMaxSize().gradientWash(true, 0f to Color.Transparent, 0.58f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f)))
            Box(Modifier.fillMaxSize().drawBehind { drawInnerRing(Color.White.copy(alpha = 0.08f), 1.mpx.toPx(), videoR.toPx()) })
            Text(
                stringResource(if (series) R.string.search_series else R.string.search_movie).uppercase(androidx.compose.ui.platform.LocalConfiguration.current.locales[0]),
                style = stageText(18, 800, 0.05.em), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 24.mpx, top = 22.mpx)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(6.mpx))
                    .padding(horizontal = 7.mpx, vertical = 3.mpx),
            )
            var logoFailed by remember(info.logoUrl) { mutableStateOf(false) }
            if (!info.logoUrl.isNullOrBlank() && !logoFailed) {
                AsyncImage(
                    model = info.logoUrl, contentDescription = null, contentScale = ContentScale.Fit, alignment = Alignment.BottomStart,
                    onState = { if (it is AsyncImagePainter.State.Error) logoFailed = true },
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 26.mpx, bottom = 22.mpx, end = 26.mpx).height(110.mpx).fillMaxWidth(0.6f),
                )
            } else {
                Text(
                    HeadlineTitle.of(info.title), style = stageText(44, 800, (-1).mpxSp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 26.mpx, bottom = 20.mpx, end = 26.mpx),
                )
            }
        }
        Column(Modifier.fillMaxWidth().padding(start = 4.mpx, end = 4.mpx, top = 34.mpx)) {
            VodMeta(
                listOfNotNull(info.year?.toString(), info.genres.takeIf { it.isNotEmpty() }?.joinToString(", "), info.runtimeSecs?.let { vodRuntime(it) }),
                info.rating, info.tags, 19,
            )
            info.plot?.takeIf { it.isNotBlank() }?.let {
                Text(
                    it, style = stageText(19, 400).copy(lineHeight = (19 * 1.55f).mpxSp), color = stageTone(Color(0xFFCCD4E0), StageColors.Body),
                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 18.mpx, bottom = 22.mpx),
                )
            }
            if (info.cast.isNotEmpty()) VodCast(info.cast, 5)
        }
    }
}

/** The empty page: JUMP TO (Continue watching · Unwatched · Channels), RECENT SEARCHES as rows, then Clear. */
@Composable
private fun Launcher(
    firstFocus: FocusRequester,
    recent: List<String>,
    onIntent: (SearchIntent) -> Unit,
    onRecent: (String) -> Unit,
    onClearRecent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    Column(modifier.focusGroup()) {
        GroupHeading(stringResource(R.string.search_jump_to).uppercase(locale), Modifier.padding(top = 8.mpx, bottom = 10.mpx))
        Row(horizontalArrangement = Arrangement.spacedBy(10.mpx)) {
            SearchIntent.entries.forEach { i ->
                val icon = when (i) {
                    SearchIntent.CONTINUE -> OwnTVIcon.PLAY
                    SearchIntent.UNWATCHED -> OwnTVIcon.SPARKLE
                    SearchIntent.CHANNELS -> OwnTVIcon.LIVE_TV
                }
                StageTool(
                    text = i.displayLabel(), icon = icon, onClick = { onIntent(i) },
                    modifier = if (i == SearchIntent.entries.first()) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
        }
        if (recent.isNotEmpty()) {
            GroupHeading(stringResource(R.string.search_recent).uppercase(locale), Modifier.padding(top = 46.mpx, bottom = 4.mpx))
            Column(verticalArrangement = Arrangement.spacedBy(6.mpx)) {
                recent.forEach { term -> RecentRow(term) { onRecent(term) } }
            }
            StageTool(
                text = stringResource(R.string.search_clear_recent), icon = OwnTVIcon.TRASH, onClick = onClearRecent,
                modifier = Modifier.padding(top = 8.mpx),
            )
        }
    }
}

/** `.fcat`: a 52-high flat row, the history glyph and the term in 18.5/600. Focused = FILLED. */
@Composable
private fun RecentRow(term: String, onClick: () -> Unit) {
    val a = stageAccent
    StageSurface(onClick = onClick, radius = 15.mpx, modifier = Modifier.fillMaxWidth().height(52.mpx).testTag("search-recent")) { focused ->
        Row(
            Modifier.padding(horizontal = 14.mpx),
            horizontalArrangement = Arrangement.spacedBy(12.mpx),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OwnTVIcon(OwnTVIcon.HISTORY, if (focused) a.onAccent else StageColors.Muted, Modifier.size(20.mpx))
            Text(term, style = stageText(18.5f, 600), color = if (focused) a.onAccent else stageTone(Color(0xFFCDD5E1), StageColors.ItemText), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The empty page's POPULAR CHANNELS: recently watched, then favourites; OK goes to the channel. */
@Composable
private fun PopularChannels(
    channels: List<ChannelEntity>,
    nowPlaying: Map<Long, String>,
    onClick: (ChannelEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val sep = dotSeparator()
    Column(modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(8.mpx)) {
        GroupHeading(stringResource(R.string.mintv_search_popular_channels).uppercase(locale), Modifier.padding(bottom = 2.mpx))
        channels.forEach { ch ->
            val name = ProviderTags.parse(ch.name)
            SearchRow(
                title = name.name,
                line = AnnotatedString(listOfNotNull(ch.number?.toString(), nowPlaying[ch.id]).joinToString(sep)),
                tags = name.tags, mark = null,
                onClick = { onClick(ch) },
                leading = { LivePlate(ch.displayLogoUrl, 76.mpx, 54.mpx) },
            )
        }
    }
}

/** The empty page's glass card: what Search does, and where a result takes you. */
@Composable
private fun LauncherCard(modifier: Modifier = Modifier) {
    Column(modifier.stageGlass(30.mpx).padding(horizontal = 38.mpx, vertical = 34.mpx)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.mpx), verticalAlignment = Alignment.CenterVertically) {
            OwnTVIcon(OwnTVIcon.SEARCH, stageAccent.accent, Modifier.size(20.mpx))
            Text(stringResource(R.string.search_title), style = stageText(19, 700), color = stageAccent.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(
            stringResource(R.string.search_card_title), style = stageText(30, 800), color = StageColors.Text,
            modifier = Modifier.padding(top = 14.mpx, bottom = 10.mpx),
        )
        Text(stringResource(R.string.search_card_body), style = stageText(19, 400).copy(lineHeight = (19 * 1.55f).mpxSp), color = StageColors.Muted)
    }
}

/** No results: "Nothing found for “qwzx”" and what search looks in. */
@Composable
private fun WishFromSearch(suggestions: List<tv.own.owntv.features.discovery.WishSuggestion>,
    onToggle: (tv.own.owntv.features.discovery.WishSuggestion) -> Unit, modifier: Modifier = Modifier) {
    if (suggestions.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.mpx)) {
        Text(stringResource(R.string.mintv_wish_search_title), style = stageText(22, 700), color = StageColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        suggestions.forEach { s ->
            val label = listOfNotNull(s.item.title, s.item.year?.let { tv.own.owntv.ui.format.localizedInteger(it, grouping = false) }).joinToString(dotSeparator())
            // The poster beside the title and year, so it is plain which film was understood before OK.
            tv.own.owntv.features.home.HomeButton(stringResource(if (s.wished) R.string.mintv_wish_search_watching else R.string.mintv_wish_search_action, label),
                { onToggle(s) }, Modifier.testTag("search-wish-${s.item.type}-${s.item.tmdbId}"),
                logo = s.item.posterPath?.let { TMDB_THUMB + it })
        }
    }
}

@Composable
private fun NothingFound(title: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, style = stageText(30, 800), color = StageColors.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            stringResource(R.string.search_nothing_found_body), style = stageText(19, 400).copy(lineHeight = (19 * 1.55f).mpxSp),
            color = StageColors.Muted, modifier = Modifier.padding(top = 10.mpx),
        )
    }
}

/** Frames a picked recent search waits for its first answer's row to be drawn (about half a second). */
private const val RECENT_FOCUS_FRAMES = 30
/** F2: a title's copies (held OK on its row), the profile's best first; OK opens that copy. */
@Composable
private fun CopiesPicker(copies: List<Entry>, onSelect: (Entry) -> Unit, onDismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
        Column(
            Modifier.width(700.mpx).background(tv.own.owntv.features.home.MinTvNavy, RoundedCornerShape(14.mpx)).padding(28.mpx).testTag("search-copies"),
            verticalArrangement = Arrangement.spacedBy(16.mpx),
        ) {
            tv.own.owntv.features.home.TvText(stringResource(R.string.mintv_vod_choose_variant), size = 26, bold = true)
            copies.forEachIndexed { index, e ->
                val name = when (e) { is Entry.Movie -> e.movie.name; is Entry.Series -> e.series.name; else -> return@forEachIndexed }
                tv.own.owntv.features.home.HomeButton(name, { onSelect(e) }, if (index == 0) Modifier.focusRequester(first) else Modifier)
            }
            tv.own.owntv.features.home.HomeButton(stringResource(R.string.mintv_close), onDismiss)
        }
    }
}

/** TMDB's smallest poster size, for the Bevaka buttons. */
private const val TMDB_THUMB = "https://image.tmdb.org/t/p/w92"
