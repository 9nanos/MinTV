package tv.own.owntv.features.movies

/**
 * C14 rutnätet: one poster per film in "All films", and per series in "All series". The provider lists the same film several times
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
        /** Bound into the copy count, so the SQL itself holds no quoted literal. */
        const val SIGNATURE_JOIN = ":"
        const val NO_SIGNATURE = ""
        /** The two catalog tables the grids read; Core's entity table names. */
        const val MOVIES = "movies"
        const val SERIES = "series"

        /**
         * How many titles of [sourceIds] in [table] ([MOVIES] or [SERIES]) the grid folds away as copies, counted only among what the profile
         * may see: [unseen] are the hidden, adult (children's profile) and locked categories, which the
         * total leaves out too, so a copy there is never subtracted from a count it was never in.
         */
        fun countQuery(sourceIds: List<Long>, unseen: Set<Long>, table: String = MOVIES): Pair<String, Array<Any>> {
            require(table == MOVIES || table == SERIES)
            val ids = sourceIds.ifEmpty { listOf(-1L) }
            val args = ArrayList<Any>()
            args.add(SIGNATURE_JOIN)
            args.addAll(ids)
            args.add(NO_SIGNATURE)
            val hidden = if (unseen.isEmpty()) "" else {
                args.addAll(unseen)
                " AND (categoryId IS NULL OR categoryId NOT IN (${unseen.joinToString(",") { "?" }}))"
            }
            val sql = "SELECT COUNT(*) - COUNT(DISTINCT titleSignature || ? || COALESCE(parsedYear, year)) FROM " + table +
                " WHERE sourceId IN (${ids.joinToString(",") { "?" }}) AND titleSignature != ? AND COALESCE(parsedYear, year) IS NOT NULL" + hidden
            return sql to args.toTypedArray()
        }
    }
}
