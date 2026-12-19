package tv.own.owntv.perf

import android.app.Activity
import android.os.Handler
import android.os.HandlerThread
import android.view.FrameMetrics
import android.view.Window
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
 * thread first goes idle or [MAX_MS] has passed, followed by one summary line. The first
 * [FRAMES] frames are also logged with their [FrameMetrics] phases, to tell composition, layout,
 * drawing and the wait for the render thread apart.
 */
object MainLooperTrace {
    const val EXTRA = "owntv.traceMain"
    private const val TAG = "OwnTVMain"
    private const val SLOW_MS = 16L
    private const val MAX_MS = 6_000L
    private const val FRAMES = 6

    fun startIfRequested(activity: Activity) {
        if (!activity.intent.getBooleanExtra(EXTRA, false)) return
        logFrames(activity.window)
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

    private fun logFrames(window: Window) {
        val thread = HandlerThread(TAG).apply { start() }
        var seen = 0
        window.addOnFrameMetricsAvailableListener(object : Window.OnFrameMetricsAvailableListener {
            override fun onFrameMetricsAvailable(w: Window, metrics: FrameMetrics, dropped: Int) {
                seen++
                fun ms(id: Int) = metrics.getMetric(id) / 1_000_000
                val gpu = if (android.os.Build.VERSION.SDK_INT >= 31) ms(FrameMetrics.GPU_DURATION) else -1L
                val first = metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME)
                val total = ms(FrameMetrics.TOTAL_DURATION)
                val delay = ms(FrameMetrics.UNKNOWN_DELAY_DURATION)
                val input = ms(FrameMetrics.INPUT_HANDLING_DURATION)
                val anim = ms(FrameMetrics.ANIMATION_DURATION)
                val layout = ms(FrameMetrics.LAYOUT_MEASURE_DURATION)
                val draw = ms(FrameMetrics.DRAW_DURATION)
                val sync = ms(FrameMetrics.SYNC_DURATION)
                val issue = ms(FrameMetrics.COMMAND_ISSUE_DURATION)
                val swap = ms(FrameMetrics.SWAP_BUFFERS_DURATION)
                Log.d(TAG, "frame $seen first=$first total=$total delay=$delay input=$input anim=$anim layout=$layout draw=$draw sync=$sync issue=$issue swap=$swap gpu=$gpu")
                if (seen >= FRAMES) {
                    window.removeOnFrameMetricsAvailableListener(this)
                    thread.quitSafely()
                }
            }
        }, Handler(thread.looper))
    }

    /** ">>>>> Dispatching to Handler (x) {hash} callback: what" → "Handler (x) callback: what", hashes dropped. */
    internal fun describe(line: String): String =
        line.removePrefix(">>>>> Dispatching to ").replace(Regex("\\{[0-9a-f]+\\}|@[0-9a-f]+"), "").trim()
}
