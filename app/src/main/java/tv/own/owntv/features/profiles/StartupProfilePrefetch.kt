package tv.own.owntv.features.profiles

import android.os.SystemClock
import tv.own.owntv.core.database.entity.ProfileEntity

/**
 * The launch decision's two inputs — the stored active profile id and Room's profile list — read on an
 * IO thread from `Application.onCreate`, so the first composition can start with them instead of waiting
 * for its ViewModels' own first emissions (roadmap A2b, `docs/performance/startup-map.md`).
 *
 * Only a seed: the ViewModels still collect the real flows, which replace it at once. It is handed out
 * once, and only while fresh, so a later Activity (or one started long after the process) never starts
 * from an old list.
 */
internal class StartupSeed<T : Any>(
    private val maxAgeMs: Long = MAX_AGE_MS,
    private val clock: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private var value: T? = null
    private var at = 0L

    @Synchronized
    fun offer(v: T) {
        value = v
        at = clock()
    }

    /** The value, if one was offered within [maxAgeMs]; cleared either way. */
    @Synchronized
    fun take(): T? {
        val v = value
        value = null
        return v?.takeIf { clock() - at <= maxAgeMs }
    }

    private companion object {
        const val MAX_AGE_MS = 5_000L
    }
}

internal object StartupProfilePrefetch {
    val activeProfileId = StartupSeed<Long>()
    val profiles = StartupSeed<List<ProfileEntity>>()
}
