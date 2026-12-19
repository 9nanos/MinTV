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

/** Installer failures stay INSTALL, except a full disk while writing the session or a known updater problem. */
internal fun installFailureProblem(error: Throwable): MinTvUpdater.Problem = updateProblem(error).let {
    if (error is MinTvUpdater.UpdateError || it == MinTvUpdater.Problem.STORAGE) it else MinTvUpdater.Problem.INSTALL
}

/** How long a committed session may wait for the installer's first answer (confirmation or result). */
internal const val INSTALL_RESPONSE_TIMEOUT = 3 * 60_000L

/**
 * Remaining wait in ms for the installer to answer a committed session, or null when it should be given up:
 * timed out, no commit time recorded, or the clock moved backwards.
 */
internal fun installResponseWait(committedAt: Long, now: Long, timeout: Long = INSTALL_RESPONSE_TIMEOUT): Long? {
    val elapsed = now - committedAt
    return if (committedAt > 0 && elapsed in 0 until timeout) timeout - elapsed else null
}

/**
 * How long the installer's "confirm the install" screen stays on offer after the commit (B18). The
 * system drops a session nobody confirms, and a TV left on that screen overnight should not wake up
 * to an Install button that opens a dead session.
 */
internal const val CONFIRMATION_TIMEOUT = 60 * 60_000L

/**
 * Whether a stored confirmation can still be offered: the session still exists and it was committed
 * less than [timeout] ago. Without a commit time, or with a clock that moved backwards, it cannot.
 */
internal fun confirmationStillValid(sessionExists: Boolean, committedAt: Long, now: Long, timeout: Long = CONFIRMATION_TIMEOUT): Boolean {
    val elapsed = now - committedAt
    return sessionExists && committedAt > 0 && elapsed in 0 until timeout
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
