package tv.own.owntv.ui.components

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import android.os.Looper
import android.os.MessageQueue
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Scale
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/*
 * Poster prefetch for the paged Movies/Series catalogues.
 *
 * A poster only starts downloading once its row is composed, so stepping down a grid with the D-pad
 * shows each new row as empty tiles that fill in one by one. Compose's own lazy prefetch composes the
 * single next row in the direction of travel, which starts that row's images; nothing warms anything
 * beyond it. This keeps the rows past that one warm: their posters are requested at exactly the size
 * the tile asks for, so the tile finds the bitmap in Coil's memory cache and draws it on its first
 * frame (no placeholder, no crossfade), and the disk cache has it on the next visit anyway.
 */

/**
 * The item indices to warm next to [visible]: [ahead] items in the direction travelled since
 * [previous] (down when unknown), after skipping the [skip] items Compose's own prefetch composes.
 * Empty when there is nothing past the visible items.
 */
internal fun prefetchWindow(visible: IntRange, previous: IntRange?, count: Int, ahead: Int, skip: Int = 0): IntRange {
    if (visible.isEmpty() || count <= 0 || ahead <= 0) return IntRange.EMPTY
    val up = previous != null && visible.first < previous.first
    return if (up) {
        val end = visible.first - 1 - skip
        if (end < 0) IntRange.EMPTY else (end - ahead + 1).coerceAtLeast(0)..end
    } else {
        val start = visible.last + 1 + skip
        val end = minOf(count - 1, start + ahead - 1)
        if (start > end) IntRange.EMPTY else start..end
    }
}

/** A bounded "already asked for" set, so a back-and-forth over the same rows sends each URL once. */
internal class RecentUrls(private val capacity: Int) {
    private val seen = object : LinkedHashMap<String, Unit>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?) = size > capacity
    }

    /** True the first time [url] is added (or once it has aged out). */
    fun add(url: String): Boolean = seen.put(url, Unit) == null
}

/**
 * Warms the posters of the [rowsAhead] rows past the next one in [state]'s direction of travel.
 * [urlAt] must not trigger a page load (use `LazyPagingItems.peek`); [width] × [height] is the poster
 * art's own size, the size the tile's AsyncImage resolves to.
 */
@Composable
fun PrefetchGridImages(state: LazyGridState, columns: Int, width: Dp, height: Dp, count: () -> Int, urlAt: (Int) -> String?, rowsAhead: Int = 2) {
    PrefetchImages(
        visible = {
            val items = state.layoutInfo.visibleItemsInfo
            if (items.isEmpty()) null else items.first().index..items.last().index
        },
        skip = columns, ahead = columns * rowsAhead, width = width, height = height, count = count, urlAt = urlAt,
    )
}

/** [PrefetchGridImages] for a one-column list. */
@Composable
fun PrefetchListImages(
    state: LazyListState,
    width: Dp,
    height: Dp,
    count: () -> Int,
    urlAt: (Int) -> String?,
    rowsAhead: Int = 4,
    scale: Scale = Scale.FILL,
    allowHardware: Boolean = true,
    afterIdle: Boolean = false,
) {
    PrefetchImages(
        visible = {
            val items = state.layoutInfo.visibleItemsInfo
            if (items.isEmpty()) null else items.first().index..items.last().index
        },
        skip = 1, ahead = rowsAhead, width = width, height = height, count = count, urlAt = urlAt,
        scale = scale, allowHardware = allowHardware, afterIdle = afterIdle,
    )
}

@Composable
private fun PrefetchImages(
    visible: () -> IntRange?,
    skip: Int,
    ahead: Int,
    width: Dp,
    height: Dp,
    count: () -> Int,
    urlAt: (Int) -> String?,
    scale: Scale = Scale.FILL,
    allowHardware: Boolean = true,
    afterIdle: Boolean = false,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val w = with(density) { width.roundToPx() }
    val h = with(density) { height.roundToPx() }
    // The grid state changes with the category (per-category scroll memory), the paged items with
    // every refresh: read the latest through State so the collector keeps running across both.
    val latestVisible by rememberUpdatedState(visible)
    val latestCount by rememberUpdatedState(count)
    val latestUrlAt by rememberUpdatedState(urlAt)
    LaunchedEffect(skip, ahead, w, h, scale, allowHardware, afterIdle) {
        if (ahead <= 0 || w <= 0 || h <= 0) return@LaunchedEffect
        // On the first screen the main thread is still busy with startup until it first goes idle
        // (the `main-idle` stamp): nothing off screen is worth a decode or a callback before that.
        if (afterIdle) awaitMainIdle()
        val loader = SingletonImageLoader.get(context)
        val sent = RecentUrls(256)
        var previous: IntRange? = null
        snapshotFlow { latestVisible() }.filterNotNull().distinctUntilChanged().collect { range ->
            for (i in prefetchWindow(range, previous, latestCount(), ahead, skip)) {
                val url = latestUrlAt(i)?.takeIf { it.isNotBlank() } ?: continue
                if (sent.add(url)) {
                    // Same data, size, scale (ContentScale.Crop = FILL, Fit = FIT) and bitmap config as the
                    // tile's AsyncImage, and no transformations, so the memory-cache key and its size and
                    // hardware checks all match the tile.
                    loader.enqueue(
                        ImageRequest.Builder(context).data(url).size(w, h).scale(scale).allowHardware(allowHardware).build(),
                    )
                }
            }
            previous = range
        }
    }
}

/** Suspends until the main looper next runs out of messages; must be called on the main thread. Also used by Kvällens kanal on Home. */
internal suspend fun awaitMainIdle() = suspendCancellableCoroutine { continuation ->
    val queue = Looper.myQueue()
    val handler = MessageQueue.IdleHandler {
        if (continuation.isActive) continuation.resume(Unit)
        false
    }
    queue.addIdleHandler(handler)
    continuation.invokeOnCancellation { queue.removeIdleHandler(handler) }
}
