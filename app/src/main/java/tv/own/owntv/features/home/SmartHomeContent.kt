package tv.own.owntv.features.home

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.tv.material3.*
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.features.live.SwedishRowInfo
import tv.own.owntv.features.live.SwedishChannelCard
import tv.own.owntv.features.live.ChannelQuality
import tv.own.owntv.features.live.source.logicalChannelKeys
import tv.own.owntv.features.live.source.SourcePressCancellation
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.theme.mpx

/** Home shows five continue-watching cards in one row, as the redesign sketch: posters make them recognisable at this width. */
internal const val HOME_RESUME_CARDS = 5
internal val DesignLabBackground = MinTvNavy // one page colour on every tab (redesign); was a teal black

internal data class SmartChannel(val key: String, val label: String, val channel: ChannelEntity)
internal data class SmartHomeSnapshot(val profile: Long, val hasSources: Boolean,
    val channels: List<SmartChannel>, val live: ChannelEntity?, val liveWatchedAt: Long?,
    val heroResume: SmartResume?, val resumes: List<SmartResume>, val favorites: List<SmartChannel> = emptyList(),
    /** The local read failed: Home says so and tries again instead of looking like an empty library (D14). */
    val readFailed: Boolean = false)

/** Native Din kväll composition; only metadata updates during a visit, never membership/order. */
@Composable
internal fun SmartHomeContent(snapshot: SmartHomeSnapshot?, guide: HomeGuideState, profile: Long?,
    onLive: (ChannelEntity) -> Unit, onResume: (SmartResume) -> Unit, onEpisodes: (Long) -> Unit,
    onTv: () -> Unit, onGuide: () -> Unit, onSources: () -> Unit,
    firstFocus: FocusRequester, onEntry: ((() -> Boolean)?) -> Unit,
    onFocused: () -> Unit, restore: Boolean, onRestored: () -> Unit,
    contentStart: Dp, reservedTop: Dp, modifier: Modifier = Modifier,
    onVisibleChannels: (List<ChannelEntity>) -> Unit = {}, onHeader: () -> Unit,
    onSource: ((ChannelEntity, Long) -> Unit)? = null,
    restoreSourceFocus: Boolean = false, onSourceRestored: () -> Unit = {},
    matchday: (@Composable (Modifier) -> Unit)? = null, companion: @Composable () -> Unit = {},
    showTwitch: Boolean = true, showApps: Boolean = true,
    onRemoveResume: ((SmartResume) -> Unit)? = null,
    eveningSources: List<Long> = emptyList(), onPlayMovie: (Long, Long) -> Unit = { _, _ -> }) {
    val current = snapshot?.takeIf { it.profile == profile }
    val channels = current?.channels.orEmpty()
    val resumes = smartHomeResumeRows(current?.heroResume, current?.resumes.orEmpty(), matchday != null)
    val favorites = smartHomeExtraFavorites(channels, current?.favorites.orEmpty())
    val list = rememberLazyListState()
    val rail = rememberLazyListState()
    val favoritesRail = rememberLazyListState()
    val favoriteFocus = rememberSaveable(profile, saver = RowFocusMemory.Saver) { RowFocusMemory(null) }
    val entryFavorite = favoriteFocus.entry?.takeIf { key -> favorites.any { it.key == key } } ?: favorites.firstOrNull()?.key
    val scope = tv.own.owntv.core.coroutines.rememberScreenScope("SmartHomeContent")
    var movement by remember(profile) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var pendingSection by remember(profile) { mutableIntStateOf(0) }
    DisposableEffect(profile) { onDispose { movement?.cancel() } }
    val pendingSourcePress = remember(profile) { SourcePressCancellation() }
    val companionFocus = remember(profile) { FocusRequester() }
    var sourceFromCompanion by remember(profile) { mutableStateOf(false) }
    val heroSource: ((ChannelEntity, Long, Boolean) -> Unit)? = if (onSource == null) null else { channel, down, companion ->
        sourceFromCompanion = companion; onSource(channel, down)
    }
    val nav = rememberHomeDpadNavigation(firstFocus, 6, profile, firstSection = 0)
    // Roadmap A5b: the rows' focus memory is not read in composition on every ◀▶ (see RowFocusMemory).
    val channelFocus = rememberSaveable(profile, saver = RowFocusMemory.Saver) { RowFocusMemory(null) }
    val resumeFocus = rememberSaveable(profile, saver = RowFocusMemory.Saver) { RowFocusMemory(null) }
    val keys = channels.map { it.key }
    val resumeKeys = resumes.map { it.key }
    var previousKeys by rememberSaveable(profile) { mutableStateOf(keys) }
    var previousResumes by rememberSaveable(profile) { mutableStateOf(resumeKeys) }
    val entryChannel = smartFocusKey(channelFocus.entry, previousKeys, keys)
    val entryResume = smartFocusKey(resumeFocus.entry, previousResumes, resumeKeys)
    SideEffect {
        if (current != null) {
            channelFocus.follow(previousKeys, keys); resumeFocus.follow(previousResumes, resumeKeys)
            previousKeys = keys; previousResumes = resumeKeys
        }
    }
    // Kvällens kanal (QA prototype, roadmap C17): section 5, the last row. Waits for the first idle main thread.
    val evening = if (tv.own.owntv.BuildConfig.EVENING_CHANNELS) tv.own.owntv.features.eveningchannel.rememberEveningHome(profile, eveningSources) else null
    val sectionIndices = smartHomeSectionIndices(channels.isNotEmpty(), favorites.isNotEmpty(), resumes.isNotEmpty(), showTwitch || showApps)
    val indices = sectionIndices + if (evening != null) tv.own.owntv.features.eveningchannel.eveningHomeSectionIndex(sectionIndices, evening.shown) else -1
    LaunchedEffect(indices, current != null) {
        if (current != null && indices.getOrNull(nav.selected) == -1) {
            nav.selected = 0; list.scrollToItem(0)
            repeat(2) { withFrameNanos { } }; firstFocus.requestSafely()
        }
    }
    val currentIndices by rememberUpdatedState(indices)
    val currentChannels by rememberUpdatedState(channels)
    val currentChannelKey by rememberUpdatedState(entryChannel)
    val currentFavorites by rememberUpdatedState(favorites)
    val currentFavoriteKey by rememberUpdatedState(entryFavorite)
    fun enter(): Boolean {
        movement?.cancel()
        movement = scope.launch {
            // A row's last card becomes its entry card here, so the FocusRequester moves before it is used.
            if (channelFocus.commit() or resumeFocus.commit() or favoriteFocus.commit()) repeat(2) { withFrameNanos { } }
            var scrolled = false
            val section = nav.selected.takeIf { currentIndices.getOrNull(it) != -1 } ?: 0
            pendingSection = section
            val target = currentIndices[section].coerceAtLeast(0)
            val visible = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
            if (visible == null || visible.offset < list.layoutInfo.viewportStartOffset || visible.offset + visible.size > list.layoutInfo.viewportEndOffset) {
                list.scrollToItem(target); scrolled = true
            }
            if (section == 1) {
                val index = currentChannels.indexOfFirst { it.key == currentChannelKey }.coerceAtLeast(0)
                val item = rail.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                if (item == null || item.offset < rail.layoutInfo.viewportStartOffset || item.offset + item.size > rail.layoutInfo.viewportEndOffset) {
                    rail.scrollToItem(index); scrolled = true
                }
            }
            if (section == 2) {
                val index = currentFavorites.indexOfFirst { it.key == currentFavoriteKey }.coerceAtLeast(0)
                val item = favoritesRail.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                if (item == null || item.offset < favoritesRail.layoutInfo.viewportStartOffset || item.offset + item.size > favoritesRail.layoutInfo.viewportEndOffset) {
                    favoritesRail.scrollToItem(index); scrolled = true
                }
            }
            if (scrolled) repeat(2) { withFrameNanos { } }
            if (!nav.focus[section].requestSafely()) { list.scrollToItem(0); withFrameNanos { }; firstFocus.requestSafely() }
        }
        return true
    }
    DisposableEffect(firstFocus, profile) { onEntry { enter() }; onDispose { onEntry(null) } }
    // Hold OK on a resume card: "Remove from Continue watching". Focus then lands on the neighbouring
    // card, or on the next row (below, else above) when this was the last one.
    var resumeMenu by remember(profile) { mutableStateOf<SmartResume?>(null) }
    var refocusAfterRemoval by remember(profile) { mutableStateOf(false) }
    LaunchedEffect(refocusAfterRemoval) {
        if (!refocusAfterRemoval) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        enter(); refocusAfterRemoval = false
    }
    resumeMenu?.let { item ->
        ContinueRemoveMenu(item.seriesTitle ?: item.title, onDismiss = { resumeMenu = null }, onRemove = {
            val next = ContinueRemoval.focusAfter(item.key, resumeKeys)
            resumeMenu = null
            if (next != null) { resumeFocus.set(next); nav.selected = 3 }
            else nav.selected = nextHomeSection(3, 1, indices) ?: nextHomeSection(3, -1, indices) ?: 0
            onRemoveResume?.invoke(item)
            refocusAfterRemoval = true
        })
    }
    LaunchedEffect(restore, current) { if (restore && current != null) { enter(); onRestored() } }
    LaunchedEffect(restoreSourceFocus, current) {
        if (restoreSourceFocus && current != null) {
            repeat(2) { withFrameNanos { } }
            if (!(sourceFromCompanion && (current.heroResume != null || matchday != null) && current.live != null && companionFocus.requestSafely())) enter()
            onSourceRestored()
        }
    }
    // Read off composition (A5b): scrolling the rail must not recompose Home.
    val visibleSink by rememberUpdatedState(onVisibleChannels)
    LaunchedEffect(channels) {
        snapshotFlow {
            val indices = rail.layoutInfo.visibleItemsInfo.map { it.index }
            (indices + ((indices.lastOrNull() ?: -1) + 1..(indices.lastOrNull() ?: -1) + 2))
                .distinct().mapNotNull { channels.getOrNull(it)?.channel }
        }.collect { visibleSink(it) }
    }
    BoxWithConstraints(modifier.fillMaxSize().background(DesignLabBackground)) {
        // DESIGNLABB 04: five visible native channels, with the rest available by horizontal D-pad scroll.
        val width = ((maxWidth - contentStart - 64.mpx - 10.mpx - 16.mpx * 4) / 5).coerceAtLeast(140.mpx)
        // Roadmap A6b: the logos of the next five cards in each rail, so stepping right draws them from the
        // memory cache. Same size as the card's ChannelLogoTile (65 % of the 16:7 art box, at most 92 high),
        // Fit and software bitmaps. Home is the first screen, so this waits for the first idle main thread.
        val logoBox = width - 12.mpx
        val logoWidth = logoBox * .65f
        val logoHeight = minOf(92.mpx, logoBox * 7f / 16f)
        val railLogo = { list: List<SmartChannel>, i: Int ->
            list.getOrNull(i)?.channel?.let { channel ->
                val row = guide.rows[channel.homeEpgKey()]
                if (row != null) row.logo else channel.displayLogoUrl
            }
        }
        tv.own.owntv.ui.components.PrefetchListImages(rail, logoWidth, logoHeight, { channels.size }, { i -> railLogo(channels, i) },
            rowsAhead = 5, scale = coil3.size.Scale.FIT, allowHardware = false, afterIdle = true)
        tv.own.owntv.ui.components.PrefetchListImages(favoritesRail, logoWidth, logoHeight, { favorites.size }, { i -> railLogo(favorites, i) },
            rowsAhead = 5, scale = coil3.size.Scale.FIT, allowHardware = false, afterIdle = true)
        LazyColumn(state = list, contentPadding = PaddingValues(start = contentStart, end = 64.mpx, bottom = 36.mpx),
            verticalArrangement = Arrangement.spacedBy(16.mpx),
            modifier = Modifier.fillMaxSize().padding(top = reservedTop).clip(androidx.compose.ui.graphics.RectangleShape)
                .onPreviewKeyEvent { event ->
                    if (event.key !in listOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)) pendingSourcePress.cancel()
                    val delta = when (event.key) { Key.DirectionDown -> 1; Key.DirectionUp -> -1; else -> 0 }
                    val from = if (movement?.isActive == true) pendingSection else nav.selected
                    val target = nextHomeSection(from, delta, indices)
                    if (delta == -1 && from == 0) {
                        if (event.type == KeyEventType.KeyDown) { movement?.cancel(); onHeader() }
                        true
                    } else if (target == null) false else {
                        if (event.type == KeyEventType.KeyDown) {
                            movement?.cancel()
                            pendingSection = target
                            movement = scope.launch {
                                val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == indices[target] }
                                if (item == null || item.offset < list.layoutInfo.viewportStartOffset || item.offset + item.size > list.layoutInfo.viewportEndOffset) {
                                    list.animateScrollToItem(indices[target])
                                    repeat(2) { withFrameNanos { } }
                                }
                                if (!nav.focus[target].requestSafely()) repeat(3) {
                                    withFrameNanos { }
                                    if (nav.focus[target].requestSafely()) return@launch
                                }
                            }
                        }
                        true
                    }
                }.onFocusChanged { if (it.hasFocus) onFocused() }.focusGroup()) {
            item(key = "smart-hero") {
                // No "Din kväll" heading above the card (owner, 2026-12-22): the card's eyebrow already says
                // what it is, and the 64 px are what Home needs to fit on one screen.
                Column {
                SmartHomeHero(current, guide, onLive, onResume, onEpisodes, onTv, onGuide, onSources,
                    nav.section(0), heroSource, pendingSourcePress, companionFocus, matchday) { nav.selected = 0 }
                }
            }
            // The apps, one ▼ under the hero: Twitch, SVT Play and Telenor Stream side by side.
            if (showTwitch || showApps) item(key = "smart-apps") {
                // No heading: the tiles name themselves, and the resume row must stay above the fold.
                Row(Modifier.fillMaxWidth().onFocusChanged { if (it.hasFocus) nav.selected = 4 }.then(nav.section(4)).focusGroup()
                    .testTag("smart-apps"), horizontalArrangement = Arrangement.spacedBy(12.mpx), verticalAlignment = Alignment.CenterVertically) {
                    if (showTwitch) Box(Modifier.weight(1f)) { companion() }
                    if (showApps) Box(Modifier.weight(2f)) { ExternalTvShortcuts() }
                }
            }
            if (channels.isNotEmpty()) item(key = "smart-now") {
                Column(Modifier.onFocusChanged { if (it.hasFocus) nav.selected = 1 else channelFocus.commit() }.focusGroup(), verticalArrangement = Arrangement.spacedBy(6.mpx)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        TvText(stringResource(R.string.mintv_v08_now), size = 27, bold = true, lines = 1)
                        SmartAction(stringResource(R.string.mintv_smart_all_channels), onTv, compact = true)
                    }
                    LazyRow(state = rail, contentPadding = PaddingValues(5.mpx), horizontalArrangement = Arrangement.spacedBy(16.mpx),
                        modifier = Modifier.testTag("smart-channel-row").focusGroup()) {
                        items(channels, key = { it.key }) { item ->
                            SmartChannelCard(item, guide.rows[item.channel.homeEpgKey()], guide.at, { onLive(item.channel) },
                                Modifier.width(width).then(if (item.key == entryChannel) nav.section(1) else Modifier)
                                    .then(if (onSource != null) Modifier.logicalChannelKeys({ onLive(item.channel) }, { sourceFromCompanion = false; onSource(item.channel, it) }, pendingSourcePress) else Modifier)
                                    .testTag("smart-channel-${item.key}").onFocusChanged { if (it.isFocused) channelFocus.focus(item.key) }, favorite = current?.favorites?.any { it.key == item.key } == true)
                        }
                    }

                }
            }
            if (resumes.isNotEmpty()) item(key = "smart-resume") {
                Column(Modifier.onFocusChanged { if (it.hasFocus) nav.selected = 3 else resumeFocus.commit() }.focusGroup(), verticalArrangement = Arrangement.spacedBy(8.mpx)) {
                    TvText(stringResource(R.string.search_continue), size = 27, bold = true, lines = 1)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.mpx)) {
                        resumes.take(HOME_RESUME_CARDS).forEach { item ->
                            SmartResumeCard(item, { onResume(item) }, onLongClick = holdAction(onRemoveResume != null && ContinueRemoval.target(item) != null, item) { resumeMenu = it },
                                modifier = Modifier.weight(1f)
                                .then(if (item.key == entryResume) nav.section(3) else Modifier)
                                .testTag("smart-resume-${item.key}").onFocusChanged { if (it.isFocused) resumeFocus.focus(item.key) })
                        }
                    }
                }
            }
            if (favorites.isNotEmpty()) item(key = "smart-favorites") {
                Column(Modifier.onFocusChanged { if (it.hasFocus) nav.selected = 2 else favoriteFocus.commit() }.focusGroup(), verticalArrangement = Arrangement.spacedBy(8.mpx)) {
                    TvText(stringResource(R.string.mintv_favorites_title), size = 27, bold = true)
                    LazyRow(state = favoritesRail, horizontalArrangement = Arrangement.spacedBy(16.mpx), contentPadding = PaddingValues(5.mpx)) {
                        items(favorites, key = { it.key }) { favorite ->
                            SmartChannelCard(favorite, guide.rows[favorite.channel.homeEpgKey()], guide.at, { onLive(favorite.channel) },
                                Modifier.width(width).testTag("smart-favorite-${favorite.key}").onFocusChanged { if (it.isFocused) favoriteFocus.focus(favorite.key) }.then(if (favorite.key == entryFavorite) nav.section(2) else Modifier)
                                    .then(if (onSource != null) Modifier.logicalChannelKeys({ onLive(favorite.channel) }, { sourceFromCompanion = false; onSource(favorite.channel, it) }, pendingSourcePress) else Modifier))
                        }
                    }
                }
            }
            if (tv.own.owntv.BuildConfig.EVENING_CHANNELS && evening != null) item(key = "smart-evening") {
                tv.own.owntv.features.eveningchannel.EveningHomeRow(evening, nav.section(5), { nav.selected = 5 }, onPlayMovie)
            }
        }
    }
}

