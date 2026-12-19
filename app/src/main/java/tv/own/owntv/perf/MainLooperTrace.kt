package tv.own.owntv.perf

import android.content.Intent
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.util.Printer

/**
 * Diagnostics for roadmap A2d: what keeps the main thread busy during a cold start. Off unless the
 * launch intent carries [EXTRA] (`am start --ez owntv.traceMain true`, used by Startup A/B's extra
 * trace launches). Then every main-thread message that runs for [SLOW_MS] or longer is logged under
 * the OwnTVMain tag as `@<ms since process start> +<duration> <handler/callback>`, until the main
 * thread first goes idle or [MAX_MS] has passed, followed by one summary line.
 */
object MainLooperTrace {
    const val EXTRA = "owntv.traceMain"
    private const val TAG = "OwnTVMain"
    private const val SLOW_MS = 16L
    private const val MAX_MS = 6_000L

    fun startIfRequested(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA, false) != true) return
        val looper = Looper.getMainLooper()
        val t0 = Process.getStartElapsedRealtime()
        val begin = SystemClock.elapsedRealtime()
        var startedAt = 0L
        var current = ""
        var slowCount = 0
        var slowTotal = 0L
        var all = 0
        var stopped = false
        fun stop(reason: String) {
            if (stopped) return
            stopped = true
            looper.setMessageLogging(null)
            Log.d(TAG, "summary $reason @${SystemClock.elapsedRealtime() - t0}ms messages=$all slow=$slowCount slowTotal=${slowTotal}ms")
        }
        looper.setMessageLogging(Printer { line ->
            val now = SystemClock.elapsedRealtime()
            if (line.startsWith(">>>>>")) {
                startedAt = now
                current = line
            } else if (line.startsWith("<<<<<") && startedAt != 0L) {
                all++
                val dur = now - startedAt
                if (dur >= SLOW_MS) {
                    slowCount++
                    slowTotal += dur
                    Log.d(TAG, "@${startedAt - t0}ms +${dur}ms ${describe(current)}")
                }
                startedAt = 0L
                if (now - begin > MAX_MS) stop("timeout")
            }
        })
        looper.queue.addIdleHandler { stop("idle"); false }
    }

    /** ">>>>> Dispatching to Handler (x) {hash} callback: what" → "Handler (x) callback: what", hashes dropped. */
    internal fun describe(line: String): String =
        line.removePrefix(">>>>> Dispatching to ").replace(Regex("\\{[0-9a-f]+\\}|@[0-9a-f]+"), "").trim()
}
