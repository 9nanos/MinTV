package tv.own.owntv.features.live

import tv.own.owntv.core.coroutines.loggingReadFailures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.key.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.home.*
import tv.own.owntv.features.live.source.*
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.components.StateAction
import tv.own.owntv.ui.components.StateKind
import tv.own.owntv.ui.components.StatePanel

@OptIn(kotlinx.coroutines.FlowPreview::class)
/** Native five-column logical channels, bounded stored guides and the existing fullscreen player. */
@Composable
internal fun SwedishLiveScreen(vm: LiveViewModel, onFullscreen: () -> Unit, onChildFocused: () -> Unit, previewEnabled: Boolean, restoreFocus: Boolean, onRestored: () -> Unit, modifier: Modifier, onHeader: (() -> Unit)? = null,
    onEntryHook: (((() -> Boolean)?) -> Unit)? = null, onCategoryEntryHook: (((() -> Boolean)?) -> Unit)? = null, editing: Boolean = false, onFullscreenMovie: (() -> Unit)? = null) {
    val store: SwedishChannelStore = koinInject()
    val db: OwnTVDatabase = koinInject()
    val context by vm.homeLibraryContext.collectAsStateWithLifecycle()
    val profile = context.first
    val scope = tv.own.owntv.core.coroutines.rememberScreenScope("SwedishLiveScreen")
    val pendingSourcePress = remember(profile) { SourcePressCancellation() }
    var choices by remember(profile) { mutableStateOf(SwedishChoices()) }
    var library by remember(profile) { mutableStateOf(SwedishLibrary(emptyList())) }
    var collection by rememberSaveable(profile) { mutableStateOf(SwedishCollection.GENERAL) }
    // Kvällens kanal (QA prototype): a fourth tab beside the collections. A build constant, so
    // standard builds never show it and R8 removes the branch.
    val eveningAvailable = tv.own.owntv.BuildConfig.EVENING_CHANNELS && onFullscreenMovie != null && !editing
    var evening by rememberSaveable(profile) { mutableStateOf(false) }
    val showEvening = eveningAvailable && evening
    val eveningEntry = remember { FocusRequester() }
    var focusId by rememberSaveable(profile) { mutableStateOf<String?>(null) }
    var resolved by remember(profile) { mutableStateOf<Pair<SwedishRowKey, ChannelEntity>?>(null) }
    val observedMetadata by vm.swedishRowContext.collectAsStateWithLifecycle()
    // Library context and per-profile customization arrive on separate flows. During handover,
    // clear rows/pane immediately, even when both profiles share the same channel/source IDs.
    val metadata = observedMetadata?.takeIf { it.profileId == profile && it.sourceIds == context.second }
    val currentMetadata by rememberUpdatedState(metadata)
    var revision by remember(context) { mutableIntStateOf(0) }
    val cache = remember(metadata, revision) { SwedishRowCache() }
    var rowData by remember(metadata, revision, collection) { mutableStateOf<Map<SwedishRowKey, SwedishRowInfo>>(emptyMap()) }
    var at by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val edit = editing
    var variants by rememberSaveable(profile) { mutableStateOf(false) }
    var previewSuppressedFor by remember(context) { mutableStateOf<String?>(null) }
    var failed by remember(profile) { mutableStateOf(false) }
    // "Try again" on the error panel reads the channels again (B24b).
    var readAttempt by remember(profile) { mutableIntStateOf(0) }
    val retryFocus = remember { FocusRequester() }
    val list = key(profile, collection) { rememberLazyGridState() }
    var preferredColumn by rememberSaveable(profile, collection) { mutableIntStateOf(0) }
    var verticalTarget by remember(profile, collection) { mutableStateOf<String?>(null) }
    var gridHasFocus by remember(profile, collection) { mutableStateOf(false) }
    val entry = remember { FocusRequester() }
    val categoryFocus = remember { FocusRequester() }
    var categoryEntryRequest by remember(profile, collection) { mutableIntStateOf(0) }
    val editFocus = remember { FocusRequester() }
    var movement by remember(profile, collection) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val targets = remember(profile) { mutableMapOf<String, FocusRequester>() }
    var loaded by remember(profile) { mutableStateOf(false) }
    val external by vm.externalPlayerOn.collectAsStateWithLifecycle()
    val providerNames by vm.providerNames.collectAsStateWithLifecycle()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val active = previewEnabled && lifecycle == Lifecycle.State.RESUMED
    // B36: a failed read keeps the choices shown so far instead of closing the app.
    LaunchedEffect(context) { store.observeChoices(profile).loggingReadFailures("SwedishLiveScreen").collect { choices = it } }
    val access = metadata?.custom?.let { Triple(it.hiddenCategories, it.hiddenItems, it.customCategories) }
    LaunchedEffect(context, choices.order, choices.hidden, access, readAttempt) {
        failed = false
        try {
            db.invalidationTracker.createFlow("channels", "categories", "profiles", "sources").collect {
                library = store.library(profile, context.second, choices); loaded = true
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { failed = true; loaded = true }
    }
    val candidates = remember(library, collection, choices.preferred, choices.showUhd) {
        library.groups.filter { g ->
            val name = g.variants.first().name
            (SwedishChannels.tab(name) == collection || collection == SwedishCollection.SPORT && SwedishChannels.inSport(name)) &&
                g.preferred(choices.preferred[g.identity], choices.showUhd) != null
        }.let { groups ->
            // Sport channels, then sure match slots, general channels that carry sport and unsure slots (stable sort keeps saved order).
            if (collection == SwedishCollection.SPORT) groups.sortedBy { SportPpvSlots.rank(it.variants.first().name) } else groups
        }
    }
    val knownGuide = remember(profile, metadata) { linkedMapOf<String, SwedishRowInfo>() }
    var order by remember(profile, collection) { mutableStateOf<List<String>>(emptyList()) }
    val candidateIds = remember(candidates) { candidates.map { it.identity } }
    // Other: every channel with a guide first (beta 8 scattered "Guide saknas" cards between them).
    var withGuide by remember(profile, collection) { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(candidates, collection, active) {
        if (collection != SwedishCollection.OTHER || !active) return@LaunchedEffect
        val expected = metadata?.takeIf { it.profileId == profile && it.sourceIds == context.second } ?: return@LaunchedEffect
        val preferred = candidates.mapNotNull { g -> g.preferred(choices.preferred[g.identity], choices.showUhd)?.let { g.identity to it } }
        val ids = try { vm.swedishGuidePresence(preferred.map { it.second.rowKey() }, expected, System.currentTimeMillis(), db) }
            catch (_: TimeoutCancellationException) { return@LaunchedEffect }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { return@LaunchedEffect }
        withGuide = preferred.filter { it.second.id in ids }.mapTo(HashSet()) { it.first }
    }
    LaunchedEffect(candidateIds, collection, gridHasFocus, withGuide) {
        order = if (collection == SwedishCollection.OTHER) stableGuideOrder(candidates, order, gridHasFocus, knownGuide, at, withGuide) else candidateIds
    }
    val groups = remember(order, candidates) {
        val byId = candidates.associateBy { it.identity }
        val ordered = order.toSet()
        (order.mapNotNull(byId::get) + candidates.filterNot { it.identity in ordered })
    }
    // Only the collection editor shows anything for the focused channel. Reading focusId here outside
    // the editor recomposed the whole screen and its visible cards on every D-pad press; the handlers
    // that need the focused channel read it when they run instead.
    val focused = if (edit) library.groups.firstOrNull { it.identity == focusId } else null
    val preferred = focused?.preferred(choices.preferred[focused.identity], choices.showUhd)
    val selected = resolved?.takeIf { it.first == preferred?.rowKey() }?.second
    val editItems = if (!edit) 0 else 2 + if (focused == null) 0 else 5
    suspend fun restoreChannel(): Boolean {
        val index = groups.indexOfFirst { it.identity == focusId }.coerceAtLeast(0)
        val target = groups.getOrNull(index)?.identity
        if (target != null) {
            verticalTarget = target
            if (focusId != target) preferredColumn = index % CHANNEL_GRID_COLUMNS
            val visible = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == target }
            val scrolled = visible == null || visible.offset.y < list.layoutInfo.viewportStartOffset ||
                visible.offset.y + visible.size.height > list.layoutInfo.viewportEndOffset
            if (scrolled) {
                list.scrollToItem(index + editItems)
                repeat(2) { withFrameNanos { } }
            }
            // Entry into an already visible grid must not wait two more display frames.
            if (targets[target]?.requestSafely() == true) return true
            repeat(2) {
                withFrameNanos { }
                if (targets[target]?.requestSafely() == true) return true
            }
        }
        categoryFocus.requestSafely()
        return false
    }
    // A channel opened from elsewhere ("21:00 on SVT2" on a series page, Search): show its collection
    // and focus its card. Without this the page that held focus went away and focus fell to the top
    // row's first tab, so Back then left TV for Home. A channel the grid does not list opens in the full
    // library instead.
    val gridReveal by vm.gridReveal.collectAsStateWithLifecycle()
    LaunchedEffect(gridReveal, loaded, groups) {
        val wanted = gridReveal ?: return@LaunchedEffect
        if (!loaded || edit) return@LaunchedEffect
        val group = library.groups.firstOrNull { g -> g.variants.any { it.id == wanted.id } }
        if (group == null) { vm.gridRevealDone(); vm.revealChannel(wanted); return@LaunchedEffect }
        if (groups.none { it.identity == group.identity }) {
            val home = revealCollection(group.variants.first().name)
            if (collection != home || showEvening) { collection = home; evening = false; variants = false; return@LaunchedEffect }
            // Its tab does not list it (hidden): the grid's own first channel rather than the top row.
            vm.gridRevealDone(); restoreChannel(); return@LaunchedEffect
        }
        focusId = group.identity
        restoreChannel()
        vm.gridRevealDone()
    }
    // Down may arrive before the database reader/grid is ready. Keep the intent profile/category
    // scoped; a subsequent navigation key cancels it instead of stealing focus on data arrival.
    LaunchedEffect(categoryEntryRequest, loaded, groups, showEvening) {
        if (categoryEntryRequest == 0) return@LaunchedEffect
        if (showEvening) {
            repeat(30) {
                if (eveningEntry.requestSafely()) { categoryEntryRequest = 0; return@LaunchedEffect }
                withFrameNanos { }
            }
            categoryEntryRequest = 0; return@LaunchedEffect
        }
        if (!loaded) return@LaunchedEffect
        // A collection that could not be read hands Down to its "Try again".
        if (channelsPanel(failed, groups.isNotEmpty()) == StateKind.ERROR) {
            retryFocus.requestSafely(); categoryEntryRequest = 0; return@LaunchedEffect
        }
        // The first load can be empty for a moment (saved choices arrive after the library): keep the
        // request until channels exist. A genuinely empty collection simply stays on its selector, and
        // any other key cancels the request there.
        if (groups.isEmpty()) return@LaunchedEffect
        repeat(30) {
            if (restoreChannel()) { categoryEntryRequest = 0; return@LaunchedEffect }
            withFrameNanos { }
        }
        categoryEntryRequest = 0
    }
    DisposableEffect(profile, collection) { onDispose { movement?.cancel() } }
    LaunchedEffect(loaded, groups) {
        if (loaded && gridHasFocus && groups.none { it.identity == focusId }) restoreChannel()
    }
    // The shell uses this only when ▼ arrives before the channels have loaded: hold the selector and go
    // on to the channels once they arrive, the same deferred ▼ the selector itself uses. Any other key
    // cancels it, so a late arrival never steals focus.
    tv.own.owntv.features.shell.NativeContentEntryHook(onCategoryEntryHook, profile) {
        categoryFocus.requestSafely().also { if (it) categoryEntryRequest++ }
    }
    var categoryHasFocus by remember { mutableStateOf(false) }
    val reportEntry by rememberUpdatedState(onEntryHook)
    val eveningShown by rememberUpdatedState(showEvening)
    DisposableEffect(profile, loaded, groups) {
        // The grid may not have composed its cards yet when the rows have loaded: then hold the selector
        // and retry through the deferred ▼, which any other key cancels.
        reportEntry?.invoke {
            when {
                // Kvällens kanal shows instead of the grid: ▼ from the tab enters it, not the hidden grid.
                eveningShown -> eveningEntry.requestSafely()
                !loaded -> false
                else -> { scope.launch { if (!restoreChannel()) categoryEntryRequest++ }; true }
            }
        }
        onDispose { reportEntry?.invoke(null) }
    }
    // This destination has no preview surface. Returning from fullscreen must also silence Exo
    // when the user's legacy preview preference is on; mini/audio modes keep previewEnabled=false.
    LaunchedEffect(previewEnabled, vm) { if (previewEnabled) vm.stopBrowsePreview() }
    val browsing by rememberUpdatedState(previewEnabled)
    DisposableEffect(vm) {
        if (previewEnabled) vm.stopBrowsePreview()
        // The Live backend also owns fullscreen playback. Never stop it on a player transition.
        onDispose { if (browsing) vm.stopBrowsePreview() }
    }
    DisposableEffect(library.groups) {
        targets.keys.retainAll(library.groups.mapTo(HashSet()) { it.identity })
        onDispose { }
    }
    LaunchedEffect(active, context) {
        if (active) db.invalidationTracker.createFlow("epg_programmes", "epg_channels", "channels", "categories", "profiles", "sources")
            .debounce(350).collect { revision++ }
    }
    LaunchedEffect(active, cache, collection) {
        if (!active) return@LaunchedEffect
        while (true) {
            at = System.currentTimeMillis()
            val boundary = rowData.values.flatMap { listOfNotNull(it.now?.stopMs, it.next?.startMs) }.filter { it > at }.minOrNull()
            delay(minOf(5_000L, boundary?.minus(at) ?: 5_000L).coerceAtLeast(20L))
        }
    }
    LaunchedEffect(active, cache, groups, choices.preferred, choices.showUhd, at) {
        val expected = metadata?.takeIf { it.profileId == profile && it.sourceIds == context.second } ?: return@LaunchedEffect
        if (!active) return@LaunchedEffect
        snapshotFlow { list.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String } }.distinctUntilChanged().collectLatest { visible ->
            delay(100) // Coalesce remote auto-repeat; a new viewport cancels pending DB work.
            val window = swedishEpgWindow(groups, visible, choices).map { it.rowKey() }
            val found = cache.load(window, System.currentTimeMillis()) { missing, time ->
                try { vm.swedishStoredRows(missing, expected, time, db) }
                catch (timeout: TimeoutCancellationException) { currentCoroutineContext().ensureActive(); missing.associateWith { SwedishRowInfo(null, null, null) } }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { missing.associateWith { SwedishRowInfo(null, null, null) } }
            }
            currentCoroutineContext().ensureActive()
            rowData = found
            for (group in groups) group.preferred(choices.preferred[group.identity], choices.showUhd)?.rowKey()?.let { row ->
                found[row]?.let { knownGuide[group.identity] = it }
            }
            while (knownGuide.size > SWEDISH_EPG_CACHE) knownGuide.remove(knownGuide.keys.first())
        }
    }
    LaunchedEffect(restoreFocus, loaded, groups, showEvening) {
        // Kvällens kanal (QA only) shows instead of the grid: back from its film, focus its entry tile
        // (the channel played last) rather than a grid channel that is not on screen.
        if (restoreFocus && showEvening) {
            repeat(30) {
                if (eveningEntry.requestSafely()) { onRestored(); return@LaunchedEffect }
                withFrameNanos { }
            }
            categoryFocus.requestSafely()
            onRestored()
        } else if (restoreFocus && loaded) {
            restoreChannel()
            onRestored()
        }
    }
    // The full entity is used only by the collection editor's favorite action. Normal
    // D-pad focus needs the immutable row projection, never a fresh authorized DB lookup.
    LaunchedEffect(edit, if (edit) focusId else null, context, preferred, access) {
        resolved = null
        if (!edit) return@LaunchedEffect
        val variant = preferred ?: return@LaunchedEffect
        val channel = tv.own.owntv.core.coroutines.runCatchingCancellable { vm.homeChannel(variant.id, profile) }.getOrNull()?.takeIf { tv.own.owntv.core.customize.CustomizeKeys.channel(it) == variant.stableKey && it.sourceId == variant.sourceId }
        resolved = channel?.let { variant.rowKey() to it }
    }
    fun update(value: SwedishChoices) { scope.launch { store.save(profile, value); choices = value } }
    suspend fun tuneChannel(original: ChannelEntity, logicalIdentity: String? = null, origin: tv.own.owntv.player.LiveEntryOrigin = tv.own.owntv.player.LiveEntryOrigin.TV_GRID) {
        fun trace(event: tv.own.owntv.player.LiveEntryEvent) = tv.own.owntv.player.LiveEntryDiagnostics.trace.record(0,
            android.os.SystemClock.elapsedRealtime(), origin, event = event)
        trace(tv.own.owntv.player.LiveEntryEvent.CHANNEL_PREPARING)
        val channel = vm.homeChannel(original.id, profile)?.takeIf { tv.own.owntv.core.customize.CustomizeKeys.channel(it) == tv.own.owntv.core.customize.CustomizeKeys.channel(original) && it.sourceId == original.sourceId && it.streamUrl.isNotBlank() } ?: return
        // Fresh entity retains all provider authorization, DRM, catch-up and EPG context.
        val latestChoices = store.choices(profile)
        val zap = groups.mapNotNull { it.preferred(latestChoices.preferred[it.identity], latestChoices.showUhd) }
            .take(200).mapNotNull { row -> vm.homeChannel(row.id, profile)?.takeIf { tv.own.owntv.core.customize.CustomizeKeys.channel(it) == row.stableKey && it.sourceId == row.sourceId } }
        val expected = metadata ?: run { trace(tv.own.owntv.player.LiveEntryEvent.CHANNEL_STALE); return }
        if (currentMetadata != expected || expected.profileId != profile || !vm.swedishContextCurrent(expected)) {
            trace(tv.own.owntv.player.LiveEntryEvent.CHANNEL_STALE); return
        }
        val selectedIdentity = logicalIdentity ?: library.groups.firstOrNull { group -> group.variants.any { it.id == channel.id } }?.identity
        val consistentZap = zap.map { row ->
            val identity = library.groups.firstOrNull { group -> group.variants.any { it.id == row.id } }?.identity
            if (identity != null && identity == selectedIdentity) channel else row
        }.distinctBy { it.id }
        if (vm.watchFullscreenAsync(channel, consistentZap, origin) == LiveViewModel.HomePlayback.IN_APP) onFullscreen()
    }
    var pendingPlayback by remember(profile) { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun playChannel(channel: ChannelEntity, identity: String? = null) {
        pendingPlayback?.cancel()
        pendingPlayback = scope.launch { tuneChannel(channel, identity) }
    }
    fun play(variant: SwedishVariant) {
        pendingPlayback?.cancel()
        pendingPlayback = scope.launch {
            vm.homeChannel(variant.id, profile)?.takeIf { tv.own.owntv.core.customize.CustomizeKeys.channel(it) == variant.stableKey && it.sourceId == variant.sourceId }
                ?.let { tuneChannel(it, variant.name.identity) }
        }
    }
    val sourceActions = rememberChannelSourceSelection(store, db, vm, profile, context.second,
        onPlay = { channel, identity -> playChannel(channel, identity) }, onClosed = { scope.launch { restoreChannel() } })
    LaunchedEffect(sourceActions.isOpen) { if (sourceActions.isOpen) previewSuppressedFor = focusId }
    fun openSources() { focused?.let { sourceActions.open(it.identity, null) } }
    // Hold OK on a channel: the quick menu. Its state is read only while it is open.
    var quickMenu by remember(profile) { mutableStateOf<Pair<String, Long?>?>(null) }
    val quickToast = tv.own.owntv.ui.components.rememberInAppToast()
    val quickRes = androidx.compose.ui.platform.LocalContext.current.resources
    quickMenu?.let { (identity, downTime) ->
        val group = library.groups.firstOrNull { it.identity == identity }
        val variant = group?.preferred(choices.preferred[identity], choices.showUhd)
        if (group == null || variant == null) LaunchedEffect(identity) { quickMenu = null } else {
        val channel by produceState<ChannelEntity?>(null, variant.id, profile) {
            value = tv.own.owntv.core.coroutines.runCatchingCancellable { vm.homeChannel(variant.id, profile) }.getOrNull()?.takeIf { tv.own.owntv.core.customize.CustomizeKeys.channel(it) == variant.stableKey && it.sourceId == variant.sourceId }
        }
        val favorites by vm.favoriteIds.collectAsStateWithLifecycle()
        val recording by vm.recordingChannelIds.collectAsStateWithLifecycle()
        val reminderManager = koinInject<tv.own.owntv.core.reminder.ReminderManager>()
        val reminders by remember(profile) { reminderManager.observe(profile).loggingReadFailures("SwedishLiveScreen") }.collectAsStateWithLifecycle(emptyList())
        val leadMinutes by koinInject<tv.own.owntv.core.settings.SettingsRepository>().reminderLeadMinutes
            .collectAsStateWithLifecycle(tv.own.owntv.core.reminder.ReminderSchedule.DEFAULT_LEAD_MINUTES)
        val info = rowData[variant.rowKey()]?.at(at) ?: knownGuide[identity]?.at(at)
        val ch = channel
        val reminder = ch?.let { c -> info?.next?.let { n -> reminders.firstOrNull { it.channelId == c.id && it.startMs == n.startMs } } }
        ChannelQuickMenu(QuickMenuState(group.label, info?.now, info?.next, ch != null, ch?.id in favorites, reminder != null, ch?.id in recording),
            at, downTime, onAction = { action ->
                quickMenu = null
                when (action) {
                    QuickAction.PLAY -> if (variant.name.collection == SwedishCollection.OTHER) play(variant) else sourceActions.play(identity, null)
                    QuickAction.SOURCES -> sourceActions.open(identity, null)
                    QuickAction.FAVORITE -> ch?.let(vm::toggleFavorite)
                    QuickAction.REMIND -> if (ch != null) info?.next?.let { next -> scope.launch {
                        if (reminder != null) reminderManager.dismiss(reminder.id)
                        else reminderManager.add(profile, ch.id, ch.name, ch.epgChannelId, next.title, next.startMs, next.stopMs, leadMinutes)
                    } }
                    QuickAction.RECORD -> ch?.let { if (it.id in recording) vm.stopRecordingOn(it) else vm.recordNow(it) }
                    QuickAction.HIDE -> { update(choices.copy(hidden = choices.hidden + identity)); focusId = null
                        quickToast.show(quickRes.getString(R.string.mintv_quick_hidden)) }
                }
                // Play and Choose source leave for the player or the picker; a hidden channel is gone,
                // and the grid moves focus on by itself. Everything else returns to the same card.
                if (action in listOf(QuickAction.FAVORITE, QuickAction.REMIND, QuickAction.RECORD)) scope.launch { restoreChannel() }
            }, onDismiss = { quickMenu = null; scope.launch { restoreChannel() } })
        }
    }
    tv.own.owntv.ui.components.InAppToast(quickToast)
    // Back from a channel goes to the TV tab in one press, like every other page; the selector is ▲ away.
    // Without a header (an embedded grid) it still steps to the selector.
    androidx.activity.compose.BackHandler(enabled = gridHasFocus && !sourceActions.isOpen) {
        onHeader?.invoke() ?: categoryFocus.requestSafely()
    }
    androidx.activity.compose.BackHandler(enabled = categoryHasFocus && !editing && onHeader != null) { onHeader?.invoke() }
    SwedishChannelGridFrame(modifier.onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key != Key.DirectionDown) categoryEntryRequest = 0
        if (event.key !in listOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter)) pendingSourcePress.cancel()
        false
    }.onFocusChanged { if (it.hasFocus) onChildFocused() }, header = {
            TvText(stringResource(R.string.mintv_swedish_channels), Modifier.weight(1f), size = 34, bold = true)
            TvText(stringResource(R.string.mintv_channel_keys_hint_menu), size = TvType.Meta, color = MinTvMuted, lines = 1)

        }, categories = {
        LazyRow(Modifier.testTag("navigation-context").onFocusChanged { categoryHasFocus = it.hasFocus }
            .onPreviewKeyEvent { event ->
                when (event.key) {
                    Key.DirectionUp -> { if (event.type == KeyEventType.KeyDown) onHeader?.invoke(); onHeader != null }
                    Key.DirectionDown -> { if (event.type == KeyEventType.KeyDown) { if (showEvening) eveningEntry.requestSafely() else categoryEntryRequest++ }; true }
                    else -> false
                }
            }, horizontalArrangement = Arrangement.spacedBy(10.mpx)) {
            items(listOf(SwedishCollection.GENERAL, SwedishCollection.SPORT, SwedishCollection.OTHER), key = { it.name }) { category ->
                SwedishLiveAction(stringResource(collectionLabel(category)), { collection = category; variants = false; evening = false }, Modifier.testTag("tv-category-${category.name}").then(if (collection == category && !showEvening) Modifier.focusRequester(categoryFocus) else Modifier), selected = collection == category && !showEvening)
            }
            if (eveningAvailable) item(key = "evening") {
                SwedishLiveAction(stringResource(R.string.mintv_evening_tab), { evening = true; variants = false }, Modifier.testTag("tv-category-EVENING").then(if (showEvening) Modifier.focusRequester(categoryFocus) else Modifier), selected = showEvening)
            }
        }
        }, notice = {
        if (library.bounded || (failed && channelsPanel(failed, groups.isNotEmpty()) == null)) TvText(stringResource(R.string.mintv_curated_partial), color = MinTvMuted)
        }, channels = {
            if (showEvening) {
                var eveningHasFocus by remember { mutableStateOf(false) }
                // Back from Kvällens kanal reaches the TV tab in one press, like the channel grid.
                androidx.activity.compose.BackHandler(enabled = eveningHasFocus) { onHeader?.invoke() ?: categoryFocus.requestSafely() }
                tv.own.owntv.features.eveningchannel.EveningChannelsSection(profile, context.second, eveningEntry, onFullscreenMovie,
                    Modifier.fillMaxSize().onFocusChanged { eveningHasFocus = it.hasFocus })
                return@SwedishChannelGridFrame
            }
            SwedishChannelGrid(list, Modifier.fillMaxSize().onFocusChanged { gridHasFocus = it.hasFocus }.focusGroup()) {
                if (edit) {
                    item(span = { GridItemSpan(maxLineSpan) }) { HomeButton(stringResource(if (choices.showUhd) R.string.mintv_hide_uhd else R.string.mintv_show_uhd), { update(choices.copy(showUhd = !choices.showUhd)) }, Modifier.focusRequester(editFocus)) }
                    item(span = { GridItemSpan(maxLineSpan) }) { HomeButton(stringResource(R.string.mintv_restore_collection), { update(SwedishChoices()); focusId = null; variants = false }) }
                    focused?.let { group ->
                        item(span = { GridItemSpan(maxLineSpan) }) { HomeButton(stringResource(R.string.mintv_choose_variant), { openSources() }) }
                        item(span = { GridItemSpan(maxLineSpan) }) { HomeButton(stringResource(R.string.mintv_pin_channel), { selected?.let(vm::toggleFavorite) }) }
                        item(span = { GridItemSpan(maxLineSpan) }) { HomeButton(stringResource(R.string.mintv_hide_channel), { update(choices.copy(hidden = choices.hidden + group.identity)); focusId = null }) }
                        for (offset in listOf(-1, 1)) item(span = { GridItemSpan(maxLineSpan) }) {
                            HomeButton(stringResource(if (offset < 0) R.string.mintv_move_up else R.string.mintv_move_down), {
                                val order = library.groups.map { it.identity }.toMutableList()
                                val i = order.indexOf(group.identity); val target = i + offset
                                if (i >= 0 && target in order.indices) { order.add(target, order.removeAt(i)); update(choices.copy(order = order)) }
                            })
                        }
                    }
                }
                val panel = channelsPanel(failed = failed, hasChannels = groups.isNotEmpty())
                if (panel != null) item(span = { GridItemSpan(maxLineSpan) }) {
                    if (panel == StateKind.ERROR) {
                        // The library could not be read: say so, with a way to read it again (B24b),
                        // instead of "no matching channels", which would be wrong.
                        StatePanel(
                            stringResource(R.string.state_channels_failed_title),
                            kind = StateKind.ERROR,
                            body = stringResource(R.string.state_channels_failed_body),
                            action = StateAction(stringResource(R.string.common_retry), { readAttempt++ }),
                            actionFocus = retryFocus,
                        )
                    } else {
                        // The shared empty panel (E1b), as in the guide and Downloads.
                        StatePanel(stringResource(R.string.state_curated_empty_title), body = stringResource(R.string.state_curated_empty_body))
                    }
                }
                items(count = groups.size, key = { groups[it].identity }) { groupIndex ->
                    val group = groups[groupIndex]
                    val preferred = group.preferred(choices.preferred[group.identity], choices.showUhd)!!
                    val rowFocus = remember(profile, group.identity) { targets.getOrPut(group.identity) { FocusRequester() } }
                    SwedishChannelCard(group.label, preferred.name.quality, rowData[preferred.rowKey()], at,
                        onPlay = {
                            if (preferred.name.collection == SwedishCollection.OTHER) play(preferred)
                            else sourceActions.play(group.identity, null)
                        },
                        modifier = Modifier.testTag("swedish-channel-${group.identity}").focusRequester(rowFocus)
                            .channelGridNavigation(groupIndex, groups.size, { preferredColumn }, onMove = { next, direction ->
                                if (direction == ChannelGridDirection.LEFT || direction == ChannelGridDirection.RIGHT) preferredColumn = next % CHANNEL_GRID_COLUMNS
                                val targetIdentity = groups[next].identity
                                verticalTarget = targetIdentity
                                movement?.cancel()
                                movement = scope.launch {
                                    val visible = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == targetIdentity }
                                    val scrolled = visible == null || visible.offset.y < list.layoutInfo.viewportStartOffset ||
                                        visible.offset.y + visible.size.height > list.layoutInfo.viewportEndOffset
                                    if (scrolled) {
                                        list.scrollToItem(next + editItems)
                                        repeat(2) { withFrameNanos { } }
                                    }
                                    // Most left/right/up/down presses target an already laid-out
                                    // channel; transfer focus in this frame. Retry only if a lazy
                                    // target is not attached yet (e.g. after an offscreen scroll).
                                    if (targets[targetIdentity]?.requestSafely() != true) repeat(3) {
                                        withFrameNanos { }
                                        if (targets[targetIdentity]?.requestSafely() == true) return@launch
                                    }
                                }
                            }, onFirstRowUp = {
                                movement?.cancel()
                                if (edit) editFocus.requestSafely() else categoryFocus.requestSafely()
                            }, onNavigation = { pendingSourcePress.cancel() }).logicalChannelKeys({
                            if (preferred.name.collection == SwedishCollection.OTHER) play(preferred)
                            else sourceActions.play(group.identity, null)
                        }, { quickMenu = group.identity to it }, pendingSourcePress).onFocusChanged { if (it.isFocused) {
                            focusId = group.identity
                            if (verticalTarget != group.identity) preferredColumn = groups.indexOf(group).coerceAtLeast(0) % CHANNEL_GRID_COLUMNS
                            verticalTarget = null
                        } })

                }
            }
        })
}

