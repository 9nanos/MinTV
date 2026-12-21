package tv.own.owntv.features.discovery

import java.time.LocalDate
import java.time.Month
import java.util.Locale

/** Living shelves built from what a catalog actually holds, not from a fixed list. */
internal enum class ShelfTheme { SWEDISH, SWEDISH_KIDS, CHRISTMAS, DOCUMENTARY, NEW }

/**
 * Temahyllor: Svenskt, Barn på svenska, Jul (December only), Dokumentärer and Nytt (this year and last).
 * A card joins by its provider folder's name, its language tags, its TMDB genres or its year. Each shelf
 * keeps at most [SIZE] cards, newest addition first, one card per work. A shelf with fewer than [MIN]
 * cards is left out: a thin shelf is no shelf. Kids profiles get Barn på svenska but never Svenskt or Nytt
 * (those can hold anything), and only see what their folders already allow.
 */
internal class ThemeShelves(today: LocalDate = LocalDate.now(), private val kids: Boolean = false) {
    private val thisYear = today.year
    private val december = today.month == Month.DECEMBER
    private val shelves = linkedMapOf<ShelfTheme, MutableList<DiscoveryCard>>()
    private val order = compareByDescending<DiscoveryCard> { it.addedAt ?: 0L }.thenBy { it.id }

    fun themesOf(card: DiscoveryCard, folderName: String?): Set<ShelfTheme> {
        val folder = folderName?.lowercase(Locale.ROOT).orEmpty()
        val kidsFolder = KIDS.any { it in folder }
        val swedishFolder = SWEDISH.any { it in folder }
        val swedishCopy = "sv" in CopyLens.tags(card.name).mapNotNull { CopyLens.iso(it) }
        val out = HashSet<ShelfTheme>()
        if ((swedishFolder || swedishCopy) && kidsFolder) out += ShelfTheme.SWEDISH_KIDS
        if (!kids && (swedishFolder || swedishCopy) && !kidsFolder) out += ShelfTheme.SWEDISH
        if (december && (CHRISTMAS.any { it in folder } || CHRISTMAS_TITLE.containsMatchIn(card.name))) out += ShelfTheme.CHRISTMAS
        if (card.genres.any { it in DOCUMENTARY_GENRES } || DOCUMENTARY.any { it in folder }) out += ShelfTheme.DOCUMENTARY
        if (!kids && card.year != null && card.year in thisYear - 1..thisYear) out += ShelfTheme.NEW
        return out
    }

    fun add(card: DiscoveryCard, folderName: String?) {
        if (card.external) return
        for (theme in themesOf(card, folderName)) {
            val rows = shelves.getOrPut(theme) { mutableListOf() }
            val work = DiscoveryWorks.key(card)
            val same = rows.indexOfFirst { DiscoveryWorks.key(it) == work }
            if (same >= 0) {
                if (order.compare(card, rows[same]) < 0) { rows[same] = card; rows.sortWith(order) }
                continue
            }
            if (rows.size == SIZE && order.compare(card, rows.last()) >= 0) continue
            rows += card; rows.sortWith(order); if (rows.size > SIZE) rows.removeAt(rows.lastIndex)
        }
    }

    /** In a fixed order: what is in season first, then the evergreen shelves. */
    fun rows(): List<DiscoveryRow> = listOf(ShelfTheme.CHRISTMAS, ShelfTheme.NEW, ShelfTheme.SWEDISH, ShelfTheme.SWEDISH_KIDS, ShelfTheme.DOCUMENTARY)
        .mapNotNull { theme -> shelves[theme]?.takeIf { it.size >= MIN }?.let { DiscoveryRow(DiscoveryKind.THEME, it.toList(), theme = theme) } }

    companion object {
        const val SIZE = 12
        const val MIN = 4
        private val KIDS = listOf("kids", "barn", "children", "family")
        private val SWEDISH = listOf("swedish", "svensk", "svenska", "nordic", "sverige", "sweden")
        private val CHRISTMAS = listOf("christmas", "xmas", "jul")
        private val CHRISTMAS_TITLE = Regex("(?i)\\b(?:christmas|xmas|jul|julen|julafton|tomte)\\b")
        private val DOCUMENTARY = listOf("documentar", "dokumentär")
        private val DOCUMENTARY_GENRES = setOf("Documentary", "Dokumentär")
    }
}
