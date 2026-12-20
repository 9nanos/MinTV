package tv.own.owntv.features.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AskMinTvTest {
    @Test fun swedishComedyFromTheNineties() {
        val q = AskMinTv.parse("svensk komedi från 90-talet")!!
        assertEquals("sv", q.language)
        assertTrue("Komedi" in q.genres && "Comedy" in q.genres)
        assertEquals(1990, q.yearFrom); assertEquals(1999, q.yearTo)
        assertEquals(3, q.signals)
    }

    @Test fun somethingShortAndFunny() {
        val q = AskMinTv.parse("något kort och roligt")!!
        assertTrue(q.short)
        assertEquals(AskQuery.Kind.MOVIE, q.kind)
        assertTrue("Comedy" in q.genres)
    }

    @Test fun filmWithAnActor() {
        val q = AskMinTv.parse("film från 90-talet med Brad Pitt")!!
        assertEquals("Brad Pitt", q.person)
        assertEquals(AskQuery.Kind.MOVIE, q.kind)
        assertEquals(1990, q.yearFrom)
    }

    @Test fun englishWorksToo() {
        val q = AskMinTv.parse("good horror movies from the 80s")!!
        assertEquals(7.0, q.minRating!!, 0.0)
        assertTrue("Horror" in q.genres)
        assertEquals(1980, q.yearFrom)
        assertEquals(AskQuery.Kind.MOVIE, q.kind)
    }

    @Test fun decadesAndYears() {
        assertEquals(2010, AskMinTv.parse("thriller 2010-talet")!!.yearFrom)
        assertEquals(1980, AskMinTv.parse("deckare från åttiotalet")!!.yearFrom)
        assertEquals(2019, AskMinTv.parse("drama från 2019")!!.yearTo)
    }

    @Test fun anOrdinaryTitleSearchIsNotAWish() {
        assertNull(AskMinTv.parse("Dune"))
        assertNull(AskMinTv.parse("breaking bad"))
        assertNull(AskMinTv.parse("ab"))
        // A lower-case "med" without a name is no person.
        assertNull(AskMinTv.parse("en film med"))
    }
}
