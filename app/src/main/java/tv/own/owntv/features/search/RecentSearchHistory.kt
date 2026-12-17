package tv.own.owntv.features.search

/**
 * The rules for Search's recent terms, kept free of storage and UI so they can be tested on their own:
 * a term is trimmed and its inner whitespace collapsed, a blank or one-letter term is never kept,
 * the newest comes first, a repeat (ignoring case) moves to the top instead of appearing twice,
 * and at most [MAX] are shown.
 */
object RecentSearchHistory {
    const val MAX = 8
    private const val MIN_LENGTH = 2
    private val WHITESPACE = Regex("\\s+")

    /** The term as it is stored and shown, or null when it is not worth remembering. */
    fun normalize(term: String?): String? {
        val t = term?.trim()?.replace(WHITESPACE, " ") ?: return null
        return t.takeIf { it.length >= MIN_LENGTH }
    }

    /** [history] with [term] pushed to the top; unchanged when the term is blank or too short. */
    fun add(history: List<String>, term: String?, max: Int = MAX): List<String> {
        val t = normalize(term) ?: return trim(history, max)
        return trim(listOf(t) + history, max)
    }

    /** A stored list cleaned for display: normalised, blanks dropped, duplicates removed (newest kept), capped. */
    fun trim(history: List<String>, max: Int = MAX): List<String> {
        val seen = HashSet<String>()
        val out = ArrayList<String>(minOf(history.size, max.coerceAtLeast(0)))
        for (raw in history) {
            if (out.size >= max) break
            val t = normalize(raw) ?: continue
            if (seen.add(t.lowercase())) out += t
        }
        return out
    }
}

/**
 * Search's "popular channels" when the field is empty: the recently watched first, then favourites,
 * each channel once (by [key]), at most [limit].
 */
internal fun <T, K> popularOf(recentlyWatched: List<T>, favourites: List<T>, limit: Int, key: (T) -> K): List<T> =
    (recentlyWatched + favourites).distinctBy(key).take(limit.coerceAtLeast(0))
