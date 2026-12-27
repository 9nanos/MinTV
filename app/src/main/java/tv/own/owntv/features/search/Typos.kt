package tv.own.owntv.features.search

/**
 * Sök som tål stavfel: "bnod" finds Bond. Only for one word of 4 to 10 letters that found (almost) nothing
 * as typed (at most ~40 patterns, one bounded scan: 20–130 ms on 100 000 titles in a desktop SQLite bench,
 * and only after the plain results are on screen). [patterns] are SQL LIKE patterns for every spelling one key away (a letter swapped with its
 * neighbour, replaced, missing or extra); the catalog's names they find are only candidates, and
 * [correction] keeps the word of those names that is one edit from what was typed, the most common one.
 */
internal object Typos {
    private val word = Regex("[\\p{L}\\p{N}]{4,10}")

    /** The folded word when [query] is one plain word of a length worth correcting; null otherwise. */
    fun candidate(query: String): String? = FilmSeriesMatch.fold(query).takeIf { word.matches(it) }

    fun patterns(w: String): List<String> = buildSet {
        for (i in w.indices) add(w.substring(0, i) + "_" + w.substring(i + 1))                  // replaced
        for (i in 0 until w.length - 1) add(w.substring(0, i) + w[i + 1] + w[i] + w.substring(i + 2)) // swapped
        for (i in 0..w.length) add(w.substring(0, i) + "_" + w.substring(i))                    // missing
        if (w.length >= 5) for (i in w.indices) add(w.removeRange(i, i + 1))                   // extra
    }.filter { it != w }

    /** The word one edit from [w] that [names] hold most often; null when none does. */
    fun correction(w: String, names: List<String>): String? = names
        .flatMap { FilmSeriesMatch.fold(it).split(' ') }
        .filter { it != w && it.length >= 3 && distance(w, it) == 1 }
        .groupingBy { it }.eachCount()
        .maxByOrNull { it.value }?.key

    /** Optimal string alignment distance, stopped early above 1 (only "one edit" matters). */
    internal fun distance(a: String, b: String): Int {
        if (kotlin.math.abs(a.length - b.length) > 1) return 2
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            var v = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, d[i - 2][j - 2] + 1)
            d[i][j] = v
        }
        return d[a.length][b.length]
    }
}
