package tv.own.owntv.features.home

import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.*
import androidx.compose.ui.input.key.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class NativeRow(val id: String, val keys: List<String>, val horizontalRail: Boolean = true)
internal fun nativeRowTarget(rows: List<NativeRow>, key: String?, vertical: Int, column: Int): String? {
    val row = rows.indexOfFirst { key in it.keys }
    if (row < 0 || vertical !in listOf(-1, 1)) return null
    val target = generateSequence(row + vertical) { it + vertical }.takeWhile { it in rows.indices }
        .firstOrNull { rows[it].keys.isNotEmpty() } ?: return null
    return rows[target].keys.getOrNull(column.coerceIn(0, rows[target].keys.lastIndex.coerceAtLeast(0)))
}
/** Remote-navigation trace for device diagnostics (logcat tag MinTvRows); debug level only. */
private fun navLog(message: String) { android.util.Log.d("MinTvRows", message) }
private class CommittedRowsFocus(var keys: Set<String>, var selected: String?, var owned: Boolean)

internal class NativeRowsNavigation(val list: LazyListState, val rails: Map<String, LazyListState>,
    val modifier: Modifier,
    /** Moves to the first card through the same owner as every remote press (scroll, pending, column). */
    val enterFirst: () -> Boolean,
    val item: (String) -> Modifier)

