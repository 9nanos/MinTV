package tv.own.owntv.features.discovery

import android.content.Context
import tv.own.owntv.core.metadata.MetadataType

/**
 * Veckan i din katalog (ROADMAP C12), first part: "Nytt sedan sist" shows what the provider added since the
 * profile's previous visit to Film or Serier. A visit ends after six hours away, so browsing back and forth in
 * one evening keeps the same row instead of emptying it. Device-local; nothing leaves the TV.
 */
internal data class VisitWindow(val since: Long?, val lastOpen: Long) {
    companion object {
        const val NEW_VISIT_AFTER_MS = 6L * 60 * 60_000
        fun advance(previous: VisitWindow?, now: Long): VisitWindow = when {
            previous == null -> VisitWindow(null, now)
            now - previous.lastOpen >= NEW_VISIT_AFTER_MS -> VisitWindow(previous.lastOpen, now)
            else -> previous.copy(lastOpen = maxOf(previous.lastOpen, now))
        }
        /** Providers send addedAt in seconds or millis; compare in millis. */
        fun millis(addedAt: Long): Long = if (addedAt < 100_000_000_000L) addedAt * 1000 else addedAt
    }
}

internal class VisitStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("mintv_visits", Context.MODE_PRIVATE)
    private fun key(profile: Long, type: MetadataType) = "p${profile}_${type.name}"
    /** Advances and stores the profile's visit window for this tab, returning the window to show. */
    fun visit(profile: Long, type: MetadataType, now: Long): VisitWindow {
        val k = key(profile, type)
        val previous = prefs.getLong("${k}_open", 0L).takeIf { it > 0 }?.let { VisitWindow(prefs.getLong("${k}_since", 0L).takeIf { s -> s > 0 }, it) }
        val next = VisitWindow.advance(previous, now)
        prefs.edit().putLong("${k}_open", next.lastOpen).putLong("${k}_since", next.since ?: 0L).apply()
        return next
    }
}
