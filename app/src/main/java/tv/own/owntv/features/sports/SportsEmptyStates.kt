package tv.own.owntv.features.sports

import tv.own.owntv.core.sports.SportsBoard

/** What the Scores tab shows in place of its rows (roadmap B24b). */
internal enum class ScoresEmpty { NONE, NOTHING, UNREACHABLE }

/**
 * [nothing]: no live, soon or on-now rows pass the filter. Unreachable is when a feed failed and the board
 * has nothing saved for today; it stays up while a retry rebuilds, so focus stays on its "Try again" button.
 * Otherwise a rebuild hides the empty note (the rows are on their way).
 */
internal fun scoresEmpty(board: SportsBoard, nothing: Boolean, rebuilding: Boolean): ScoresEmpty = when {
    !nothing -> ScoresEmpty.NONE
    board.failing.isNotEmpty() && board.today.isEmpty() -> ScoresEmpty.UNREACHABLE
    rebuilding -> ScoresEmpty.NONE
    else -> ScoresEmpty.NOTHING
}