/** Shared native focus owner for Sport/VOD: stable keys, no nearest-rectangle cross-row jumps. */
@Composable
internal fun rememberNativeRowsNavigation(rows: List<NativeRow>, profile: Long?, first: FocusRequester,
    onEntry: ((() -> Boolean)?) -> Unit, onHeader: () -> Unit): NativeRowsNavigation {
    val list = rememberLazyListState()
    val rails = rows.filter { it.horizontalRail }.associate { row -> row.id to key(row.id) { rememberLazyListState() } }
    val scope = tv.own.owntv.core.coroutines.rememberScreenScope("NativeRowsNavigation")
    val targets = remember(profile, first) { mutableMapOf<String, FocusRequester>() }
    var selected by rememberSaveable(profile) { mutableStateOf<String?>(null) }
    var column by rememberSaveable(profile) { mutableIntStateOf(0) }
    // The row of the focused card, so a card that leaves its row (the Sport hero swapping its actions
    // while loading) hands focus to the same row and column, not to the page's first card.
    var selectedRow by rememberSaveable(profile) { mutableStateOf<String?>(null) }
    var pending by remember(profile) { mutableStateOf<String?>(null) }
    var movement by remember(profile) { mutableStateOf<Job?>(null) }
    val currentRows by rememberUpdatedState(rows)
    val currentRails by rememberUpdatedState(rails)
    val report by rememberUpdatedState(onEntry)
    var ownsFocus by remember(profile) { mutableStateOf(false) }
    var restoreRemoved by remember(profile) { mutableStateOf(false) }
    val firstKey = rows.firstOrNull { it.keys.isNotEmpty() }?.keys?.firstOrNull()
    fun move(target: String): Boolean {
        val row = currentRows.indexOfFirst { target in it.keys }
        if (row < 0) return false
        val targetRow = currentRows[row]
        val rail = currentRails[targetRow.id]
        val col = targetRow.keys.indexOf(target)
        pending = target; movement?.cancel()
        movement = scope.launch {
            // An already-composed card can accept focus immediately. The old unconditional
            // two-frame delay made every remote press feel sticky, even with no scrolling.
            var scrolled = false
            val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == row }
            // Beta 8 on the owner's TV: a row only scrolled when it stuck out, so the row above the chosen one
            // was often left cut through its posters. A new row now always lands at the top of the list.
            val newRow = currentRows.indexOfFirst { selected in it.keys } != row
            val atTop = list.firstVisibleItemIndex == row && list.firstVisibleItemScrollOffset == 0
            if (item == null || item.offset < list.layoutInfo.viewportStartOffset ||
                item.offset + item.size > list.layoutInfo.viewportEndOffset || (newRow && !atTop)) {
                list.scrollToItem(row)
                scrolled = true
            }
            rail?.let { rail ->
                val visible = rail.layoutInfo.visibleItemsInfo.firstOrNull { it.index == col }
                if (visible == null || visible.offset < rail.layoutInfo.viewportStartOffset ||
                    visible.offset + visible.size > rail.layoutInfo.viewportEndOffset) {
                    rail.scrollToItem(col)
                    scrolled = true
                }
            }
            // Lazy items created by scroll still need a layout frame before focus is safe.
            if (scrolled) repeat(2) { withFrameNanos { } }
            // A row that changes its cards while loading (the Sport hero: "Choose channel" becomes
            // "Watch match") must not drop the press: aim at the same row and column as it is now.
            fun current(): String? = if (currentRows.any { target in it.keys }) target
                else currentRows.firstOrNull { it.id == targetRow.id }?.keys?.let { keys -> keys.getOrNull(col.coerceIn(0, (keys.size - 1).coerceAtLeast(0))) }
            if (current() == null) { navLog("move $target: gone"); return@launch }
            val first = current()?.let { targets[it] }?.requestSafely() == true
            navLog("move $target -> ${current()} scrolled=$scrolled requested=$first")
            if (!first) {
                // A briefly detached target must not drop a remote press or steal focus
                // from a newer movement; cancellation of this Job aborts these retries.
                repeat(3) {
                    withFrameNanos { }
                    val now = current() ?: return@launch
                    if (targets[now]?.requestSafely() == true) { navLog("move $now: retry ok"); return@launch }
                }
            }
        }
        return true
    }
    DisposableEffect(profile, first) {
        report { val key = selected?.takeIf { id -> currentRows.any { id in it.keys } } ?: currentRows.firstOrNull { it.keys.isNotEmpty() }?.keys?.firstOrNull(); key?.let(::move) ?: false }
        onDispose { movement?.cancel(); report(null) }
    }
    SideEffect { targets.keys.retainAll(rows.flatMap { it.keys }.toSet()) }
    // Capture ownership before the commit disposes a removed card's focus target. Reading it
    // inside the effect is too late: the empty destination has already cleared focus by then.
    val committed = remember(profile) { CommittedRowsFocus(emptySet(), null, false) }
    val keys = rows.flatMap { it.keys }.toSet()
    val removedOwnedTarget = committed.owned && committed.selected in committed.keys && committed.selected !in keys
    SideEffect { committed.keys = keys; committed.selected = selected; committed.owned = ownsFocus }
    LaunchedEffect(rows, restoreRemoved) {
        if ((removedOwnedTarget || restoreRemoved) && rows.none { selected in it.keys }) {
            val sameRow = rows.firstOrNull { it.id == selectedRow }?.keys?.takeIf { it.isNotEmpty() }
                ?.let { keys -> keys[column.coerceIn(0, keys.lastIndex)] }
            val fallback = sameRow ?: rows.firstOrNull { it.keys.isNotEmpty() }?.keys?.firstOrNull()
            if (fallback != null) move(fallback) else onHeader()
            restoreRemoved = false
        }
    }
    val modifier = Modifier.onFocusChanged {
        if (!it.hasFocus && ownsFocus && currentRows.none { selected in it.keys }) restoreRemoved = true
        ownsFocus = it.hasFocus
    }.onPreviewKeyEvent { event ->
        val delta = when (event.key) { Key.DirectionUp -> -1; Key.DirectionDown -> 1; else -> 0 }
        val horizontal = when (event.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
        if (delta == 0 && horizontal == 0) false else {
            if (event.type == KeyEventType.KeyDown) {
                // Remote repeats can arrive before a lazy target accepts focus. Advance from
                // the last requested logical card while movement is active, not the old focus.
                val key = pending?.takeIf { movement?.isActive == true } ?: selected
                navLog("key ${event.key} from $key (selected=$selected pending=$pending)")
                val row = currentRows.firstOrNull { key in it.keys }
                if (delta != 0) {
                    val target = nativeRowTarget(currentRows, key, delta, column)
                    if (target != null) move(target) else if (delta < 0 && row == currentRows.firstOrNull { it.keys.isNotEmpty() }) { movement?.cancel(); onHeader() }
                } else if (row != null) {
                    val col = row.keys.indexOf(key) + horizontal
                    row.keys.getOrNull(col)?.let { column = col; move(it) }
                }
            }
            true
        }
    }
    val enterFirst: () -> Boolean = {
        currentRows.firstOrNull { it.keys.isNotEmpty() }?.keys?.firstOrNull()?.let { column = 0; move(it) } ?: false
    }
    return NativeRowsNavigation(list, rails, modifier, enterFirst) { id ->
        val requester = if (id == firstKey) first else targets.getOrPut(id) { FocusRequester() }
        targets[id] = requester
        Modifier.focusRequester(requester).onFocusChanged { if (it.isFocused) {
            // The focused card just left its row and the framework, not the remote, put focus here
            // (often the page's first card): hand it to the same row and column instead.
            val lost = selected?.takeIf { old -> old != id && currentRows.none { old in it.keys } }
            val sameRow = lost?.let { currentRows.firstOrNull { row -> row.id == selectedRow } }?.keys?.takeIf { it.isNotEmpty() }
                ?.let { keys -> keys[column.coerceIn(0, keys.lastIndex)] }
            if (sameRow != null && sameRow != id && movement?.isActive != true && currentRows.none { row -> row.id == selectedRow && id in row.keys }) {
                navLog("framework moved focus to $id after $lost left; back to $sameRow")
                move(sameRow)
                return@onFocusChanged
            }
            selected = id
            selectedRow = currentRows.firstOrNull { id in it.keys }?.id
            ownsFocus = true
            if (pending != id) column = currentRows.firstOrNull { id in it.keys }?.keys?.indexOf(id)?.coerceAtLeast(0) ?: 0
        } }
    }
}
