package tv.own.owntv.core.coroutines

import android.util.Log
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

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
 * E1d: a read for a screen that tells a failure apart from an empty answer. Null when [read] threw, so the
 * screen can say "couldn't be read" and offer "Try again" instead of showing an empty list as if nothing
 * existed. Cancellation (the screen closed) is thrown on and still stops the read.
 */
suspend fun <T : Any> readOrNull(read: suspend () -> T): T? = try {
    read()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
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

/**
 * This scope (a ViewModel's `viewModelScope`) with a [CoroutineExceptionHandler] that logs under
 * [tag]: for a ViewModel with many small launches (a settings write, a Room update, a provider call)
 * where wrapping each one in [launchCatching] adds nothing, because there is no error state to show.
 * An exception left uncaught in such a launch otherwise reaches the thread's uncaught-exception
 * handler and takes the whole app down.
 *
 * Same job and dispatcher as this scope, so leaving the screen still cancels the work. With the
 * `SupervisorJob` of `viewModelScope` only the failing coroutine ends; its siblings and the next
 * launch work as before. The handler never sees a [CancellationException]. Where a failure has to
 * reach the screen (a spinner to stop), catch it in the launch itself, as [launchCatching] does.
 */
fun CoroutineScope.loggingFailures(
    tag: String,
    log: (String, Throwable) -> Unit = { message, error -> Log.e(tag, message, error) },
): CoroutineScope = this + loggingExceptionHandler(tag, UNCAUGHT_FAILURE, log)

private const val UNCAUGHT_FAILURE = "Uncaught failure in screen work"

/**
 * A flow a screen collects straight from the database or settings (`collectAsStateWithLifecycle` in a
 * composable): a read that throws is logged under [tag] and the flow ends, so the screen keeps its
 * last or initial value. Without it the exception reaches the composition's effect and closes the
 * app (B28). Cancellation is not caught.
 */
fun <T> Flow<T>.loggingReadFailures(
    tag: String,
    log: (String, Throwable) -> Unit = { message, error -> Log.e(tag, message, error) },
): Flow<T> = catch { error -> log(READ_FAILURE, error) }

private const val READ_FAILURE = "Read failed; the screen keeps what it showed"
