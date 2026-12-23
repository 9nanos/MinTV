package tv.own.owntv.features.search

/**
 * F2 En film, en bricka, in Sök: the provider lists one film several times ("SE| Dune", "EN| Dune [2021]",
 * "4K| Dune"), and each copy was its own row. Copies of one work fold into one row: the first copy met
 * (after the profile's lens put its best copy first) stays, the others are counted on it and one hold of OK
 * away. A copy is the same work only by Core's title signature AND the same year, as in the Film grid
 * (GridCopies): without a year or a signature nothing is folded, since a remake can share the name.
 */
internal object SearchCopies {
    data class Folded<T>(val shown: List<T>, val others: Map<Long, List<T>>)

    fun <T> fold(items: List<T>, id: (T) -> Long, signature: (T) -> String, year: (T) -> Int?): Folded<T> {
        if (items.size < 2) return Folded(items, emptyMap())
        val firstOf = HashMap<String, Long>()
        val shown = ArrayList<T>(items.size)
        val others = LinkedHashMap<Long, MutableList<T>>()
        items.forEach { item ->
            val sig = signature(item)
            val y = year(item)
            val key = if (sig.isBlank() || y == null) null else "$sig:$y"
            val first = key?.let { firstOf[it] }
            if (first == null) {
                key?.let { firstOf[it] = id(item) }
                shown += item
            } else others.getOrPut(first) { mutableListOf() } += item
        }
        return Folded(shown, others)
    }
}
