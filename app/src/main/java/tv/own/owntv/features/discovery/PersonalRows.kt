package tv.own.owntv.features.discovery

/**
 * "Mina filmer" / "Mina serier": the tab's own titles in ONE row, each title once. Fortsätt titta leads
 * (the landing draws those cards with their progress in front of this row, so they are left out here),
 * then favourites, then recently watched. Every other shelf keeps its titles, since a favourite may still
 * belong on Topp or in a folder.
 */
internal object PersonalRows {
    /** [resumed] holds the ids Fortsätt titta already shows: the film's id, or the series' id for an episode. */
    fun tidy(rows: List<DiscoveryRow>, resumed: Set<Long>): List<DiscoveryRow> {
        val at = rows.indexOfFirst { it.kind == DiscoveryKind.FAVORITES || it.kind == DiscoveryKind.HISTORY }
        if (at < 0) return rows
        val seen = HashSet(resumed)
        val mine = (rows.filter { it.kind == DiscoveryKind.FAVORITES } + rows.filter { it.kind == DiscoveryKind.HISTORY })
            .flatMap { it.cards }.filter { seen.add(it.id) }
        val others = rows.filterNot { it.kind == DiscoveryKind.FAVORITES || it.kind == DiscoveryKind.HISTORY }
        // A list read at its limit has more titles than the row: "Show all" must still reach them by remote.
        val cut = listOf(DiscoveryKind.FAVORITES, DiscoveryKind.HISTORY)
            .firstOrNull { kind -> rows.any { it.kind == kind && it.cards.size >= tv.own.owntv.features.home.PERSONAL_ROW_LIMIT } }
        val personal = if (mine.isEmpty()) emptyList() else listOf(DiscoveryRow(DiscoveryKind.MINE, mine, showAllAs = cut))
        return others.take(at) + personal + others.drop(at)
    }
}
