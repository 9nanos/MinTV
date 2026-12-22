package tv.own.owntv.features.discovery

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataType

class ThemeShelvesTest {
    private val december = LocalDate.of(2026, 12, 21)
    private val june = LocalDate.of(2026, 6, 1)
    private fun card(id: Long, name: String, year: Int? = 2010, genres: Set<String> = emptySet()) =
        DiscoveryCard(id, 1, "1:$id", MetadataType.MOVIE, name, null, year, id, null, genres, null)

    private fun shelves(today: LocalDate, kids: Boolean = false, fill: ThemeShelves.() -> Unit) =
        ThemeShelves(today, kids).apply(fill).rows().associate { it.theme!! to it.cards.map { c -> c.id } }

    @Test fun foldersTagsGenresAndYearsFillTheirShelvesNewestFirst() {
        val rows = shelves(december) {
            (1L..4L).forEach { add(card(it, "Film $it"), "MOVIE: Nordic") }
            (5L..8L).forEach { add(card(it, "Film $it"), "MOVIE: Nordic (Kids)") }
            (9L..12L).forEach { add(card(it, "Film $it [2026]", year = 2026), "MOVIE: English") }
            (13L..16L).forEach { add(card(it, "Film $it", genres = setOf("Documentary")), "MOVIE: English") }
            (17L..20L).forEach { add(card(it, "A Christmas Film $it"), "MOVIE: English") }
        }
        assertEquals(listOf(4L, 3L, 2L, 1L), rows[ShelfTheme.SWEDISH])
        assertEquals(listOf(8L, 7L, 6L, 5L), rows[ShelfTheme.SWEDISH_KIDS])
        assertEquals(listOf(12L, 11L, 10L, 9L), rows[ShelfTheme.NEW])
        assertEquals(listOf(16L, 15L, 14L, 13L), rows[ShelfTheme.DOCUMENTARY])
        assertEquals(listOf(20L, 19L, 18L, 17L), rows[ShelfTheme.CHRISTMAS])
    }

    @Test fun christmasOnlyInDecemberAndThinShelvesAreLeftOut() {
        val rows = shelves(june) {
            (1L..4L).forEach { add(card(it, "A Christmas Film $it"), "MOVIE: Christmas") }
            (5L..7L).forEach { add(card(it, "SE| Film $it"), "MOVIE: English") }
        }
        assertTrue(rows.isEmpty())
    }

    @Test fun kidsProfilesGetChildrensShelvesOnly() {
        val rows = shelves(december, kids = true) {
            (1L..4L).forEach { add(card(it, "Film $it", year = 2026), "MOVIE: Nordic") }
            (5L..8L).forEach { add(card(it, "Film $it"), "MOVIE: Swedish (Kids)") }
        }
        assertEquals(setOf(ShelfTheme.SWEDISH_KIDS), rows.keys)
    }

    @Test fun copiesOfOneWorkTakeOnePlace() {
        val rows = shelves(december) {
            add(card(1, "SE| Film A [2010]"), null); add(card(2, "Film A [SE] [2010]"), null)
            (3L..5L).forEach { add(card(it, "SE| Film $it"), null) }
        }
        assertEquals(4, rows.getValue(ShelfTheme.SWEDISH).size)
    }
}
