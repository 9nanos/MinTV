package tv.own.owntv.core.coroutines

import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler

/**
 * A [CoroutineExceptionHandler] that logs an uncaught failure under [tag] instead of letting it reach
 * the thread's uncaught-exception handler, which takes the whole process down.
 *
 * Meant for scopes whose jobs are independent fire-and-forget work (a settings write, an update
 * check): with a `SupervisorJob` the failing job ends, its siblings and the scope keep running, and
 * the next launch works as before. The handler is never called for a [kotlinx.coroutines.CancellationException],
 * so cancellation still stops the work silently.
 *
 * For a ViewModel use [loggingFailures], which adds this handler to `viewModelScope` (B16: the
 * former `logUncaught` was the same thing under a second name).
 */
fun loggingExceptionHandler(
    tag: String,
    message: String = UNCAUGHT_MESSAGE,
    log: (String, Throwable) -> Unit = { text, error -> Log.e(tag, text, error) },
): CoroutineExceptionHandler = CoroutineExceptionHandler { _, error -> log(message, error) }

private const val UNCAUGHT_MESSAGE = "Uncaught failure in background work"
