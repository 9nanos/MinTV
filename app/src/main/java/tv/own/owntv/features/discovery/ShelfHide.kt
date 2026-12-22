package tv.own.owntv.features.discovery

/**
 * When a category is locked or hidden while the shelves are on screen, what it held leaves at once, and
 * everything else stays where it is until the rebuilt shelves arrive. Emptying the shelves instead made
 * them flash away for a moment, and the focus jumped out of the row it was in.
 */
internal object ShelfHide {
    /** [shelf] without cards in [hiddenCategoryIds] or hidden one by one ([hiddenItems]), and without the
     *  folder rows of those categories. A row left empty goes; the order of the rest is unchanged. */
    fun without(shelf: DiscoveryShelf, hiddenCategoryIds: Set<Long>, hiddenItems: Set<String>): DiscoveryShelf {
        if (hiddenCategoryIds.isEmpty() && hiddenItems.isEmpty()) return shelf
        fun hidden(card: DiscoveryCard) = !card.external &&
            (card.stableKey in hiddenItems || card.categoryId?.let { it in hiddenCategoryIds } == true)
        fun keep(card: DiscoveryCard): DiscoveryCard? = if (hidden(card)) null
            else if (card.variants.none(::hidden)) card else card.copy(variants = card.variants.filterNot(::hidden))
        val rows = shelf.rows.mapNotNull { row ->
            if (row.folder?.id?.let { it in hiddenCategoryIds } == true) return@mapNotNull null
            val cards = row.cards.mapNotNull(::keep)
            when {
                cards.isEmpty() -> null
                cards.size == row.cards.size && cards.indices.all { cards[it] === row.cards[it] } -> row
                else -> row.copy(cards = cards)
            }
        }
        val hero = shelf.hero?.takeUnless { hidden(it.card) }
        return shelf.copy(rows = rows, hero = hero)
    }
}
