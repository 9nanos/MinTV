package tv.own.owntv.features.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchCopiesTest {
    private data class Film(val id: Long, val sig: String, val year: Int?)

    private fun fold(vararg films: Film) = SearchCopies.fold(films.toList(), { it.id }, { it.sig }, { it.year })

    @Test fun copiesOfOneWorkFoldIntoTheFirst() {
        val folded = fold(Film(1, "dune", 2021), Film(2, "arrival", 2016), Film(3, "dune", 2021), Film(4, "dune", 2021))
        assertEquals(listOf(1L, 2L), folded.shown.map { it.id })
        assertEquals(listOf(3L, 4L), folded.others[1]?.map { it.id })
        assertEquals(null, folded.others[2])
    }

    @Test fun aRemakeAndAnUndatedCopyStayApart() {
        val folded = fold(Film(1, "dune", 2021), Film(2, "dune", 1984), Film(3, "dune", null), Film(4, "", 2021), Film(5, "", 2021))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), folded.shown.map { it.id })
        assertEquals(emptyMap<Long, List<Film>>(), folded.others)
    }
}
