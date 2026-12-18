package tv.own.owntv.perf

import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log

/**
 * The part of a cold start that happens before `OwnTVApp.onCreate` (roadmap A2c): process start,
 * `attachBaseContext` (the locale read) and the ContentProviders / androidx.startup that run between
 * `attachBaseContext` and `onCreate`. Logged under the OwnTVPerf tag as negative offsets from
 * `onCreate`, so Startup A/B puts them on the same timeline as the `Perf.stamp` labels.
 */
object PreOnCreateTimeline {
    private const val TAG = "OwnTVPerf"

    @Volatile private var attachStartedAt = 0L
    @Volatile private var attachEndedAt = 0L

    fun attachStarted() { attachStartedAt = SystemClock.elapsedRealtime() }

    fun attachEnded() { attachEndedAt = SystemClock.elapsedRealtime() }

    /** Call right after `Perf.begin()`; one log line per label. */
    fun log() {
        val onCreateAt = SystemClock.elapsedRealtime()
        val requested = if (Build.VERSION.SDK_INT >= 33) Process.getStartRequestedElapsedRealtime() else 0L
        for (line in lines(onCreateAt, requested, Process.getStartElapsedRealtime(), attachStartedAt, attachEndedAt)) {
            Log.d(TAG, line)
        }
    }

    /** Pure formatting, testable without Android. A time of 0 (unknown) gives no line. */
    internal fun lines(
        onCreateAt: Long,
        processRequestedAt: Long,
        processStartedAt: Long,
        attachStartedAt: Long,
        attachEndedAt: Long,
    ): List<String> = listOf(
        "process-requested" to processRequestedAt,
        "process-start" to processStartedAt,
        "attach-base-context" to attachStartedAt,
        "providers-start" to attachEndedAt,
    ).filter { (_, at) -> at > 0L && at <= onCreateAt }
        .map { (label, at) -> "$label @${at - onCreateAt}ms" }
}
