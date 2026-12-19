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

    /** The case-folded terms a Clear hides at once, before storage has caught up. */
    fun hideAll(shown: List<String>): Set<String> = shown.mapTo(HashSet()) { it.lowercase() }

    /** What Search shows: the stored list cleaned by [trim], without the terms a Clear has hidden. */
    fun shown(stored: List<String>, hidden: Set<String>, max: Int = MAX): List<String> =
        if (hidden.isEmpty()) trim(stored, max)
        else trim(stored.filter { normalize(it)?.lowercase() !in hidden }, max)

    /**
     * The hidden terms still needed once storage reports [stored]: only those it still holds. When the
     * clear has been written (storage empty) nothing stays hidden, so a later search shows again.
     */
    fun settle(stored: List<String>, hidden: Set<String>): Set<String> {
        if (hidden.isEmpty()) return hidden
        val kept = stored.mapNotNullTo(HashSet()) { normalize(it)?.lowercase() }
        return hidden.filterTo(HashSet()) { it in kept }
    }
}

/** Where focus goes when Search opens. */
internal sealed interface SearchOpenFocus {
    /** Picked on the rail: the rail keeps focus. */
    data object Stay : SearchOpenFocus
    /** The search field (the microphone sits beside it), never the lists under it. */
    data object Field : SearchOpenFocus
    /** Back from a "Go to": the row it left from, while its results are still on screen. */
    data class Row(val key: String) : SearchOpenFocus

    companion object {
        fun on(focusOnOpen: Boolean, lastFocusKey: String?, showingResults: Boolean): SearchOpenFocus = when {
            !focusOnOpen -> Stay
            lastFocusKey != null && showingResults -> Row(lastFocusKey)
            else -> Field
        }
    }
}

/**
 * Search's "popular channels" when the field is empty: the recently watched first, then favourites,
 * each channel once (by [key]), at most [limit].
 */
internal fun <T, K> popularOf(recentlyWatched: List<T>, favourites: List<T>, limit: Int, key: (T) -> K): List<T> =
    (recentlyWatched + favourites).distinctBy(key).take(limit.coerceAtLeast(0))