@Composable
internal fun SmartAction(label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    primary: Boolean = false, compact: Boolean = false) {
    // The user's accent, not a fixed teal (riktlinjer, roadmap E4b); focus is the ring, the fill stays.
    val accent = tv.own.owntv.ui.theme.stageAccent
    Button(onClick, modifier.height((if (compact) 36 else 50).mpx * maxOf(1f, LocalDensity.current.fontScale)),
        contentPadding = PaddingValues(horizontal = if (compact) 10.mpx else 20.mpx, vertical = 5.mpx),
        shape = ButtonDefaults.shape(RoundedCornerShape(12.mpx)),
        colors = ButtonDefaults.colors(containerColor = if (primary) accent.accent else Color.Transparent,
            contentColor = if (primary) accent.onAccent else accent.accent, focusedContainerColor = if (primary) accent.accent else MinTvCardFocused,
            focusedContentColor = if (primary) accent.onAccent else Color.White),
        border = ButtonDefaults.border(focusedBorder = Border(androidx.compose.foundation.BorderStroke(tvFocusWidth, tvFocusColor))),
        scale = ButtonDefaults.scale(focusedScale = 1f)) { TvText(label, size = if (compact) 18 else 22, bold = true, lines = 1, color = LocalContentColor.current) }
}

@Composable
private fun SmartHomeHero(snapshot: SmartHomeSnapshot?, guide: HomeGuideState,
    onLive: (ChannelEntity) -> Unit, onResume: (SmartResume) -> Unit, onEpisodes: (Long) -> Unit,
    onTv: () -> Unit, onGuide: () -> Unit, onSources: () -> Unit, first: Modifier,
    onSource: ((ChannelEntity, Long, Boolean) -> Unit)?, pendingSourcePress: SourcePressCancellation, companionFocus: FocusRequester,
    matchday: (@Composable (Modifier) -> Unit)?, onHeroFocus: () -> Unit) {
    val live = snapshot?.live
    val resume = snapshot?.heroResume
    val info = live?.let { guide.rows[it.homeEpgKey()]?.at(guide.at) }
    val time = rememberSystemTimeFormatter()
    val scale = maxOf(1f, LocalDensity.current.fontScale)
    Row(Modifier.fillMaxWidth().heightIn(min = 220.mpx * scale).testTag("smart-hero"), horizontalArrangement = Arrangement.spacedBy(24.mpx)) {
        if (matchday != null) Column(Modifier.onFocusChanged { if (it.hasFocus) onHeroFocus() }.weight(3.8f), verticalArrangement = Arrangement.spacedBy(8.mpx)) {
            matchday(first)
            if (live != null) SmartAction(stringResource(R.string.mintv_smart_last_tv) + stringResource(R.string.mintv_v08_separator) + live.name, { onLive(live) },
                Modifier.testTag("smart-last-live").focusRequester(companionFocus)
                    .then(if (onSource != null) Modifier.logicalChannelKeys({ onLive(live) }, { onSource(live, it, true) }, pendingSourcePress) else Modifier), compact = true)
            if (live != null) {
                TvText(info?.now?.title ?: stringResource(R.string.mintv_live_no_programme), size = TvType.Meta, color = MinTvMuted, lines = 1)
                info?.next?.let { TvText(stringResource(R.string.mintv_live_next,
                    time(it.startMs) + stringResource(R.string.mintv_v08_separator) + it.title), size = TvType.Meta, color = MinTvMuted, lines = 1) }
            }
        }
        else Row(Modifier.onFocusChanged { if (it.hasFocus) onHeroFocus() }.weight(3.8f).heightIn(min = 220.mpx * scale).background(MinTvCard, RoundedCornerShape(24.mpx)).padding(26.mpx).focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(28.mpx)) {
        Column(Modifier.weight(2.4f), verticalArrangement = Arrangement.spacedBy(10.mpx)) {
            TvText(stringResource(smartHeroEyebrow(snapshot)), size = TvType.Meta, color = MinTvTeal, bold = true, lines = 1)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.mpx)) {
                if (resume == null && live != null) HomeChannelLogo(live.name, info?.logo ?: live.displayLogoUrl, Modifier.size(64.mpx))
                if (resume != null) SmartResumeIdentity(resume, 120.mpx)
                Column(Modifier.weight(1f)) {
                    if (resume == null && live != null) Box(Modifier.heightIn(min = 26.mpx * scale)) {
                        info?.now?.let { TvText(live.name + stringResource(R.string.mintv_v08_separator) +
                            stringResource(R.string.mintv_v08_time_range, time(it.startMs), time(it.stopMs)), size = 21, color = MinTvMuted, lines = 1) }
                    } else resume?.seriesTitle?.let { TvText(it, size = 21, color = MinTvMuted, lines = 1) }
                    TvText(resume?.let { if (it.kind == SmartResumeKind.EPISODE) episodeHeadline(it.title, it.seriesTitle) else it.title } ?: info?.now?.title ?: live?.name ?: stringResource(smartHeroFallbackTitle(snapshot)), size = 36, bold = true, lines = if (resume == null && live != null) 1 else 2)
                }
            }
            smartHeroHint(snapshot)?.let { hint ->
                TvText(stringResource(hint), size = 22, color = MinTvMuted, lines = 2)
            }
            if (resume != null) {
                SmartResumeLine(resume)
                ProgrammeProgress((resume.position.toDouble() / resume.duration).toFloat(), Modifier.widthIn(max = 640.mpx))
            } else if (live != null) Box(Modifier.fillMaxWidth().height(6.mpx)) {
                info?.now?.let { ProgrammeProgress(it.progress(guide.at), Modifier.widthIn(max = 640.mpx)) }
            }
            // What comes next stands in the side panel; here only the honest "nothing in the guide".
            // The line keeps its place when the guide arrives late, so the rows below never jump.
            if (resume == null && live != null) Box(Modifier.heightIn(min = 26.mpx * scale)) {
                if (info?.next == null) TvText(
                    stringResource(if (info?.now == null) R.string.mintv_live_no_programme else R.string.mintv_next_not_available),
                    size = TvType.Meta, color = MinTvMuted, lines = 1)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.mpx)) {
                val action = smartHeroAction(snapshot)
                SmartAction(stringResource(smartHeroActionLabel(action)),
                    { when (action) { SmartHeroAction.RESUME -> resume?.let(onResume); SmartHeroAction.WATCH_CHANNEL -> live?.let(onLive)
                        SmartHeroAction.ADD_SOURCE -> onSources(); SmartHeroAction.OPEN_TV -> onTv() } },
                    first.testTag("smart-hero-play").then(if (resume == null && live != null && onSource != null)
                        Modifier.logicalChannelKeys({ onLive(live) }, { onSource(live, it, false) }, pendingSourcePress) else Modifier), primary = true)
                if (resume?.seriesId != null) SmartAction(stringResource(R.string.mintv_smart_episodes), { onEpisodes(resume.seriesId) })
                else if (live != null) SmartAction(stringResource(R.string.mintv_guide), onGuide)
            }
        }
        // The card's last third (owner: "33 % tomt till höger"): what the user may want instead, one ▶ away.
        // A started title: the channel last watched, live, as a card. A live channel: what comes after it.
        Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(10.mpx)) {
            if (resume != null && live != null) {
                TvText(stringResource(R.string.mintv_smart_last_tv), size = TvType.Meta, color = MinTvMuted, bold = true, lines = 1)
                SmartChannelCard(SmartChannel("last-live", live.name, live), guide.rows[live.homeEpgKey()], guide.at, { onLive(live) },
                    Modifier.fillMaxWidth().testTag("smart-last-live").focusRequester(companionFocus).then(if (onSource != null)
                        Modifier.logicalChannelKeys({ onLive(live) }, { onSource(live, it, true) }, pendingSourcePress) else Modifier))
            } else if (resume == null && live != null) info?.next?.let { next ->
                TvText(stringResource(R.string.mintv_live_next, time(next.startMs)), size = TvType.Meta, color = MinTvMuted, bold = true, lines = 1)
                TvText(next.title, size = TvType.Title, bold = true, lines = 2)
            }
        }
        }
    }
}

