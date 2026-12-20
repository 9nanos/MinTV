package tv.own.owntv.perf

import android.app.Activity
import android.view.ViewTreeObserver
import tv.own.owntv.core.util.Perf

/**
 * The first frames of a cold start (roadmap A2e): when the window first tries to draw
 * (`first-predraw`, also while the splash still vetoes the frame), when the splash lets go
 * (`splash-released`) and when the activity's own content is first drawn (`first-draw`, the frame
 * `am start -W` TotalTime waits for). One OwnTVPerf line each; the listeners remove themselves.
 */
object FirstFrameTimeline {
    @Volatile private var splashReleased = false

    fun install(activity: Activity) {
        val observer = activity.window.decorView.viewTreeObserver
        observer.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                Perf.stamp("first-predraw")
                activity.window.decorView.viewTreeObserver.removeOnPreDrawListener(this)
                return true
            }
        })
        observer.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
            private var done = false
            override fun onDraw() {
                if (done) return
                done = true
                Perf.stamp("first-draw")
                // Removing a draw listener inside onDraw is not allowed; post it.
                activity.window.decorView.post { activity.window.decorView.viewTreeObserver.removeOnDrawListener(this) }
            }
        })
    }

    /** Called from the splash keep-on-screen condition when it first answers "release". */
    fun splashReleased() {
        if (splashReleased) return
        splashReleased = true
        Perf.stamp("splash-released")
    }
}
