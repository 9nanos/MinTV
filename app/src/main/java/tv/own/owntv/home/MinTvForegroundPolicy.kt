package tv.own.owntv.home

/** Android delivers onNewIntent before onResume; decide restoration only after that delivery. */
class MinTvForegroundPolicy(
    private val discardRestore: () -> Unit,
    private val restore: () -> Unit,
) {
    private var normalEntry = true // a newly created Activity must not autoplay an old session

    fun onNormalAppEntry() { normalEntry = true }

    fun onResume(allowFullscreenResume: Boolean) {
        if (normalEntry || !allowFullscreenResume) {
            normalEntry = false
            discardRestore()
        } else {
            restore() // returning from another app/screensaver retains the existing fullscreen policy
        }
    }

    /**
     * The set was switched off and on while the activity stayed resumed (only the HDMI/audio output went
     * away), so no onResume follows. Without this the engines stayed in their "app hidden" state and no
     * channel would open until the user left the app and came back.
     */
    fun onOutputReturned(resumed: Boolean, allowFullscreenResume: Boolean) {
        if (resumed) onResume(allowFullscreenResume)
    }
}
