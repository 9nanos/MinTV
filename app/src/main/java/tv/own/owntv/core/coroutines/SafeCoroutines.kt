package tv.own.owntv.core.coroutines

import android.util.Log
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * [runCatching] for coroutine code: failures become a [Result], but a [CancellationException] is
 * always thrown on. Plain `runCatching` swallows cancellation, so a screen that is closing keeps
 * running its work and can write an error state for a job nobody waits for any more.
 *
 * Only [Exception]s are caught; an [Error] (out of memory, a broken class path) is not recoverable
 * by showing an error state and still reaches the crash handler.
 */
inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (e: Exception) {
    Result.failure(e)
}

/**
 * [launch] for work that reaches the network, Core or the database from a ViewModel.
 *
 * An exception left uncaught in `viewModelScope.launch` goes to the thread's uncaught-exception
 * handler and takes the whole app down; here it is logged under [tag] and handed to [onError], which
 * puts the screen in its error state. Cancellation is never caught: leaving the screen still stops
 * the work, and [onError] is not called for it.
 */
fun CoroutineScope.launchCatching(
    tag: String,
    context: CoroutineContext = EmptyCoroutineContext,
    onError: (Exception) -> Unit = {},
    block: suspend CoroutineScope.() -> Unit,
): Job = launch(context) {
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (e: Exception) {
        Log.w(tag, "Background work failed", e)
        onError(e)
    }
}
