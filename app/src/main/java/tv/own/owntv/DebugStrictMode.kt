package tv.own.owntv

import android.os.StrictMode

/**
 * Developer-build StrictMode: flags disk and network work on the main thread, leaked closeables and
 * leaked activities. Penalty is log only (`adb logcat -s StrictMode`), never death, so debug builds
 * and CI emulator tests keep running. Only reached when [BuildConfig.STRICT_MODE] is true, which the
 * build sets for standardDebug and x86_64Debug alone (not qaDebug, which CI times, nor any release).
 */
internal object DebugStrictMode {
    fun install() {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build(),
        )
    }
}
