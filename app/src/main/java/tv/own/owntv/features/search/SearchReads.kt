package tv.own.owntv.features.search

import android.util.Log
import tv.own.owntv.core.coroutines.runCatchingCancellable

/**
 * One database read behind a Search list, with [fallback] when it fails.
 *
 * Search's lists are `stateIn(viewModelScope)` flows: an exception thrown inside one ends the
 * sharing coroutine with no handler, and the whole app goes down. A database that cannot be read
 * (a restore in progress, a corrupt file, a full disk) is reason enough to show an empty list, not
 * to crash the TV. Cancellation is still thrown on, so leaving Search stops the read.
 */
internal suspend fun <T> searchRead(what: String, fallback: T, log: (String, Throwable) -> Unit = ::logFailure, read: suspend () -> T): T =
    runCatchingCancellable { read() }.getOrElse { error ->
        log(what, error)
        fallback
    }

private fun logFailure(what: String, error: Throwable) {
    Log.w("SearchViewModel", "Search read failed: $what", error)
}
