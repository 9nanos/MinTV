package tv.own.owntv.features.home

import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.GuideReader
import kotlinx.coroutines.flow.debounce
import org.koin.compose.koinInject
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.features.live.*

/**
 * The Home guide rows and display clock. [at] is backed by snapshot state and read only where a card
 * draws its progress, so the 5 s clock tick recomposes those cards instead of the whole Home tree.
 */
@Stable
internal class HomeGuideState(private val clock: LongState, val rows: Map<SwedishRowKey, SwedishRowInfo>, val synopsis: String? = null) {
    constructor(at: Long, rows: Map<SwedishRowKey, SwedishRowInfo>, synopsis: String? = null) : this(mutableLongStateOf(at), rows, synopsis)
    val at: Long get() = clock.longValue
    fun copy(rows: Map<SwedishRowKey, SwedishRowInfo> = this.rows, synopsis: String? = this.synopsis) = HomeGuideState(clock, rows, synopsis)
}

/** A single on-demand synopsis, never a bulk description projection or a provider request. */
internal suspend fun homeProgrammeSynopsis(accessible: suspend () -> Boolean, read: suspend () -> String?): String? {
    if (!accessible()) return null
    val text = read()?.take(800)?.takeIf { it.isNotBlank() }
    currentCoroutineContext().ensureActive()
    return text?.takeIf { accessible() }
}

/** PR #10 cache + stored reader, at most 16 keys and 32 summaries. No provider HTTP fallback.
 * The caller supplies only a visible hero/rail plus small prefetch; context changes clear immediately.
 */
@OptIn(FlowPreview::class)
@Composable
internal fun rememberHomeDashboardGuide(vm: LiveViewModel, profile: Long?, enabled: Boolean,
    keys: List<SwedishRowKey>, hero: ChannelEntity? = null): HomeGuideState {
    val db: OwnTVDatabase = koinInject()
    val reader: GuideReader = koinInject()
    val library by vm.homeLibraryContext.collectAsStateWithLifecycle()
    val observed by vm.swedishRowContext.collectAsStateWithLifecycle()
    val context = observed?.takeIf { it.profileId == profile && library.first == profile && it.sourceIds == library.second }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val active = enabled && lifecycle == Lifecycle.State.RESUMED && context != null
    var revision by remember(context) { mutableIntStateOf(0) }
    val cache = remember(context, revision) { SwedishRowCache() }
    var rows by remember(context, revision, keys) { mutableStateOf<Map<SwedishRowKey, SwedishRowInfo>>(emptyMap()) }
    val clock = remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active) {
        if (active) foregroundHomeClock(System::currentTimeMillis) { clock.longValue = it }
    }
    LaunchedEffect(active, context) {
        if (active) db.invalidationTracker.createFlow("epg_programmes", "channels", "categories", "profiles", "sources")
            .debounce(350).collect { revision++ }
    }
    LaunchedEffect(active, context, cache, keys) {
        if (!active || keys.isEmpty()) return@LaunchedEffect
        delay(100) // rapid remote scrolling cancels before touching SQLite
        while (true) {
            val time = System.currentTimeMillis()
            rows = try { cache.load(keys, time) { requested, moment -> vm.swedishStoredRows(requested, context, moment, db) } }
                catch (timeout: TimeoutCancellationException) { currentCoroutineContext().ensureActive(); emptyMap() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { emptyMap() }
            val boundary = rows.values.minOfOrNull { it.expires(time) } ?: (time + 30_000)
            delay(minOf(5_000L, boundary - System.currentTimeMillis()).coerceAtLeast(100))
        }
    }
    val heroKey = hero?.homeEpgKey()?.takeIf { it in keys }
    // Derived, so the clock tick re-reads it without invalidating the caller: only a programme change does.
    val currentRows = rows
    val programme = remember(heroKey, currentRows) { derivedStateOf { heroKey?.let { currentRows[it]?.at(clock.longValue)?.now } } }.value
    var synopsis by remember(context, heroKey, programme) { mutableStateOf<String?>(null) }
    LaunchedEffect(active, context, heroKey, programme) {
        if (!active || context == null || heroKey == null || programme == null) return@LaunchedEffect
        synopsis = try {
            withTimeoutOrNull(2_500) {
                homeProgrammeSynopsis(accessible = {
                    vm.swedishContextCurrent(context) && vm.homeChannel(heroKey.id, context.profileId)?.homeEpgKey() == heroKey
                }, read = { reader.description(programme.id) })
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
    }
    val shownRows = if (active) rows else emptyMap()
    val shownSynopsis = synopsis.takeIf { active && programme != null }
    return remember(shownRows, shownSynopsis) { HomeGuideState(clock, shownRows, shownSynopsis) }
}

/** Foreground display time must not wait for SQLite, or retain yesterday's EPG after resume. */
internal suspend fun foregroundHomeClock(now: () -> Long, publish: (Long) -> Unit) {
    while (true) { publish(now()); delay(5_000) }
}
