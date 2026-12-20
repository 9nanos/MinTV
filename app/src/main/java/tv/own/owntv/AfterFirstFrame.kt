package tv.own.owntv

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewTreeObserver

/**
 * Runs [block] once on the main thread, right after the first activity has drawn its first real frame
 * (the launch splash holds drawing back until the start-up screen is ready, so that is the frame the
 * user sees). Work that the first screen does not need waits here instead of in `Application.onCreate`.
 *
 * A process started without any activity (a worker, a receiver) never draws: [fallbackMs] after this
 * call the block runs anyway, so nothing that used to start with the process is lost.
 */
internal fun Application.runAfterFirstFrame(fallbackMs: Long, block: () -> Unit) {
    val handler = Handler(Looper.getMainLooper())
    var done = false
    lateinit var callbacks: Application.ActivityLifecycleCallbacks
    fun runOnce() {
        if (done) return
        done = true
        unregisterActivityLifecycleCallbacks(callbacks)
        block()
    }
    handler.postDelayed({ runOnce() }, fallbackMs)
    callbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            val observer = activity.window?.decorView?.viewTreeObserver ?: return
            val listener = object : ViewTreeObserver.OnDrawListener {
                override fun onDraw() {
                    // A draw listener may not remove itself during the draw, and the work belongs after
                    // the frame anyway: both happen on the next main-thread turn.
                    handler.post {
                        if (observer.isAlive) observer.removeOnDrawListener(this)
                        runOnce()
                    }
                }
            }
            observer.addOnDrawListener(listener)
        }

        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }
    registerActivityLifecycleCallbacks(callbacks)
}
