package tv.own.owntv.features.discovery

import tv.own.owntv.core.metadata.MetadataSearchResult
import java.text.Normalizer

/**
 * Bevaka from Search for a title typed a little wrong ("Dun part tree", "Odysey"). TMDB's own search finds
 * whole and partial words but not misspelt ones, so when the query as typed finds nothing it asks again with
 * the start of each longer word, and keeps only titles that are spelt close to what was typed. At most
 * [MAX_FALLBACKS] extra searches, and only when the first one found nothing.
 */
internal object WishLookup {
    const val MAX_FALLBACKS = 2
    /** How alike a title must be to the query, 0..1, for a fallback answer to count. */
    const val CLOSE_ENOUGH = 0.6

    suspend fun find(query: String, search: suspend (String) -> List<MetadataSearchResult>): List<MetadataSearchResult> {
        val typed = query.trim()
        val first = search(typed)
        if (first.isNotEmpty()) return first
        for (term in fallbacks(typed)) {
            val close = search(term)
                .map { it to likeness(typed, it) }
                .filter { (_, score) -> score >= CLOSE_ENOUGH }
                .sortedWith(compareByDescending<Pair<MetadataSearchResult, Double>> { it.second }.thenByDescending { it.first.popularity })
                .map { it.first }
            if (close.isNotEmpty()) return close
        }
        return emptyList()
    }

    /** The start of each word of four letters or more, longest word first: "Odysey" → "odys". */
    fun fallbacks(query: String): List<String> = words(query).filter { it.length >= 4 }.sortedByDescending { it.length }
        .map { it.take(maxOf(3, it.length / 2 + 1)) }.distinct().take(MAX_FALLBACKS)

    /** How alike the typed query is to a result's title or original title, 0..1 (1 = the same letters). */
    fun likeness(query: String, result: MetadataSearchResult): Double =
        listOfNotNull(result.title, result.originalTitle).maxOf { similarity(fold(query), fold(it)) }

    private fun words(text: String) = fold(text).split(' ').filter { it.isNotBlank() }

    /** Lower case, accents and punctuation away, spaces single: "Dune: Part Two" → "dune part two". */
    private fun fold(text: String): String = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun similarity(a: String, b: String): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        return 1.0 - distance(a, b).toDouble() / maxOf(a.length, b.length)
    }

    private fun distance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            previous = current
        }
        return previous[b.length]
    }
}
