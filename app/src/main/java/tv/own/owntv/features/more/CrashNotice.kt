package tv.own.owntv.features.more

import android.content.Context

/**
 * Says once, at the next start, that the app went down, and points at *More → Error log*.
 *
 * The crash row in the error log only helps someone who goes looking for it; a viewer whose app
 * quietly restarted never does. The notice is a toast, so it never takes D-pad focus and goes away
 * by itself, and it is shown once per crash: the crash's own "Crashed <stamp> on thread …" line is
 * remembered as seen, so the next start stays quiet even if the viewer never opens the error log.
 */
internal object CrashNotice {

    private const val STORE = "mintv-crash-notice"
    private const val SEEN = "seen"

    /** How long after the first frame the check waits, so it never competes with startup work. */
    const val DELAY_AFTER_FIRST_FRAME_MS = 4_000L

    /** How long the notice stays up: longer than a plain toast, it is a sentence to read. */
    const val SHOW_MS = 6_000L

    /**
     * The key of the crash in [crashText] that has not been shown yet, or null when there is no
     * crash, it cannot be recognised, or [seenKey] says it was already shown.
     */
    fun unseenKey(crashText: String?, seenKey: String?): String? {
        if (crashText.isNullOrBlank()) return null
        val key = crashText.lineSequence().map { it.trim() }.firstOrNull { CRASHED_LINE.containsMatchIn(it) } ?: return null
        return key.takeIf { it != seenKey }
    }

    /**
     * True when there is a crash the viewer has not been told about; marks it as told. Reads a
     * file and preferences, so call it off the main thread.
     */
    fun takeUnseen(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(STORE, Context.MODE_PRIVATE)
        val key = unseenKey(tv.own.owntv.core.util.CrashRecorder.read(context), prefs.getString(SEEN, null)) ?: return false
        prefs.edit().putString(SEEN, key).apply()
        return true
    }
}