@Composable
private fun SmartChannelCard(item: SmartChannel, info: SwedishRowInfo?, at: Long, play: () -> Unit, modifier: Modifier, favorite: Boolean = false) {
    SwedishChannelCard(item.label, ChannelQuality.UNKNOWN, info ?: SwedishRowInfo(item.channel.displayLogoUrl, null, null), at,
        play, modifier, compact = true, favorite = favorite)
}

@Composable
internal fun SmartResumeCard(item: SmartResume, play: () -> Unit, modifier: Modifier, onLongClick: (() -> Unit)? = null) {
    SmartCard(play, modifier.heightIn(min = 84.mpx), onLongClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.mpx)) {
            SmartResumeIdentity(item, 78.mpx)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.mpx)) {
                TvText(item.seriesTitle ?: item.title, size = TvType.Body, bold = true, lines = 1)
                SmartResumeLine(item)
                ProgrammeProgress((item.position.toDouble() / item.duration).toFloat())
            }
        }
    }
}

@Composable
private fun SmartResumeLine(item: SmartResume) {
    val milliseconds = item.duration - item.position
    val remaining = (milliseconds / 60_000 + if (milliseconds % 60_000 > 0) 1 else 0).coerceAtLeast(1)
    val label = if (item.kind == SmartResumeKind.EPISODE) stringResource(R.string.mintv_smart_episode_remaining,
        item.season ?: 0, item.episode ?: 0, remaining) else stringResource(R.string.mintv_smart_remaining, remaining)
    TvText(label, size = TvType.Meta, color = MinTvMuted, lines = 1)
}

