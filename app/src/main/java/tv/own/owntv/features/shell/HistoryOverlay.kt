package tv.own.owntv.features.shell

/**
 * What the player's "recently watched" side list shows (E1d part 3). Before, an empty or failed read
 * opened nothing at all, but the player controls still went inert for the invisible list: the remote
 * seemed dead and Back left the player.
 */
internal enum class HistoryOverlay { NONE, LIST, EMPTY, READ_FAILED }

/**
 * [open] is the list asked for on a live channel; [read] is null while the first read runs, otherwise
 * the channel count it found, or -1 when it failed.
 */
internal fun historyOverlay(open: Boolean, read: Int?): HistoryOverlay = when {
    !open || read == null -> HistoryOverlay.NONE
    read < 0 -> HistoryOverlay.READ_FAILED
    read == 0 -> HistoryOverlay.EMPTY
    else -> HistoryOverlay.LIST
}
