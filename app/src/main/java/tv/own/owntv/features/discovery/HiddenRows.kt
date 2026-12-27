package tv.own.owntv.features.discovery

import android.content.Context
import android.content.SharedPreferences

/**
 * F13: rows the viewer has hidden on Film / Serier (research hyllor-och-rader: the viewer, not the app,
 * decides what is shown; Plex and Jellyfin users ask for exactly this). Holding OK on a poster offers
 * "Hide this row"; hidden rows are left out, never dimmed, and one button at the end of the page brings them
 * all back. The viewer's own rows (Mina filmer/serier, Favourites, History) cannot be hidden: they hold what
 * the viewer is in the middle of.
 *
 * A row is remembered by [DiscoveryRow.key] (the provider folder, theme, film series or kind and genre), so
 * a hidden row stays hidden when its cards change.
 */
internal object HiddenRows {
    private val KEEP = setOf(DiscoveryKind.MINE, DiscoveryKind.FAVORITES, DiscoveryKind.HISTORY)

    /** At most this many keys are kept; the oldest go first. A page has far fewer rows. */
    const val MAX_KEYS = 200

    fun canHide(row: DiscoveryRow): Boolean = row.kind !in KEEP

    fun visible(rows: List<DiscoveryRow>, hidden: Set<String>): List<DiscoveryRow> =
        if (hidden.isEmpty()) rows else rows.filter { !canHide(it) || it.key !in hidden }

    /** How many of [rows] are hidden now: the count on "Show hidden rows". */
    fun hiddenCount(rows: List<DiscoveryRow>, hidden: Set<String>): Int =
        if (hidden.isEmpty()) 0 else rows.count { canHide(it) && it.key in hidden }

    /** [hidden] with [key] added last, trimmed to [MAX_KEYS]. */
    fun hide(hidden: List<String>, key: String): List<String> = (hidden - key + key).takeLast(MAX_KEYS)

    /** One key per line: keys never hold a line break (they are ids, kinds and genre names). */
    fun encode(keys: List<String>): String = keys.filter { '\n' !in it && it.isNotBlank() }.joinToString("\n")

    fun decode(raw: String?): List<String> =
        raw.orEmpty().split('\n').filter { it.isNotBlank() }.distinct().takeLast(MAX_KEYS)
}

/** The hidden rows per profile and type (films and series apart). Read and written off the main thread. */
internal class HiddenRowsStore(private val context: Context) {
    private val prefs: SharedPreferences by lazy { context.getSharedPreferences("mintv_hidden_rows", Context.MODE_PRIVATE) }

    private fun key(profile: Long, movies: Boolean) = "rows_${profile}_${if (movies) "m" else "s"}"

    fun read(profile: Long, movies: Boolean): List<String> = HiddenRows.decode(prefs.getString(key(profile, movies), null))

    fun write(profile: Long, movies: Boolean, keys: List<String>) {
        val text = HiddenRows.encode(keys)
        prefs.edit().apply { if (text.isEmpty()) remove(key(profile, movies)) else putString(key(profile, movies), text) }.apply()
    }
}
