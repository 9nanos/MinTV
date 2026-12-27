package tv.own.owntv.perf

import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import java.util.concurrent.ConcurrentHashMap

/**
 * Waits after the start: the time from the remote's key press to a screen's content, logged once per
 * process and screen as `OwnTVPerf: wait-<screen> <ms>ms` (Startup A/B reads these lines). The key's
 * own event time is the start, so input dispatch and the first frame of the content are included.
 * One timestamp per key and one log line per screen and process: nothing else is kept or sent.
 */
internal object WaitTiming {
    @Volatile private var lastKeyAt = 0L
    private val reported = ConcurrentHashMap.newKeySet<String>()

    /** [eventTime] is the key event's own time (uptime ms), from the window's key dispatch. */
    fun keyDown(eventTime: Long) { lastKeyAt = eventTime }

    /** Diagnosis: a step inside a wait, in ms after the last key (every call). */
    fun mark(step: String) {
        val key = lastKeyAt
        if (key > 0L) Log.d("OwnTVPerf", "wait-mark $step ${SystemClock.uptimeMillis() - key}ms")
    }

    fun ready(screen: String) {
        val key = lastKeyAt
        if (key <= 0L || !reported.add(screen)) return
        Log.d("OwnTVPerf", "wait-$screen ${SystemClock.uptimeMillis() - key}ms")
    }
}

/** Reports [screen] as ready after the first frame that composed with [ready] true. */
@Composable
internal fun ReportWaitReady(screen: String, ready: Boolean) {
    if (!ready) return
    LaunchedEffect(Unit) {
        withFrameNanos { }
        WaitTiming.ready(screen)
    }
}
