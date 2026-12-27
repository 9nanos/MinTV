package tv.own.owntv.core.coroutines

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob

/**
 * B35: the coroutine scope for a composable's own work (a button that saves a setting, a dialog that
 * writes to the database). Use this instead of `rememberCoroutineScope()`.
 *
 * A settings write can throw (`IOException` from DataStore when the file cannot be written, a full
 * disk), and so can a database write. In a plain `rememberCoroutineScope().launch { … }` that exception
 * reaches the composition and closes the app, and the scope is dead for every later press. Here each
 * launch is supervised and its failure is logged under [tag]: the press does nothing visible, the app
 * stays up, and the next press works.
 *
 * Leaving the composition still cancels the work, as with `rememberCoroutineScope()`: the supervisor is
 * a child of the composition's job. Cancellation is never logged.
 */
@Composable
fun rememberScreenScope(tag: String): CoroutineScope {
    val scope = rememberCoroutineScope()
    return remember(scope, tag) { screenScope(scope, tag) }
}

/** [rememberScreenScope]'s scope around [parent]; separate so it can be tested without a composition. */
fun screenScope(
    parent: CoroutineScope,
    tag: String,
    log: (String, Throwable) -> Unit = { message, error -> android.util.Log.e(tag, message, error) },
): CoroutineScope = CoroutineScope(
    parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]) + loggingExceptionHandler(tag, SCREEN_FAILURE, log),
)

private const val SCREEN_FAILURE = "Screen work failed; the app stays up"
