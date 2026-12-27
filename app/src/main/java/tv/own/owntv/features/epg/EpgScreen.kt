package tv.own.owntv.features.epg

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LiveCategories
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.OkAction
import tv.own.owntv.features.live.okAction
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.features.live.edgeScrollSpec
import tv.own.owntv.features.live.liveCategoryEntries
import tv.own.owntv.features.live.liveEpgShiftLabel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.stage.shownColor
import tv.own.owntv.ui.stage.stageFocusLook
import tv.own.owntv.ui.stage.StageSearchField
import tv.own.owntv.ui.stage.StageTool
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText

@Composable
private fun epgMessageText(message: EpgMessage): String = when (message) {
    EpgMessage.CreateProfile -> stringResource(R.string.content_epg_create_profile)
    EpgMessage.AddPlaylist -> stringResource(R.string.content_epg_add_playlist)
    is EpgMessage.NoChannelsForQuery -> stringResource(R.string.content_epg_no_channels_query, message.query)
    EpgMessage.MismatchedIds -> stringResource(R.string.content_epg_mismatched_ids)
}

/** The one line an auto-match outcome reads as — beside the Guide's button, and in the shell's toast off it. */
@Composable
internal fun epgMatchSummaryText(summary: EpgMatchSummary): String = when (summary) {
    EpgMatchSummary.CatchupUnavailable -> stringResource(R.string.content_epg_catchup_unavailable)
    EpgMatchSummary.MatchedNoProgrammes -> stringResource(R.string.content_epg_matched_no_programmes)
    EpgMatchSummary.AddPlaylist -> stringResource(R.string.content_epg_add_playlist_first)
    EpgMatchSummary.NoData -> stringResource(R.string.content_epg_no_match_data)
    EpgMatchSummary.AllMatched -> stringResource(R.string.content_epg_all_matched)
    is EpgMatchSummary.NoMatch -> stringResource(R.string.content_epg_no_match, summary.channelName)
    is EpgMatchSummary.AutoMatched -> if (summary.review > 0) {
        stringResource(
            R.string.content_epg_auto_matched,
            pluralStringResource(R.plurals.content_epg_auto_matched_applied, summary.applied, summary.applied),
            pluralStringResource(R.plurals.content_epg_auto_matched_review, summary.review, summary.review),
        )
    } else {
        pluralStringResource(R.plurals.content_epg_auto_matched_no_review, summary.applied, summary.applied)
    }
}

/** Across a gap the cursor moves by half an hour, rather than leaping hours to the next programme. */
private const val GAP_STEP_MS = 30L * 60 * 1000

/** How long a catch-up row stays on screen before its past days are asked for. */
private const val ARCHIVE_ROW_VISIBLE_MS = 600L

/** Cursor passed to rows that are not focused, so a cursor move does not recompose them. */
internal const val NO_CURSOR = -1L

/** What a guide row does on focus, keys and OK, read through one State so the row's lambdas stay stable. */
private class GuideRowActions(
    val onEnterCell: (ChannelEntity) -> Unit,
    val onFocused: (index: Int, ChannelEntity) -> Unit,
    val onCursor: (Long) -> Unit,
    val onStep: (index: Int, delta: Int) -> Boolean,
    val onOk: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    val onMenu: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    val onDetails: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
)

internal data class GuideRowFocusArgs(val selectedRow: Boolean, val cursorTime: Long, val cellMode: Boolean)

internal fun guideRowFocusArgs(
    index: Int,
    focusedRow: Int,
    cursorTime: Long,
    inCellMode: Boolean,
    gridHasFocus: Boolean,
): GuideRowFocusArgs {
    val sel = index == focusedRow
    return GuideRowFocusArgs(
        selectedRow = gridHasFocus && sel,
        cursorTime = if (sel) cursorTime else NO_CURSOR,
        cellMode = sel && inCellMode,
    )
}

/** Where ◀ ([dir] -1) or ▶ (+1) takes the cursor: programme by programme, half an hour at a time across gaps. */
internal fun cursorStep(progs: List<EpgProgrammeEntity>, cursor: Long, dir: Int, windowStart: Long, windowEnd: Long): Long {
    val cur = programmeAt(progs, cursor)
    val target = if (dir > 0) {
        val from = cur?.stopMs ?: cursor
        val next = progs.firstOrNull { it.startMs >= from && it.startMs > cursor }
        when {
            cur != null && (next == null || next.startMs - cur.stopMs > GAP_STEP_MS) -> cur.stopMs
            cur != null -> next!!.startMs
            next != null && next.startMs - cursor <= GAP_STEP_MS -> next.startMs
            else -> cursor + GAP_STEP_MS
        }
    } else {
        val until = cur?.startMs ?: cursor
        val prev = progs.lastOrNull { it.stopMs <= until }
        when {
            cur != null && (prev == null || cur.startMs - prev.stopMs > GAP_STEP_MS) -> cur.startMs - GAP_STEP_MS
            cur != null -> prev!!.startMs
            prev != null && cursor - prev.stopMs <= GAP_STEP_MS -> prev.startMs
            else -> cursor - GAP_STEP_MS
        }
    }
    return target.coerceIn(windowStart, windowEnd - 1)
}

