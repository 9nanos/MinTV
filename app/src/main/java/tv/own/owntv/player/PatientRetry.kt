package tv.own.owntv.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.first

/**
 * "Kanalen ger aldrig upp" (B30). The live engine gives up after its reconnect ladder (~2 minutes or 8
 * attempts) and leaves an error with a Retry button on screen. A channel that is down at the provider
 * usually comes back by itself, and the viewer should not have to stand guard with the remote.
 *
 * So instead of the error, the HUD shows a calm sign with the time of the next attempt and presses Retry
 * by itself, at growing intervals, until the channel plays again or the viewer switches channel. Each
 * attempt reopens the one stream this player already had: it never opens a second connection, so the
 * provider's limit on simultaneous connections is the same as while the channel played.
 *
 * Only failures that can pass by themselves keep trying. A recording that holds the account's only
 * stream (see [RecordingConflict]), a decoder that cannot play the format or a broken file would fail
 * the same way on every attempt, and keep their own error screen.
 *
 * Pure: the clock and the time since the last key press are passed in, so the schedule is unit-testable.
 */
internal object PatientRetry {
    /** The schedule while someone is using the remote: a first quick look, then twice a minute. */
    private val ACTIVE_DELAYS_MS = longArrayOf(15_000L, 30_000L)

    /** About once a minute once the remote has been left alone this long: the viewer may have walked away. */
    const val IDLE_AFTER_MS = 10 * 60_000L
    const val IDLE_DELAY_MS = 60_000L

    /** After this long, a channel the provider reports as missing is probably gone for good, and the sign says so. */
    const val GONE_AFTER_MS = 30 * 60_000L

    /** Whether [failure] on a live channel is one that MinTV keeps retrying by itself. */
    fun keepsTrying(failure: PlaybackFailure?, isLive: Boolean): Boolean = isLive && when (failure) {
        PlaybackFailure.LostConnection,
        PlaybackFailure.NoInternet,
        PlaybackFailure.Channel,
        PlaybackFailure.NotStreaming,
        PlaybackFailure.StreamLink,
        PlaybackFailure.MpvStreamNeverStarted,
        is PlaybackFailure.StreamUnavailable,
        -> true
        else -> false
    }

    /**
     * How long to wait before automatic attempt [attempt] (1-based). [sinceLastKeyMs] is the time since the
     * viewer last pressed a key on the remote.
     */
    fun delayMs(attempt: Int, sinceLastKeyMs: Long, seemsGone: Boolean = false): Long {
        if (seemsGone || sinceLastKeyMs >= IDLE_AFTER_MS) return IDLE_DELAY_MS
        return ACTIVE_DELAYS_MS[(attempt - 1).coerceIn(0, ACTIVE_DELAYS_MS.lastIndex)]
    }

    /**
     * Whether a channel that has failed with [failure] for [outageMs] seems to be gone for good: the provider
     * says the channel or stream does not exist, and has kept saying so for [GONE_AFTER_MS]. The sign then
     * says it plainly instead of promising a quick comeback, while MinTV still tries once a minute.
     * A lost connection or a missing network is never "gone": that is the line or the box, not the channel.
     */
    fun seemsGone(failure: PlaybackFailure?, outageMs: Long): Boolean = outageMs >= GONE_AFTER_MS && when (failure) {
        PlaybackFailure.Channel, is PlaybackFailure.StreamUnavailable -> true
        else -> false
    }
}

/** The calm sign's state: when the next automatic attempt starts ([nextAtWallMs], wall clock), or that one is running. */
internal data class PatientWait(val nextAtWallMs: Long, val trying: Boolean = false, val seemsGone: Boolean = false)

/**
 * Runs [PatientRetry] for the HUD: while [failure] is one that keeps trying, waits the scheduled time and
 * calls [retry], over and over, until the channel plays ([isPlaying]) or the viewer switches channel
 * ([channelKey] changes). Returns what the calm sign shows (its wait is null when there is nothing to wait for).
 * [lastKeyAtMs] is read on each attempt (elapsedRealtime of the latest key press), so a key press never
 * recomposes anything.
 */
@androidx.compose.runtime.Composable
internal fun rememberPatientWait(
    failure: PlaybackFailure?,
    isLive: Boolean,
    isPlaying: Boolean,
    channelKey: Any?,
    lastKeyAtMs: () -> Long,
    retry: () -> Unit,
): PatientRetryHandle {
    // "Try now" on the sign: ends the current wait early instead of starting a second, overlapping attempt.
    val nudge = androidx.compose.runtime.remember(channelKey) { kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED) }
    var wait by androidx.compose.runtime.remember(channelKey) { androidx.compose.runtime.mutableStateOf<PatientWait?>(null) }
    val currentFailure by androidx.compose.runtime.rememberUpdatedState(failure)
    val currentRetry by androidx.compose.runtime.rememberUpdatedState(retry)
    // The picture is back: the sign goes, and the next outage starts the schedule from the beginning.
    androidx.compose.runtime.LaunchedEffect(isPlaying, channelKey) { if (isPlaying) wait = null }
    androidx.compose.runtime.LaunchedEffect(channelKey, isLive) {
        var attempt = 0
        var outageSinceMs = 0L
        while (true) {
            androidx.compose.runtime.snapshotFlow { currentFailure }
                .first { PatientRetry.keepsTrying(it, isLive) }
            val now = android.os.SystemClock.elapsedRealtime()
            if (wait == null) { attempt = 0; outageSinceMs = now } // played in between: a new outage
            attempt++
            val gone = PatientRetry.seemsGone(currentFailure, now - outageSinceMs)
            val delayMs = PatientRetry.delayMs(attempt, now - lastKeyAtMs(), seemsGone = gone)
            wait = PatientWait(nextAtWallMs = System.currentTimeMillis() + delayMs, seemsGone = gone)
            android.util.Log.i(PATIENT_TAG, "attempt $attempt in ${delayMs / 1000}s")
            kotlinx.coroutines.withTimeoutOrNull(delayMs) { nudge.receive() }
            // Someone else may already be retrying: both engines reconnect by themselves when the network
            // comes back, and the reserve stream (F3) or StallWatch may have tuned another version. A
            // second retry on top would restart their attempt, so only retry a failure that is still up.
            if (!PatientRetry.keepsTrying(currentFailure, isLive)) continue
            wait = wait?.copy(trying = true)
            currentRetry()
            // Give the engine a moment to take the failure away; a retry that fails at once leaves the same
            // failure up, and the loop schedules the next attempt from it.
            kotlinx.coroutines.withTimeoutOrNull(RETRY_SETTLE_MS) {
                androidx.compose.runtime.snapshotFlow { currentFailure }.first { it == null }
            }
        }
    }
    return PatientRetryHandle(wait) { nudge.trySend(Unit) }
}

/** What [rememberPatientWait] gives the HUD: the sign's state (null = no sign) and its "Try now". */
internal class PatientRetryHandle(val wait: PatientWait?, val retryNow: () -> Unit)

private const val RETRY_SETTLE_MS = 3_000L
private const val PATIENT_TAG = "PatientRetry"