@Composable
private fun SmartCard(play: () -> Unit, modifier: Modifier, onLongClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Button(play, modifier, onLongClick = onLongClick, contentPadding = PaddingValues(16.mpx),
        shape = ButtonDefaults.shape(RoundedCornerShape(16.mpx)),
        colors = ButtonDefaults.colors(containerColor = MinTvCard, focusedContainerColor = MinTvCardFocused),
        border = ButtonDefaults.border(focusedBorder = Border(androidx.compose.foundation.BorderStroke(tvFocusWidth, tvFocusColor))),
        scale = ButtonDefaults.scale(focusedScale = 1f)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.mpx), content = content)
    }
}

/** Semantic media-type badge, never generated or guessed programme artwork. */
@Composable
private fun SmartResumeIdentity(item: SmartResume, height: Dp) {
    // The title's own poster, portrait, as on the shelves below; the icon only when it has none. On the
    // beta the card showed an icon although the same poster stood in the row underneath.
    Box(Modifier.size(height * 2 / 3, height).clip(RoundedCornerShape(10.mpx)).background(MinTvLogoWell), contentAlignment = Alignment.Center) {
        val poster = item.poster
        if (!poster.isNullOrBlank()) coil3.compose.AsyncImage(poster, null, contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else tv.own.owntv.ui.components.OwnTVIcon(
            if (item.kind == SmartResumeKind.EPISODE) tv.own.owntv.ui.components.OwnTVIcon.SERIES else tv.own.owntv.ui.components.OwnTVIcon.MOVIES,
            MinTvTeal, Modifier.size(height * .4f))
    }
}