/**
 * The TV Guide in the Stage design: the focused channel's preview and the focused programme
 * with its actions on top; one control line (Today · Now · Category · Order · Search · Auto-match EPG);
 * the ruler with the now-line; 8 slim rows of channel labels and programme cells.
 *
 * Each row's programmes are one focus target with a time cursor (◀ ▶ move it programme by programme,
 * ▲ ▼ step rows at the same time), so a week of guide stays one node per row. OK watches — the channel,
 * or a programme that has been on from the archive; holding OK or ☰ opens the programme menu.
 *
 * With [liveMode] this is Live TV's Guide view: the category is Live TV's own, the title says
 * Live TV, and List view goes back to the channel list.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun EpgScreen(
    modifier: Modifier = Modifier,
    onFullscreen: () -> Unit = {},
    onAddEpg: () -> Unit = {},
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
    /** Required: every live tune in the app goes through the one shared path in LiveViewModel, so a
     *  channel gets the same Prefer HLS handling, ExoPlayer→mpv ladder, per-channel engine pin and
     *  external-player routing however the user reached it. */
    onPlayChannel: (channel: ChannelEntity, channels: List<ChannelEntity>, key: LiveKey) -> Unit,
    /** "Watch from start" on a catch-up programme. Required for the same reason, and additionally so the
     *  archive is tracked as catch-up playback (which decides what engine toggle the player HUD offers). */
    onPlayCatchup: (channel: ChannelEntity, programme: EpgProgrammeEntity) -> Unit,
    /** False while the full-screen or mini player owns the video surface. */
    previewEnabled: Boolean = true,
    liveMode: Boolean = false,
    onListView: () -> Unit = {},
    /** How ▶ from the rail enters the guide: at the grid row focus was on (the rail's entry hook, as Home's). */
    onEntryHook: (((() -> Boolean)?) -> Unit)? = null,
    /** Opens the player for a film (the evening channels' rows, QA only): the player as Movies opens it. */
    onFullscreenMovie: () -> Unit = onFullscreen,
) {
    val vm: EpgViewModel = koinViewModel()
    // Live TV's view model: its preview player (no second decoder), its category list and playlist marks.
    val liveVm: LiveViewModel = koinViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    var liveNow by remember { mutableStateOf(System.currentTimeMillis()) }
    var guideTime by remember {
        mutableStateOf(GuideTimeState(liveNow, lastInteractionElapsed = android.os.SystemClock.elapsedRealtime()))
    }
    // Every key press stamps guideTime's idle clock. Composition reads only these two fields, derived, so a
    // press (or a held key's repeats) does not recompose the whole guide unless the cursor really moves.
    val guideCursor by remember { derivedStateOf { guideTime.cursor } }
    val guideFollowsNow by remember { derivedStateOf { guideTime.followsNow } }
    var guideOverlayOpen by remember { mutableStateOf(false) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    // Runs immediately on entry/resume, then while visible. Never advances a manual cursor on a key press.
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            var loadedSlot: Long? = null
            while (true) {
                liveNow = System.currentTimeMillis()
                val elapsed = android.os.SystemClock.elapsedRealtime()
                // Popups have their own key owner; don't infer inactivity while a guide menu is open.
                if (guideOverlayOpen) guideTime = guideTime.interacted(elapsed)
                val refreshed = guideTime.refreshed(liveNow, elapsed)
                guideTime = refreshed
                // Keep the query window fresh only in live mode; active historical browsing keeps its window.
                val slot = liveNow / GAP_STEP_MS
                if (refreshed.followsNow && loadedSlot != slot) {
                    vm.load()
                    loadedSlot = slot
                }
                delay(30_000L)
            }
        }
    }
    val query by vm.query.collectAsStateWithLifecycle()
    val matching by vm.matching.collectAsStateWithLifecycle()
    val review by vm.review.collectAsStateWithLifecycle()
    val matchSummary by vm.matchSummary.collectAsStateWithLifecycle()
    val sortGuide by vm.sortGuide.collectAsStateWithLifecycle()
    val categoryFilter by vm.categoryFilter.collectAsStateWithLifecycle()
    val guideWidthShares by vm.guideWidthShares.collectAsStateWithLifecycle()
    val catchupPlayer by vm.catchupPlayer.collectAsStateWithLifecycle()
    val recordingRows by vm.recordingRows.collectAsStateWithLifecycle()
    val reminderRows by vm.reminderRows.collectAsStateWithLifecycle()
    val leadMinutes by vm.reminderLeadMinutes.collectAsStateWithLifecycle()
    val railItems = liveVm.railItems.collectAsStateWithLifecycle().value.let { all -> remember(all) { all.filterNot { it.sealed } } }
    val liveSelected by liveVm.selectedKey.collectAsStateWithLifecycle()
    val playlistMarks by liveVm.playlistMarks.collectAsStateWithLifecycle()
    val livePreviewSetting by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
    val previewChannel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val previewArmed by liveVm.previewArmed.collectAsStateWithLifecycle()
    val guidePreview by vm.guidePreview.collectAsStateWithLifecycle()

    // Live TV's Guide view shows Live TV's own category; the TV Guide keeps its own choice, remembered
    // per profile. With "TV Guide follows Live TV" on, a fresh open starts on Live TV's remembered
    // category instead, set before the first load so the guide does not load every channel's programmes
    // first. A return (from the player, Settings, or a startup that already chose the category) keeps
    // the one it has, and Live TV moving its focus never changes it.
    val categoryKey: LiveKey? = if (liveMode) liveSelected.takeUnless { it == LiveKey.All } else categoryFilter
    val followsLive by liveVm.guideFollowsLive.collectAsStateWithLifecycle()
    LaunchedEffect(liveMode, liveSelected) { if (liveMode) vm.placeCategoryFilter(liveSelected) }
    // Kvällens kanal (QA only, C17 part 5): the evening channels as the last rows, under All channels
    // with no search. Read after the guide's own first load; a standard build has none of it.
    // Opening the player from an evening row marks the next return for that row (part 6).
    val evening = if (tv.own.owntv.BuildConfig.EVENING_CHANNELS) {
        rememberGuideEvening(liveVm, !state.loading) { vm.focusEveningOnReturn = true; onFullscreenMovie() }
    } else null
    val eveningRows = if (evening != null && query.isEmpty() && (categoryKey == null || categoryKey == LiveKey.All)) evening.channels else emptyList()
    // Read through State where focus code runs later (entry hooks, derived index), so it never sees an old count.
    val eveningCount = androidx.compose.runtime.rememberUpdatedState(eveningRows.size)
    // The evening rows' keys in their order: focus on an evening row follows its key, not its index.
    val eveningKeys = androidx.compose.runtime.rememberUpdatedState(remember(eveningRows) { eveningRows.map { it.key } })
    LaunchedEffect(Unit) {
        // The opening category: Live TV's when the Guide follows it, otherwise the Guide's own — restored
        // against the complete rail so a deleted folder falls back to All. Min TV's foreground clock loop
        // also loads; this load makes sure the first one already uses the placed category.
        if (!liveMode && !restoreFocus) {
            vm.placeOpeningCategory({ liveVm.guideOpeningKey() }, { liveVm.completeRail() })
            vm.load()
        }
    }

    // "OK previews first" on (the default): the preview stays on its channel while the guide is browsed;
    // OK on a row brings that row's channel into it at once, and OK again on the channel already there
    // watches it full screen. Off: OK watches straight away and the preview follows the highlight once
    // it settles.
    val previewOnOk by vm.guidePreviewOnOk.collectAsStateWithLifecycle()
    val paneChannel by liveVm.paneChannel.collectAsStateWithLifecycle()
    val effectivePreview = previewEnabled && livePreviewSetting && guidePreview
    val okPreviews: (ChannelEntity) -> Boolean = { ch ->
        okAction(previewOnOk, effectivePreview, paneChannel?.id?.takeIf { previewArmed }, ch.id) == OkAction.PREVIEW
    }
    // Switching the Guide's own preview off stops what is already playing, not only the next channel.
    LaunchedEffect(guidePreview) { if (!guidePreview && previewEnabled) liveVm.stopPreview() }
    LaunchedEffect(previewChannel?.id, effectivePreview, previewArmed) {
        if (!effectivePreview || !previewArmed) return@LaunchedEffect
        val ch = previewChannel ?: return@LaunchedEffect
        if (!previewOnOk) delay(700) // following the highlight: only once it settles
        liveVm.playPreview(ch)
    }

    val scope = tv.own.owntv.core.coroutines.rememberScreenScope("EpgScreen")
    val density = LocalDensity.current
    val rowListState = rememberLazyListState()

    // --- The time axis: one scroll position shared by the ruler, the now-line and every row. ----------
    val ppm = with(density) { GuideGridDefaults.PxPerMin.toPx() }
    var timelinePx by remember { mutableIntStateOf(0) }
    var scrollPx by remember { mutableIntStateOf(0) }
    val readScrollPx = remember { { scrollPx } }
    fun pxAt(t: Long): Float = (t - state.windowStart) / 60_000f * ppm
    fun maxScroll(): Int = (pxAt(state.windowEnd) - timelinePx).toInt().coerceAtLeast(0)
    fun timeAt(px: Float): Long = state.windowStart + (px / ppm * 60_000f).toLong()
    // A time is shown 3/8 of the way across, as the guide always had it: the programme on now keeps room
    // on both sides and its title is never cut.
    fun showTime(t: Long) {
        scrollPx = (pxAt(t) - timelinePx * 3f / 8f).toInt().coerceIn(0, maxScroll())
    }
    var previousWindowStart by remember { mutableStateOf<Long?>(null) }
    var previousTimelinePx by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.windowStart, timelinePx, state.channels.isNotEmpty(), guideFollowsNow) {
        if (timelinePx <= 0 || state.channels.isEmpty()) return@LaunchedEffect
        val oldStart = previousWindowStart
        val anchor = if (guideTime.followsNow || oldStart == null) guideTime.cursor
            else oldStart + ((scrollPx + previousTimelinePx * 3f / 8f) / ppm * 60_000f).toLong()
        showTime(anchor)
        previousWindowStart = state.windowStart
        previousTimelinePx = timelinePx
    }
    LaunchedEffect(guideCursor) {
        if (guideTime.followsNow && timelinePx > 0) showTime(guideTime.cursor)
    }

    // --- Rows, focus and the cursor ------------------------------------------------------------------
    val rowRequesters = remember { HashMap<Int, FocusRequester>() }
    fun rowFocus(i: Int): FocusRequester = rowRequesters.getOrPut(i) { FocusRequester() }
    var focusedRow by remember { mutableIntStateOf(0) }
    var focusedChannelId by remember { mutableStateOf<Long?>(null) }
    // The focused evening row's key (QA only); null on every ordinary row, so a standard build never sets it.
    var focusedEveningKey by remember { mutableStateOf<String?>(null) }
    // Entry hooks and popup-return callbacks must read the latest index, not capture an old value.
    val focusedIndex by remember {
        derivedStateOf { guideFocusIndex(state.channels, focusedChannelId, focusedRow, eveningKeys.value, focusedEveningKey) }
    }
    var gridHasFocus by remember { mutableStateOf(false) }
    val cursorTime = guideCursor
    // Row stage (false): ▲ ▼ move between channels, ◀ leaves for the menu. Cell stage (true): ◀ ▶ go
    // through the programmes. Without it, reaching the channel list meant ◀ past every programme.
    var inCellMode by remember { mutableStateOf(false) }
    BackHandler(enabled = inCellMode && gridHasFocus) { inCellMode = false }

    // ▲ ▼ by row number (playbook 2): scroll just enough, wait a frame, focus. A held key keeps counting
    // from the target, and the newest press cancels the step still in flight.
    var stepTarget by remember { mutableStateOf<Int?>(null) }
    var stepJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun stepTo(i: Int) {
        stepTarget = i
        stepJob?.cancel()
        stepJob = scope.launch {
            val info = rowListState.layoutInfo
            val row = info.visibleItemsInfo.firstOrNull { it.index == i }
            val step = ((info.visibleItemsInfo.firstOrNull()?.size ?: 0) + info.mainAxisItemSpacing).toFloat()
            val delta = when {
                row == null -> if (i > (info.visibleItemsInfo.lastOrNull()?.index ?: 0)) step else -step
                row.offset - step < info.viewportStartOffset -> row.offset - step - info.viewportStartOffset
                row.offset + row.size + step > info.viewportEndOffset -> row.offset + row.size + step - info.viewportEndOffset
                else -> 0f
            }
            if (delta != 0f) runCatching { rowListState.scrollBy(delta) }
            if (rowListState.layoutInfo.visibleItemsInfo.none { it.index == i }) runCatching { rowListState.scrollToItem(i) }
            withFrameNanos { }
            runCatching { rowFocus(i).requestFocus() }
            stepTarget = null
        }
    }
    // Back to the grid at the row focus was on (after a menu, the sheet, a jump).
    fun focusGrid(row: Int = focusedIndex) {
        val i = row.coerceIn(0, (state.channels.size + eveningCount.value - 1).coerceAtLeast(0))
        scope.launch {
            val visible = rowListState.layoutInfo.visibleItemsInfo.any { it.index == i }
            if (!visible) runCatching { rowListState.scrollToItem(i) }
            withFrameNanos { }
            if (!runCatching { rowFocus(i).requestFocus() }.getOrDefault(false)) {
                withFrameNanos { }
                runCatching { rowFocus(i).requestFocus() }
            }
        }
    }
    // The cursor stays in view: scroll only when it reaches an edge, by one slot of room.
    LaunchedEffect(cursorTime, timelinePx) {
        if (!gridHasFocus || timelinePx <= 0 || cursorTime <= 0L) return@LaunchedEffect
        val x = pxAt(cursorTime)
        val margin = GuideGridDefaults.SlotMin * ppm
        when {
            x < scrollPx + margin -> scrollPx = (x - margin).toInt().coerceIn(0, maxScroll())
            x > scrollPx + timelinePx - margin -> scrollPx = (x - timelinePx + margin).toInt().coerceIn(0, maxScroll())
        }
    }

    // Back from the player: the row of the channel that was playing, zapped-to included, once the reload has
    // the grid on screen. That channel was chosen, so its preview starts without another OK. Any other return
    // (a menu, Settings) goes back to the channel last tuned here and leaves the preview as it was.
    // The playing channel's category is opened once; if the channel is still not listed, the old target is used.
    var categoryOpenedFor by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(restoreFocus, state.loading, state.channels, evening?.loaded) {
        // B36: railKeyOf only waits on an in-memory StateFlow (with a timeout) and cannot throw.
        if (!restoreFocus || state.loading) return@LaunchedEffect
        // Nothing to focus in an empty grid: drop the mark rather than carry it into the next mount,
        // where it would open a category for a channel this screen never showed.
        if (state.channels.isEmpty()) {
            vm.focusPlayingOnLoad = false
            return@LaunchedEffect
        }
        // Kvällens kanal (QA only, part 6): back from a film started on an evening row, that row (by its
        // key) and the cell on now. Waits for the evening rows' read; without the row, the usual target.
        if (evening != null && vm.focusPlayingOnLoad && vm.focusEveningOnReturn) {
            if (!evening.loaded) return@LaunchedEffect // runs again when the evening rows are read
            val key = tv.own.owntv.features.eveningchannel.EveningPlayback.lastPlayedKey.value
            val eveningIdx = guideEveningRowIndex(state.channels.size, eveningKeys.value, key)
            vm.focusEveningOnReturn = false
            if (eveningIdx != null) {
                vm.focusPlayingOnLoad = false
                categoryOpenedFor = null
                focusedRow = eveningIdx
                focusedChannelId = null
                focusedEveningKey = key
                guideTime = guideTime.now(System.currentTimeMillis(), android.os.SystemClock.elapsedRealtime())
                delay(80)
                focusGrid(eveningIdx)
                onRestored()
                return@LaunchedEffect
            }
        }
        val playing = previewChannel.takeIf { vm.focusPlayingOnLoad && previewEnabled }
        val playingIdx = playing?.let { ch -> state.channels.indexOfFirst { it.id == ch.id } } ?: -1
        if (playing != null && playingIdx < 0 && categoryOpenedFor != playing.id) {
            categoryOpenedFor = playing.id
            val key = liveVm.railKeyOf(playing)
            if (key != (categoryKey ?: LiveKey.All)) {
                if (liveMode) liveVm.show(key) else vm.placeCategoryFilter(key) // the playing channel's, not a pick
                return@LaunchedEffect // runs again when that category has loaded
            }
        }
        vm.focusPlayingOnLoad = false
        categoryOpenedFor = null
        val idx = if (playing != null && playingIdx >= 0) {
            vm.noteChannelTuned(playing)
            liveVm.onChannelFocused(playing)
            playingIdx
        } else {
            vm.lastTunedChannelId?.let { id -> state.channels.indexOfFirst { it.id == id } }?.takeIf { it >= 0 } ?: 0
        }
        focusedRow = idx
        focusedChannelId = state.channels[idx].id
        focusedEveningKey = null
        delay(80)
        focusGrid(idx)
        onRestored()
    }

    // --- Overlays --------------------------------------------------------------------------------------
    var menuFor by remember { mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity>?>(null) }
    var detailsFor by remember { mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity>?>(null) }
    var channelMenuFor by remember { mutableStateOf<ChannelEntity?>(null) }
    var recordMenuFor by remember { mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity>?>(null) }
    var askPlayerFor by remember { mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity>?>(null) }
    var matchingChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    var offsetChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    var orderOpen by remember { mutableStateOf(false) }
    var dayOpen by remember { mutableStateOf(false) }
    var sheetOpen by remember { mutableStateOf(false) }
    var sheetHadFocus by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    // The field reports "not focused" when it first attaches; it only closes after it has had focus (playbook 10).
    var searchHadFocus by remember { mutableStateOf(false) }
    // Where focus goes back to when an overlay closes: the control or button that opened it.
    var returnTo by remember { mutableStateOf<(() -> Unit)?>(null) }
    val anyOverlay = menuFor != null || detailsFor != null || channelMenuFor != null || recordMenuFor != null || askPlayerFor != null || matchingChannel != null ||
        offsetChannel != null || orderOpen || dayOpen || review.isNotEmpty()
    LaunchedEffect(anyOverlay, sheetOpen, searchOpen) {
        guideOverlayOpen = anyOverlay || sheetOpen || searchOpen
        guideTime = guideTime.interacted(android.os.SystemClock.elapsedRealtime())
    }
    var hadOverlay by remember { mutableStateOf(false) }
    LaunchedEffect(anyOverlay) {
        if (anyOverlay) { hadOverlay = true; return@LaunchedEffect }
        if (!hadOverlay) return@LaunchedEffect
        hadOverlay = false
        delay(60)
        (returnTo ?: { focusGrid() }).invoke()
    }
    // Leaving the grid (not for one of its own menus) goes back to the row stage.
    LaunchedEffect(gridHasFocus, anyOverlay) { if (!gridHasFocus && !anyOverlay) inCellMode = false }
    // The one-line outcome beside Auto-match EPG goes after a while (the review, when there is one, says it instead).
    LaunchedEffect(matchSummary, review.isEmpty()) {
        if (matchSummary != null && review.isEmpty()) { delay(8_000); vm.clearSummary() }
    }

    val channelsNow = state.channels
    val watch: (ChannelEntity) -> Unit = { ch ->
        vm.noteChannelTuned(ch)
        // The Guide's visible list travels with the channel: it is the zap context, as it is for a row
        // in Live TV (see LiveViewModel.watchFromGuide).
        onPlayChannel(ch, channelsNow, categoryKey ?: LiveKey.All)
    }
    val playFromStart: (ChannelEntity, EpgProgrammeEntity) -> Unit = { ch, p ->
        when (catchupPlayer) {
            SettingsRepository.CatchupPlayer.ASK -> askPlayerFor = ch to p
            SettingsRepository.CatchupPlayer.INTERNAL -> { vm.noteChannelTuned(ch); onPlayCatchup(ch, p) }
            SettingsRepository.CatchupPlayer.EXTERNAL -> { vm.noteChannelTuned(ch); vm.playCatchupExternal(ch, p) }
        }
    }
    // OK on a programme: watch — the archive for one that has been on and can be replayed, else the channel.
    val onOk: (ChannelEntity, EpgProgrammeEntity?) -> Unit = { ch, p ->
        val now = System.currentTimeMillis()
        if (p != null && p.stopMs <= now && vm.canCatchup(ch, p, now)) playFromStart(ch, p) else watch(ch)
    }

    /** What [p] on [ch] can do right now — the programme menu, Record ▾ and the buttons on top share it. */
    @Composable
    fun actionsFor(ch: ChannelEntity, p: EpgProgrammeEntity): GuideProgrammeActions = guideProgrammeActions(
        vm, ch, p, liveNow,
        onWatch = { watch(ch) },
        onPlayFromStart = { playFromStart(ch, p) },
        onPickEpg = { matchingChannel = ch },
        onEpgOffset = { offsetChannel = ch },
    )

    // Channel names as the rows show them: provider tags parsed off, and the category's own name left out
    // when every channel in it starts with it ("Sky Cinema Highlights" under Sky Cinema → "Highlights").
    val (entries, groupsHeading) = liveCategoryEntries(railItems, emptyMap())
    val categoryEntry = entries.firstOrNull { it.item.key == (categoryKey ?: LiveKey.All) }
    val categoryLabel = categoryEntry?.label ?: stringResource(R.string.content_category_all_channels)
    val prefix = categoryLabel.takeIf { categoryKey is LiveKey.Folder || categoryKey is LiveKey.Custom }
    fun rowName(ch: ChannelEntity): String {
        val name = ProviderTags.parse(ch.name).name
        val rest = prefix?.let { p -> name.takeIf { it.startsWith("$p ", ignoreCase = true) }?.substring(p.length)?.trim() }
        return rest?.takeIf { it.isNotEmpty() } ?: name
    }
    val remindersByChannel = remember(reminderRows) { reminderRows.groupBy({ it.channelId }, { it.startMs }).mapValues { it.value.toSet() } }
    val recordingsByChannel = remember(recordingRows) {
        recordingRows.filter { it.status != RecordingStatus.CANCELLED }
            .groupBy({ it.channelId }, { it.programmeStartMs }).mapValues { it.value.toSet() }
    }

    val dayTool = remember { FocusRequester() }
    val categoryTool = remember { FocusRequester() }
    val orderTool = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val sheetFocus = remember { FocusRequester() }
    val catListState = rememberLazyListState()

    DisposableEffect(onEntryHook) {
        onEntryHook?.invoke {
            state.channels.isNotEmpty() &&
                runCatching { rowFocus(focusedIndex.coerceIn(0, state.channels.size + eveningCount.value - 1)).requestFocus() }.getOrDefault(false)
        }
        onDispose { onEntryHook?.invoke(null) }
    }

    BackHandler(enabled = sheetOpen) { sheetOpen = false; runCatching { categoryTool.requestFocus() } }
    LaunchedEffect(sheetOpen) {
        if (sheetOpen) { withFrameNanos { }; runCatching { sheetFocus.requestFocus() } } else sheetHadFocus = false
    }
    LaunchedEffect(searchOpen) { if (searchOpen) { withFrameNanos { }; runCatching { searchFocus.requestFocus() } } }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    guideTime = guideTime.interacted(android.os.SystemClock.elapsedRealtime())
                }
                false
            }
            // Entering from the rail lands in the grid, on the row focus was on. Not while the search field
            // is opening: the Search button it replaces held focus, so the field's own request enters from
            // outside too, and redirecting it would send focus to the grid instead.
            .focusProperties {
                onEnter = {
                    if (state.channels.isNotEmpty() && !(searchOpen && !searchHadFocus)) {
                        runCatching { rowFocus(focusedIndex.coerceIn(0, state.channels.size + eveningCount.value - 1)).requestFocus() }
                    }
                }
            }
            .focusGroup(),
    ) {
        val screenW = maxWidth
        fun fx(px: Int) = screenW * (px / 1920f)
        val labelW = guideWidthShares?.let { (screenW - fx(112)) * (it.channels / 100f) } ?: (screenW * GuideGridDefaults.ChannelColShare)
        val timelineW = screenW - fx(48) - labelW - fx(64)
        LaunchedEffect(timelineW) { timelinePx = with(density) { timelineW.roundToPx() } }

        val topChannel = state.channels.getOrNull(focusedIndex)
        val cacheRevision by vm.cacheRevision.collectAsStateWithLifecycle()
        // The selected row remains authoritative even when the Now/day tools own focus.
        val shown = rememberGuideSelection(
            channel = topChannel, cursorTime = cursorTime,
            windowStart = state.windowStart, windowEnd = state.windowEnd, revision = cacheRevision,
            loadRows = { ch -> vm.cachedProgrammes(ch) ?: vm.programmesFor(ch) },
            loadFull = vm::programmeFull,
        )

        Column(Modifier.fillMaxSize()) {
        // Top (44 → 404): the video, and beside it the programme under the cursor.
        Row(Modifier.padding(start = fx(64), end = fx(64), top = 44.mpx).fillMaxWidth().height(360.mpx)) {
        val videoChannel = if (effectivePreview) previewChannel ?: topChannel else topChannel
        GuideVideo(
            channel = videoChannel,
            channelLine = videoChannel?.let { listOfNotNull(it.number?.toString(), ProviderTags.parse(it.name).name).joinToString(" · ") },
            nowTitle = videoChannel?.let { ch -> programmeAt(vm.cachedProgrammes(ch), liveNow)?.takeIf { liveNow < it.stopMs }?.title },
            previewEngine = liveVm.previewEngine,
            showVideo = effectivePreview && previewArmed,
            modifier = Modifier.width(640.mpx),
        )
        // … and the programme under the cursor, with what it can do.
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (topChannel != null) {
                val chName = ProviderTags.parse(topChannel.name).name
                GuideProgrammeBlock(
                    eyebrow = shown?.let { programmeEyebrow(it, chName, liveNow) },
                    title = shown?.title ?: chName,
                    details = if (shown == null) stringResource(R.string.content_epg_no_programme) else programmeDetailsLine(shown),
                    synopsis = shown?.description,
                    modifier = Modifier.testTag("guide-programme").padding(start = 46.mpx, top = 76.mpx).widthIn(max = 1080.mpx),
                )
            } else {
                // An evening channel's row: the film under the cursor, from the same tablå as its cells.
                eveningRows.getOrNull(focusedIndex - state.channels.size)?.let { ch ->
                    val chName = tv.own.owntv.features.eveningchannel.eveningChannelName(ch.kind, ch.decade)
                    val progs = remember(ch, state.windowStart, state.windowEnd) { eveningGuideProgrammes(ch, state.windowStart, state.windowEnd) }
                    val p = programmeAt(progs, cursorTime)
                    GuideProgrammeBlock(
                        eyebrow = p?.let { programmeEyebrow(it, chName, liveNow) },
                        title = p?.title ?: chName,
                        details = if (p == null) stringResource(R.string.content_epg_no_programme) else programmeDetailsLine(p),
                        synopsis = null,
                        modifier = Modifier.padding(start = 46.mpx, top = 76.mpx).widthIn(max = 1080.mpx),
                    )
                }
            }
            // The key hints at the bottom right of the top area, level with the video's bottom edge.
            Box(Modifier.align(Alignment.BottomEnd)) { GuideKeyHints(cellMode = inCellMode && gridHasFocus) }
        }

        }

        // The control line (452): one row with every guide header button.
        val viewDay by remember { derivedStateOf { localMidnight(timeAt(scrollPx + timelinePx * 3f / 8f)) } }
        Row(
            Modifier.padding(start = fx(68), end = fx(64), top = 48.mpx).fillMaxWidth().height(48.mpx),
            horizontalArrangement = Arrangement.spacedBy(8.mpx),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(if (liveMode) R.string.common_nav_live_tv else R.string.content_epg_title),
                style = stageText(30, 800), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 16.mpx, end = 14.mpx),
            )
            StageTool(
                text = null, icon = OwnTVIcon.CALENDAR, value = guideDayLabel(viewDay), trailingIcon = OwnTVIcon.CHEVRON_DOWN,
                onClick = { returnTo = { runCatching { dayTool.requestFocus() } }; dayOpen = true },
                modifier = Modifier.focusRequester(dayTool),
            )
            // Boxed (the tool's filled style) only while the guide is parked away from now; always focusable.
            StageTool(text = stringResource(R.string.content_epg_now_short), icon = OwnTVIcon.NOW, boxed = !guideTime.followsNow, onClick = {
                val now = System.currentTimeMillis()
                guideTime = guideTime.now(now, android.os.SystemClock.elapsedRealtime())
                showTime(now)
                vm.load()
            })
            StageTool(text = stringResource(R.string.mintv_epg_evening_short), icon = OwnTVIcon.BEDTIME, onClick = {
                val target = guideEveningTarget(System.currentTimeMillis())
                guideTime = guideTime.browse(target, android.os.SystemClock.elapsedRealtime())
                showTime(target)
            })
            StageTool(
                text = null, icon = OwnTVIcon.LIST, value = categoryLabel, valueAccent = true, trailingIcon = OwnTVIcon.CHEVRON_DOWN,
                onClick = { sheetOpen = true },
                modifier = Modifier.focusRequester(categoryTool).widthIn(max = 380.mpx),
            )
            StageTool(
                text = null, icon = OwnTVIcon.SORT, value = guideSortLabel(sortGuide), trailingIcon = OwnTVIcon.CHEVRON_DOWN,
                onClick = { returnTo = { runCatching { orderTool.requestFocus() } }; orderOpen = true },
                modifier = Modifier.focusRequester(orderTool),
            )
            if (searchOpen || query.isNotEmpty()) {
                StageSearchField(
                    query = query, onQueryChange = vm::setQuery,
                    placeholder = stringResource(R.string.content_epg_search_hint).trimEnd('…'),
                    modifier = Modifier.width(360.mpx).focusRequester(searchFocus)
                        .onFocusChanged {
                            if (it.hasFocus) searchHadFocus = true
                            else if (searchHadFocus && query.isEmpty()) { searchHadFocus = false; searchOpen = false }
                        },
                )
            } else {
                StageTool(text = null, icon = OwnTVIcon.SEARCH, onClick = { searchOpen = true })
            }
            if (liveMode) StageTool(text = stringResource(R.string.content_live_list_view), icon = OwnTVIcon.LIST, onClick = onListView)
            Spacer(Modifier.weight(1f))
            matchSummary?.takeIf { review.isEmpty() }?.let {
                Text(
                    epgMatchSummaryText(it), style = stageText(20, 600), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    // A capped width, not a weight: a second weight split the line and moved Auto-match off the edge.
                    modifier = Modifier.widthIn(max = 620.mpx), textAlign = TextAlign.End,
                )
            }
            if (matching) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.mpx), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.mpx)) {
                    OwnTVSpinner(sizeDp = 18)
                    Text(stringResource(R.string.content_epg_matching), style = stageText(18, 700), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                StageTool(text = stringResource(R.string.content_epg_match_button), icon = OwnTVIcon.SPARKLE, onClick = vm::autoMatchEpg)
            }
        }

        // The grid: ruler at 518, rows from 566.
        Box(Modifier.fillMaxWidth().weight(1f).padding(top = 18.mpx)) {
            when {
                state.loading -> tv.own.owntv.ui.components.OwnTVPlaceholderRows(8, GuideGridDefaults.RowHeight, GuideGridDefaults.RowGap, Modifier.fillMaxWidth())
                // No EPG feed added yet → a guide it can't fill. Point the user to EPG Sources.
                !state.hasEpgSources && state.channels.isEmpty() -> GuideEmpty(
                    title = stringResource(R.string.content_epg_empty),
                    body = stringResource(R.string.content_epg_add_description),
                    action = stringResource(R.string.content_epg_add), onAction = onAddEpg,
                )
                // The guide's channel ids aren't the playlist's: Auto-match pairs them by name, so offer it
                // right here rather than leave the button in the toolbar for someone to find.
                state.channels.isEmpty() && state.message == EpgMessage.MismatchedIds -> GuideEmpty(
                    title = stringResource(R.string.content_epg_no_guide),
                    body = epgMessageText(EpgMessage.MismatchedIds),
                    action = stringResource(R.string.content_epg_match_button), actionIcon = OwnTVIcon.SPARKLE, onAction = vm::autoMatchEpg,
                )
                state.channels.isEmpty() -> GuideEmpty(title = state.message?.let { epgMessageText(it) } ?: stringResource(R.string.content_epg_no_guide))
                else -> {
                    val rowActions = androidx.compose.runtime.rememberUpdatedState(
                        GuideRowActions(
                            onEnterCell = { channel ->
                                inCellMode = true
                                if (okPreviews(channel)) liveVm.onChannelFocused(channel)
                            },
                            onFocused = { index, channel ->
                                focusedRow = index
                                focusedChannelId = channel.id
                                focusedEveningKey = null
                                if (cursorTime !in state.windowStart until state.windowEnd) {
                                    guideTime = guideTime.now(System.currentTimeMillis(), android.os.SystemClock.elapsedRealtime())
                                }
                                if (!effectivePreview || !previewOnOk) liveVm.onChannelFocused(channel)
                            },
                            onCursor = { guideTime = guideTime.browse(it, android.os.SystemClock.elapsedRealtime()) },
                            onStep = { index, delta ->
                                val from = stepTarget ?: index
                                val to = from + delta
                                when {
                                    to < 0 -> false // ▲ from the first row: up to the control line
                                    to >= state.channels.size + eveningRows.size -> true
                                    else -> { stepTo(to); true }
                                }
                            },
                            onOk = { channel, p -> if (okPreviews(channel)) liveVm.onChannelFocused(channel) else onOk(channel, p) },
                            onMenu = { channel, p -> returnTo = null; if (p != null) menuFor = channel to p else channelMenuFor = channel },
                            onDetails = { channel, p -> if (p != null) { returnTo = null; detailsFor = channel to p } },
                        ),
                    )
                    val gx = fx(48) + labelW
                    // The number column fits the longest channel number (38 = three digits).
                    val numberWidth = maxOf(38f, (state.channels.maxOfOrNull { it.number?.toString()?.length ?: 0 } ?: 0) * 11f).mpx
                    GuideRuler(
                        windowStart = state.windowStart, windowEnd = state.windowEnd, now = liveNow, scrollPx = readScrollPx,
                        modifier = Modifier.padding(start = gx).width(timelineW).height(40.mpx),
                    )
                    // Channel logos six rows ahead: same size, Fit and software bitmap as the label's
                    // LivePlate (58×40), so a row stepped into draws its logo from the memory cache.
                    val guideChannels = state.channels
                    tv.own.owntv.ui.components.PrefetchListImages(
                        rowListState, 58.mpx, 40.mpx, { guideChannels.size }, { i -> guideChannels.getOrNull(i)?.displayLogoUrl },
                        rowsAhead = 6, scale = coil3.size.Scale.FIT, allowHardware = false,
                    )
                    // The now-line, drawn under the rows: the programme tiles cover it, so it never runs through a
                    // title (beta photos), and it shows in the gaps and the ruler.
                    if (liveNow in state.windowStart..state.windowEnd) {
                        val timelinePxWidth = with(density) { timelineW.toPx() }
                        Box(
                            Modifier
                                .padding(start = gx - 1.5.mpx, top = 38.mpx)
                                .offset { IntOffset((pxAt(liveNow) - scrollPx).roundToInt(), 0) }
                                .graphicsLayer {
                                    val x = pxAt(liveNow) - scrollPx
                                    alpha = if (x >= 0f && x <= timelinePxWidth) 1f else 0f
                                }
                                .width(3.mpx)
                                .fillMaxHeight()
                                .guideNowLine(stageAccent.accent),
                        )
                    }
                    CompositionLocalProvider(androidx.compose.foundation.gestures.LocalBringIntoViewSpec provides edgeScrollSpec) {
                        LazyColumn(
                            state = rowListState,
                            modifier = Modifier
                                .padding(start = fx(48), end = fx(64), top = 48.mpx)
                                .fillMaxSize()
                                .onFocusChanged { gridHasFocus = it.hasFocus }
                                .focusProperties { onEnter = { runCatching { rowFocus(focusedIndex.coerceIn(0, state.channels.size + eveningCount.value - 1)).requestFocus() } } }
                                .focusGroup(),
                            verticalArrangement = Arrangement.spacedBy(GuideGridDefaults.RowGap),
                            contentPadding = PaddingValues(bottom = 24.mpx),
                        ) {
                            itemsIndexed(state.channels, key = { _, ch -> ch.id }) { index, channel ->
                                val focus = guideRowFocusArgs(index, focusedIndex, cursorTime, inCellMode, gridHasFocus) // Min TV: focus follows the channel id
                                // A catch-up row that stays on screen asks for its past days; a row
                                // flung past does not.
                                if (channel.catchup) LaunchedEffect(channel.id) {
                                    delay(ARCHIVE_ROW_VISIBLE_MS)
                                    vm.requestArchiveGuide(channel)
                                }
                                // Every callback goes through [rowActions] (one State object, updated on each
                                // recomposition), so the row's lambdas below stay the same instances from one
                                // D-pad press to the next. They used to capture the cursor time, okPreviews and
                                // stepTo directly, all of which change on every press, so every visible row
                                // recomposed (and re-bound its key and focus modifiers) for each step.
                                val actions = rowActions
                                GuideRow(
                                    vm = vm,
                                    channel = channel,
                                    name = rowName(channel),
                                    dot = playlistMarks.takeIf { it.size > 1 }?.get(channel.sourceId)?.shownColor, // one playlist: no dot to tell apart
                                    labelWidth = labelW,
                                    numberWidth = numberWidth,
                                    windowStart = state.windowStart,
                                    windowEnd = state.windowEnd,
                                    now = liveNow,
                                    scrollPx = readScrollPx,
                                    focusRequester = rowFocus(index),
                                    selectedRow = focus.selectedRow,
                                    cursorTime = focus.cursorTime,
                                    cellMode = focus.cellMode,
                                    onEnterCell = remember(index, channel) { { actions.value.onEnterCell(channel) } },
                                    recordingStarts = recordingsByChannel[channel.id].orEmpty(),
                                    reminderStarts = remindersByChannel[channel.id].orEmpty(),
                                    onFocused = remember(index, channel) { { actions.value.onFocused(index, channel) } },
                                    onCursor = remember { { t: Long -> actions.value.onCursor(t) } },
                                    onStep = remember(index) { { delta: Int -> actions.value.onStep(index, delta) } },
                                    onOk = remember(channel) { { p: EpgProgrammeEntity? -> actions.value.onOk(channel, p) } },
                                    onMenu = remember(channel) { { p: EpgProgrammeEntity? -> actions.value.onMenu(channel, p) } },
                                    onDetails = remember(channel) { { p: EpgProgrammeEntity? -> actions.value.onDetails(channel, p) } },
                                )
                            }
                            // Kvällens kanal (QA only): after every channel, the same rows, cursor and keys.
                            if (evening != null && eveningRows.isNotEmpty()) {
                                val base = state.channels.size
                                itemsIndexed(eveningRows, key = { _, ch -> "evening:${ch.key}" }) { i, ch ->
                                    val index = base + i
                                    val focus = guideRowFocusArgs(index, focusedIndex, cursorTime, inCellMode, gridHasFocus)
                                    val actions = rowActions
                                    EveningGuideRow(
                                        channel = ch,
                                        labelWidth = labelW,
                                        numberWidth = numberWidth,
                                        windowStart = state.windowStart,
                                        windowEnd = state.windowEnd,
                                        now = liveNow,
                                        scrollPx = readScrollPx,
                                        focusRequester = rowFocus(index),
                                        selectedRow = focus.selectedRow,
                                        cursorTime = focus.cursorTime,
                                        cellMode = focus.cellMode,
                                        onEnterCell = remember { { inCellMode = true } },
                                        onFocused = remember(index, ch.key) {
                                            {
                                                focusedRow = index
                                                focusedChannelId = null
                                                focusedEveningKey = ch.key
                                                if (guideTime.cursor !in state.windowStart until state.windowEnd) {
                                                    guideTime = guideTime.now(System.currentTimeMillis(), android.os.SystemClock.elapsedRealtime())
                                                }
                                            }
                                        },
                                        onCursor = remember { { t: Long -> actions.value.onCursor(t) } },
                                        onStep = remember(index) { { delta: Int -> actions.value.onStep(index, delta) } },
                                        onOk = remember(ch, evening) { { p: EpgProgrammeEntity? -> if (eveningGuideTunes(p, System.currentTimeMillis())) evening.play(ch) } },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        }

        // ◀ … Category ▾: Live TV's own list as the sheet, titled for the guide.
        if (sheetOpen) {
            val railCounts by liveVm.railCounts.collectAsStateWithLifecycle()
            val (sheetEntries, _) = liveCategoryEntries(railItems, railCounts)
            LiveCategories(
                searchQuery = vm.categoryQuery.collectAsStateWithLifecycle().value,
                onSearchQueryChange = vm::setCategoryQuery,
                entries = sheetEntries,
                selectedIndex = railItems.indexOfFirst { it.key == (categoryKey ?: LiveKey.All) }.coerceAtLeast(0),
                groupsHeading = groupsHeading,
                sheet = true,
                listState = catListState,
                onSelect = { idx ->
                    railItems.getOrNull(idx)?.key?.let { key ->
                        if (liveMode) {
                            liveVm.select(key)
                        } else {
                            vm.selectCategoryFilter(key)
                            if (followsLive) liveVm.select(key) // one remembered category for both
                        }
                    }
                    sheetOpen = false
                    focusedRow = 0
                    focusedChannelId = null
                    focusedEveningKey = null
                    scope.launch { runCatching { rowListState.scrollToItem(0) } }
                    focusGrid(0)
                },
                onLongSelect = {},
                onNavigateRight = { sheetOpen = false; focusGrid() },
                focusRequester = sheetFocus,
                sheetTitle = stringResource(R.string.content_epg_guide_category),
                sheetHint = stringResource(R.string.content_epg_category_hint),
                modifier = Modifier
                    .padding(start = fx(24), top = 24.mpx, bottom = 24.mpx)
                    .width(fx(450))
                    .fillMaxHeight()
                    .onFocusChanged {
                        // Closes when focus leaves it — not on the "unfocused" report every node gets when it attaches.
                        if (it.hasFocus) sheetHadFocus = true else if (sheetHadFocus && sheetOpen) sheetOpen = false
                    },
            )
        }
    }

    menuFor?.let { (ch, p) ->
        val formatTime = tv.own.owntv.ui.format.rememberSystemTimeFormatter()
        GuideProgrammeMenu(
            title = p.title,
            subtitle = listOf(
                stringResource(R.string.content_live_time_range_plain, formatTime(p.startMs), formatTime(p.stopMs)),
                listOfNotNull(ch.number?.toString(), ProviderTags.parse(ch.name).name).joinToString(" "),
            ).joinToString(" · "),
            actions = actionsFor(ch, p),
            leadMinutes = leadMinutes,
            onDetails = { detailsFor = ch to p },
            onDismiss = { menuFor = null },
        )
    }
    detailsFor?.let { (ch, p) ->
        ProgrammeDayPage(
            vm = vm,
            channel = ch,
            focusStartMs = p.startMs,
            onWatch = { watch(ch) },
            onPlayFromStart = { prog -> playFromStart(ch, prog) },
            onDismiss = { detailsFor = null },
        )
    }
    recordMenuFor?.let { (ch, p) -> GuideRecordMenu(title = p.title, actions = actionsFor(ch, p), onDismiss = { recordMenuFor = null }) }
    askPlayerFor?.let { (ch, p) ->
        GuideCatchupChooser(
            onInternal = { vm.noteChannelTuned(ch); onPlayCatchup(ch, p) },
            onExternal = { vm.noteChannelTuned(ch); vm.playCatchupExternal(ch, p) },
            onDismiss = { askPlayerFor = null },
        )
    }
    if (orderOpen) {
        val showEmpty by vm.showEmpty.collectAsStateWithLifecycle()
        GuideOrderMenu(
            current = sortGuide, onPick = vm::setGuideSort,
            showEmpty = showEmpty, onShowEmpty = vm::setShowEmpty,
            showPreview = guidePreview, onShowPreview = vm::setGuidePreview,
            onDismiss = { orderOpen = false },
        )
    }
    channelMenuFor?.let { ch ->
        GuideChannelMenu(
            channel = ch,
            isFavorite = ch.id in vm.favoriteChannelIds.collectAsStateWithLifecycle().value,
            epgOffsetValue = vm.currentEpgShift(ch)?.let { liveEpgShiftLabel(it) } ?: stringResource(R.string.content_epg_offset_global_short),
            onWatch = { watch(ch) },
            onFavorite = { vm.toggleFavoriteChannel(ch) },
            onAutoMatch = { vm.autoMatchOne(ch) },
            onPickEpg = { matchingChannel = ch },
            onEpgOffset = { offsetChannel = ch },
            onDismiss = { channelMenuFor = null },
        )
    }
    if (dayOpen) {
        val days = remember(state.windowStart, state.windowEnd) {
            generateSequence(localMidnight(state.windowStart)) { localMidnight(it + 36L * 60 * 60 * 1000) }.takeWhile { it < state.windowEnd }.toList()
        }
        val currentDay by remember { derivedStateOf { localMidnight(timeAt(scrollPx + timelinePx * 3f / 8f)) } }
        GuideDayMenu(
            days = days,
            currentDay = currentDay,
            onPick = { day ->
                val now = System.currentTimeMillis()
                val target = day + (now - localMidnight(now))
                guideTime = guideTime.browse(target, android.os.SystemClock.elapsedRealtime())
                showTime(target)
            },
            onDismiss = { dayOpen = false },
        )
    }
    offsetChannel?.let { channel ->
        tv.own.owntv.features.live.EpgOffsetDialog(
            channelName = channel.name,
            currentMinutes = vm.currentEpgShift(channel),
            globalMinutes = vm.globalEpgShift(),
            onSet = { vm.setEpgShift(channel, it) },
            onDismiss = { offsetChannel = null },
            suggest = if (tv.own.owntv.features.live.GUIDE_CLOCK_ENABLED) { { vm.guideClockSuggestion(channel) } } else null,
        )
    }
    matchingChannel?.let { channel ->
        tv.own.owntv.features.live.EpgMatchDialog(
            channelName = channel.name,
            currentMatch = vm.currentEpgMatch(channel),
            loadChannels = { vm.availableEpgChannels(channel.name, it) },
            onPick = { vm.setEpgMatch(channel, it); matchingChannel = null },
            onClear = { vm.setEpgMatch(channel, null); matchingChannel = null },
            onDismiss = { matchingChannel = null },
        )
    }
    if (review.isNotEmpty()) {
        val includeLogos by vm.includeGuideLogos.collectAsStateWithLifecycle()
        val settingsVm: tv.own.owntv.features.settings.SettingsViewModel = koinViewModel()
        val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
        val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
        val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
        GuideReviewPopup(
            suggestions = review,
            matchedCount = (matchSummary as? EpgMatchSummary.AutoMatched)?.applied,
            includeLogos = includeLogos,
            onIncludeLogos = vm::setIncludeGuideLogos,
            onAccept = vm::acceptSuggestion,
            onSkip = vm::dismissSuggestion,
            onAcceptAll = vm::acceptAllSuggestions,
            onSkipAll = vm::clearReview,
            onDone = vm::clearReview,
            chNavEnabled = chNavEnabled,
            chNavUpSkip = chNavUpSkip,
            chNavDownSkip = chNavDownSkip,
        )
    }
}

/**
 * One guide row: the channel label, then the programmes as one focus target with a cursor. ◀ ▶ move the
 * cursor programme by programme (◀ from the first leaves to the rail), ▲ ▼ step rows ([onStep]), OK
 * watches, holding OK or ☰ opens the programme menu. Programmes are read when the row comes into view.
 */
@Composable
private fun GuideRow(
    vm: EpgViewModel,
    channel: ChannelEntity,
    name: String,
    dot: Color?,
    labelWidth: androidx.compose.ui.unit.Dp,
    numberWidth: androidx.compose.ui.unit.Dp,
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    scrollPx: () -> Int,
    focusRequester: FocusRequester,
    selectedRow: Boolean,
    cursorTime: Long,
    cellMode: Boolean,
    onEnterCell: () -> Unit,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    onFocused: () -> Unit,
    onCursor: (Long) -> Unit,
    onStep: (Int) -> Boolean,
    onOk: (EpgProgrammeEntity?) -> Unit,
    onMenu: (EpgProgrammeEntity?) -> Unit,
    onDetails: (EpgProgrammeEntity?) -> Unit,
) {
    // Cache peek first, so a row scrolled back into view draws at once; a miss reads this one channel.
    val cacheRevision by vm.cacheRevision.collectAsStateWithLifecycle()
    val programmes by produceState(initialValue = vm.cachedProgrammes(channel), channel.id, windowStart, cacheRevision) {
        value = vm.cachedProgrammes(channel) ?: tv.own.owntv.core.coroutines.readOrNull { vm.programmesFor(channel) }
        // Still empty: ask again a little later, twice, before the row settles on "No program".
        repeat(2) {
            if (value?.isNotEmpty() == true) return@produceState
            delay(3_000)
            value = vm.programmesFor(channel)
        }
    }
    val catchupIds = remember(programmes, channel, now) {
        programmes?.filter { vm.canCatchup(channel, it, now) }?.mapTo(HashSet()) { it.id } ?: emptySet()
    }
    GuideRowStrip(
        channel = channel, name = name, dot = dot, labelWidth = labelWidth, numberWidth = numberWidth,
        programmes = programmes, catchupIds = catchupIds,
        windowStart = windowStart, windowEnd = windowEnd, now = now, scrollPx = scrollPx,
        focusRequester = focusRequester, selectedRow = selectedRow, cursorTime = cursorTime, cellMode = cellMode,
        onEnterCell = onEnterCell, recordingStarts = recordingStarts, reminderStarts = reminderStarts,
        onFocused = onFocused, onCursor = onCursor, onStep = onStep, onOk = onOk, onMenu = onMenu, onDetails = onDetails,
    )
}

/**
 * A guide row's label and its programmes as one focus target: the part [GuideRow] and the evening
 * channels' rows (C17 part 5, QA) share, so both have the same cells, cursor and keys.
 */
@Composable
internal fun GuideRowStrip(
    channel: ChannelEntity,
    name: String,
    dot: Color?,
    labelWidth: androidx.compose.ui.unit.Dp,
    numberWidth: androidx.compose.ui.unit.Dp,
    programmes: List<EpgProgrammeEntity>?,
    catchupIds: Set<Long>,
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    scrollPx: () -> Int,
    focusRequester: FocusRequester,
    selectedRow: Boolean,
    cursorTime: Long,
    cellMode: Boolean,
    onEnterCell: () -> Unit,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    onFocused: () -> Unit,
    onCursor: (Long) -> Unit,
    onStep: (Int) -> Boolean,
    onOk: (EpgProgrammeEntity?) -> Unit,
    onMenu: (EpgProgrammeEntity?) -> Unit,
    onDetails: (EpgProgrammeEntity?) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    var okDown by remember { mutableStateOf(false) }
    val rowSelected = focused && !cellMode
    Row(Modifier.fillMaxWidth().height(GuideGridDefaults.RowHeight), verticalAlignment = Alignment.CenterVertically) {
        GuideChannelLabel(channel, name, dot, selected = selectedRow, numberWidth = numberWidth, modifier = Modifier.width(labelWidth))
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .focusRequester(focusRequester)
                .testTag("guide-row-${channel.id}")
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
                .onPreviewKeyEvent { e ->
                    val progs = programmes.orEmpty()
                    val down = e.type == KeyEventType.KeyDown
                    when (e.key) {
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            val repeat = e.nativeKeyEvent.repeatCount
                            if (down && repeat == 0) okDown = true
                            else if (down && okDown) { okDown = false; onMenu(programmeAt(progs, cursorTime)) }
                            else if (!down && okDown) { okDown = false; if (cellMode) onOk(programmeAt(progs, cursorTime)) else onEnterCell() }
                            true
                        }
                        Key.Menu -> { if (down) onMenu(programmeAt(progs, cursorTime)); true }
                        // The remote's Info key: Program details of the programme under the cursor.
                        Key.Info -> { if (down) onDetails(programmeAt(progs, cursorTime)); true }
                        // Physical by design: the timeline runs left to right in every language.
                        // Row stage: ◀ leaves for the menu, ▶ steps into the programmes.
                        Key.DirectionLeft -> if (!cellMode) false else {
                            if (down) onCursor(cursorStep(progs, cursorTime, -1, windowStart, windowEnd))
                            true
                        }
                        Key.DirectionRight -> {
                            if (down && !cellMode) onEnterCell()
                            else if (down) onCursor(cursorStep(progs, cursorTime, +1, windowStart, windowEnd))
                            true
                        }
                        Key.DirectionUp -> if (down) onStep(-1) else true
                        Key.DirectionDown -> if (down) onStep(+1) else true
                        else -> false
                    }
                }
                .focusable()
                .then(if (rowSelected) Modifier.stageFocusLook(tv.own.owntv.ui.stage.StageFocus.FX, 14.mpx) else Modifier),
        ) {
            programmes?.let { progs ->
                ProgrammeStripCanvas(
                    programmes = progs,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    now = now,
                    focusTime = if (focused && cellMode) cursorTime else null,
                    catchupIds = catchupIds,
                    recordingStarts = recordingStarts,
                    reminderStarts = reminderStarts,
                    scrollPx = scrollPx,
                )
            }
        }
    }
}

/** An empty guide: what is missing, and — with no EPG added — the way to add one. */
@Composable
private fun GuideEmpty(title: String, body: String? = null, action: String? = null, actionIcon: OwnTVIcon = OwnTVIcon.ADD, onAction: () -> Unit = {}) {
    Box(Modifier.fillMaxSize().padding(bottom = 80.mpx), contentAlignment = Alignment.Center) {
        tv.own.owntv.ui.components.StatePanel(
            title = title,
            body = body,
            action = action?.let { tv.own.owntv.ui.components.StateAction(it, onAction, actionIcon) },
            centered = true,
        )
    }
}

/**
 * How to move, under the programme beside the video (in place of action buttons,
 * which could not be reached without leaving the channel — they are all in Hold OK's menu). At row level:
 * OK Browse · ▲▼ Channels · ◀ Menu · Hold OK Options; inside a row: OK Watch · ◀ ▶ Programs · Back Channels.
 */
@Composable
private fun GuideKeyHints(cellMode: Boolean) {
    val hints = if (cellMode) {
        listOf(
            stringResource(R.string.common_ok) to stringResource(R.string.content_key_watch),
            "◀ ▶" to stringResource(R.string.content_key_programmes),
            stringResource(R.string.common_back) to stringResource(R.string.content_key_channels),
            stringResource(R.string.content_key_hold_ok) to stringResource(R.string.content_key_options),
        )
    } else {
        listOf(
            stringResource(R.string.common_ok) to stringResource(R.string.content_key_browse),
            "▲ ▼" to stringResource(R.string.content_key_channels),
            "◀" to stringResource(R.string.content_key_menu),
            stringResource(R.string.content_key_hold_ok) to stringResource(R.string.content_key_options),
        )
    }
    tv.own.owntv.ui.stage.StageKeyHints(hints)
}
