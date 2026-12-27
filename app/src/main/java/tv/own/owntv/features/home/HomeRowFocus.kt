package tv.own.owntv.features.home

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue

/**
 * Roadmap A5b: which card of a Home row had focus last. ◀▶ inside a row only writes [focused], a plain
 * field, so stepping along a rail does not recompose Home. [entry] is snapshot state, read in composition
 * to place the row's entry FocusRequester, and catches up with [focused] when focus leaves the row
 * ([commit]) or Home is entered again. The saved value is [focused], so leaving for the player keeps the
 * last card even when the row never saw focus leave.
 */
@Stable
internal class RowFocusMemory(initial: String?) {
    var focused: String? = initial
        private set
    var entry: String? by mutableStateOf(initial)
        private set

    fun focus(key: String) { focused = key }

    /** @return true when the entry card moved, so the caller must let a frame pass before requesting focus. */
    fun commit(): Boolean {
        val moved = entry != focused
        entry = focused
        return moved
    }

    fun set(key: String?) { focused = key; entry = key }

    /** The row's cards changed: both keys move to a card that still exists (the neighbour of a removed one). */
    fun follow(previous: List<String>, current: List<String>) {
        focused = smartFocusKey(focused, previous, current)
        entry = smartFocusKey(entry, previous, current)
    }

    companion object {
        val Saver = Saver<RowFocusMemory, String>(save = { it.focused }, restore = { RowFocusMemory(it) })
    }
}
