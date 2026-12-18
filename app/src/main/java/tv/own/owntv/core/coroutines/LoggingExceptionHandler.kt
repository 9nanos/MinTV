package tv.own.owntv.core.coroutines

import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.plus

/**
 * A [CoroutineExceptionHandler] that logs an uncaught failure under [tag] instead of letting it reach
 * the thread's uncaught-exception handler, which takes the whole process down.
 *
 * Meant for scopes whose jobs are independent fire-and-forget work (a settings write, an update
 * check): with a `SupervisorJob` the failing job ends, its siblings and the scope keep running, and
 * the next launch works as before. The handler is never called for a [kotlinx.coroutines.CancellationException],
 * so cancellation still stops the work silently.
 */
fun loggingExceptionHandler(
    tag: String,
    log: (String, Throwable) -> Unit = { message, error -> Log.e(tag, message, error) },
): CoroutineExceptionHandler = CoroutineExceptionHandler { _, error -> log(UNCAUGHT_MESSAGE, error) }

private const val UNCAUGHT_MESSAGE = "Uncaught failure in background work"

/**
 * This scope with [loggingExceptionHandler] added: same job (so it is cancelled together with this
 * scope, e.g. `viewModelScope` in `onCleared`) and same dispatcher, but a failure in a coroutine
 * launched from it is logged instead of crashing the app.
 */
fun CoroutineScope.logUncaught(
    tag: String,
    log: (String, Throwable) -> Unit = { message, error -> Log.e(tag, message, error) },
): CoroutineScope = this + loggingExceptionHandler(tag, log)
