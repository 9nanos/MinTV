package tv.own.owntv.features.discovery

/**
 * A varied page, not only varied rows (research: Netflix picks rows so the whole page varies). A film in
 * "Mina filmer", Trendar or a film series row was also repeated in Betyg, För dig, every genre it has and
 * the themes, so the first screens showed one Bond film four times. The rows the app composes itself skip
 * titles an earlier row already shows; a row left thinner than [ThemeShelves.MIN] is dropped (Nytt keeps
 * its own cards instead, it is the one place new arrivals are listed). The provider's own folders, the
 * personal rows, wishes, series and Topp/Trendar are never touched: they are lists in their own right.
 */
internal object ShelfVariety {
    private val composed = setOf(DiscoveryKind.RATED, DiscoveryKind.RECOMMENDED, DiscoveryKind.GENRE, DiscoveryKind.THEME)

    fun vary(rows: List<DiscoveryRow>): List<DiscoveryRow> {
        val shown = HashSet<String>()
        return rows.mapNotNull { row ->
            val out = when {
                row.kind in composed -> row.copy(cards = row.cards.filterNot { DiscoveryWorks.key(it) in shown })
                    .takeIf { it.cards.size >= ThemeShelves.MIN }
                row.kind == DiscoveryKind.RECENT -> row.copy(cards = row.cards.filterNot { DiscoveryWorks.key(it) in shown })
                    .takeIf { it.cards.size >= ThemeShelves.MIN } ?: row
                else -> row
            }
            out?.cards?.forEach { card -> if (!card.external) shown += DiscoveryWorks.key(card) }
            out
        }
    }
}
