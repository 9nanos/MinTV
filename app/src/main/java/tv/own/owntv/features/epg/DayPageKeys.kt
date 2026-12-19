package tv.own.owntv.features.epg

/** The remote keys the programme day page reacts to. */
internal enum class DayPageKey { BACK, OK, UP, DOWN, LEFT, RIGHT }

/**
 * Where the remote is on the programme day page: the days panel, a programme in the list, or the
 * open programme's buttons. [day] is the shown day, an entry of the page's day order.
 */
internal data class DayPageCursor(
    val onDays: Boolean,
    val inActions: Boolean,
    val index: Int,
    val action: Int,
    val day: Int,
)

/** What a key asks of the page besides moving the cursor. */
internal sealed interface DayPageEffect {
    data object None : DayPageEffect
    data object Dismiss : DayPageEffect
    data class Run(val action: Int) : DayPageEffect
}

/**
 * One key press on the programme day page, as pure state (roadmap E8: Back is testable without a
 * device). Back steps out one level: the buttons → the programme, and from the list or the days
 * the page closes, so the guide gets its focus back on the cell that opened it.
 */
internal fun dayPageKey(
    c: DayPageCursor,
    key: DayPageKey,
    listSize: Int,
    actionCount: Int,
    dayOrder: List<Int>,
): Pair<DayPageCursor, DayPageEffect> {
    val none = DayPageEffect.None
    return when (key) {
        DayPageKey.BACK -> if (c.inActions) c.copy(inActions = false) to none else c to DayPageEffect.Dismiss
        DayPageKey.OK -> when {
            c.onDays -> (if (listSize > 0) c.copy(onDays = false) else c) to none
            !c.inActions -> (if (listSize > 0 && actionCount > 0) c.copy(inActions = true, action = 0) else c) to none
            else -> c to DayPageEffect.Run(c.action)
        }
        DayPageKey.UP -> when {
            c.inActions -> c.copy(inActions = false)
            c.onDays -> dayOrder.getOrNull(dayOrder.indexOf(c.day) - 1)?.let { c.copy(day = it) } ?: c
            else -> c.copy(index = (c.index - 1).coerceAtLeast(0))
        } to none
        DayPageKey.DOWN -> when {
            c.inActions -> c.copy(inActions = false)
            c.onDays -> dayOrder.getOrNull(dayOrder.indexOf(c.day) + 1)?.let { c.copy(day = it) } ?: c
            else -> c.copy(index = (c.index + 1).coerceAtMost((listSize - 1).coerceAtLeast(0)))
        } to none
        // Physical keys, as the guide's timeline: the days panel is always on the left, the programmes on the right.
        DayPageKey.RIGHT -> when {
            c.onDays -> if (listSize > 0) c.copy(onDays = false) else c
            !c.inActions -> if (listSize > 0 && actionCount > 0) c.copy(inActions = true, action = 0) else c
            else -> c.copy(action = (c.action + 1).coerceAtMost(actionCount - 1))
        } to none
        DayPageKey.LEFT -> when {
            c.inActions -> if (c.action == 0) c.copy(inActions = false) else c.copy(action = c.action - 1)
            !c.onDays -> c.copy(onDays = true)
            else -> c
        } to none
    }
}
