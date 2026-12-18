package tv.own.owntv.features.update

import java.io.IOException
import kotlinx.coroutines.CancellationException

/**
 * Error-to-state policy for the updater: any unexpected failure ends in a retryable state, never in a
 * busy one. Cancellation (and leaving the foreground) returns to [resting] without claiming an error.
 */
internal fun updateStateAfterError(error: Throwable, foreground: Boolean, resting: MinTvUpdater.State,
    problem: MinTvUpdater.Problem = updateProblem(error)): MinTvUpdater.State =
    if (error is CancellationException || !foreground) resting else MinTvUpdater.State.Failed(problem)

internal fun updateProblem(error: Throwable): MinTvUpdater.Problem = when {
    error is MinTvUpdater.UpdateError -> error.problem
    outOfSpace(error) -> MinTvUpdater.Problem.STORAGE
    error is IOException -> MinTvUpdater.Problem.NETWORK
    else -> MinTvUpdater.Problem.INVALID
}

/** A full disk surfaces as a plain IOException (ENOSPC); report it as storage, not as a network failure. */
private fun outOfSpace(error: Throwable): Boolean = generateSequence(error) { it.cause }.take(8).any {
    val message = it.message.orEmpty()
    message.contains("ENOSPC") || message.contains("No space left", ignoreCase = true)
}

/** Ordinary exceptions are fully handled by the state change; VM errors and cancellation still propagate. */
internal fun rethrowAfterUpdateError(error: Throwable) {
    if (error is CancellationException || error !is Exception) throw error
}
