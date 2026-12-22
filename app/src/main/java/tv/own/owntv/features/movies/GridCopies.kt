package tv.own.owntv.features.movies

/**
 * C14 rutnätet: one poster per film in "All films". The provider lists the same film several times
 * ("SE| Titel", "EN| Titel", "4K| Titel"); the grid shows the first copy it meets and skips the rest.
 * A copy is the same film only by Core's title signature AND the same year: without a year nothing is
 * folded, since a remake can share the name. The first copy met stays the shown one for the whole pager
 * (pages that are dropped and loaded again keep the same poster), so nothing disappears on scrolling back.
 * Cheap per item (one map lookup), bounded so a huge catalog cannot grow it without end.
 */
internal class GridCopies(private val max: Int = MAX_KEYS) {
    private val shown = HashMap<String, Long>()

    /** Whether the item [id] with [signature] and [year] is the copy the grid shows. */
    @Synchronized
    fun keep(id: Long, signature: String, year: Int?): Boolean {
        if (signature.isEmpty() || year == null) return true
        val key = "$signature:$year"
        val first = shown[key]
        if (first != null) return first == id
        if (shown.size < max) shown[key] = id
        return true
    }

    companion object {
        const val MAX_KEYS = 200_000
    }
}