private fun collectionLabel(collection: SwedishCollection) = when (collection) {
    SwedishCollection.GENERAL -> R.string.mintv_swedish_channels
    SwedishCollection.SPORT -> R.string.mintv_hockey_sport
    SwedishCollection.NEWS -> R.string.mintv_news
    SwedishCollection.CHILDREN -> R.string.mintv_children
    SwedishCollection.OTHER -> R.string.mintv_other_swedish
}

/** Artwork-only grid: no hidden preview decoder; full provider library remains available. */
@Composable
internal fun SwedishChannelGridFrame(modifier: Modifier, header: @Composable RowScope.() -> Unit,
    categories: @Composable () -> Unit, notice: @Composable () -> Unit, channels: @Composable () -> Unit) {
    Column(modifier.fillMaxSize().background(MinTvNavy).padding(horizontal = 40.mpx, vertical = 22.mpx),
        verticalArrangement = Arrangement.spacedBy(14.mpx)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.mpx), content = header)
        categories(); notice()
        Box(Modifier.weight(1f)) { channels() }
    }
}

/** Shared production grid geometry, also exercised with synthetic data by native tests. */
@Composable
internal fun SwedishChannelGrid(state: LazyGridState, modifier: Modifier = Modifier, content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(columns = GridCells.Fixed(CHANNEL_GRID_COLUMNS), modifier = modifier, state = state,
        contentPadding = PaddingValues(6.mpx), verticalArrangement = Arrangement.spacedBy(22.mpx),
        horizontalArrangement = Arrangement.spacedBy(18.mpx), content = content)
}

/**
 * Which panel the channel grid shows instead of channels: none while there are channels, the error
 * panel with "Try again" when the library could not be read (B24b), else the empty panel. A failed
 * re-read that still has channels from before keeps them, with the "partial" notice above.
 */
internal fun channelsPanel(failed: Boolean, hasChannels: Boolean): StateKind? = when {
    hasChannels -> null
    failed -> StateKind.ERROR
    else -> StateKind.EMPTY
}

/** The tab a channel is listed under: news, children's and other sport channels sit under Other. */
internal fun revealCollection(name: SwedishName): SwedishCollection = SwedishChannels.tab(name)
