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

    fun themesOf(card: DiscoveryCard, folderName: String?): Set<ShelfTheme> = sure(card, folderName) + likely(card, folderName)

    /**
     * What the film's own data says (beta 8: the shelves went by the provider's folder and showed Danish films
     * in Svenskt and Cocktail 2 in Jul). Svenskt: TMDB's original language is Swedish. Jul: the title says
     * Christmas. Barn på svenska, Dokumentärer and Nytt as before.
     */
    private fun sure(card: DiscoveryCard, folderName: String?): Set<ShelfTheme> {
        val folder = folderName?.lowercase(Locale.ROOT).orEmpty()
        val kidsFolder = KIDS.any { it in folder }
        val swedishFolder = SWEDISH.any { it in folder }
        val swedishCopy = "sv" in CopyLens.tags(card.name).mapNotNull { CopyLens.iso(it) }
        val out = HashSet<ShelfTheme>()
        // Children's films in a Nordic folder are mostly dubbed: they stay in Barn på svenska.
        if ((swedishFolder || swedishCopy || "nordic" in folder) && kidsFolder) out += ShelfTheme.SWEDISH_KIDS
        if (!kids && card.language == SWEDISH_LANGUAGE && !kidsFolder) out += ShelfTheme.SWEDISH
        if (december && CHRISTMAS_TITLE.containsMatchIn(card.name)) out += ShelfTheme.CHRISTMAS
        if (card.genres.any { it in DOCUMENTARY_GENRES } || DOCUMENTARY.any { it in folder }) out += ShelfTheme.DOCUMENTARY
        if (!kids && card.year != null && card.year in thisYear - 1..thisYear) out += ShelfTheme.NEW
        return out
    }

    /**
     * Only to fill a shelf the film data leaves thin, so no shelf goes empty without TMDB: Svenskt from a Swedish
     * folder or a Swedish copy, when the original language is unknown and the name carries no other Nordic tag
     * ("[SC]", "[DK]", "[NO]"); Jul from a folder named Christmas or Jul (whole word: "July" is no Christmas).
     */
    private fun likely(card: DiscoveryCard, folderName: String?): Set<ShelfTheme> {
        val folder = folderName?.lowercase(Locale.ROOT).orEmpty()
        val out = HashSet<ShelfTheme>()
        if (!kids && card.language == null && !KIDS.any { it in folder }) {
            val tags = CopyLens.tags(card.name)
            val foreign = tags.any { it in OTHER_NORDIC } || tags.mapNotNull { CopyLens.iso(it) }.any { it in OTHER_NORDIC_LANGUAGES }
            val swedish = SWEDISH.any { it in folder } || "sv" in tags.mapNotNull { CopyLens.iso(it) }
            if (swedish && !foreign) out += ShelfTheme.SWEDISH
        }
        if (december && CHRISTMAS_FOLDER.containsMatchIn(folder)) out += ShelfTheme.CHRISTMAS
        return out
    }

    private val fill = linkedMapOf<ShelfTheme, MutableList<DiscoveryCard>>()

    fun add(card: DiscoveryCard, folderName: String?) {
        if (card.external) return
        val sure = sure(card, folderName)
        for (theme in sure) keep(shelves.getOrPut(theme) { mutableListOf() }, card)
        for (theme in likely(card, folderName) - sure) keep(fill.getOrPut(theme) { mutableListOf() }, card)
    }

    private fun keep(rows: MutableList<DiscoveryCard>, card: DiscoveryCard) {
        val work = DiscoveryWorks.key(card)
        val same = rows.indexOfFirst { DiscoveryWorks.key(it) == work }
        if (same >= 0) {
            if (order.compare(card, rows[same]) < 0) { rows[same] = card; rows.sortWith(order) }
            return
        }
        if (rows.size == SIZE && order.compare(card, rows.last()) >= 0) return
        rows += card; rows.sortWith(order); if (rows.size > SIZE) rows.removeAt(rows.lastIndex)
    }

    /** A shelf's cards: the sure ones first, then folder guesses only up to [SIZE] and only when needed. */
    private fun cards(theme: ShelfTheme): List<DiscoveryCard> {
        val sure = shelves[theme].orEmpty()
        if (sure.size >= SIZE) return sure
        val works = sure.mapTo(HashSet()) { DiscoveryWorks.key(it) }
        return sure + fill[theme].orEmpty().filter { DiscoveryWorks.key(it) !in works }.take(SIZE - sure.size)
    }

    /** In a fixed order: what is in season first, then the evergreen shelves. */
    fun rows(): List<DiscoveryRow> = listOf(ShelfTheme.CHRISTMAS, ShelfTheme.NEW, ShelfTheme.SWEDISH, ShelfTheme.SWEDISH_KIDS, ShelfTheme.DOCUMENTARY)
        .mapNotNull { theme -> cards(theme).takeIf { it.size >= MIN }?.let { DiscoveryRow(DiscoveryKind.THEME, it, theme = theme) } }

    companion object {
        const val SIZE = 12
        const val MIN = 4
        private val KIDS = KidsShelves.WORDS
        // "Nordic" folders hold Danish and Norwegian films too: they are no longer Svenskt.
        private val SWEDISH = listOf("swedish", "svensk", "svenska", "sverige", "sweden")
        private const val SWEDISH_LANGUAGE = "sv"
        private val OTHER_NORDIC = setOf("SC", "SCAN", "NORDIC")
        private val OTHER_NORDIC_LANGUAGES = setOf("da", "no", "fi", "is")
        private val CHRISTMAS_FOLDER = Regex("(?i)\\b(?:christmas|xmas|jul|julfilm(?:er)?)\\b")
        private val CHRISTMAS_TITLE = Regex("(?i)\\b(?:christmas|xmas|jul|julen|julafton|tomte|tomten|santa|noel)\\b")
        private val DOCUMENTARY = listOf("documentar", "dokumentär")
        private val DOCUMENTARY_GENRES = setOf("Documentary", "Dokumentär")
    }
}
